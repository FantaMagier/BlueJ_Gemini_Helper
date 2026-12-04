package geminiprompt;

import bluej.extensions2.BClass;
import bluej.extensions2.BConstructor;
import bluej.extensions2.BMethod;
import bluej.extensions2.BObject;
import bluej.extensions2.BPackage;
import bluej.extensions2.BProject;
import javafx.application.Platform;
import javafx.scene.control.Button;
import javafx.stage.Window;

import java.io.File;
import java.lang.reflect.Modifier;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.function.Consumer;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Auto-Checker für Übungsaufgaben. Die Lehrkraft legt ins Projekt die Datei
 * {@code gemini-prompts/pruefungen.txt}:
 * <pre>
 * # Kommentar
 * Rechner.addiere(2, 3) == 5
 * Rechner.istGerade(7) == false
 * Begruessung.text("Anna") == "Hallo Anna"
 * new Konto(100).getStand() == 100
 * </pre>
 * Nicht-statische Methoden ohne "new …(…)" werden auf einem frisch erzeugten Objekt
 * (parameterloser Konstruktor) aufgerufen. Ausgeführt wird in BlueJs Debug-VM über die
 * Extension-API – wie ein Aufruf per Rechtsklick. Diese Aufrufe blockieren und dürfen
 * NICHT auf dem JavaFX-Thread laufen, daher ein eigener Worker-Thread mit Zeitlimit.
 */
final class AutoChecker {

    static final String FILE_NAME = "pruefungen.txt";
    private static final long TIMEOUT_SECONDS = 5;

    private static final Pattern LINE = Pattern.compile(
            "^(?:new\\s+(\\w+)\\s*\\((.*?)\\)\\s*\\.|(\\w+)\\s*\\.)\\s*(\\w+)\\s*\\((.*)\\)\\s*==\\s*(.+)$");

    private record Check(String text, String className, boolean useNew, String ctorArgs, String method, String args, String expected) {}

    private AutoChecker() {}

    static File checkFile(BProject project) throws Exception {
        return new File(new File(project.getDir(), TemplateStore.PROJECT_DIR_NAME), FILE_NAME);
    }

    /** Startet alle Prüfungen; Ergebnis kommt als Text auf dem JavaFX-Thread. */
    static void run(GeminiPromptExtension ext, BProject project, Window owner) throws Exception {
        File f = checkFile(project);
        if (!f.isFile()) {
            Actions.info(owner, "Für dieses Projekt gibt es keine Prüfungen.\n\n"
                    + "Lehrkräfte legen sie in:\n" + f + "\n\nBeispiel:\n"
                    + "Rechner.addiere(2, 3) == 5\nnew Konto(100).getStand() == 100");
            return;
        }
        List<Check> checks = parse(Files.readAllLines(f.toPath()));
        if (checks.isEmpty()) {
            Actions.info(owner, "In " + f.getName() + " stehen keine gültigen Prüfungen.");
            return;
        }
        // Klassen auf dem FX-Thread einsammeln (BlueJ-Objektmodell).
        List<BClass> classes = new ArrayList<>();
        for (BPackage pkg : project.getPackages()) classes.addAll(List.of(pkg.getClasses()));
        Notifier.show(ext, "Prüfe " + checks.size() + " Aufrufe …");

        ExecutorService worker = Executors.newSingleThreadExecutor(r -> {
            Thread t = new Thread(r, "gemini-prompt-engine-checker");
            t.setDaemon(true);
            return t;
        });
        Thread runner = new Thread(() -> {
            StringBuilder sb = new StringBuilder();
            int ok = 0;
            boolean hung = false;
            for (Check c : checks) {
                if (hung) {
                    sb.append("⏭ ").append(c.text()).append("\n   übersprungen (vorheriger Aufruf hängt)\n\n");
                    continue;
                }
                Future<String> fut = worker.submit(() -> execute(c, classes));
                String result;
                try {
                    result = fut.get(TIMEOUT_SECONDS, TimeUnit.SECONDS);
                } catch (TimeoutException te) {
                    fut.cancel(true);
                    hung = true;
                    sb.append("⏱ ").append(c.text()).append("\n   Zeitüberschreitung (> ").append(TIMEOUT_SECONDS)
                            .append(" s) – Endlosschleife? Ggf. in BlueJ „Virtuelle Maschine zurücksetzen“.\n\n");
                    continue;
                } catch (Exception ex) {
                    Throwable cause = ex.getCause() != null ? ex.getCause() : ex;
                    sb.append("✗ ").append(c.text()).append("\n   Fehler: ").append(cause.getMessage()).append("\n\n");
                    continue;
                }
                boolean pass = matches(result, c.expected());
                if (pass) ok++;
                sb.append(pass ? "✓ " : "✗ ").append(c.text());
                if (!pass) sb.append("\n   erwartet: ").append(c.expected()).append("\n   erhalten: ").append(result);
                sb.append("\n\n");
            }
            worker.shutdownNow();
            String head = ok + " von " + checks.size() + " Prüfungen bestanden"
                    + (ok == checks.size() ? " 🎉" : "") + "\n\n";
            String text = head + sb.toString().strip();
            int passed = ok;
            Platform.runLater(() -> {
                Button help = new Button("Gemini fragen (Wenig Hilfe)");
                help.setDisable(passed == checks.size());
                help.setOnAction(e -> {
                    PromptTemplate t = firstLevel1(ext, project);
                    if (t == null) {
                        Actions.info(owner, "Keine Vorlage mit „# level: 1“ gefunden.");
                        return;
                    }
                    ext.actions().runTemplate(t, () -> PromptContext.forProject(project, ext.errors(), ext.settings().maxChars())
                            .withExtraFocus("Meine Methoden liefern bei diesen automatischen Prüfungen falsche Ergebnisse:\n" + text));
                });
                TextWindow.show(owner, "Auto-Checker – " + safeName(project), text, help);
            });
        }, "gemini-prompt-engine-checker-runner");
        runner.setDaemon(true);
        runner.start();
    }

    private static PromptTemplate firstLevel1(GeminiPromptExtension ext, BProject project) {
        File dir = null;
        try {
            dir = project.getDir();
        } catch (Exception ignored) {
            // ohne Projektordner
        }
        return ext.templates().all(dir).stream().filter(t -> t.level() == 1).findFirst().orElse(null);
    }

    // ------------------------------------------------------------ Ausführung

    /** Läuft auf dem Worker-Thread. Liefert das Ergebnis als Text. */
    private static String execute(Check c, List<BClass> classes) throws Exception {
        BClass cls = classes.stream().filter(b -> b.getName().equals(c.className())
                        || b.getName().endsWith("." + c.className()))
                .findFirst().orElseThrow(() -> new IllegalArgumentException("Klasse " + c.className() + " nicht gefunden"));
        if (!cls.isCompiled()) throw new IllegalStateException("Klasse " + c.className() + " ist nicht übersetzt");

        List<String> margs = splitArgs(c.args());
        BMethod method = null;
        for (BMethod m : cls.getMethods()) {
            if (m.getName().equals(c.method()) && m.getParameterTypes().length == margs.size()) {
                method = m;
                break;
            }
        }
        if (method == null) throw new IllegalArgumentException("Methode " + c.method() + " mit " + margs.size()
                + " Parameter(n) nicht gefunden");
        Object[] mvals = convert(margs, method.getParameterTypes());

        BObject target = null;
        if (!Modifier.isStatic(method.getModifiers())) {
            List<String> cargs = c.useNew() ? splitArgs(c.ctorArgs()) : List.of();
            BConstructor ctor = null;
            for (BConstructor k : cls.getConstructors()) {
                if (k.getParametersTypes().length == cargs.size()) {
                    ctor = k;
                    break;
                }
            }
            if (ctor == null) throw new IllegalArgumentException("Kein Konstruktor mit " + cargs.size() + " Parameter(n)");
            target = ctor.newInstance(convert(cargs, ctor.getParametersTypes()));
        }
        Object result = method.invoke(target, mvals);
        if (result instanceof BObject bo) return bo.toString();
        return result instanceof String s ? "\"" + s + "\"" : String.valueOf(result);
    }

    private static boolean matches(String actual, String expected) {
        String e = expected.strip();
        if (actual.equals(e)) return true;
        // 5 vs 5.0, true vs TRUE
        try {
            return Math.abs(Double.parseDouble(actual) - Double.parseDouble(e)) < 1e-9;
        } catch (NumberFormatException ignored) {
            return actual.equalsIgnoreCase(e) && (e.equalsIgnoreCase("true") || e.equalsIgnoreCase("false"));
        }
    }

    // ------------------------------------------------------------- Parsing

    private static List<Check> parse(List<String> lines) {
        List<Check> out = new ArrayList<>();
        for (String raw : lines) {
            String line = raw.strip();
            if (line.isEmpty() || line.startsWith("#") || line.startsWith("//")) continue;
            Matcher m = LINE.matcher(line);
            if (!m.matches()) continue;
            boolean useNew = m.group(1) != null;
            out.add(new Check(line, useNew ? m.group(1) : m.group(3), useNew, useNew ? m.group(2) : "",
                    m.group(4), m.group(5), m.group(6)));
        }
        return out;
    }

    /** Trennt Argumente an Kommas außerhalb von Anführungszeichen. */
    private static List<String> splitArgs(String s) {
        List<String> out = new ArrayList<>();
        if (s == null || s.isBlank()) return out;
        StringBuilder cur = new StringBuilder();
        boolean inStr = false;
        for (int i = 0; i < s.length(); i++) {
            char ch = s.charAt(i);
            if (ch == '"' && (i == 0 || s.charAt(i - 1) != '\\')) inStr = !inStr;
            if (ch == ',' && !inStr) {
                out.add(cur.toString().strip());
                cur.setLength(0);
            } else {
                cur.append(ch);
            }
        }
        out.add(cur.toString().strip());
        return out;
    }

    private static Object[] convert(List<String> args, Class<?>[] types) {
        Object[] out = new Object[args.size()];
        for (int i = 0; i < out.length; i++) out[i] = convert(args.get(i), types[i]);
        return out;
    }

    private static Object convert(String a, Class<?> t) {
        String v = a.strip();
        if (v.equals("null")) return null;
        if (t == String.class) {
            return v.startsWith("\"") && v.endsWith("\"") && v.length() >= 2 ? v.substring(1, v.length() - 1).replace("\\\"", "\"") : v;
        }
        if (t == int.class || t == Integer.class) return Integer.parseInt(v);
        if (t == long.class || t == Long.class) return Long.parseLong(v.replaceAll("[lL]$", ""));
        if (t == double.class || t == Double.class) return Double.parseDouble(v);
        if (t == float.class || t == Float.class) return Float.parseFloat(v);
        if (t == boolean.class || t == Boolean.class) return Boolean.parseBoolean(v.toLowerCase(Locale.ROOT));
        if (t == char.class || t == Character.class) return v.length() >= 3 && v.startsWith("'") ? v.charAt(1) : v.charAt(0);
        if (t == short.class || t == Short.class) return Short.parseShort(v);
        if (t == byte.class || t == Byte.class) return Byte.parseByte(v);
        throw new IllegalArgumentException("Parametertyp " + t.getSimpleName() + " wird vom Checker nicht unterstützt");
    }

    private static String safeName(BProject p) {
        try {
            return p.getName();
        } catch (Exception e) {
            return "";
        }
    }
}
