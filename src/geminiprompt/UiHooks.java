package geminiprompt;

import bluej.extensions2.BClass;
import bluej.extensions2.BPackage;
import bluej.extensions2.BProject;
import javafx.animation.KeyFrame;
import javafx.animation.Timeline;
import javafx.application.Platform;
import javafx.collections.ListChangeListener;
import javafx.geometry.Side;
import javafx.scene.Node;
import javafx.scene.Parent;
import javafx.scene.control.Button;
import javafx.scene.control.ContextMenu;
import javafx.scene.control.MenuItem;
import javafx.scene.control.Tooltip;
import javafx.scene.layout.Pane;
import javafx.scene.layout.Region;
import javafx.scene.layout.TilePane;
import javafx.stage.Stage;
import javafx.stage.Window;
import javafx.stage.WindowEvent;
import javafx.util.Duration;

import java.io.File;
import java.util.List;

/**
 * INOFFIZIELL: Baut den Gemini-Knopf in BlueJs Editor-Leiste ein. Die Extension-API sieht das nicht vor;
 * Plugin und BlueJ laufen aber in derselben JVM, daher sind alle Fenster über {@link Window#getWindows()}
 * erreichbar.
 *
 * Anker aus BlueJs Quellcode (6.0.x): FlowEditor.createToolbar() legt die Knöpfe (Übersetzen, Rückgängig …)
 * in eine TilePane mit Style-Klasse ".flow-top-bar-buttons". Fehlt der Anker (anderes BlueJ), passiert nichts –
 * dann bleibt Werkzeuge → Gemini-Hilfe.
 */
final class UiHooks {

    private static final String MARK = "gemini-prompt-engine";

    private final GeminiPromptExtension ext;
    private Timeline scanner;

    UiHooks(GeminiPromptExtension ext) { this.ext = ext; }

    /** Überwacht alle Fenster. JavaFX-Thread, mehrfacher Aufruf egal. */
    void start() {
        if (scanner != null) return;
        Window.getWindows().addListener((ListChangeListener<Window>) change -> {
            while (change.next()) {
                for (Window w : change.getAddedSubList()) {
                    w.addEventHandler(WindowEvent.WINDOW_SHOWN, e -> Platform.runLater(() -> inject(w)));
                }
            }
        });
        // Neue Editor-Tabs entstehen in bestehenden Fenstern – daher zusätzlich regelmäßig nachsehen.
        scanner = new Timeline(new KeyFrame(Duration.millis(1500), e -> scanAll()));
        scanner.setCycleCount(Timeline.INDEFINITE);
        scanner.play();
        scanAll();
    }

    void stop() {
        if (scanner != null) scanner.stop();
    }

    private void scanAll() {
        for (Window w : List.copyOf(Window.getWindows())) if (w.isShowing()) inject(w);
    }

    private void inject(Window w) {
        if (!ext.settings().injectUi() || w.getScene() == null) return;
        try {
            injectEditor(w.getScene().getRoot());
        } catch (RuntimeException ex) {
            System.err.println("[Gemini Prompt Engine] Editor-Knopf übersprungen: " + ex);
        }
    }

    private void injectEditor(Parent root) {
        for (Node n : root.lookupAll(EditorWindows.TOOLBAR)) {
            if (!(n instanceof Pane bar) || Boolean.TRUE.equals(bar.getProperties().get(MARK))) continue;
            bar.getProperties().put(MARK, true);
            Button b = dropButton("Gemini", items -> {
                BClass c = classFor(bar);
                if (c == null) {
                    MenuItem none = new MenuItem("Klasse nicht gefunden");
                    none.setDisable(true);
                    items.add(none);
                    return;
                }
                items.addAll(ext.actions().helpItems(dirOf(projectOf(c)), () -> ext.actions().contextForClass(c)));
            });
            b.setTooltip(new Tooltip("Hilfe mit Gemini – erst wenig, dann mehr"));
            styleLikeToolbar(b, bar);
            bar.getChildren().add(b);
            if (bar instanceof TilePane tp) tp.setPrefColumns(tp.getChildren().size());
        }
    }

    /** Normaler Button, der ein Menü aufklappt – sieht dadurch exakt aus wie BlueJs Toolbar-Knöpfe. */
    private static Button dropButton(String text, java.util.function.Consumer<List<MenuItem>> fill) {
        Button b = new Button(text + " ▾", Icons.sparkle(14));
        b.setGraphicTextGap(6);
        b.setFocusTraversable(false);
        ContextMenu menu = new ContextMenu();
        b.setOnAction(e -> {
            if (menu.isShowing()) {
                menu.hide();
                return;
            }
            menu.getItems().clear();
            fill.accept(menu.getItems());
            menu.show(b, Side.BOTTOM, 0, 0);
        });
        return b;
    }

    /** Größenregeln wie FlowEditor.createToolbarButton: volle Kachel, gleiche Höhe und Style-Klassen. */
    private static void styleLikeToolbar(Button b, Pane bar) {
        b.setMaxWidth(Double.MAX_VALUE);
        b.setMaxHeight(Double.MAX_VALUE);
        for (Node n : bar.getChildren()) {
            if (n instanceof Region r) {
                b.prefHeightProperty().bind(r.prefHeightProperty());
                b.minHeightProperty().bind(r.minHeightProperty());
                for (String cls : r.getStyleClass()) {
                    if (!cls.startsWith("toolbar-") && !b.getStyleClass().contains(cls)) b.getStyleClass().add(cls);
                }
                break;
            }
        }
        b.getStyleClass().add("toolbar-gemini-button");
    }

    private BClass classFor(Node nodeInEditor) {
        Stage st = nodeInEditor.getScene() != null && nodeInEditor.getScene().getWindow() instanceof Stage s ? s : null;
        String title = EditorWindows.titleOfTabContaining(nodeInEditor);
        return EditorWindows.findClass(ext.bluej(), title, st == null ? null : EditorWindows.projectHint(st));
    }

    static BProject projectOf(BClass c) {
        try {
            BPackage pkg = c.getPackage();
            return pkg.getProject();
        } catch (Exception e) {
            return null;
        }
    }

    static File dirOf(BProject p) {
        try {
            return p == null ? null : p.getDir();
        } catch (Exception e) {
            return null;
        }
    }
}
