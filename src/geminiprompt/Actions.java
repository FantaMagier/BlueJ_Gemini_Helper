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
import javafx.scene.control.SeparatorMenuItem;
import javafx.scene.control.TextArea;
import javafx.scene.layout.VBox;
import javafx.stage.Window;

import java.io.File;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/** Die eigentliche Hilfe: Treppe prüfen, ggf. Frage stellen, kopieren, Gemini öffnen. JavaFX-Thread. */
final class Actions {

    @FunctionalInterface
    interface ContextSupplier { PromptContext get() throws Exception; }

    @FunctionalInterface
    interface Action { void run() throws Exception; }

    /** Eingaben aus dem Dialog vor dem Wechsel zu Gemini. */
    private record Inputs(String question, String reflection) {}

    private final GeminiPromptExtension ext;
    /** Zuletzt gestellte Frage je Hilfe-Treppe – wird bei der nächsten Stufe vorausgefüllt. JavaFX-Thread. */
    private final Map<String, String> lastQuestion = new HashMap<>();

    Actions(GeminiPromptExtension ext) { this.ext = ext; }

    /** Führt eine Hilfestufe aus. */
    void runTemplate(PromptTemplate t, ContextSupplier supplier) {
        run(() -> {
            PromptContext ctx = supplier.get();
            Window owner = ownerWindow();
            File dir = ctx.project().getDir();
            String key = HelpLadder.key(dir, ctx.ladderContext());
            String blocked = ext.ladder().blockReason(key, t.level(), hasGerman(ctx));
            if (blocked != null) {
                info(owner, blocked);
                return;
            }
            // Ohne Compilerfehler weiß Gemini sonst nicht, worum es geht: erst die Frage.
            // Ab Stufe 2 zusätzlich (freiwillig): Was wurde schon verstanden/ausprobiert? Jede Stufe
            // öffnet einen neuen Gemini-Chat – so knüpft die neue Antwort am Stand an.
            boolean needQuestion = !ctx.hasErrors();
            boolean askReflection = t.level() >= 2;
            if (needQuestion || askReflection) {
                Optional<Inputs> in = askInputs(t, owner, needQuestion, askReflection, lastQuestion.get(key));
                if (in.isEmpty()) return;
                if (needQuestion) {
                    ctx.withQuestion(in.get().question());
                    lastQuestion.put(key, in.get().question());
                }
                ctx.withReflection(in.get().reflection());
            }
            String prompt = ctx.fill(t.body(), "");
            // Eigene Vorlagen ohne {{FOCUS}}/{{QUESTION}}/{{REFLECTION}}: Eingaben trotzdem mitschicken.
            if (!ctx.question().isEmpty() && !prompt.contains(ctx.question())) {
                prompt = prompt + "\n\nMeine Frage dazu: " + ctx.question();
            }
            if (!ctx.reflection().isEmpty() && !prompt.contains(ctx.reflection())) {
                prompt = prompt + "\n\nWas ich bisher verstanden oder ausprobiert habe: " + ctx.reflection();
            }
            Handoff.copyAndOpen(ext, prompt, t.title(), ctx.summary());
            ext.ladder().used(key, t.level());
        });
    }

    /** Kontext für genau diesen Fehler (Hilfe-Knopf an der Fehlerzeile). */
    PromptContext contextForError(BClass c, ErrorTracker.CompileMessage err) throws Exception {
        return PromptContext.forError(c.getPackage().getProject(), c, err, ext.errors(), ext.settings().maxChars());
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
     * (🔒, solange sie gesperrt ist). Welche Treppe gilt, hängt vom Problem ab (Fehler bzw. Frage).
     */
    List<MenuItem> helpItems(File projectDir, ContextSupplier ctx) {
        return helpItems(projectDir, ctx, null);
    }

    /**
     * @param showGerman zeigt die deutsche Fassung selbst an (Fehlerkarte); null = eigenes Fenster.
     *                   Die Karte zeigt sie nach dem ersten Öffnen dauerhaft, dann entfällt der Eintrag.
     */
    List<MenuItem> helpItems(File projectDir, ContextSupplier ctx, Runnable showGerman) {
        String key;
        ErrorTracker.CompileMessage err = null;
        try {
            PromptContext c = ctx.get();
            key = HelpLadder.key(projectDir, c.ladderContext());
            err = c.ladderError();
        } catch (Exception e) {
            key = HelpLadder.key(projectDir, "frage");
        }
        boolean german = err != null && ErrorExplainer.hasGermanStage(err.message());
        List<MenuItem> items = new ArrayList<>();
        if (german && (showGerman == null || !ext.ladder().explained(key))) {
            String k = key;
            ErrorTracker.CompileMessage e = err;
            MenuItem de = new MenuItem("Hilfe: auf Deutsch (Fehlermeldung + Erklärung)");
            de.setOnAction(ev -> {
                ext.ladder().markExplained(k);
                if (showGerman != null) showGerman.run();
                else info(ownerWindow(), germanText(e));
            });
            items.add(de);
        }
        for (PromptTemplate t : ext.templates().all(projectDir)) {
            if (t.level() <= 0 || !ext.ladder().shown(key, t.level(), german)) continue;
            boolean locked = ext.ladder().blockReason(key, t.level(), german) != null;
            MenuItem mi = new MenuItem((locked ? "🔒 " : "") + t.title());
            mi.setOnAction(e -> runTemplate(t, ctx));
            items.add(mi);
        }
        if (items.isEmpty()) {
            MenuItem none = new MenuItem("Keine Hilfe-Vorlagen gefunden (Einstellungen → Erweiterungen)");
            none.setDisable(true);
            items.add(none);
        }
        MenuItem copy = new MenuItem("📋 Ganzen Code als Kontext kopieren");
        copy.setOnAction(e -> copyContext(ctx));
        items.add(new SeparatorMenuItem());
        items.add(copy);
        return items;
    }

    private static boolean hasGerman(PromptContext ctx) {
        ErrorTracker.CompileMessage e = ctx.ladderError();
        return e != null && ErrorExplainer.hasGermanStage(e.message());
    }

    /** Stufe „Auf Deutsch“ als eigenes Fenster (Gemini-Knopf in der Editor-Leiste). */
    private static String germanText(ErrorTracker.CompileMessage e) {
        StringBuilder sb = new StringBuilder("Zeile " + e.line() + "\n\nOriginal (Englisch):\n"
                + ErrorExplainer.english(e.message()));
        String de = ErrorExplainer.german(e.message());
        if (de != null) sb.append("\n\nAuf Deutsch:\n").append(de);
        String tip = ContextTips.tip(e);
        String ex = tip != null ? tip.replace("`", "") : ErrorExplainer.explain(e.message());
        if (ex != null) sb.append("\n\nTipp: ").append(ex);
        return sb.toString();
    }

    /** Anweisung für „Ganzen Code als Kontext kopieren“: nur Stand übergeben, noch keine Hilfe. */
    private static final String CONTEXT_BODY = """
            Hier ist der aktuelle Stand meines BlueJ-Projekts „{{PROJECT_NAME}}“ als Kontext für unser Gespräch.
            Antworte darauf nur kurz mit „Verstanden“ und warte auf meine nächste Nachricht – erkläre noch nichts und schreibe keinen Code.

            {{#TASK}}
            Aufgabenstellung:
            {{TASK}}
            {{/TASK}}
            {{#ERRORS}}
            Compilermeldungen:
            {{ERRORS}}
            {{/ERRORS}}
            {{PROJECT_SOURCES}}
            """;

    /**
     * Legt den kompletten Projektcode (mit Zeilennummern, Compilermeldungen, Aufgabe) in die
     * Zwischenablage – z. B. um einen schon offenen Gemini-Chat auf den neuesten Stand zu bringen.
     * Zählt nicht als Hilfestufe und öffnet keinen neuen Chat.
     */
    void copyContext(ContextSupplier supplier) {
        run(() -> {
            PromptContext ctx = supplier.get();
            String text = ctx.fill(CONTEXT_BODY, "");
            Handoff.copyOnly(ext, text, "Ganzer Code als Kontext", ctx.summary());
        });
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

    /**
     * Dialog vor dem Wechsel zu Gemini: die eigene Frage (Pflicht, nur ohne Compilerfehler) und/oder
     * ab Stufe 2 der Rückblick „Was hast du bisher verstanden oder ausprobiert?“ (freiwillig).
     */
    private static Optional<Inputs> askInputs(PromptTemplate t, Window owner, boolean needQuestion,
                                              boolean askReflection, String previousQuestion) {
        Dialog<Inputs> d = new Dialog<>();
        d.setTitle("Gemini – " + t.title());
        d.setHeaderText(needQuestion
                ? "Was möchtest du wissen? Beschreibe kurz, wo du nicht weiterkommst."
                : "Bevor es weitergeht: Was hast du bisher verstanden oder schon ausprobiert?");
        pinOnTop(d, owner);

        TextArea question = textArea(5,
                "z. B. Wie bekomme ich die Methode getName dazu, den gespeicherten Namen zurückzugeben?");
        TextArea reflection = textArea(3,
                "z. B. Ich glaube, die Variable name ist in der Methode nicht bekannt. Ich habe schon versucht, …");
        VBox box = new VBox(8);
        if (needQuestion) {
            if (previousQuestion != null) question.setText(previousQuestion);
            box.getChildren().add(question);
        }
        if (askReflection) {
            if (needQuestion) box.getChildren().add(new Label("Was hast du bisher verstanden oder schon ausprobiert?"));
            box.getChildren().add(reflection);
        }
        Label hint = new Label(!askReflection
                ? "Dein Projektcode wird automatisch mitgeschickt. Danach öffnet sich Gemini."
                : (needQuestion ? "Das zweite Feld ist freiwillig" : "Freiwillig")
                        + " – aber Gemini kann dann an deinem Stand anknüpfen, statt alles von vorn\n"
                        + "zu erklären. Dein Projektcode wird automatisch mitgeschickt.");
        hint.setStyle("-fx-font-size: 11px; -fx-text-fill: #666;");
        box.getChildren().add(hint);
        d.getDialogPane().setContent(box);

        ButtonType go = new ButtonType("Weiter zu Gemini", ButtonBar.ButtonData.OK_DONE);
        d.getDialogPane().getButtonTypes().addAll(go, ButtonType.CANCEL);
        if (needQuestion) {
            Node goButton = d.getDialogPane().lookupButton(go);
            goButton.disableProperty().bind(question.textProperty().map(String::isBlank));
        }
        d.setResultConverter(bt -> bt == go
                ? new Inputs(question.getText().strip(), reflection.getText().strip()) : null);
        TextArea first = needQuestion ? question : reflection;
        Platform.runLater(() -> {
            first.requestFocus();
            first.selectAll(); // vorausgefüllte Frage: einfach drübertippen oder übernehmen
        });
        return d.showAndWait();
    }

    private static TextArea textArea(int rows, String promptText) {
        TextArea area = new TextArea();
        area.setWrapText(true);
        area.setPrefRowCount(rows);
        area.setPrefColumnCount(48);
        area.setPromptText(promptText);
        return area;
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
