package geminiprompt;

import bluej.extensions2.BClass;
import bluej.extensions2.BPackage;
import bluej.extensions2.BProject;
import bluej.extensions2.editor.JavaEditor;
import bluej.extensions2.editor.TextLocation;
import javafx.animation.KeyFrame;
import javafx.animation.Timeline;
import javafx.application.Platform;
import javafx.collections.ListChangeListener;
import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.geometry.Side;
import javafx.scene.Node;
import javafx.scene.Parent;
import javafx.scene.Scene;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.control.ContextMenu;
import javafx.scene.control.MenuItem;
import javafx.scene.control.Tooltip;
import javafx.scene.input.KeyCode;
import javafx.scene.input.KeyEvent;
import javafx.scene.input.MouseEvent;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Pane;
import javafx.scene.layout.Region;
import javafx.scene.layout.TilePane;
import javafx.scene.layout.VBox;
import javafx.scene.text.TextFlow;
import javafx.stage.PopupWindow;
import javafx.stage.Popup;
import javafx.stage.Stage;
import javafx.stage.Window;
import javafx.stage.WindowEvent;
import javafx.util.Duration;

import java.io.File;
import java.util.List;

/**
 * INOFFIZIELLE Erweiterung von BlueJs eigener Oberfläche über den JavaFX-Szenengraphen.
 * Die Extension-API sieht das nicht vor; das Plugin und BlueJ laufen aber in derselben JVM,
 * daher sind alle Fenster über {@link Window#getWindows()} erreichbar.
 *
 * Ankerpunkte (aus BlueJs Quellcode, Version 6.0.x):
 * <ul>
 *   <li>Hauptfenster  – PkgMgrFrame: VBox ".pmf-tools-top" (Buttons "Neue Klasse", "Übersetzen")</li>
 *   <li>Editor        – FlowEditor.createToolbar(): TilePane ".flow-top-bar-buttons" (Übersetzen, Rückgängig …)</li>
 *   <li>Fehler-Popup  – FlowEditor.ErrorDisplay: PopupControl mit VBox ".java-error-popup" und TextFlow ".error-label"</li>
 * </ul>
 * Jeder Eingriff ist einzeln abgesichert: Fehlt ein Anker (andere BlueJ-Version), passiert einfach nichts.
 * Eingefügte Knoten tragen die Markierung {@link #MARK}, damit nichts doppelt eingefügt wird.
 */
final class UiHooks {

    private static final String MARK = "gemini-prompt-engine";

    private final GeminiPromptExtension ext;
    private Timeline scanner;
    private Popup selectionPopup;
    private String lastSelectionShown = "";

    UiHooks(GeminiPromptExtension ext) { this.ext = ext; }

    /** Startet die Überwachung aller Fenster. JavaFX-Thread. */
    void start() {
        if (scanner != null) return;
        Window.getWindows().addListener((ListChangeListener<Window>) change -> {
            while (change.next()) {
                for (Window w : change.getAddedSubList()) watch(w);
            }
        });
        for (Window w : List.copyOf(Window.getWindows())) watch(w);
        // Neue Editor-Tabs entstehen in bestehenden Fenstern – daher zusätzlich regelmäßig nachsehen.
        scanner = new Timeline(new KeyFrame(Duration.millis(1500), e -> scanAll()));
        scanner.setCycleCount(Timeline.INDEFINITE);
        scanner.play();
        scanAll();
    }

    void stop() {
        if (scanner != null) scanner.stop();
        if (selectionPopup != null) selectionPopup.hide();
    }

    private void watch(Window w) {
        w.addEventHandler(WindowEvent.WINDOW_SHOWN, e -> Platform.runLater(() -> inject(w)));
        if (w.isShowing()) inject(w);
    }

    private void scanAll() {
        if (!ext.settings().injectUi()) return;
        for (Window w : List.copyOf(Window.getWindows())) if (w.isShowing()) inject(w);
    }

    private void inject(Window w) {
        if (!ext.settings().injectUi() || w.getScene() == null) return;
        Parent root = w.getScene().getRoot();
        try {
            if (w instanceof PopupWindow) {
                injectErrorPopup(w, root);
                return;
            }
            injectMainWindow(root);
            injectEditor(w.getScene(), root);
        } catch (RuntimeException ex) {
            // Unbekannte Struktur (andere BlueJ-Version) – still ignorieren.
            System.err.println("[Gemini Prompt Engine] UI-Erweiterung übersprungen: " + ex);
        }
    }

    // ------------------------------------------------------------ Hauptfenster

    private void injectMainWindow(Parent root) {
        Node tools = root.lookup(".pmf-tools-top");
        if (!(tools instanceof Pane box) || marked(box)) return;
        mark(box);
        Button mb = dropButton("Gemini", items -> {
            BProject p = ext.actions().currentProject();
            if (p == null) {
                items.add(disabled("Kein Projekt geöffnet"));
                return;
            }
            File dir = dirOf(p);
            items.addAll(ext.actions().helpItems(dir, () -> ext.actions().currentContext(), p));
            MenuItem bar = new MenuItem(ext.bar().isShowing() ? "Schwebende Leiste ausblenden" : "Schwebende Leiste einblenden");
            bar.setOnAction(a -> ext.bar().toggle());
            items.add(bar);
        });
        mb.setTooltip(new Tooltip("Gemini Prompt Engine: Hilfe mit Projektcode und Fehlern"));
        // Wie BlueJs eigene Knöpfe dort: volle Breite der Spalte.
        mb.setMaxWidth(Double.MAX_VALUE);
        box.getChildren().stream().filter(n -> n instanceof Button).findFirst()
                .ifPresent(n -> mb.getStyleClass().setAll(n.getStyleClass()));
        box.getChildren().add(mb);
    }

    // ----------------------------------------------------------------- Editor

    private void injectEditor(Scene scene, Parent root) {
        boolean any = false;
        for (Node n : root.lookupAll(EditorWindows.TOOLBAR)) {
            if (!(n instanceof Pane bar) || marked(bar)) continue;
            mark(bar);
            any = true;
            Button mb = dropButton("Gemini", items -> {
                BClass c = classFor(bar);
                if (c == null) {
                    items.add(disabled("Klasse nicht gefunden"));
                    return;
                }
                BProject p = projectOf(c);
                items.addAll(ext.actions().helpItems(dirOf(p), () -> ext.actions().contextForClass(c), p));
                File dir = dirOf(p);
                for (PromptTemplate t : ext.templates().all(dir)) {
                    if (t.scope() == PromptTemplate.Scope.SELECTION || t.scope() == PromptTemplate.Scope.CLASS) {
                        MenuItem mi = new MenuItem(t.title());
                        mi.setOnAction(a -> ext.actions().runTemplate(t,
                                () -> PromptContext.forClass(c, ext.errors(), ext.settings().maxChars())));
                        items.add(mi);
                    }
                }
            });
            mb.setTooltip(new Tooltip("Hilfe mit Gemini für diese Klasse\n"
                    + "Tastenkürzel: " + shortcutText() + "+1 / 2 / 3 = Wenig / Mittel / Viel Hilfe"));
            styleLikeToolbar(mb, bar);
            bar.getChildren().add(mb);
            if (bar instanceof TilePane tp) tp.setPrefColumns(tp.getChildren().size());
        }
        // Tastenkürzel und Auswahl-Popup einmal pro Editorfenster.
        if (any && !Boolean.TRUE.equals(scene.getProperties().get(MARK))) {
            scene.getProperties().put(MARK, true);
            scene.addEventFilter(KeyEvent.KEY_PRESSED, this::onEditorKey);
            scene.addEventFilter(MouseEvent.MOUSE_RELEASED, e -> {
                if (ext.settings().selectionPopup() && e.getClickCount() == 1) {
                    double x = e.getScreenX();
                    double y = e.getScreenY();
                    Stage st = scene.getWindow() instanceof Stage s ? s : null;
                    Platform.runLater(() -> maybeShowSelectionPopup(st, x, y));
                }
            });
        }
    }

    /** ⌘/Strg + Alt + 1/2/3 = Hilfestufe, + E = Fehler offline erklären. */
    private void onEditorKey(KeyEvent e) {
        if (!ext.settings().shortcuts() || !e.isShortcutDown() || !e.isAltDown()) return;
        int level = switch (e.getCode()) {
            case DIGIT1, NUMPAD1 -> 1;
            case DIGIT2, NUMPAD2 -> 2;
            case DIGIT3, NUMPAD3 -> 3;
            default -> 0;
        };
        boolean explain = e.getCode() == KeyCode.E;
        if (level == 0 && !explain) return;
        e.consume();
        Stage st = e.getSource() instanceof Scene sc && sc.getWindow() instanceof Stage s ? s : null;
        if (st == null) return;
        BClass c = EditorWindows.findClass(ext.bluej(), EditorWindows.selectedTitle(st), EditorWindows.projectHint(st));
        if (c == null) return;
        BProject p = projectOf(c);
        if (explain) {
            ext.actions().run(() -> ext.actions().explainErrorsOffline(p));
            return;
        }
        int lvl = level;
        ext.templates().all(dirOf(p)).stream().filter(t -> t.level() == lvl).findFirst()
                .ifPresent(t -> ext.actions().runTemplate(t, () -> ext.actions().contextForClass(c)));
    }

    // --------------------------------------------------- Auswahl-Popup (Nr. 3)

    private void maybeShowSelectionPopup(Stage st, double x, double y) {
        if (st == null) return;
        BClass c = EditorWindows.findClass(ext.bluej(), EditorWindows.selectedTitle(st), EditorWindows.projectHint(st));
        if (c == null) return;
        String sel;
        try {
            JavaEditor ed = c.getJavaEditorIfOpen();
            if (ed == null) return;
            TextLocation b = ed.getSelectionBegin();
            TextLocation en = ed.getSelectionEnd();
            sel = (b == null || en == null) ? "" : ed.getText(b, en);
        } catch (Exception ex) {
            return;
        }
        if (sel.strip().length() < 8 || sel.equals(lastSelectionShown)) {
            if (sel.isBlank()) lastSelectionShown = "";
            return;
        }
        lastSelectionShown = sel;
        BProject p = projectOf(c);
        if (selectionPopup != null) selectionPopup.hide();
        Popup pop = new Popup();
        pop.setAutoHide(true);
        pop.setHideOnEscape(true);
        HBox box = new HBox(6);
        box.setPadding(new Insets(4, 6, 4, 6));
        box.setStyle("-fx-background-color: white; -fx-border-color: #4a7bd0; -fx-border-radius: 6; "
                + "-fx-background-radius: 6; -fx-effect: dropshadow(gaussian, rgba(0,0,0,0.25), 8, 0, 0, 2);");
        box.setAlignment(Pos.CENTER_LEFT);
        Label l = new Label("✨ Gemini:");
        box.getChildren().add(l);
        for (PromptTemplate t : ext.templates().all(dirOf(p))) {
            if (t.scope() != PromptTemplate.Scope.SELECTION) continue;
            Button b = new Button(t.title().replace("Markierten Code ", "").replace(" …", ""));
            b.setStyle("-fx-font-size: 11px;");
            b.setOnAction(e -> {
                pop.hide();
                ext.actions().runTemplate(t, () -> PromptContext.forClass(c, ext.errors(), ext.settings().maxChars()));
            });
            box.getChildren().add(b);
        }
        if (box.getChildren().size() == 1) return;
        Button close = new Button("✕");
        close.setStyle("-fx-font-size: 10px; -fx-background-color: transparent;");
        close.setOnAction(e -> pop.hide());
        box.getChildren().add(close);
        pop.getContent().add(box);
        pop.show(st, x + 12, y + 14);
        selectionPopup = pop;
    }

    // ---------------------------------------------- Fehler-Popup des Editors

    /** Hängt Hilfe-Buttons direkt unter BlueJs eigene Fehlermeldung (FlowEditor.ErrorDisplay). */
    private void injectErrorPopup(Window popup, Parent root) {
        Node n = root.lookup(".java-error-popup");
        if (n == null && root.getStyleClass().contains("java-error-popup")) n = root;
        if (!(n instanceof VBox box) || marked(box)) return;
        mark(box);

        String message = errorText(box);
        Window owner = popup instanceof PopupWindow pw ? pw.getOwnerWindow() : null;
        Stage st = owner instanceof Stage s ? s : null;
        BClass c = st == null ? null : EditorWindows.findClass(ext.bluej(), EditorWindows.selectedTitle(st), EditorWindows.projectHint(st));
        if (c == null) return;
        BProject p = projectOf(c);
        File dir = dirOf(p);

        VBox extra = new VBox(4);
        extra.getProperties().put(MARK, true);
        extra.setPadding(new Insets(6, 0, 0, 0));
        extra.setStyle("-fx-border-color: #ccc transparent transparent transparent; -fx-padding: 6 0 0 0;");
        String exp = ErrorExplainer.explain(message);
        if (exp != null) {
            Label el = new Label("💡 " + exp);
            el.setWrapText(true);
            el.setMaxWidth(460);
            el.setStyle("-fx-font-size: 11px;");
            extra.getChildren().add(el);
        }
        HBox row = new HBox(6);
        row.setAlignment(Pos.CENTER_LEFT);
        row.getChildren().add(new Label("Gemini:"));
        for (PromptTemplate t : ext.templates().buttons(dir)) {
            if (!ext.ladder().shown(dir, t.level())) continue;
            Button b = new Button(t.button());
            b.setStyle("-fx-font-size: 11px;" + (ext.ladder().blockReason(dir, t.level()) != null ? "-fx-opacity: 0.6;" : ""));
            b.setFocusTraversable(false);
            b.setOnAction(e -> ext.actions().runTemplate(t, () -> contextForPopup(c, message)));
            row.getChildren().add(b);
        }
        extra.getChildren().add(row);
        box.getChildren().add(extra);
        popup.sizeToScene();
    }

    /** Text der Fehlermeldung aus dem TextFlow ".error-label" (besteht aus mehreren Labels). */
    private static String errorText(VBox box) {
        Node tf = box.lookup(".error-label");
        StringBuilder sb = new StringBuilder();
        if (tf instanceof TextFlow flow) {
            for (Node child : flow.getChildren()) if (child instanceof Label l) sb.append(l.getText());
        }
        return sb.toString().strip();
    }

    /** Fokus auf genau diese Meldung (auch Syntaxfehler, die BlueJ ohne Übersetzen anzeigt). */
    private PromptContext contextForPopup(BClass c, String message) throws Exception {
        List<ErrorTracker.CompileMessage> known = ext.errors().messagesFor(c.getJavaFile());
        ErrorTracker.CompileMessage m = known.stream()
                .filter(k -> !message.isEmpty() && (k.message().contains(message) || message.contains(k.message())))
                .findFirst()
                .orElse(new ErrorTracker.CompileMessage(c.getJavaFile(), caretLine(c), message, false));
        return PromptContext.forError(c.getPackage().getProject(), c, m, ext.errors(), ext.settings().maxChars());
    }

    private static int caretLine(BClass c) {
        try {
            JavaEditor ed = c.getJavaEditorIfOpen();
            return ed == null ? 0 : ed.getCaretLocation().getLine() + 1;
        } catch (Exception e) {
            return 0;
        }
    }

    // ---------------------------------------------------------------- Helfer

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

    private static boolean marked(Node n) { return Boolean.TRUE.equals(n.getProperties().get(MARK)); }

    private static void mark(Node n) { n.getProperties().put(MARK, true); }

    /**
     * Ein normaler Button, der beim Klick ein Menü aufklappt. Bewusst kein MenuButton: So sieht er
     * exakt aus wie BlueJs Toolbar-Knöpfe (gleiche Schrift, gleiches Styling).
     */
    private static Button dropButton(String text, java.util.function.Consumer<List<MenuItem>> fill) {
        Button b = new Button(text + " ▾", Icons.sparkle(14));
        b.setGraphicTextGap(6);
        b.getProperties().put(MARK, true);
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

    /**
     * Übernimmt die Größenregeln aus FlowEditor.createToolbarButton: maximale Breite/Höhe (die TilePane
     * macht dann alle Kacheln gleich groß), Höhe an die der anderen Knöpfe gebunden, gleiche Style-Klassen.
     */
    private static void styleLikeToolbar(Button b, Pane bar) {
        b.setMaxWidth(Double.MAX_VALUE);
        b.setMaxHeight(Double.MAX_VALUE);
        for (Node n : bar.getChildren()) {
            if (n instanceof Region r && n != b) {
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

    private static MenuItem disabled(String text) {
        MenuItem mi = new MenuItem(text);
        mi.setDisable(true);
        return mi;
    }

    static String shortcutText() {
        return System.getProperty("os.name", "").toLowerCase().contains("mac") ? "⌘⌥" : "Strg+Alt";
    }
}
