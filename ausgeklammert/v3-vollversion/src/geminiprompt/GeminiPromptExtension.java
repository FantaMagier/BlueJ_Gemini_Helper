package geminiprompt;

import bluej.extensions2.BProject;
import bluej.extensions2.BlueJ;
import bluej.extensions2.Extension;
import bluej.extensions2.event.ApplicationEvent;
import bluej.extensions2.event.ApplicationListener;
import javafx.application.Platform;

import java.io.File;
import java.net.URL;

/**
 * Einstiegspunkt. BlueJ findet diese Klasse über "Main-Class" im Manifest der JAR.
 */
public class GeminiPromptExtension extends Extension {

    static final String VERSION = "3.0.0";

    private BlueJ bluej;
    private Settings settings;
    private TemplateStore templates;
    private ErrorTracker errors;
    private ErrorHelpWindow errorWindow;
    private HelpLadder ladder;
    private Stats stats;
    private Backup backup;
    private Library library;
    private Actions actions;
    private FloatingBar bar;
    private UiHooks uiHooks;
    private ErrorMarker errorMarker;
    private HelpServer helpServer;

    /**
     * Extension-API 3.x = BlueJ 5/6 (JavaFX). Das Editor-Kontextmenü gibt es ab API 3.4
     * (BlueJ 5.2.1); BlueJ 6.0.1 meldet 3.4.
     */
    @Override
    public boolean isCompatible() {
        return getExtensionsAPIVersionMajor() == 3 && getExtensionsAPIVersionMinor() >= 4;
    }

    @Override
    public void startup(BlueJ bluej) {
        this.bluej = bluej;
        this.settings = new Settings(bluej);
        this.templates = new TemplateStore(settings.templateDir());
        this.ladder = new HelpLadder(settings);
        this.stats = new Stats(settings);
        this.backup = new Backup(settings);
        this.library = new Library(settings.snippetDir(), settings.classTemplateDir());
        this.actions = new Actions(this);
        this.errorWindow = new ErrorHelpWindow(this);
        this.bar = new FloatingBar(this);
        this.errors = new ErrorTracker(new CompileHooks());
        this.uiHooks = new UiHooks(this);
        this.errorMarker = new ErrorMarker(this);
        this.helpServer = new HelpServer(this);

        bluej.addCompileListener(errors);
        bluej.setMenuGenerator(new GeminiMenus(this));
        bluej.setPreferenceGenerator(new SettingsPane(this));
        // Fallback, falls "BlueJ bereit" schon vor dem Laden des Plugins verschickt wurde (start() ist idempotent).
        Platform.runLater(() -> {
            javafx.animation.PauseTransition later = new javafx.animation.PauseTransition(javafx.util.Duration.seconds(3));
            later.setOnFinished(e -> {
                ladder.startWatching();
                uiHooks.start();
                errorMarker.start();
            });
            later.play();
        });
        bluej.addApplicationListener(new ApplicationListener() {
            @Override
            public void blueJReady(ApplicationEvent event) {
                Platform.runLater(() -> {
                    if (settings.barOnStartup()) bar.show();
                    ladder.startWatching();
                    uiHooks.start();      // Buttons in BlueJs Fenstern (inoffiziell)
                    errorMarker.start();  // "?"-Knopf an der Fehlerzeile
                });
            }
        });
    }

    /** Reagiert auf Übersetzungen: Fehlerhilfe, Statistik, Sicherung, Hilfe-Treppe. */
    private final class CompileHooks implements ErrorTracker.Hooks {
        @Override
        public void userError(ErrorTracker.CompileMessage first) {
            helpServer.bumpVersion();
            Platform.runLater(() -> {
                BProject p = projectOf(first.file());
                if (p != null) stats.log(name(p), Stats.Event.COMPILE_ERROR, ErrorExplainer.category(first.message()));
                if (settings.errorPopup()) errorWindow.show(first);
                if (settings.statusHints() && p != null) showStatusHint(p, first);
            });
        }

        @Override
        public void started(File[] files, boolean userGenerated) {
            helpServer.bumpVersion();
            if (!userGenerated || files.length == 0) return;
            Platform.runLater(() -> {
                BProject p = projectOf(files[0]);
                if (p == null) return;
                try {
                    backup.snapshotAsync(p.getDir(), p.getName());
                } catch (Exception ignored) {
                    // Projekt geschlossen
                }
            });
        }

        @Override
        public void succeeded(File[] files, boolean userGenerated) {
            helpServer.bumpVersion();
            if (files.length == 0) return;
            Platform.runLater(() -> {
                BProject p = projectOf(files[0]);
                if (p == null) return;
                try {
                    if (userGenerated) stats.log(name(p), Stats.Event.COMPILE_OK, "");
                    // Projekt ganz fehlerfrei? Dann beginnt die Hilfe-Treppe beim nächsten Problem wieder unten.
                    if (errors.messagesUnder(p.getDir()).isEmpty()) {
                        ladder.reset(p.getDir());
                        errorWindow.hide();
                    }
                } catch (Exception ignored) {
                    // Projekt geschlossen
                }
            });
        }
    }

    /** Nr. 3: Kurzerklärung in der Statuszeile des Editors (offizielle API JavaEditor.showMessage). */
    private void showStatusHint(BProject p, ErrorTracker.CompileMessage m) {
        bluej.extensions2.BClass c = Actions.findClass(p, m.file());
        if (c == null) return;
        try {
            bluej.extensions2.editor.JavaEditor ed = c.getJavaEditorIfOpen();
            if (ed == null) return;
            String cat = ErrorExplainer.category(m.message());
            // Etwas verzögert, damit BlueJs eigene Meldung nicht sofort darüber schreibt.
            javafx.animation.PauseTransition t = new javafx.animation.PauseTransition(javafx.util.Duration.millis(600));
            t.setOnFinished(e -> ed.showMessage("💡 Zeile " + m.line() + ": " + cat + " – Hilfe: Rechtsklick → Gemini oder "
                    + UiHooks.shortcutText() + "+1"));
            t.play();
        } catch (Exception ignored) {
            // Editor geschlossen
        }
    }

    private BProject projectOf(File file) {
        if (file == null) return null;
        String target = file.getAbsoluteFile().toPath().normalize().toString();
        try {
            for (BProject p : bluej.getOpenProjects()) {
                if (target.startsWith(p.getDir().getAbsoluteFile().toPath().normalize().toString())) return p;
            }
        } catch (Exception ignored) {
            // nichts offen
        }
        return null;
    }

    private static String name(BProject p) {
        try {
            return p.getName();
        } catch (Exception e) {
            return "?";
        }
    }

    @Override
    public void terminate() {
        if (bluej != null && errors != null) bluej.removeCompileListener(errors);
        if (stats != null) stats.shutdown();
        if (backup != null) backup.shutdown();
        if (helpServer != null) helpServer.stop();
        Platform.runLater(() -> {
            if (errorWindow != null) errorWindow.hide();
            if (bar != null) bar.hide();
            if (uiHooks != null) uiHooks.stop();
            if (ladder != null) ladder.stopWatching();
            if (errorMarker != null) errorMarker.stop();
        });
    }

    @Override
    public String getName() { return "Gemini Prompt Engine"; }

    @Override
    public String getVersion() { return VERSION; }

    @Override
    public String getDescription() {
        return "Didaktische Gemini-Hilfe (wenig / mittel / viel) mit Projektcode und Compilerfehlern, "
                + "Offline-Fehlererklärung, Code-Generator, Bausteine, Stil-Check, Auto-Checker, "
                + "Objektansicht, Sicherungen, Abgabe-Export, Lernstatistik, Hilfe-Tab, Fehlerzeilen-Knopf "
                + "und Gemini-Buttons direkt in BlueJs Fenstern.";
    }

    @Override
    public URL getURL() { return null; }

    BlueJ bluej() { return bluej; }

    Settings settings() { return settings; }

    TemplateStore templates() { return templates; }

    ErrorTracker errors() { return errors; }

    HelpLadder ladder() { return ladder; }

    Stats stats() { return stats; }

    Backup backup() { return backup; }

    Library library() { return library; }

    Actions actions() { return actions; }

    FloatingBar bar() { return bar; }

    HelpServer helpServer() { return helpServer; }
}
