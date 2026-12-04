package geminiprompt;

import bluej.extensions2.BClass;
import bluej.extensions2.BPackage;
import bluej.extensions2.BProject;
import bluej.extensions2.SourceType;
import bluej.extensions2.editor.JavaEditor;
import bluej.extensions2.editor.TextLocation;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.List;

/**
 * Schnappschuss des BlueJ-Projekts, aus dem die Platzhalter einer Vorlage gefüllt werden.
 * MUSS auf dem JavaFX-Thread erzeugt/benutzt werden (BlueJ-API- und Editor-Zugriffe).
 *
 * <p>Platzhalter:
 * <pre>
 * {{PROJECT_NAME}}     Name des BlueJ-Projekts
 * {{PROJECT_SOURCES}}  Quelltext ALLER Klassen aller Pakete (mit Zeilennummern)
 * {{ERRORS}}           alle bekannten Compilermeldungen im Projekt
 * {{FOCUS}}            "Ich arbeite gerade an Klasse X" bzw. der konkrete Fehler
 * {{CLASS_NAME}}       Name der gewählten Klasse
 * {{SOURCE}}           Quelltext der gewählten Klasse (mit Zeilennummern)
 * {{CLASS_ERRORS}}     Compilermeldungen der gewählten Klasse
 * {{SELECTION}}        im Editor markierter Text
 * {{INPUT}}            Text, den der Benutzer vorher eintippt
 * {{TASK}}             Aufgabenstellung: gemini-prompts/aufgabe.txt, sonst BlueJs README.TXT
 * </pre>
 */
final class PromptContext {

    private static final String LINE_NOTE =
            "(Die Zahlen vor \"|\" sind Zeilennummern wie in BlueJ und gehören nicht zum Code.)\n";

    private final BProject project;
    private final BClass focusClass;                     // kann null sein
    private final ErrorTracker.CompileMessage focusError; // kann null sein
    private final String selection;
    private final ErrorTracker errors;
    private final int maxChars;
    private String extraFocus = "";

    private PromptContext(BProject project, BClass focusClass, ErrorTracker.CompileMessage focusError,
                          String selection, ErrorTracker errors, int maxChars) {
        this.project = project;
        this.focusClass = focusClass;
        this.focusError = focusError;
        this.selection = selection == null ? "" : selection;
        this.errors = errors;
        this.maxChars = maxChars;
    }

    static PromptContext forProject(BProject project, ErrorTracker errors, int maxChars) {
        return new PromptContext(project, null, null, "", errors, maxChars);
    }

    static PromptContext forClass(BClass bClass, ErrorTracker errors, int maxChars) throws Exception {
        return new PromptContext(bClass.getPackage().getProject(), bClass, null, readSelection(bClass), errors, maxChars);
    }

    static PromptContext forError(BProject project, BClass bClass, ErrorTracker.CompileMessage error,
                                  ErrorTracker errors, int maxChars) {
        return new PromptContext(project, bClass, error, "", errors, maxChars);
    }

    boolean hasSelection() { return !selection.isBlank(); }

    String className() { return focusClass == null ? "" : focusClass.getName(); }

    List<ErrorTracker.CompileMessage> classErrors() {
        try {
            return focusClass == null ? List.of() : errors.messagesFor(focusClass.getJavaFile());
        } catch (Exception e) {
            return List.of();
        }
    }

    /** Ersetzt alle Platzhalter der Vorlage. */
    String fill(String body, String input) throws Exception {
        String out = body;
        out = out.replace("{{PROJECT_NAME}}", project.getName());
        out = out.replace("{{CLASS_NAME}}", className());
        out = out.replace("{{SELECTION}}", selection);
        out = out.replace("{{INPUT}}", input == null ? "" : input);
        out = out.replace("{{FOCUS}}", focusText());
        if (out.contains("{{TASK}}")) out = out.replace("{{TASK}}", taskText(project.getDir()));
        out = out.replace("{{ERRORS}}", format(errors.messagesUnder(project.getDir())));
        out = out.replace("{{CLASS_ERRORS}}", format(classErrors()));
        if (out.contains("{{SOURCE}}")) {
            String src = focusClass == null ? "" : currentSource(focusClass);
            out = out.replace("{{SOURCE}}", LINE_NOTE + "```java\n" + withLineNumbers(src) + "\n```");
        }
        if (out.contains("{{PROJECT_SOURCES}}")) {
            out = out.replace("{{PROJECT_SOURCES}}", projectSources());
        }
        return truncate(out, maxChars);
    }

    /** Nur der Quellcode des ganzen Projekts plus Fehler, ohne Prompt drumherum. */
    String plainProjectDump() throws Exception {
        return truncate("BlueJ-Projekt \"" + project.getName() + "\"\n\n"
                + "Compilermeldungen:\n" + format(errors.messagesUnder(project.getDir())) + "\n\n"
                + projectSources(), maxChars);
    }

    /** Zusätzlicher Text für {{FOCUS}} (z. B. Ergebnisse des Auto-Checkers). */
    PromptContext withExtraFocus(String text) {
        this.extraFocus = text == null ? "" : text;
        return this;
    }

    BProject project() { return project; }

    /** Kurzbeschreibung für den Toast, z. B. "Projekt „Test“ · 3 Klassen · 1 Fehler". */
    String summary() {
        StringBuilder sb = new StringBuilder();
        try {
            sb.append("Projekt „").append(project.getName()).append("“");
            int classes = 0;
            for (bluej.extensions2.BPackage pkg : project.getPackages()) classes += pkg.getClasses().length;
            sb.append(" · ").append(classes).append(classes == 1 ? " Klasse" : " Klassen");
            long errs = errors.messagesUnder(project.getDir()).stream().filter(m -> !m.warning()).count();
            sb.append(" · ").append(errs == 0 ? "keine Fehler" : errs + " Fehler");
        } catch (Exception ignored) {
            // Projekt geschlossen – dann eben kürzer
        }
        if (focusClass != null) sb.append(" · Fokus: ").append(className());
        if (hasSelection()) sb.append(" · markierter Code");
        return sb.toString();
    }

    BClass focusClass() { return focusClass; }

    /** Gibt es (im Fokus oder im Projekt) Compilerfehler? Dann braucht es keine eigene Frage. */
    boolean hasErrors() {
        if (focusError != null) return true;
        try {
            return errors.messagesUnder(project.getDir()).stream().anyMatch(m -> !m.warning());
        } catch (Exception e) {
            return false;
        }
    }

    // ----------------------------------------------------------------- Hilfen

    /** Aufgabenstellung des Projekts (Lehrkraft-Modus), sonst die BlueJ-Projektbeschreibung. */
    static String taskText(File projectDir) {
        if (projectDir != null) {
            File task = new File(new File(projectDir, TemplateStore.PROJECT_DIR_NAME), "aufgabe.txt");
            if (task.isFile()) return readFile(task).strip();
            File readme = new File(projectDir, "README.TXT");
            if (readme.isFile()) {
                String r = readFile(readme).strip();
                // BlueJs unveränderte Standard-README enthält nur Platzhalter – dann weglassen.
                if (!r.isEmpty() && !r.contains("PROJECT TITLE:\n") && !r.contains("PROJEKTBEZEICHNUNG:\n")) return r;
            }
        }
        return "(keine Aufgabenstellung hinterlegt)";
    }

    private String focusText() {
        String base = baseFocusText();
        if (extraFocus.isEmpty()) return base;
        return base.isEmpty() ? extraFocus : base + "\n\n" + extraFocus;
    }

    private String baseFocusText() {
        if (focusError != null) {
            return "Um diesen Fehler geht es mir gerade:\n" + focusError.format();
        }
        if (focusClass != null) {
            List<ErrorTracker.CompileMessage> ce = classErrors();
            return "Ich arbeite gerade an der Klasse \"" + focusClass.getName() + "\"."
                    + (ce.isEmpty() ? "" : "\nIhre Compilermeldungen:\n" + format(ce));
        }
        return "";
    }

    private static String format(List<ErrorTracker.CompileMessage> msgs) {
        if (msgs.isEmpty()) return "(keine Compilerfehler bekannt – evtl. ist das Projekt noch nicht übersetzt)";
        StringBuilder sb = new StringBuilder();
        for (ErrorTracker.CompileMessage m : msgs) sb.append("- ").append(m.format()).append('\n');
        return sb.toString().stripTrailing();
    }

    /** Alle Klassen aller Pakete, jeweils als eigener Codeblock mit Dateiname und Zeilennummern. */
    private String projectSources() throws Exception {
        StringBuilder sb = new StringBuilder();
        File root = project.getDir();
        for (BPackage pkg : project.getPackages()) {
            for (BClass c : pkg.getClasses()) {
                File f = c.getJavaFile();
                String name = (f != null && root != null && f.toPath().startsWith(root.toPath()))
                        ? root.toPath().relativize(f.toPath()).toString()
                        : c.getName() + ".java";
                String compiled;
                try {
                    compiled = c.isCompiled() ? "" : "  (nicht übersetzt)";
                } catch (Exception e) {
                    compiled = "";
                }
                sb.append("// ===== ").append(name).append(compiled).append(" =====\n")
                        .append("```java\n").append(withLineNumbers(currentSource(c))).append("\n```\n\n");
                if (sb.length() > maxChars) return sb.toString();
            }
        }
        return sb.length() == 0 ? "(keine Klassen im Projekt)" : LINE_NOTE + sb.toString().stripTrailing();
    }

    /** Inhalt des offenen Editors (inkl. ungespeicherter Änderungen), sonst die Datei. */
    static String currentSource(BClass c) {
        try {
            if (c.getSourceType() == SourceType.Java) {
                JavaEditor ed = c.getJavaEditorIfOpen();
                if (ed != null) {
                    TextLocation start = ed.getTextLocationFromOffset(0);
                    TextLocation end = ed.getTextLocationFromOffset(ed.getTextLength());
                    return ed.getText(start, end);
                }
            }
            File f = c.getJavaFile(); // bei Stride-Klassen: der daraus erzeugte Java-Code
            if (f != null && f.isFile()) return readFile(f);
        } catch (Exception ignored) {
            // unten: leer
        }
        return "";
    }

    private static String readSelection(BClass c) {
        try {
            if (c.getSourceType() != SourceType.Java) return "";
            JavaEditor ed = c.getJavaEditorIfOpen();
            if (ed == null) return "";
            TextLocation b = ed.getSelectionBegin();
            TextLocation e = ed.getSelectionEnd();
            return (b == null || e == null) ? "" : ed.getText(b, e);
        } catch (Exception ex) {
            return "";
        }
    }

    /** Zeilennummern, damit sich Gemini auf BlueJs Meldungen ("Zeile 12") beziehen kann. */
    static String withLineNumbers(String src) {
        if (src.isEmpty()) return "(kein Quelltext verfügbar)";
        String[] lines = src.replace("\r", "").split("\n", -1);
        StringBuilder sb = new StringBuilder();
        int width = String.valueOf(lines.length).length();
        for (int i = 0; i < lines.length; i++) {
            sb.append(String.format("%" + width + "d| ", i + 1)).append(lines[i]);
            if (i < lines.length - 1) sb.append('\n');
        }
        return sb.toString();
    }

    private static String truncate(String s, int max) {
        if (s.length() <= max) return s;
        return s.substring(0, max) + "\n… (gekürzt, Limit " + max + " Zeichen – in den Einstellungen änderbar)";
    }

    static String readFile(File f) {
        try {
            return Files.readString(f.toPath(), StandardCharsets.UTF_8);
        } catch (IOException e) {
            try {
                return Files.readString(f.toPath(), StandardCharsets.ISO_8859_1);
            } catch (IOException e2) {
                return "";
            }
        }
    }
}
