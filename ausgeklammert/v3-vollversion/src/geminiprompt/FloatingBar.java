package geminiprompt;

import bluej.extensions2.BProject;
import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.Scene;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.control.Separator;
import javafx.scene.control.Tooltip;
import javafx.geometry.Orientation;
import javafx.scene.layout.VBox;
import javafx.stage.Stage;
import javafx.stage.StageStyle;
import javafx.stage.Window;

import java.io.File;
import java.util.List;

/**
 * Schwebende Gemini-Leiste: ein schmales Fenster, das immer im Vordergrund bleibt und
 * sich an den rechten Rand des aktuellen BlueJ-Fensters setzt. Ersatz für Toolbar-Buttons,
 * die die Extension-API nicht erlaubt. Die Buttons wirken auf das aktuell geöffnete Projekt;
 * bei Compilerfehlern steht der erste Fehler im Fokus. JavaFX-Thread.
 */
final class FloatingBar {

    private final GeminiPromptExtension ext;
    private Stage stage;
    private VBox box;

    FloatingBar(GeminiPromptExtension ext) { this.ext = ext; }

    boolean isShowing() { return stage != null && stage.isShowing(); }

    void toggle() {
        if (isShowing()) stage.hide();
        else show();
    }

    void show() {
        if (stage == null) {
            stage = new Stage(StageStyle.UTILITY);
            stage.setTitle("Gemini");
            stage.setAlwaysOnTop(true);
            stage.setResizable(false);
            box = new VBox(6);
            box.setPadding(new Insets(8));
            box.setAlignment(Pos.TOP_CENTER);
            stage.setScene(new Scene(box));
            // Beim Hineinfahren mit der Maus aktualisieren (Projektwechsel, Hilfe-Treppe, Lehrkraft-Vorlagen).
            // Nicht beim Fokuswechsel: Das würde Buttons mitten im Klick austauschen.
            stage.getScene().setOnMouseEntered(e -> rebuild());
        }
        rebuild();
        stage.show();
        Window w = ext.bluej().getCurrentWindow();
        if (w != null && w != stage) {
            stage.sizeToScene();
            stage.setX(w.getX() + w.getWidth() - stage.getWidth() - 16);
            stage.setY(w.getY() + 90);
        }
    }

    void hide() { if (stage != null) stage.hide(); }

    /** Baut die Buttons neu auf – Vorlagen können sich je Projekt (Lehrkraft-Modus) unterscheiden. */
    private void rebuild() {
        box.getChildren().clear();
        BProject project = ext.actions().currentProject();
        File dir = null;
        try {
            if (project != null) dir = project.getDir();
        } catch (Exception ignored) {
            // kein Projekt
        }

        Label title = new Label("Gemini-Hilfe");
        title.setStyle("-fx-font-weight: bold;");
        box.getChildren().add(title);

        List<PromptTemplate> buttons = ext.templates().buttons(dir);
        for (PromptTemplate t : buttons) {
            if (!ext.ladder().shown(dir, t.level())) continue;
            Button b = button(t.button(), t.title());
            String reason = ext.ladder().blockReason(dir, t.level());
            if (reason != null) b.setStyle("-fx-opacity: 0.6;");
            b.setOnAction(e -> {
                ext.actions().runTemplate(t, () -> ext.actions().currentContext());
                rebuild();
            });
            box.getChildren().add(b);
        }
        box.getChildren().add(new Separator(Orientation.HORIZONTAL));

        Button explain = button("Fehler erklären", "Offline-Erklärung der Compilerfehler – ohne KI");
        explain.setOnAction(e -> ext.actions().run(() -> ext.actions().explainErrorsOffline(require(project))));
        Button style = button("Stil-Check", "Namen, Kommentare, Methodenlänge prüfen");
        style.setOnAction(e -> ext.actions().run(() -> TextWindow.show(stage, "Stil-Check", StyleCheck.report(require(project)))));
        Button check = button("Aufgabe prüfen", "Prüfungen der Lehrkraft ausführen (gemini-prompts/pruefungen.txt)");
        check.setOnAction(e -> ext.actions().run(() -> AutoChecker.run(ext, require(project), stage)));
        Button copy = button("Projekt kopieren", "Ganzes Projekt + Fehler in die Zwischenablage");
        copy.setOnAction(e -> ext.actions().run(() -> ext.actions().copyProject(ext.actions().currentContext())));
        Button tab = button("Hilfe-Tab", "Hilfe-Seite als Tab im BlueJ-Editorfenster öffnen");
        tab.setOnAction(e -> ext.actions().run(() -> ext.helpServer().openTab(require(project))));
        box.getChildren().addAll(explain, style, check, copy, tab);

        if (project == null) {
            box.getChildren().forEach(n -> { if (n instanceof Button) n.setDisable(true); });
            box.getChildren().add(new Label("Kein Projekt offen"));
        }
        if (stage != null) stage.sizeToScene();
    }

    private static BProject require(BProject p) {
        if (p == null) throw new IllegalStateException("Kein BlueJ-Projekt geöffnet.");
        return p;
    }

    private static Button button(String text, String tip) {
        Button b = new Button(text);
        b.setMaxWidth(Double.MAX_VALUE);
        b.setPrefWidth(140);
        b.setTooltip(new Tooltip(tip));
        return b;
    }
}
