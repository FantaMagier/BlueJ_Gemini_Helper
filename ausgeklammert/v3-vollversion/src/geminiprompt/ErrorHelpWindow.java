package geminiprompt;

import bluej.extensions2.BClass;
import bluej.extensions2.BProject;
import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.geometry.Rectangle2D;
import javafx.scene.Scene;
import javafx.scene.control.Button;
import javafx.scene.control.CheckBox;
import javafx.scene.control.Label;
import javafx.scene.control.Tooltip;
import javafx.scene.layout.HBox;
import javafx.scene.layout.VBox;
import javafx.stage.Stage;
import javafx.stage.StageStyle;
import javafx.stage.Window;

import java.io.File;
import java.util.List;

/**
 * Kleines Fenster "Fehlerhilfe", das nach einem Compilerfehler erscheint.
 *
 * Die BlueJ-Extension-API erlaubt KEINE Buttons direkt neben der Fehlermeldung im Editor.
 * Dieses Fenster ist der nächstbeste Ersatz: Es erscheint neben dem Editor, zeigt eine
 * Offline-Erklärung des Fehlers und für jede Vorlage mit "# button:" einen Knopf
 * (Standard: Wenig / Mittlere / Viel Hilfe, gesteuert von der Hilfe-Treppe). JavaFX-Thread.
 */
final class ErrorHelpWindow {

    private final GeminiPromptExtension ext;
    private Stage stage;
    private Label errorLabel;
    private Label explainLabel;
    private HBox buttonRow;

    ErrorHelpWindow(GeminiPromptExtension ext) { this.ext = ext; }

    void show(ErrorTracker.CompileMessage error) {
        BProject project = findProject(error.file());
        if (project == null) return; // Datei gehört zu keinem offenen Projekt
        BClass bClass = Actions.findClass(project, error.file());
        File dir;
        try {
            dir = project.getDir();
        } catch (Exception e) {
            return;
        }

        if (stage == null) build();
        errorLabel.setText(error.format());
        String ex = ErrorExplainer.explain(error.message());
        explainLabel.setText(ex == null ? "" : "💡 " + ex);
        explainLabel.setVisible(ex != null);
        explainLabel.setManaged(ex != null);

        buttonRow.getChildren().clear();
        List<PromptTemplate> buttons = ext.templates().buttons(dir);
        for (PromptTemplate t : buttons) {
            if (!ext.ladder().shown(dir, t.level())) continue;
            Button b = new Button(t.button());
            String blocked = ext.ladder().blockReason(dir, t.level());
            b.setTooltip(new Tooltip(blocked != null ? blocked
                    : t.title() + "\nKopiert Prompt + ganzes Projekt + Fehler und öffnet Gemini."));
            if (blocked != null) b.setStyle("-fx-opacity: 0.6;");
            b.setOnAction(e -> {
                boolean ok = ext.actions().runTemplate(t, () ->
                        PromptContext.forError(project, bClass, error, ext.errors(), ext.settings().maxChars()));
                if (ok) stage.hide();
            });
            buttonRow.getChildren().add(b);
        }
        if (buttons.isEmpty()) buttonRow.getChildren().add(new Label("(keine Vorlage mit \"# button:\")"));

        position(bClass);
        stage.show();
        stage.toFront();
    }

    void hide() {
        if (stage != null) stage.hide();
    }

    private void build() {
        stage = new Stage(StageStyle.UTILITY);
        stage.setTitle("Fehlerhilfe");
        stage.setAlwaysOnTop(true);
        stage.setResizable(false);

        errorLabel = new Label();
        errorLabel.setWrapText(true);
        errorLabel.setMaxWidth(480);
        errorLabel.setStyle("-fx-text-fill: #b00020; -fx-font-weight: bold;");

        explainLabel = new Label();
        explainLabel.setWrapText(true);
        explainLabel.setMaxWidth(480);

        Label hint = new Label("Noch nicht weiter? Wähle, wie viel Hilfe Gemini geben soll. Der Prompt wird mit "
                + "deinem ganzen Projektcode und den Fehlern kopiert und Gemini geöffnet – dort einfach einfügen.");
        hint.setWrapText(true);
        hint.setMaxWidth(480);

        buttonRow = new HBox(8);
        buttonRow.setAlignment(Pos.CENTER_LEFT);

        CheckBox dontShow = new CheckBox("Nicht mehr automatisch anzeigen");
        dontShow.setOnAction(e -> {
            if (dontShow.isSelected()) {
                ext.settings().setErrorPopup(false);
                stage.hide();
                dontShow.setSelected(false);
                Notifier.show(ext, "Fehlerhilfe-Fenster aus. Wieder einschalten: Einstellungen → Erweiterungen.");
            }
        });
        Button close = new Button("Schließen");
        close.setCancelButton(true);
        close.setOnAction(e -> stage.hide());
        HBox footer = new HBox(10, dontShow, close);
        footer.setAlignment(Pos.CENTER_RIGHT);

        VBox root = new VBox(10, errorLabel, explainLabel, hint, buttonRow, footer);
        root.setPadding(new Insets(12));
        stage.setScene(new Scene(root));
    }

    /** Neben das Editorfenster der Klasse setzen, sonst neben das aktuelle Fenster. */
    private void position(BClass bClass) {
        Rectangle2D r = null;
        try {
            var ed = bClass == null ? null : bClass.getJavaEditorIfOpen();
            if (ed != null) r = ed.getScreenBounds();
        } catch (Exception ignored) {
            // Fallback unten
        }
        Window owner = ext.bluej().getCurrentWindow();
        if (r == null && owner != null) r = new Rectangle2D(owner.getX(), owner.getY(), owner.getWidth(), owner.getHeight());
        stage.sizeToScene();
        if (r != null) {
            stage.setX(Math.max(r.getMinX(), r.getMaxX() - stage.getWidth() - 20));
            stage.setY(Math.max(r.getMinY(), r.getMaxY() - stage.getHeight() - 40));
        }
    }

    private BProject findProject(File file) {
        if (file == null) return null;
        String target = file.getAbsoluteFile().toPath().normalize().toString();
        try {
            for (BProject p : ext.bluej().getOpenProjects()) {
                if (target.startsWith(p.getDir().getAbsoluteFile().toPath().normalize().toString())) return p;
            }
        } catch (Exception ignored) {
            // Projekt evtl. gerade geschlossen
        }
        return null;
    }
}
