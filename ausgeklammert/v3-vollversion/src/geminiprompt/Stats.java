package geminiprompt;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Lokale Lernstatistik als CSV (Zeitpunkt;Projekt;Ereignis;Detail).
 * Bleibt ausschließlich auf diesem Rechner; abschaltbar in den Einstellungen.
 */
final class Stats {

    enum Event { COMPILE_OK, COMPILE_ERROR, HELP, COPY }

    record Entry(LocalDateTime time, String project, Event event, String detail) {}

    private static final DateTimeFormatter FMT = DateTimeFormatter.ISO_LOCAL_DATE_TIME;

    private final Settings settings;
    private final ExecutorService io = Executors.newSingleThreadExecutor(r -> {
        Thread t = new Thread(r, "gemini-prompt-engine-stats");
        t.setDaemon(true);
        return t;
    });

    Stats(Settings settings) { this.settings = settings; }

    void log(String project, Event event, String detail) {
        if (!settings.stats()) return;
        String line = String.join(";", LocalDateTime.now().withNano(0).format(FMT), clean(project),
                event.name(), clean(detail)) + "\n";
        Path f = settings.statsFile();
        io.execute(() -> {
            try {
                Files.createDirectories(f.getParent());
                Files.writeString(f, line, StandardCharsets.UTF_8, StandardOpenOption.CREATE, StandardOpenOption.APPEND);
            } catch (IOException e) {
                System.err.println("[Gemini Prompt Engine] Statistik nicht geschrieben: " + e);
            }
        });
    }

    List<Entry> read() {
        List<Entry> out = new ArrayList<>();
        Path f = settings.statsFile();
        if (!Files.isRegularFile(f)) return out;
        try {
            for (String line : Files.readAllLines(f, StandardCharsets.UTF_8)) {
                String[] p = line.split(";", 4);
                if (p.length < 4) continue;
                try {
                    out.add(new Entry(LocalDateTime.parse(p[0], FMT), p[1], Event.valueOf(p[2]), p[3]));
                } catch (RuntimeException ignored) {
                    // kaputte Zeile überspringen
                }
            }
        } catch (IOException e) {
            System.err.println("[Gemini Prompt Engine] Statistik nicht lesbar: " + e);
        }
        return out;
    }

    void clear() throws IOException { Files.deleteIfExists(settings.statsFile()); }

    void shutdown() { io.shutdown(); }

    private static String clean(String s) {
        return s == null ? "" : s.replace(';', ',').replace('\n', ' ').replace('\r', ' ');
    }
}
