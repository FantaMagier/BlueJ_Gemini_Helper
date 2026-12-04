package geminiprompt;

import bluej.extensions2.BClass;
import bluej.extensions2.BPackage;
import bluej.extensions2.BProject;

import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Einfacher Stil-Check für Anfänger (zeilenbasiert, ohne Parser – bewusst nachsichtig):
 * Namenskonventionen, fehlende Kommentare, lange Methoden, kurze Variablennamen, System.exit, leere catch-Blöcke.
 */
final class StyleCheck {

    private static final Pattern CLASS_DECL = Pattern.compile("\\b(class|interface|enum)\\s+([A-Za-z_]\\w*)");
    private static final Pattern METHOD_DECL = Pattern.compile(
            "^\\s*(public|private|protected)?\\s*(static\\s+)?(final\\s+)?([\\w<>\\[\\],\\s]+?)\\s+([A-Za-z_]\\w*)\\s*\\([^;]*\\)\\s*(throws [\\w.,\\s]+)?\\{?\\s*$");
    private static final Pattern FIELD_OR_VAR = Pattern.compile(
            "^\\s*(private|public|protected)?\\s*(static\\s+)?(final\\s+)?(int|double|boolean|String|char|long|float|[A-Z]\\w*(<[^>]*>)?)(\\[\\])?\\s+([A-Za-z_]\\w*)\\s*(=|;)");
    private static final Pattern CONSTANT = Pattern.compile("^\\s*(private|public|protected)?\\s*static\\s+final\\b");

    private StyleCheck() {}

    static String report(BProject project) throws Exception {
        StringBuilder sb = new StringBuilder();
        int total = 0;
        for (BPackage pkg : project.getPackages()) {
            for (BClass c : pkg.getClasses()) {
                List<String> issues = check(PromptContext.currentSource(c));
                total += issues.size();
                sb.append("■ ").append(c.getName()).append(issues.isEmpty() ? " – alles gut ✓\n" : "\n");
                for (String i : issues) sb.append("   ").append(i).append('\n');
                sb.append('\n');
            }
        }
        return "Stil-Check für „" + project.getName() + "“: " + total + " Hinweis(e)\n"
                + "(Hinweise, keine Fehler – der Code funktioniert trotzdem.)\n\n" + sb.toString().strip();
    }

    static List<String> check(String src) {
        List<String> out = new ArrayList<>();
        String[] lines = src.replace("\r", "").split("\n", -1);
        int depth = 0;
        int methodStart = -1;
        int methodDepth = -1;
        String methodName = null;
        String className = "";
        boolean inBlockComment = false;
        boolean lastWasDocEnd = false;

        for (int i = 0; i < lines.length; i++) {
            String raw = lines[i];
            String line = raw.strip();
            int nr = i + 1;

            if (inBlockComment) {
                if (line.contains("*/")) {
                    inBlockComment = false;
                    lastWasDocEnd = true;
                }
                continue;
            }
            if (line.startsWith("/*")) {
                if (!line.contains("*/")) inBlockComment = true;
                else lastWasDocEnd = true;
                continue;
            }
            if (line.isEmpty() || line.startsWith("//") || line.startsWith("@")) continue;

            Matcher cm = CLASS_DECL.matcher(line);
            if (depth == 0 && cm.find()) {
                String n = cm.group(2);
                className = n;
                if (!Character.isUpperCase(n.charAt(0))) out.add("Zeile " + nr + ": Klassenname „" + n + "“ sollte groß beginnen.");
                if (!lastWasDocEnd) out.add("Zeile " + nr + ": Vor der Klasse fehlt ein Kommentar (/** … */), der sie beschreibt.");
            }

            Matcher mm = METHOD_DECL.matcher(raw);
            if (depth == 1 && mm.find() && !line.startsWith("return") && !line.startsWith("new ")
                    && !line.startsWith("if") && !line.startsWith("while") && !line.startsWith("for")) {
                String n = mm.group(5);
                boolean isConstructor = n.equals(className);
                if (!isConstructor && Character.isUpperCase(n.charAt(0))) {
                    out.add("Zeile " + nr + ": Methodenname „" + n + "“ sollte klein beginnen (lowerCamelCase).");
                }
                if (!lastWasDocEnd && line.startsWith("public")) {
                    out.add("Zeile " + nr + ": " + (isConstructor ? "Öffentlicher Konstruktor" : "Öffentliche Methode „" + n + "“")
                            + " hat keinen Kommentar (/** … */).");
                }
                methodStart = nr;
                methodDepth = depth;
                methodName = n;
            }

            Matcher fm = FIELD_OR_VAR.matcher(raw);
            if (fm.find() && !CONSTANT.matcher(raw).find()) {
                String n = fm.group(7);
                if (Character.isUpperCase(n.charAt(0))) {
                    out.add("Zeile " + nr + ": Variable „" + n + "“ sollte klein beginnen.");
                }
                if (depth == 1 && fm.group(1) != null && fm.group(1).equals("public")) {
                    out.add("Zeile " + nr + ": Attribut „" + n + "“ ist public – besser private + Getter (Kapselung).");
                }
                if (depth == 1 && fm.group(1) == null) {
                    out.add("Zeile " + nr + ": Attribut „" + n + "“ ohne Sichtbarkeit – schreibe private davor.");
                }
                if (n.length() == 1 && depth == 1) {
                    out.add("Zeile " + nr + ": Attributname „" + n + "“ ist sehr kurz – ein sprechender Name hilft beim Lesen.");
                }
            }
            if (line.contains("System.exit(")) out.add("Zeile " + nr + ": System.exit beendet die ganze BlueJ-VM – besser vermeiden.");
            if (Pattern.compile("catch\\s*\\([^)]*\\)\\s*\\{\\s*\\}").matcher(line).find()) out.add("Zeile " + nr + ": Leerer catch-Block verschluckt Fehler.");

            lastWasDocEnd = false;
            for (char ch : stripStrings(line).toCharArray()) {
                if (ch == '{') depth++;
                else if (ch == '}') {
                    depth--;
                    if (methodName != null && depth == methodDepth) {
                        int len = nr - methodStart;
                        if (len > 30) out.add("Zeile " + methodStart + ": Methode „" + methodName + "“ ist " + len
                                + " Zeilen lang – lässt sie sich in kleinere Methoden aufteilen?");
                        methodName = null;
                    }
                }
            }
        }
        return out;
    }

    private static String stripStrings(String line) {
        return line.replaceAll("\"(\\\\.|[^\"\\\\])*\"", "\"\"").replaceAll("'(\\\\.|[^'\\\\])'", "''").replaceAll("//.*$", "");
    }
}
