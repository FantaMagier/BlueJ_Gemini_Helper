package geminiprompt;

import javafx.animation.KeyFrame;
import javafx.animation.Timeline;
import javafx.stage.Window;
import javafx.util.Duration;

import java.io.File;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Hilfe-Treppe: Am Anfang gibt es nur „Wenig Hilfe“. Die nächste Stufe wird erst frei, wenn die
 * vorige benutzt wurde UND man danach von Gemini zurück in BlueJ gekommen ist (BlueJ hatte den Fokus
 * verloren und wieder bekommen). Optional zusätzlich eine Mindestwartezeit.
 * Pro Projekt; zurückgesetzt, sobald das Projekt fehlerfrei übersetzt.
 */
final class HelpLadder {

    private record State(int highestLevel, long lastUsedMillis, boolean returned) {}

    private final Settings settings;
    private final Map<String, State> states = new ConcurrentHashMap<>();
    /** Seit der letzten benutzten Stufe war BlueJ nicht mehr im Vordergrund (z. B. Browser vorne). */
    private volatile boolean away;
    private Timeline watcher;

    HelpLadder(Settings settings) { this.settings = settings; }

    /** Beobachtet, ob BlueJ den Fokus verliert und zurückbekommt. JavaFX-Thread, mehrfacher Aufruf egal. */
    void startWatching() {
        if (watcher != null) return;
        watcher = new Timeline(new KeyFrame(Duration.millis(400), e -> checkFocus()));
        watcher.setCycleCount(Timeline.INDEFINITE);
        watcher.play();
    }

    void stopWatching() {
        if (watcher != null) watcher.stop();
    }

    private void checkFocus() {
        boolean blueJFocused = Window.getWindows().stream().anyMatch(w -> w.isShowing() && w.isFocused());
        if (!blueJFocused) {
            away = true;
        } else if (away) {
            away = false;
            states.replaceAll((k, s) -> s.returned() ? s : new State(s.highestLevel(), s.lastUsedMillis(), true));
        }
    }

    /** @return null, wenn die Stufe erlaubt ist, sonst eine freundliche Begründung. */
    String blockReason(File projectDir, int level) {
        if (!settings.ladder() || level <= 1) return null;
        State s = states.get(key(projectDir));
        int highest = s == null ? 0 : s.highestLevel();
        if (highest < level - 1) {
            return "Probier zuerst „" + name(level - 1) + "“ – vielleicht reicht das schon!\n"
                    + "(Hilfe-Treppe: Die Stufen werden nacheinander freigeschaltet.)";
        }
        if (highest == level - 1) {
            if (!s.returned()) {
                return "Lies zuerst Geminis Antwort auf „" + name(level - 1) + "“ und probier den Tipp aus.\n"
                        + "Sobald du danach wieder in BlueJ bist, wird „" + name(level) + "“ freigeschaltet.";
            }
            long waitMs = settings.ladderWaitSeconds() * 1000L - (System.currentTimeMillis() - s.lastUsedMillis());
            if (waitMs > 0) {
                long sec = (waitMs + 999) / 1000;
                return "„" + name(level) + "“ ist in " + (sec >= 60 ? (sec / 60) + " min " + (sec % 60) + " s" : sec + " s")
                        + " verfügbar.\nNutze die Zeit, um den letzten Tipp selbst umzusetzen.";
            }
        }
        return null;
    }

    /** Stufen werden nach und nach angezeigt: alle benutzten plus die nächste (ggf. noch gesperrt). */
    boolean shown(File projectDir, int level) {
        if (!settings.ladder() || level <= 1) return true;
        State s = states.get(key(projectDir));
        return level <= (s == null ? 0 : s.highestLevel()) + 1;
    }

    void used(File projectDir, int level) {
        if (level <= 0) return;
        away = false;
        states.merge(key(projectDir), new State(level, System.currentTimeMillis(), false),
                (old, neu) -> new State(Math.max(old.highestLevel(), neu.highestLevel()), neu.lastUsedMillis(), false));
    }

    void reset(File projectDir) { states.remove(key(projectDir)); }

    static String name(int level) {
        return switch (level) {
            case 1 -> "Wenig Hilfe";
            case 2 -> "Mittlere Hilfe";
            case 3 -> "Viel Hilfe";
            default -> "Hilfe";
        };
    }

    private static String key(File dir) {
        return dir == null ? "" : dir.getAbsoluteFile().toPath().normalize().toString();
    }
}
