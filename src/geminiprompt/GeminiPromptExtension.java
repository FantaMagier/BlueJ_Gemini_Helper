package geminiprompt;

import bluej.extensions2.BProject;
import bluej.extensions2.BlueJ;
import bluej.extensions2.Extension;
import bluej.extensions2.event.ApplicationEvent;
import bluej.extensions2.event.ApplicationListener;
import javafx.animation.PauseTransition;
import javafx.application.Platform;
import javafx.util.Duration;

import java.io.File;
import java.net.URL;

/**
 * Einstiegspunkt (Manifest "Main-Class"). Schlanke Fassung mit drei Bausteinen:
 * <ol>
 *   <li>Gemini-Knopf in der Editor-Leiste mit den Hilfestufen (wenig → mittel → viel)</li>
 *   <li>„✦ Hilfe“-Knopf direkt an der Zeile mit dem Compilerfehler</li>
 *   <li>Werkzeuge → Gemini-Hilfe als offizieller Rückfallweg</li>
 * </ol>
 * Alles Weitere aus Version 3 liegt unter ausgeklammert/v3-vollversion.
 */
public class GeminiPromptExtension extends Extension {

    static final String VERSION = "4.0.0";

    private BlueJ bluej;
    private Settings settings;
    private TemplateStore templates;
    private ErrorTracker errors;
    private HelpLadder ladder;
    private Actions actions;
    private UiHooks uiHooks;
    private ErrorMarker errorMarker;

    /** Extension-API 3.4 = BlueJ 5.2.1 bis 6.x (JavaFX). */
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
        this.actions = new Actions(this);
        this.errors = new ErrorTracker(new CompileHooks());
        this.uiHooks = new UiHooks(this);
        this.errorMarker = new ErrorMarker(this);

        bluej.addCompileListener(errors);
        bluej.setMenuGenerator(new GeminiMenus(this));
        bluej.setPreferenceGenerator(new SettingsPane(this));
        bluej.addApplicationListener(new ApplicationListener() {
            @Override
            public void blueJReady(ApplicationEvent event) {
                Platform.runLater(GeminiPromptExtension.this::startUi);
            }
        });
        // Falls "BlueJ bereit" schon vor dem Laden des Plugins kam (startUi ist mehrfach aufrufbar).
        Platform.runLater(() -> {
            PauseTransition later = new PauseTransition(Duration.seconds(3));
            later.setOnFinished(e -> startUi());
            later.play();
        });
    }

    private void startUi() {
        ladder.startWatching();
        uiHooks.start();
        errorMarker.start();
    }

    /** Hilfe-Treppe zurücksetzen, sobald das Projekt fehlerfrei übersetzt. */
    private final class CompileHooks implements ErrorTracker.Hooks {
        @Override
        public void userError(ErrorTracker.CompileMessage first) { }

        @Override
        public void started(File[] files, boolean userGenerated) { }

        @Override
        public void succeeded(File[] files, boolean userGenerated) {
            if (files.length == 0) return;
            Platform.runLater(() -> {
                BProject p = projectOf(files[0]);
                if (p == null) return;
                try {
                    if (errors.messagesUnder(p.getDir()).isEmpty()) ladder.reset(p.getDir());
                } catch (Exception ignored) {
                    // Projekt geschlossen
                }
            });
        }
    }

    private BProject projectOf(File file) {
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

    @Override
    public void terminate() {
        if (bluej != null && errors != null) bluej.removeCompileListener(errors);
        Platform.runLater(() -> {
            if (uiHooks != null) uiHooks.stop();
            if (errorMarker != null) errorMarker.stop();
            if (ladder != null) ladder.stopWatching();
        });
    }

    @Override
    public String getName() { return "Gemini Prompt Engine"; }

    @Override
    public String getVersion() { return VERSION; }

    @Override
    public String getDescription() {
        return "Didaktische Gemini-Hilfe in drei Stufen (wenig / mittel / viel): kopiert Projektcode und "
                + "Compilerfehler und öffnet Gemini. Mit Hilfe-Knopf direkt an der Fehlerzeile.";
    }

    @Override
    public URL getURL() { return null; }

    BlueJ bluej() { return bluej; }

    Settings settings() { return settings; }

    TemplateStore templates() { return templates; }

    ErrorTracker errors() { return errors; }

    HelpLadder ladder() { return ladder; }

    Actions actions() { return actions; }
}
