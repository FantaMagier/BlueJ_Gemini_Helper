package geminiprompt;

import bluej.extensions2.BClass;
import bluej.extensions2.BPackage;
import bluej.extensions2.BProject;
import javafx.application.Platform;
import javafx.scene.Node;
import javafx.scene.control.Alert;
import javafx.scene.control.ButtonBar;
import javafx.scene.control.ButtonType;
import javafx.scene.control.Dialog;
import javafx.scene.control.Label;
import javafx.scene.control.MenuItem;
import javafx.scene.control.TextArea;
import javafx.scene.layout.VBox;
import javafx.stage.Window;

import java.io.File;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

/** Die eigentliche Hilfe: Treppe prüfen, ggf. Frage stellen, kopieren, Gemini öffnen. JavaFX-Thread. */
final class Actions {

    @FunctionalInterface
    interface ContextSupplier { PromptContext get() throws Exception; }

    @FunctionalInterface
    interface Action { void run() throws Exception; }

    private final GeminiPromptExtension ext;

    Actions(GeminiPromptExtension ext) { this.ext = ext; }

    /** Führt eine Hilfestufe aus. */
    void runTemplate(PromptTemplate t, ContextSupplier supplier) {
        run(() -> {
            PromptContext ctx = supplier.get();
            Window owner = ownerWindow();
            File dir = ctx.project().getDir();
            String blocked = ext.ladder().blockReason(dir, t.level());
            if (blocked != null) {
                info(owner, blocked);
                return;
            }
            // Ohne Compilerfehler weiß Gemini sonst nicht, worum es geht: erst die Frage.
            String question = null;
            if (!ctx.hasErrors()) {
                Optional<String> q = askQuestion(t, owner);
                if (q.isEmpty()) return;
                question = "Meine Frage dazu: " + q.get();
                ctx.withExtraFocus(question);
            }
            String prompt = ctx.fill(t.body(), "");
            if (question != null && !prompt.contains(question)) prompt = prompt + "\n\n" + question;
            Handoff.copyAndOpen(ext, prompt, t.title(), ctx.summary());
            ext.ladder().used(dir, t.level());
        });
    }

    /** Kontext für eine Klasse: ihr erster Fehler im Fokus, falls vorhanden. */
    PromptContext contextForClass(BClass c) throws Exception {
        List<ErrorTracker.CompileMessage> errs = ext.errors().messagesFor(c.getJavaFile());
        if (!errs.isEmpty()) {
            return PromptContext.forError(c.getPackage().getProject(), c, errs.get(0), ext.errors(), ext.settings().maxChars());
        }
        return PromptContext.forClass(c, ext.errors(), ext.settings().maxChars());
    }

    /** Kontext für ein Projekt: erster bekannter Fehler im Fokus, falls vorhanden. */
    PromptContext contextForProject(BProject project) throws Exception {
        if (project == null) throw new IllegalStateException("Kein BlueJ-Projekt geöffnet.");
        List<ErrorTracker.CompileMessage> errs = ext.errors().messagesUnder(project.getDir());
        if (!errs.isEmpty()) {
            ErrorTracker.CompileMessage first = errs.get(0);
            return PromptContext.forError(project, findClass(project, first.file()), first,
                    ext.errors(), ext.settings().maxChars());
        }
        return PromptContext.forProject(project, ext.errors(), ext.settings().maxChars());
    }

    /**
     * Menüeinträge der Hilfestufen – nach und nach: alle schon benutzten plus die nächste
     * (🔒, solange sie gesperrt ist).
     */
    List<MenuItem> helpItems(File projectDir, ContextSupplier ctx) {
        List<MenuItem> items = new ArrayList<>();
        for (PromptTemplate t : ext.templates().all(projectDir)) {
            if (t.level() <= 0 || !ext.ladder().shown(projectDir, t.level())) continue;
            boolean locked = ext.ladder().blockReason(projectDir, t.level()) != null;
            MenuItem mi = new MenuItem((locked ? "🔒 " : "") + t.title());
            mi.setOnAction(e -> runTemplate(t, ctx));
            items.add(mi);
        }
        if (items.isEmpty()) {
            MenuItem none = new MenuItem("Keine Hilfe-Vorlagen gefunden (Einstellungen → Erweiterungen)");
            none.setDisable(true);
            items.add(none);
        }
        return items;
    }

    void run(Action a) {
        try {
            a.run();
        } catch (Exception ex) {
            info(ownerWindow(), "Gemini Prompt Engine: " + ex.getMessage());
        }
    }

    static BClass findClass(BProject project, File file) {
        if (file == null) return null;
        String target = file.getAbsoluteFile().toPath().normalize().toString();
        try {
            for (BPackage pkg : project.getPackages()) {
                for (BClass c : pkg.getClasses()) {
                    File f = c.getJavaFile();
                    if (f != null && f.getAbsoluteFile().toPath().normalize().toString().equals(target)) return c;
                }
            }
        } catch (Exception ignored) {
            // nicht gefunden
        }
        return null;
    }

    /** Fragefeld vor dem Wechsel zu Gemini (nur wenn kein Compilerfehler vorliegt). */
    private static Optional<String> askQuestion(PromptTemplate t, Window owner) {
        Dialog<String> d = new Dialog<>();
        d.setTitle("Gemini – " + t.title());
        d.setHeaderText("Was möchtest du wissen? Beschreibe kurz, wo du nicht weiterkommst.");
        pinOnTop(d, owner);
        TextArea area = new TextArea();
        area.setWrapText(true);
        area.setPrefRowCount(5);
        area.setPrefColumnCount(48);
        area.setPromptText("z. B. Wie bekomme ich die Methode getName dazu, den gespeicherten Namen zurückzugeben?");
        Label hint = new Label("Dein Projektcode wird automatisch mitgeschickt. Danach öffnet sich Gemini.");
        hint.setStyle("-fx-font-size: 11px; -fx-text-fill: #666;");
        d.getDialogPane().setContent(new VBox(8, area, hint));
        ButtonType go = new ButtonType("Weiter zu Gemini", ButtonBar.ButtonData.OK_DONE);
        d.getDialogPane().getButtonTypes().addAll(go, ButtonType.CANCEL);
        Node goButton = d.getDialogPane().lookupButton(go);
        goButton.disableProperty().bind(area.textProperty().map(String::isBlank));
        d.setResultConverter(bt -> bt == go ? area.getText().strip() : null);
        Platform.runLater(area::requestFocus);
        return d.showAndWait().filter(s -> !s.isEmpty());
    }

    /**
     * Fenster, in dem gerade gearbeitet wird (meist der Editor). Früher war es BlueJs Hauptfenster –
     * dann gehörte der Dialog zum Hauptfenster, und der Editor schob sich beim Tippen davor.
     */
    private Window ownerWindow() {
        for (Window w : Window.getWindows()) {
            if (w instanceof javafx.stage.Stage && w.isShowing() && w.isFocused()) return w;
        }
        List<javafx.stage.Stage> editors = EditorWindows.editorStages();
        return editors.isEmpty() ? ext.bluej().getCurrentWindow() : editors.get(0);
    }

    /** Dialog bleibt immer vorne und sperrt alle BlueJ-Fenster, bis er beantwortet ist. */
    private static void pinOnTop(Dialog<?> d, Window owner) {
        if (owner != null) d.initOwner(owner);
        d.initModality(javafx.stage.Modality.APPLICATION_MODAL);
        if (d.getDialogPane().getScene().getWindow() instanceof javafx.stage.Stage st) {
            st.setAlwaysOnTop(true);
            st.setOnShown(e -> {
                st.toFront();
                st.requestFocus();
            });
        }
    }

    static void info(Window owner, String msg) {
        Alert a = new Alert(Alert.AlertType.INFORMATION, msg, ButtonType.OK);
        a.setHeaderText(null);
        pinOnTop(a, owner);
        a.showAndWait();
    }
}
