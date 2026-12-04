package geminiprompt;

import bluej.extensions2.BClass;
import bluej.extensions2.BPackage;
import bluej.extensions2.BProject;
import javafx.scene.control.TextInputDialog;
import javafx.stage.DirectoryChooser;
import javafx.stage.Window;

import java.io.File;
import java.io.IOException;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Optional;
import java.util.stream.Stream;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

/**
 * Abgabe-Export: ZIP des Projekts (ohne .class/.ctxt/Sicherungen) plus eine HTML-Datei mit
 * allen Quelltexten, Name und Datum – die HTML-Datei kann im Browser als PDF gedruckt werden.
 */
final class Exporter {

    private Exporter() {}

    static void export(GeminiPromptExtension ext, BProject project, Window owner) throws Exception {
        TextInputDialog d = new TextInputDialog(ext.bluej().getExtensionPropertyString("exportName", ""));
        d.setTitle("Abgabe exportieren");
        d.setHeaderText("Dein Name (erscheint im Dateinamen und auf dem Ausdruck):");
        if (owner != null) d.initOwner(owner);
        Optional<String> name = d.showAndWait().map(String::strip);
        if (name.isEmpty() || name.get().isEmpty()) return;
        ext.bluej().setExtensionPropertyString("exportName", name.get());

        DirectoryChooser dc = new DirectoryChooser();
        dc.setTitle("Zielordner für die Abgabe");
        File desktop = new File(System.getProperty("user.home"), "Desktop");
        if (desktop.isDirectory()) dc.setInitialDirectory(desktop);
        File dir = dc.showDialog(owner);
        if (dir == null) return;

        String stamp = LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyy-MM-dd_HH-mm"));
        String base = (project.getName() + "_" + name.get() + "_" + stamp).replaceAll("[^\\w.-]", "_");
        File zip = new File(dir, base + ".zip");
        File html = new File(dir, base + ".html");

        project.save(); // offene Editoren speichern, damit der neueste Stand exportiert wird
        zip(project.getDir().toPath(), zip.toPath(), project.getName());
        Files.writeString(html.toPath(), html(project, name.get()), StandardCharsets.UTF_8);

        Notifier.show(ext, "Abgabe gespeichert: " + zip.getName() + " und " + html.getName());
        Handoff.openFolder(dir.getAbsolutePath());
    }

    private static void zip(Path root, Path zipFile, String topFolder) throws IOException {
        List<Path> files;
        try (Stream<Path> s = Files.walk(root)) {
            files = s.filter(Files::isRegularFile)
                    .filter(p -> {
                        String n = p.getFileName().toString();
                        return !n.endsWith(".class") && !n.endsWith(".ctxt") && !n.startsWith(".")
                                && !root.relativize(p).toString().startsWith(".");
                    }).sorted().toList();
        }
        try (OutputStream os = Files.newOutputStream(zipFile); ZipOutputStream zos = new ZipOutputStream(os)) {
            for (Path p : files) {
                zos.putNextEntry(new ZipEntry(topFolder + "/" + root.relativize(p).toString().replace(File.separatorChar, '/')));
                Files.copy(p, zos);
                zos.closeEntry();
            }
        }
    }

    private static String html(BProject project, String student) throws Exception {
        StringBuilder sb = new StringBuilder();
        String date = LocalDateTime.now().format(DateTimeFormatter.ofPattern("dd.MM.yyyy HH:mm"));
        sb.append("<!DOCTYPE html><html lang=\"de\"><head><meta charset=\"utf-8\"><title>")
                .append(esc(project.getName())).append(" – ").append(esc(student)).append("</title><style>")
                .append("body{font-family:-apple-system,Segoe UI,sans-serif;margin:2em;color:#222}")
                .append("h1{margin-bottom:0}.meta{color:#666;margin-bottom:2em}")
                .append("h2{border-bottom:1px solid #ccc;page-break-before:auto;margin-top:2em}")
                .append("pre{font-family:Menlo,Consolas,monospace;font-size:10pt;background:#f7f7f7;padding:1em;")
                .append("white-space:pre-wrap;border-radius:4px}.n{color:#999;user-select:none}")
                .append("@media print{h2{page-break-before:always}h2:first-of-type{page-break-before:avoid}}")
                .append("</style></head><body><h1>").append(esc(project.getName())).append("</h1><div class=\"meta\">")
                .append(esc(student)).append(" · ").append(date).append(" · Zum Drucken als PDF: ⌘P / Strg+P</div>");
        String task = PromptContext.taskText(project.getDir());
        if (!task.startsWith("(keine")) sb.append("<h2>Aufgabe / Projektbeschreibung</h2><pre>").append(esc(task)).append("</pre>");
        for (BPackage pkg : project.getPackages()) {
            for (BClass c : pkg.getClasses()) {
                sb.append("<h2>").append(esc(c.getName())).append("</h2><pre>");
                String[] lines = PromptContext.currentSource(c).replace("\r", "").split("\n", -1);
                int w = String.valueOf(lines.length).length();
                for (int i = 0; i < lines.length; i++) {
                    sb.append("<span class=\"n\">").append(String.format("%" + w + "d  ", i + 1)).append("</span>")
                            .append(esc(lines[i])).append('\n');
                }
                sb.append("</pre>");
            }
        }
        return sb.append("</body></html>").toString();
    }

    private static String esc(String s) {
        return s.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;").replace("\"", "&quot;");
    }
}
