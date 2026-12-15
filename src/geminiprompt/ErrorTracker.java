package geminiprompt;

import bluej.extensions2.event.CompileEvent;
import bluej.extensions2.event.CompileListener;

import java.io.File;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Sammelt Compilermeldungen je Quelldatei, damit sie mitkopiert werden können.
 *
 * Wichtig: BlueJ meldet Extensions pro Übersetzung nur die Meldungen, die es selbst anzeigt –
 * in der Regel ist das der ERSTE Fehler einer Klasse, nicht alle.
 */
final class ErrorTracker implements CompileListener {

    /** Eine Compilermeldung. column: Spalte ab 1, 0 = unbekannt. */
    record CompileMessage(File file, int line, int column, String message, boolean warning) {
        String format() {
            return (warning ? "Warnung" : "Fehler") + " in " + (file == null ? "?" : file.getName())
                    + ", Zeile " + line + ": " + message;
        }
    }

    private final Map<String, List<CompileMessage>> byFile = Collections.synchronizedMap(new LinkedHashMap<>());
    /** Rückmeldungen an das Plugin – werden NICHT unbedingt auf dem JavaFX-Thread aufgerufen. */
    interface Hooks {
        /** Fehler aus einer vom Benutzer gestarteten Übersetzung. */
        void userError(CompileMessage first);

        /** Übersetzung gestartet (für Sicherungen). */
        void started(File[] files, boolean userGenerated);

        /** Übersetzung erfolgreich. */
        void succeeded(File[] files, boolean userGenerated);
    }

    private final Hooks hooks;

    ErrorTracker(Hooks hooks) { this.hooks = hooks; }

    /** Alle bekannten Meldungen für Dateien unterhalb von dir (z. B. Projektordner). */
    List<CompileMessage> messagesUnder(File dir) {
        String prefix = key(dir);
        List<CompileMessage> out = new ArrayList<>();
        synchronized (byFile) {
            for (Map.Entry<String, List<CompileMessage>> e : byFile.entrySet()) {
                if (dir == null || e.getKey().startsWith(prefix)) out.addAll(e.getValue());
            }
        }
        return out;
    }

    List<CompileMessage> messagesFor(File file) {
        if (file == null) return List.of();
        List<CompileMessage> l = byFile.get(key(file));
        return l == null ? List.of() : List.copyOf(l);
    }

    @Override
    public void compileStarted(CompileEvent event) {
        clear(event);
        hooks.started(files(event), event.isUserGeneratedCompilation());
    }

    @Override
    public void compileSucceeded(CompileEvent event) {
        clear(event);
        hooks.succeeded(files(event), event.isUserGeneratedCompilation());
    }

    @Override
    public void compileFailed(CompileEvent event) { }

    @Override
    public void compileError(CompileEvent event) { remember(event, false); }

    @Override
    public void compileWarning(CompileEvent event) { remember(event, true); }

    private void clear(CompileEvent event) {
        for (File f : files(event)) byFile.remove(key(f));
    }

    private void remember(CompileEvent event, boolean warning) {
        CompileMessage first = null;
        for (File f : files(event)) {
            int[] pos = event.getErrorPosition(); // {Startzeile, Startspalte, Endzeile, Endspalte}
            int column = pos != null && pos.length > 1 ? Math.max(0, pos[1]) : 0;
            CompileMessage m = new CompileMessage(f, event.getErrorLineNumber(), column, event.getErrorMessage(), warning);
            List<CompileMessage> list = byFile.computeIfAbsent(key(f), k -> Collections.synchronizedList(new ArrayList<>()));
            if (!list.contains(m)) list.add(m);
            if (first == null) first = m;
        }
        if (!warning && first != null && event.isUserGeneratedCompilation()) hooks.userError(first);
    }

    private static File[] files(CompileEvent e) {
        File[] f = e.getFiles();
        return f == null ? new File[0] : f;
    }

    private static String key(File f) {
        return f == null ? "" : f.getAbsoluteFile().toPath().normalize().toString();
    }
}
