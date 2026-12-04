package geminiprompt;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.Comparator;
import java.util.HexFormat;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.stream.Stream;

/**
 * Automatische Sicherung ("Zeitmaschine"): Bei jedem Übersetzen werden alle .java-Dateien des
 * Projekts in einen Ordner mit Zeitstempel kopiert – nur wenn sich seit der letzten Sicherung
 * etwas geändert hat. Die Sicherungen liegen im BlueJ-Benutzerordner (nicht im Projekt, damit
 * BlueJ sie nicht als Paket anzeigt). Die ältesten werden ab dem Limit gelöscht.
 */
final class Backup {

    private static final DateTimeFormatter STAMP = DateTimeFormatter.ofPattern("yyyy-MM-dd_HH-mm-ss");

    private final Settings settings;
    private final ExecutorService io = Executors.newSingleThreadExecutor(r -> {
        Thread t = new Thread(r, "gemini-prompt-engine-backup");
        t.setDaemon(true);
        return t;
    });

    Backup(Settings settings) { this.settings = settings; }

    /** Ordner, in dem die Sicherungen dieses Projekts liegen. */
    Path dirFor(File projectDir, String projectName) {
        String id = hash(projectDir.getAbsolutePath()).substring(0, 8);
        return settings.backupDir().resolve(projectName.replaceAll("[^\\w.-]", "_") + "_" + id);
    }

    /** Sichert asynchron (Dateizugriffe nicht auf dem JavaFX-Thread). */
    void snapshotAsync(File projectDir, String projectName) {
        if (!settings.backups()) return;
        Path target = dirFor(projectDir, projectName);
        int max = settings.maxBackups();
        io.execute(() -> {
            try {
                snapshot(projectDir.toPath(), target, max);
            } catch (IOException e) {
                System.err.println("[Gemini Prompt Engine] Sicherung fehlgeschlagen: " + e);
            }
        });
    }

    private static void snapshot(Path project, Path target, int max) throws IOException {
        List<Path> sources;
        try (Stream<Path> s = Files.walk(project)) {
            sources = s.filter(p -> p.toString().endsWith(".java") || p.toString().endsWith(".stride")
                            || p.getFileName().toString().equals("README.TXT"))
                    .filter(p -> !p.toString().contains(File.separator + "."))
                    .sorted().toList();
        }
        if (sources.isEmpty()) return;

        // Fingerabdruck über alle Inhalte – unverändert = keine neue Sicherung.
        String fingerprint;
        try {
            MessageDigest md = MessageDigest.getInstance("SHA-256");
            for (Path p : sources) {
                md.update(project.relativize(p).toString().getBytes(StandardCharsets.UTF_8));
                md.update(Files.readAllBytes(p));
            }
            fingerprint = HexFormat.of().formatHex(md.digest());
        } catch (java.security.NoSuchAlgorithmException e) {
            throw new IOException(e);
        }
        Files.createDirectories(target);
        Path last = target.resolve(".letzte-sicherung");
        if (Files.isRegularFile(last) && Files.readString(last).equals(fingerprint)) return;

        Path snap = target.resolve(LocalDateTime.now().format(STAMP));
        for (Path p : sources) {
            Path dest = snap.resolve(project.relativize(p).toString());
            Files.createDirectories(dest.getParent());
            Files.copy(p, dest);
        }
        Files.writeString(last, fingerprint);

        // Älteste Sicherungen über dem Limit löschen.
        List<Path> snaps;
        try (Stream<Path> s = Files.list(target)) {
            snaps = s.filter(Files::isDirectory).sorted(Comparator.comparing(Path::toString)).toList();
        }
        for (int i = 0; i < snaps.size() - Math.max(1, max); i++) deleteTree(snaps.get(i));
    }

    private static void deleteTree(Path p) throws IOException {
        try (Stream<Path> s = Files.walk(p)) {
            for (Path x : s.sorted(Comparator.reverseOrder()).toList()) Files.deleteIfExists(x);
        }
    }

    private static String hash(String s) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(s.getBytes(StandardCharsets.UTF_8)));
        } catch (java.security.NoSuchAlgorithmException e) {
            return Integer.toHexString(s.hashCode()) + "00000000";
        }
    }

    void shutdown() { io.shutdown(); }
}
