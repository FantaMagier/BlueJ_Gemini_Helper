package geminiprompt;

import java.io.InputStream;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Properties;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Übersetzt javac-Meldungen zwischen Deutsch und Englisch (javac folgt der Systemsprache). Grundlage sind die echten
 * javac-Vorlagen beider Sprachen (javac-messages.properties, erzeugt von tools/GenerateJavacMessages.java).
 *
 * <p>Jede Vorlage der Ausgangssprache wird zu einem regulären Ausdruck ({0}, {1} … werden zu Gruppen). Passt eine,
 * werden die Gruppen – rekursiv übersetzt, z. B. „Variable“ → „variable“ – in die Vorlage der Zielsprache
 * eingesetzt. Bei mehreren Treffern gewinnt die Vorlage mit dem meisten festen Text.
 */
final class JavacTranslator {

    private record Template(Pattern from, List<Integer> groups, String to, int literalChars) {}

    private static final Pattern PLACEHOLDER = Pattern.compile("\\{(\\d+)(,[^}]*)?}");
    private static final int MAX_DEPTH = 4;
    private static volatile List<Template> deToEn;
    private static volatile List<Template> enToDe;

    private JavacTranslator() {}

    /** Englisches Original oder null, wenn die Meldung nicht deutsch bzw. unbekannt ist. */
    static String toEnglish(String german) { return convert(german, all(true)); }

    /** Deutsche Fassung oder null, wenn die Meldung nicht englisch bzw. unbekannt ist. */
    static String toGerman(String english) { return convert(english, all(false)); }

    private static String convert(String text, List<Template> set) {
        if (text == null || text.isBlank()) return null;
        String msg = text.strip();
        String whole = translate(msg, set, 0);
        if (whole != null) return whole;
        // Sonst Zeile für Zeile (z. B. wenn BlueJ Zeilen anders zusammensetzt).
        String[] lines = msg.split("\\R");
        if (lines.length < 2) return null;
        StringBuilder sb = new StringBuilder();
        boolean any = false;
        for (String line : lines) {
            String t = line.isBlank() ? null : translate(line.strip(), set, 0);
            any |= t != null;
            if (sb.length() > 0) sb.append('\n');
            sb.append(t != null ? t : line.strip());
        }
        return any ? sb.toString() : null;
    }

    private static String translate(String text, List<Template> set, int depth) {
        if (depth > MAX_DEPTH) return null;
        for (Template t : set) {
            Matcher m = t.from().matcher(text);
            if (!m.matches()) continue;
            String[] args = new String[10];
            for (int g = 0; g < t.groups().size(); g++) {
                int idx = t.groups().get(g);
                if (idx < args.length && args[idx] == null) {
                    String raw = m.group(g + 1);
                    String tr = translateArg(raw.strip(), set, depth + 1);
                    args[idx] = tr != null ? tr : raw;
                }
            }
            String out = fill(t.to(), args);
            if (out != null) return out;
        }
        return null;
    }

    /**
     * Argument übersetzen. Manche Teile („Klasse Test“) entstehen aus der Vorlage „{0} {1}“, die in beiden
     * Sprachen gleich ist – dann wenigstens das erste Wort (die Art: Klasse, Methode, Variable …) übersetzen.
     */
    private static String translateArg(String arg, List<Template> set, int depth) {
        String tr = translate(arg, set, depth);
        if (tr != null) return tr;
        int sp = arg.indexOf(' ');
        if (sp > 0) {
            String head = translate(arg.substring(0, sp), set, depth);
            if (head != null) return head + arg.substring(sp);
        }
        return null;
    }

    /** Setzt die Argumente in die englische Vorlage ein; null, wenn ein benötigtes Argument fehlt. */
    private static String fill(String to, String[] args) {
        Matcher m = PLACEHOLDER.matcher(to);
        StringBuilder sb = new StringBuilder();
        int last = 0;
        while (m.find()) {
            int idx = Integer.parseInt(m.group(1));
            if (m.group(2) != null || idx >= args.length || args[idx] == null) return null;
            sb.append(unquote(to.substring(last, m.start()))).append(args[idx]);
            last = m.end();
        }
        sb.append(unquote(to.substring(last)));
        return sb.toString();
    }

    private static List<Template> all(boolean germanToEnglish) {
        if (deToEn == null) {
            synchronized (JavacTranslator.class) {
                if (deToEn == null) {
                    enToDe = load("en.", "de.");
                    deToEn = load("de.", "en.");
                }
            }
        }
        return germanToEnglish ? deToEn : enToDe;
    }

    private static List<Template> load(String fromPrefix, String toPrefix) {
        Properties p = new Properties();
        try (InputStream in = JavacTranslator.class.getResourceAsStream("javac-messages.properties")) {
            if (in == null) return List.of();
            p.load(in);
        } catch (Exception e) {
            return List.of();
        }
        List<Template> list = new ArrayList<>();
        for (String key : p.stringPropertyNames()) {
            if (!key.startsWith(fromPrefix)) continue;
            String to = p.getProperty(toPrefix + key.substring(fromPrefix.length()));
            if (to == null) continue;
            Template t = compile(p.getProperty(key), to);
            if (t != null) list.add(t);
        }
        list.sort(Comparator.comparingInt(Template::literalChars).reversed());
        return List.copyOf(list);
    }

    /** Vorlage → regulärer Ausdruck. Vorlagen mit choice-Formaten oder zu wenig festem Text fallen weg. */
    private static Template compile(String from, String to) {
        StringBuilder rx = new StringBuilder();
        List<Integer> groups = new ArrayList<>();
        Matcher m = PLACEHOLDER.matcher(from);
        int last = 0;
        int literal = 0;
        while (m.find()) {
            if (m.group(2) != null) return null;
            String lit = unquote(from.substring(last, m.start()));
            literal += lit.replaceAll("\\s", "").length();
            rx.append(literalRegex(lit)).append("(.+?)");
            groups.add(Integer.parseInt(m.group(1)));
            last = m.end();
        }
        String tail = unquote(from.substring(last));
        literal += tail.replaceAll("\\s", "").length();
        rx.append(literalRegex(tail));
        if (literal < 3) return null;
        return new Template(Pattern.compile(rx.toString(), Pattern.DOTALL), groups, to, literal);
    }

    /** Fester Text: wörtlich, aber jede Folge von Leerraum passt auf beliebigen Leerraum. */
    private static String literalRegex(String lit) {
        StringBuilder sb = new StringBuilder();
        String[] parts = lit.split("\\s+", -1);
        for (int i = 0; i < parts.length; i++) {
            if (i > 0) sb.append("\\s+");
            if (!parts[i].isEmpty()) sb.append(Pattern.quote(parts[i]));
        }
        return sb.toString();
    }

    /** MessageFormat: '' steht für ein einzelnes Apostroph. */
    private static String unquote(String s) {
        return s.replace("''", "'");
    }
}
