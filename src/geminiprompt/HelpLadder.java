package geminiprompt;

import javafx.animation.KeyFrame;
import javafx.animation.Timeline;
import javafx.stage.Window;
import javafx.util.Duration;

import java.io.File;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Hilfe-Treppe: Bei einem Compilerfehler ist die allererste Stufe „Auf Deutsch“ (deutsche Meldung und
 * Kurzerklärung, offline). Danach – bzw. ohne Compilerfehler gleich am Anfang – kommt „Wenig Hilfe“.
 * Jede weitere Gemini-Stufe wird erst frei, wenn die
 * vorige benutzt wurde UND man danach von Gemini zurück in BlueJ gekommen ist (BlueJ hatte den Fokus
 * verloren und wieder bekommen). Optional zusätzlich eine Mindestwartezeit.
 *
 * <p>Jede Treppe gehört zu einem Problem: jede Compilermeldung hat ihre eigene, eigene Fragen
 * (Fragefeld ohne Compilerfehler) teilen sich eine weitere. Wer bei Fehler A hochgeklettert ist,
 * fängt bei Fehler B wieder unten an. Alle Treppen eines Projekts werden zurückgesetzt, sobald
 * das Projekt fehlerfrei übersetzt.
 */
final class HelpLadder {

    /** @param explained „Auf Deutsch“ (Stufe 0) wurde schon geöffnet */
    private record State(int highestLevel, long lastUsedMillis, boolean returned, boolean explained) {}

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
            states.replaceAll((k, s) -> s.returned() ? s : new State(s.highestLevel(), s.lastUsedMillis(), true, s.explained()));
        }
    }

    /** Schlüssel einer Treppe: Projekt plus Problem (siehe {@link PromptContext#ladderContext()}). */
    static String key(File projectDir, String context) {
        return dirKey(projectDir) + "\n" + (context == null ? "" : context);
    }

    /**
     * @param german true, wenn es zu diesem Problem die Stufe „Auf Deutsch“ gibt (Compilerfehler)
     * @return null, wenn die Stufe erlaubt ist, sonst eine freundliche Begründung.
     */
    String blockReason(String key, int level, boolean german) {
        if (!settings.ladder() || level <= 0) return null;
        State s = states.get(key);
        if (level == 1) {
            return german && (s == null || !s.explained())
                    ? "Schau dir zuerst die Fehlermeldung „Auf Deutsch“ an – vielleicht reicht das schon!" : null;
        }
        int highest = s == null ? 0 : s.highestLevel();
        if (highest < level - 1) {
            return "Probier zuerst „" + name(level - 1) + "“ – vielleicht reicht das schon!\n"
                    + "(Hilfe-Treppe: Für jeden Fehler werden die Stufen neu nacheinander freigeschaltet.)";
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
    boolean shown(String key, int level, boolean german) {
        if (!settings.ladder() || level <= 0) return true;
        State s = states.get(key);
        if (level == 1) return !german || (s != null && s.explained());
        return level <= (s == null ? 0 : s.highestLevel()) + 1;
    }

    /** „Auf Deutsch“ ist offen: deutsche Fassung zeigen (auch beim nächsten Öffnen), „Wenig Hilfe“ freigeben. */
    boolean explained(String key) {
        if (!settings.ladder()) return true;
        State s = states.get(key);
        return s != null && s.explained();
    }

    void markExplained(String key) {
        states.merge(key, new State(0, 0, true, true),
                (old, neu) -> new State(old.highestLevel(), old.lastUsedMillis(), old.returned(), true));
    }

    void used(String key, int level) {
        if (level <= 0) return;
        away = false;
        states.merge(key, new State(level, System.currentTimeMillis(), false, false),
                (old, neu) -> new State(Math.max(old.highestLevel(), neu.highestLevel()), neu.lastUsedMillis(), false,
                        old.explained()));
    }

    /** Alle Treppen des Projekts zurücksetzen. */
    void reset(File projectDir) {
        String prefix = dirKey(projectDir) + "\n";
        states.keySet().removeIf(k -> k.startsWith(prefix));
    }

    static String name(int level) {
        return switch (level) {
            case 0 -> "Auf Deutsch";
            case 1 -> "Wenig Hilfe";
            case 2 -> "Mittlere Hilfe";
            case 3 -> "Viel Hilfe";
            default -> "Hilfe";
        };
    }

    private static String dirKey(File dir) {
        return dir == null ? "" : dir.getAbsoluteFile().toPath().normalize().toString();
    }
}
