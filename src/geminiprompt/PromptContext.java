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
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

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
 * {{QUESTION}}         eigene Frage aus dem Fragefeld (nur ohne Compilerfehler)
 * {{REFLECTION}}       „Was hast du bisher verstanden/ausprobiert?“ (ab Stufe 2, freiwillig)
 * </pre>
 * Fehlen {{QUESTION}} bzw. {{REFLECTION}} in einer Vorlage, landen Frage und Rückblick in {{FOCUS}}.
 *
 * <p>Bedingte Abschnitte (Mustache-artig, auch mitten in einer Zeile):
 * <pre>
 * {{#ERRORS}} … {{/ERRORS}}          nur bei Compilerfehlern      ({{^ERRORS}} … {{/ERRORS}}: nur ohne)
 * {{#QUESTION}} … {{/QUESTION}}      nur mit eigener Frage
 * {{#REFLECTION}} … {{/REFLECTION}}  nur, wenn ein Rückblick eingetippt wurde
 * {{#TASK}} … {{/TASK}}              nur mit hinterlegter Aufgabenstellung
 * {{#SELECTION}} … {{/SELECTION}}    nur mit markiertem Code
 * </pre>
 * Stehen Anfangs- und End-Markierung jeweils allein in einer Zeile, verschwinden diese Zeilen mit.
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
    private String question = "";
    private String reflection = "";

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
        String task = taskOrNull(project.getDir());
        String out = applySections(body, name -> condition(name, task != null));
        String focus = focusText(!out.contains("{{QUESTION}}"), !out.contains("{{REFLECTION}}"));
        if (focus.isEmpty()) out = out.replace("{{FOCUS}}\n\n", "").replace("{{FOCUS}}\n", "");
        out = out.replace("{{FOCUS}}", focus);
        out = out.replace("{{QUESTION}}", question);
        out = out.replace("{{REFLECTION}}", reflection);
        out = out.replace("{{PROJECT_NAME}}", project.getName());
        out = out.replace("{{CLASS_NAME}}", className());
        out = out.replace("{{SELECTION}}", selection);
        out = out.replace("{{INPUT}}", input == null ? "" : input);
        out = out.replace("{{TASK}}", task == null ? "(keine Aufgabenstellung hinterlegt)" : task);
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

    /** Eigene Frage aus dem Fragefeld. */
    PromptContext withQuestion(String text) {
        this.question = text == null ? "" : text.strip();
        return this;
    }

    /** Was die Schülerin/der Schüler nach der letzten Hilfe verstanden oder ausprobiert hat. */
    PromptContext withReflection(String text) {
        this.reflection = text == null ? "" : text.strip();
        return this;
    }

    String question() { return question; }

    String reflection() { return reflection; }

    /**
     * Um welches Problem geht es? Bestimmt die Hilfe-Treppe: jeder Fehler (Datei + Meldung, ohne
     * Zeilennummer – die verschiebt sich beim Bearbeiten) hat eine eigene, eigene Fragen eine weitere.
     */
    String ladderContext() {
        ErrorTracker.CompileMessage e = ladderError();
        if (e == null) return "frage";
        String f = e.file() == null ? "?" : e.file().getAbsoluteFile().toPath().normalize().toString();
        return "fehler|" + f + "|" + e.message();
    }

    /** Der Fehler, um den es in der Hilfe-Treppe geht (Fokusfehler oder erster Fehler im Projekt), sonst null. */
    ErrorTracker.CompileMessage ladderError() {
        if (focusError != null) return focusError;
        try {
            return errors.messagesUnder(project.getDir()).stream().filter(m -> !m.warning()).findFirst().orElse(null);
        } catch (Exception ignored) {
            return null; // Projekt geschlossen
        }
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

    /** Aufgabenstellung des Projekts (Lehrkraft-Modus), sonst die BlueJ-Projektbeschreibung; null = keine. */
    static String taskOrNull(File projectDir) {
        if (projectDir != null) {
            File task = new File(new File(projectDir, TemplateStore.PROJECT_DIR_NAME), "aufgabe.txt");
            if (task.isFile()) {
                String t = readFile(task).strip();
                if (!t.isEmpty()) return t;
            }
            File readme = new File(projectDir, "README.TXT");
            if (readme.isFile()) {
                String r = readFile(readme).strip();
                // BlueJs unveränderte Standard-README enthält nur Platzhalter – dann weglassen.
                if (!r.isEmpty() && !r.contains("PROJECT TITLE:\n") && !r.contains("PROJEKTBEZEICHNUNG:\n")) return r;
            }
        }
        return null;
    }

    /** Block, dessen Markierungen jeweils allein in einer Zeile stehen (diese Zeilen fallen mit weg). */
    private static final Pattern BLOCK_LINES = Pattern.compile(
            "(?ms)^[ \\t]*\\{\\{([#^])(\\w+)\\}\\}[ \\t]*\\n(.*?)^[ \\t]*\\{\\{/\\2\\}\\}[ \\t]*(?:\\n|\\z)");
    /** Block mitten im Text. */
    private static final Pattern BLOCK_INLINE = Pattern.compile("(?s)\\{\\{([#^])(\\w+)\\}\\}(.*?)\\{\\{/\\2\\}\\}");

    /** Wertet {{#X}}…{{/X}} und {{^X}}…{{/X}} aus (vor dem Einsetzen von Code und Eingaben). */
    static String applySections(String body, java.util.function.Predicate<String> condition) {
        String out = body.replace("\r", "");
        for (int round = 0; round < 8; round++) { // verschachtelte Blöcke: von außen nach innen
            String before = out;
            for (Pattern p : List.of(BLOCK_LINES, BLOCK_INLINE)) {
                Matcher m = p.matcher(out);
                StringBuilder sb = new StringBuilder();
                while (m.find()) {
                    boolean keep = condition.test(m.group(2)) == m.group(1).equals("#");
                    m.appendReplacement(sb, Matcher.quoteReplacement(keep ? m.group(3) : ""));
                }
                m.appendTail(sb);
                out = sb.toString();
            }
            if (out.equals(before)) break;
        }
        return out.replaceAll("\n{3,}", "\n\n");
    }

    private boolean condition(String name, boolean hasTask) {
        return switch (name.toUpperCase(Locale.ROOT)) {
            case "ERRORS", "FEHLER" -> hasErrors();
            case "QUESTION", "FRAGE" -> !question.isBlank();
            case "REFLECTION", "RUECKBLICK" -> !reflection.isBlank();
            case "TASK", "AUFGABE" -> hasTask;
            case "SELECTION", "AUSWAHL" -> hasSelection();
            default -> false;
        };
    }

    private String focusText(boolean withQuestion, boolean withReflection) {
        StringBuilder sb = new StringBuilder(baseFocusText());
        if (withQuestion && !question.isBlank()) {
            if (sb.length() > 0) sb.append("\n\n");
            sb.append("Meine Frage dazu: ").append(question);
        }
        if (withReflection && !reflection.isBlank()) {
            if (sb.length() > 0) sb.append("\n\n");
            sb.append("Was ich bisher verstanden oder ausprobiert habe: ").append(reflection);
        }
        return sb.toString();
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
