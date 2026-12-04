package geminiprompt;

import bluej.extensions2.BClass;
import bluej.extensions2.BPackage;
import bluej.extensions2.BProject;
import javafx.scene.control.Alert;
import javafx.scene.control.ButtonType;
import javafx.scene.control.TextInputDialog;
import javafx.stage.Window;

import java.io.File;
import java.util.List;
import java.util.Optional;

/**
 * Gemeinsame Aktionen für Menüs, Fehlerhilfe-Fenster und schwebende Leiste.
 * Prüft Hilfe-Treppe, schreibt Statistik und übergibt an Gemini. JavaFX-Thread.
 */
final class Actions {

    @FunctionalInterface
    interface ContextSupplier { PromptContext get() throws Exception; }

    @FunctionalInterface
    interface Action { void run() throws Exception; }

    private final GeminiPromptExtension ext;

    Actions(GeminiPromptExtension ext) { this.ext = ext; }

    /** Führt eine Prompt-Vorlage aus: Treppe prüfen, ggf. Eingabe abfragen, kopieren, Gemini öffnen. */
    boolean runTemplate(PromptTemplate t, ContextSupplier supplier) {
        boolean[] done = {false};
        run(() -> {
            PromptContext ctx = supplier.get();
            Window owner = ext.bluej().getCurrentWindow();
            File dir = ctx.project().getDir();
            if (t.scope() == PromptTemplate.Scope.SELECTION && !ctx.hasSelection()) {
                info(owner, "Bitte zuerst im Editor Code markieren.");
                return;
            }
            String blocked = ext.ladder().blockReason(dir, t.level());
            if (blocked != null) {
                info(owner, blocked);
                return;
            }
            Optional<String> input = askInput(t, owner);
            if (input.isEmpty()) return;
            // Ohne Compilerfehler weiß Gemini sonst nicht, worum es geht: erst die Frage.
            String question = null;
            if (t.level() > 0 && !ctx.hasErrors()) {
                Optional<String> q = askQuestion(t, owner);
                if (q.isEmpty()) return;
                question = "Meine Frage dazu: " + q.get();
                ctx.withExtraFocus(question);
            }
            String prompt = ctx.fill(t.body(), input.get());
            // Eigene Vorlage ohne {{FOCUS}}? Dann die Frage ans Ende hängen, damit sie nicht verloren geht.
            if (question != null && !prompt.contains(question)) prompt = prompt + "\n\n" + question;
            Handoff.copyAndOpen(ext, prompt, t.title(), ctx.summary());
            ext.ladder().used(dir, t.level());
            ext.stats().log(ctx.project().getName(), Stats.Event.HELP,
                    t.level() > 0 ? HelpLadder.name(t.level()) : t.title());
            done[0] = true;
        });
        return done[0];
    }

    /** Kontext für die "aktuelle Situation": Projekt des aktuellen Pakets, Fokus auf zuletzt fehlerhafte Klasse. */
    PromptContext currentContext() throws Exception {
        BPackage pkg = ext.bluej().getCurrentPackage();
        if (pkg == null) throw new IllegalStateException("Kein BlueJ-Projekt geöffnet.");
        BProject project = pkg.getProject();
        List<ErrorTracker.CompileMessage> errs = ext.errors().messagesUnder(project.getDir());
        if (!errs.isEmpty()) {
            ErrorTracker.CompileMessage first = errs.get(0);
            return PromptContext.forError(project, findClass(project, first.file()), first,
                    ext.errors(), ext.settings().maxChars());
        }
        return PromptContext.forProject(project, ext.errors(), ext.settings().maxChars());
    }

    /** Wie {@link #currentContext()}, aber für ein bestimmtes Projekt. */
    PromptContext currentContextFor(BProject project) throws Exception {
        List<ErrorTracker.CompileMessage> errs = ext.errors().messagesUnder(project.getDir());
        if (!errs.isEmpty()) {
            ErrorTracker.CompileMessage first = errs.get(0);
            return PromptContext.forError(project, findClass(project, first.file()), first,
                    ext.errors(), ext.settings().maxChars());
        }
        return PromptContext.forProject(project, ext.errors(), ext.settings().maxChars());
    }

    BProject currentProject() {
        try {
            BPackage pkg = ext.bluej().getCurrentPackage();
            return pkg == null ? null : pkg.getProject();
        } catch (Exception e) {
            return null;
        }
    }

    void copyProject(PromptContext ctx) throws Exception {
        Handoff.copyOnly(ext, ctx.plainProjectDump(), "Gesamter Quellcode", ctx.summary());
        ext.stats().log(ctx.project().getName(), Stats.Event.COPY, "Projekt kopiert");
    }

    /** Offline-Erklärungen aller bekannten Fehler eines Projekts. */
    void explainErrorsOffline(BProject project) throws Exception {
        List<ErrorTracker.CompileMessage> errs = ext.errors().messagesUnder(project.getDir());
        StringBuilder sb = new StringBuilder();
        if (errs.isEmpty()) {
            sb.append("Es ist kein Compilerfehler bekannt.\nÜbersetze das Projekt in BlueJ – dann kann ich die Meldungen erklären.");
        }
        for (ErrorTracker.CompileMessage m : errs) {
            sb.append("■ ").append(m.format()).append("\n\n");
            String ex = ErrorExplainer.explain(m.message());
            sb.append(ex != null ? ex : "Für diese Meldung habe ich keine Offline-Erklärung. Nutze „Wenig Hilfe“ für Gemini.")
                    .append("\n\n");
        }
        TextWindow.show(ext.bluej().getCurrentWindow(), "Fehler erklärt (offline) – " + project.getName(), sb.toString().strip());
    }

    /** Kontext für eine Klasse: mit ihrem ersten bekannten Fehler im Fokus, falls vorhanden. */
    PromptContext contextForClass(BClass c) throws Exception {
        List<ErrorTracker.CompileMessage> errs = ext.errors().messagesFor(c.getJavaFile());
        if (!errs.isEmpty()) {
            return PromptContext.forError(c.getPackage().getProject(), c, errs.get(0), ext.errors(), ext.settings().maxChars());
        }
        return PromptContext.forClass(c, ext.errors(), ext.settings().maxChars());
    }

    /**
     * Menüeinträge für die Hilfestufen (+ Offline-Erklärung) – für Editor-Toolbar, Fehlerzeilen-Knopf
     * und Hauptfenster. Gesperrte Stufen (Hilfe-Treppe) werden mit 🔒 markiert.
     */
    List<javafx.scene.control.MenuItem> helpItems(File projectDir, ContextSupplier ctx, BProject projectForExplain) {
        List<javafx.scene.control.MenuItem> items = new java.util.ArrayList<>();
        for (PromptTemplate t : ext.templates().all(projectDir)) {
            if (t.level() <= 0 || !ext.ladder().shown(projectDir, t.level())) continue;
            boolean locked = ext.ladder().blockReason(projectDir, t.level()) != null;
            javafx.scene.control.MenuItem mi = new javafx.scene.control.MenuItem((locked ? "🔒 " : "") + t.title());
            mi.setOnAction(e -> runTemplate(t, ctx));
            items.add(mi);
        }
        for (PromptTemplate t : ext.templates().all(projectDir)) {
            if (t.level() > 0 || t.scope() != PromptTemplate.Scope.PROJECT) continue;
            javafx.scene.control.MenuItem mi = new javafx.scene.control.MenuItem(t.title());
            mi.setOnAction(e -> runTemplate(t, ctx));
            items.add(mi);
        }
        if (projectForExplain != null) {
            items.add(new javafx.scene.control.SeparatorMenuItem());
            javafx.scene.control.MenuItem ex = new javafx.scene.control.MenuItem("Fehler erklären (offline)");
            ex.setOnAction(e -> run(() -> explainErrorsOffline(projectForExplain)));
            javafx.scene.control.MenuItem tab = new javafx.scene.control.MenuItem("Hilfe-Tab öffnen");
            tab.setOnAction(e -> run(() -> ext.helpServer().openTab(projectForExplain)));
            items.addAll(List.of(ex, tab));
        }
        return items;
    }

    void run(Action a) {
        try {
            a.run();
        } catch (Exception ex) {
            info(ext.bluej().getCurrentWindow(), "Gemini Prompt Engine: " + ex.getMessage());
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

    /** Fragt {{INPUT}} ab. Leeres Optional = abgebrochen. */
    private static Optional<String> askInput(PromptTemplate t, Window owner) {
        if (!t.needsInput()) return Optional.of("");
        TextInputDialog d = new TextInputDialog();
        d.setTitle("Gemini – " + t.title());
        d.setHeaderText(t.inputLabel());
        if (owner != null) d.initOwner(owner);
        return d.showAndWait().map(String::strip).filter(s -> !s.isEmpty());
    }

    /** Fragefeld vor dem Wechsel zu Gemini (nur wenn kein Compilerfehler vorliegt). */
    private static Optional<String> askQuestion(PromptTemplate t, Window owner) {
        javafx.scene.control.Dialog<String> d = new javafx.scene.control.Dialog<>();
        d.setTitle("Gemini – " + t.title());
        d.setHeaderText("Was möchtest du wissen? Beschreibe kurz, wo du nicht weiterkommst.");
        if (owner != null) d.initOwner(owner);
        javafx.scene.control.TextArea area = new javafx.scene.control.TextArea();
        area.setWrapText(true);
        area.setPrefRowCount(5);
        area.setPrefColumnCount(48);
        area.setPromptText("z. B. Wie bekomme ich die Methode getName dazu, den gespeicherten Namen zurückzugeben?");
        javafx.scene.control.Label hint = new javafx.scene.control.Label(
                "Dein Projektcode wird automatisch mitgeschickt. Danach öffnet sich Gemini.");
        hint.setStyle("-fx-font-size: 11px; -fx-text-fill: #666;");
        d.getDialogPane().setContent(new javafx.scene.layout.VBox(8, area, hint));
        javafx.scene.control.ButtonType go = new javafx.scene.control.ButtonType("Weiter zu Gemini",
                javafx.scene.control.ButtonBar.ButtonData.OK_DONE);
        d.getDialogPane().getButtonTypes().addAll(go, ButtonType.CANCEL);
        javafx.scene.Node goButton = d.getDialogPane().lookupButton(go);
        goButton.disableProperty().bind(area.textProperty().map(String::isBlank));
        d.setResultConverter(bt -> bt == go ? area.getText().strip() : null);
        javafx.application.Platform.runLater(area::requestFocus);
        return d.showAndWait().filter(s -> !s.isEmpty());
    }

    static void info(Window owner, String msg) {
        Alert a = new Alert(Alert.AlertType.INFORMATION, msg, ButtonType.OK);
        a.setHeaderText(null);
        if (owner != null) a.initOwner(owner);
        a.showAndWait();
    }
}
