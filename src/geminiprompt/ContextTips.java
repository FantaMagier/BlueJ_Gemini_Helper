package geminiprompt;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Tipps mit Kontext – offline, ohne KI: Schaut sich zur Compilermeldung den Code an (fehlerhafte Zeile,
 * umgebende Methode mit Rückgabetyp, deklarierte Namen, Klammern) und nennt konkret, was vermutlich gemeint
 * war, z. B. „Die Methode getName soll einen String zurückgeben. Meintest du `return myName;`?“.
 *
 * <p>Code steht in `Backticks` (die Fehlerkarte zeigt ihn in Konsolenschrift). Ohne passenden Kontext
 * liefert {@link #tip} null – dann gilt die allgemeine Erklärung aus {@link ErrorExplainer}.
 */
final class ContextTips {

    private record Method(String returnType, String name, int headerLine, boolean isStatic) {
        boolean returnsValue() { return returnType != null && !returnType.equals("void"); }
    }

    private static final Pattern IDENT = Pattern.compile("[A-Za-z_$][\\w$]*");
    private static final Pattern METHOD_HEAD = Pattern.compile(
            "^\\s*((?:(?:public|private|protected|static|final|abstract|synchronized)\\s+)*)"
            + "(?:<[^>]+>\\s+)?([\\w$.<>\\[\\], ?]+?)\\s+([A-Za-z_$][\\w$]*)\\s*\\([^)]*\\)\\s*(?:throws\\s+[\\w$., ]+)?\\s*\\{?\\s*$");
    private static final Pattern CONSTRUCTOR_HEAD = Pattern.compile(
            "^\\s*(?:(?:public|private|protected)\\s+)?([A-Z][\\w$]*)\\s*\\([^)]*\\)\\s*(?:throws\\s+[\\w$., ]+)?\\s*\\{?\\s*$");
    private static final Pattern DECL = Pattern.compile(
            "\\b(int|double|boolean|char|long|float|byte|short|String|[A-Z][\\w$]*(?:<[^>]*>)?)(\\[\\])*\\s+([A-Za-z_$][\\w$]*)\\s*(=|;|,|\\)|:)");
    private static final Set<String> KEYWORDS = Set.of("if", "else", "for", "while", "do", "switch", "case", "return",
            "new", "try", "catch", "finally", "throw", "break", "continue", "this", "super", "class", "import",
            "package", "true", "false", "null", "default", "synchronized");

    private static final Map<String, String> UTIL = new LinkedHashMap<>();
    static {
        for (String c : List.of("ArrayList", "List", "HashMap", "Map", "HashSet", "Set", "LinkedList", "Scanner",
                "Random", "Arrays", "Collections", "Iterator", "Stack", "Queue", "ArrayDeque")) UTIL.put(c, "java.util." + c);
    }
    private static final List<String> LANG = List.of("String", "Integer", "Double", "Boolean", "Character", "Math",
            "System", "Object", "Long", "Thread", "StringBuilder", "Exception", "RuntimeException");
    private static final List<String> STRING_METHODS = List.of("length", "charAt", "equals", "equalsIgnoreCase",
            "substring", "indexOf", "lastIndexOf", "toUpperCase", "toLowerCase", "trim", "isEmpty", "contains",
            "startsWith", "endsWith", "replace", "split", "compareTo", "strip", "isBlank", "repeat", "chars");

    private ContextTips() {}

    /** Konkreter Tipp zur Meldung (deutsch) oder null, wenn der Kontext nichts Genaueres hergibt. */
    static String tip(ErrorTracker.CompileMessage err) {
        if (err == null || err.file() == null) return null;
        try {
            return tip(Files.readAllLines(err.file().toPath(), StandardCharsets.UTF_8), err.line(), err.column(),
                    ErrorExplainer.english(err.message()), err.file());
        } catch (Exception e) {
            return null;
        }
    }

    /** @param line Zeile ab 1, @param column Spalte ab 1 (0 = unbekannt), @param en englische javac-Meldung */
    static String tip(List<String> src, int line, int column, String en, File file) {
        if (src == null || line < 1 || line > src.size() || en == null) return null;
        Ctx c = new Ctx(src, line - 1, column);
        String first = en.lines().findFirst().orElse("").strip();
        Matcher m;
        if (first.equals("not a statement")) return notAStatement(c);
        if (first.equals("missing return statement")) return missingReturn(c);
        if (first.equals("cannot find symbol")) return cannotFindSymbol(c, en);
        if (first.equals("';' expected")) return semicolon(c);
        if ((m = Pattern.compile("incompatible types: possible lossy conversion from (\\S+) to (\\S+)").matcher(first)).find())
            return lossy(c, simple(m.group(1)), simple(m.group(2)));
        if ((m = Pattern.compile("incompatible types: (.+) cannot be converted to (.+)").matcher(first)).find())
            return incompatible(c, simple(m.group(1)), simple(m.group(2)));
        if ((m = Pattern.compile("variable (\\S+) might not have been initialized").matcher(first)).find())
            return notInitialized(c, m.group(1));
        if ((m = Pattern.compile("variable (\\S+) is already defined in").matcher(first)).find())
            return alreadyDefined(c, m.group(1));
        if ((m = Pattern.compile("non-static (method|variable) ([\\w$]+)").matcher(first)).find())
            return nonStatic(c, m.group(1).equals("method"), m.group(2));
        if (first.startsWith("invalid method declaration; return type required")) return noReturnType(c);
        if (first.equals("'else' without 'if'")) return elseWithoutIf(c);
        if (first.equals("unreachable statement")) return unreachable(c);
        if ((m = Pattern.compile("bad operand types for binary operator '(.+)'").matcher(first)).find())
            return badOperands(m.group(1), en);
        if ((m = Pattern.compile("(method|constructor) (\\S+) in class (\\S+) cannot be applied to given types").matcher(first)).find())
            return wrongArguments(m.group(1).equals("constructor"), m.group(2), en);
        if (first.equals("reached end of file while parsing")) return missingBraces(c);
        // javac 21+ meldet Code nach einer überzähligen } oft als „unnamed/implicitly declared classes“.
        if (first.startsWith("class, interface, enum, or record expected") || first.startsWith("unnamed classes")
                || first.contains("implicitly declared class")) return extraBraces(c);
        return null;
    }

    // ---------------------------------------------------------------------------------------------
    // Die einzelnen Fälle

    private static String notAStatement(Ctx c) {
        String code = c.code(c.line);
        String expr = code.endsWith(";") ? code.substring(0, code.length() - 1).strip() : code;
        if (expr.isEmpty()) return null;
        Method m = c.enclosingMethod(c.line);
        if (expr.matches("[A-Za-z_$][\\w$]*(\\.[A-Za-z_$][\\w$]*)*")) {
            if (m != null && m.returnsValue()) {
                return "In dieser Zeile steht nur `" + expr + "` – damit macht Java nichts. Die Methode `" + m.name()
                        + "` soll aber einen Wert vom Typ `" + m.returnType() + "` zurückgeben. Meintest du `return "
                        + expr + ";`?";
            }
            return "In dieser Zeile steht nur `" + expr + "` – damit macht Java nichts. Soll `" + expr
                    + "` etwas zugewiesen werden (`" + expr + " = …;`) oder willst du den Wert ausgeben (`System.out.println("
                    + expr + ");`)?";
        }
        Matcher cmp = Pattern.compile("^(.+?)\\s*(==|!=|<=|>=|<|>)\\s*(.+)$").matcher(expr);
        if (cmp.matches()) {
            return "`" + expr + "` ist nur ein Vergleich – das Ergebnis (true/false) wird nirgends verwendet. "
                    + (cmp.group(2).equals("==") ? "Meintest du eine Zuweisung mit einem = (`" + cmp.group(1) + " = "
                    + cmp.group(3) + ";`) oder " : "Meintest du ") + "eine Bedingung wie `if (" + expr + ") { … }`?";
        }
        Matcher calc = Pattern.compile("^([A-Za-z_$][\\w$]*)\\s*([-+*/%])\\s*(.+)$").matcher(expr);
        if (calc.matches()) {
            String v = calc.group(1);
            String shortForm = calc.group(3).strip().equals("1") && (calc.group(2).equals("+") || calc.group(2).equals("-"))
                    ? " oder kurz `" + v + calc.group(2) + calc.group(2) + ";`" : "";
            String ret = m != null && m.returnsValue() ? " Soll die Methode das Ergebnis zurückgeben: `return " + expr + ";`." : "";
            return "Java rechnet `" + expr + "` aus, speichert das Ergebnis aber nirgends. Meintest du `" + v + " = "
                    + expr + ";`" + shortForm + "?" + ret;
        }
        if (expr.matches("\".*\"|'.'|-?\\d+(\\.\\d+)?")) {
            return "Ein Wert allein (`" + expr + "`) ist keine Anweisung. Willst du ihn ausgeben (`System.out.println("
                    + expr + ");`) oder in einer Variablen speichern?";
        }
        return null;
    }

    private static String missingReturn(Ctx c) {
        Method m = c.enclosingMethod(c.line);
        if (m == null) return null;
        List<String> body = new ArrayList<>();
        for (int i = m.headerLine() + 1; i < c.line; i++) body.add(c.code(i));
        String joined = String.join("\n", body);
        String head = "Die Methode `" + m.name() + "` verspricht, einen Wert vom Typ `" + m.returnType() + "` zurückzugeben";
        for (String b : body) {
            String e = b.endsWith(";") ? b.substring(0, b.length() - 1).strip() : "";
            if (e.matches("[A-Za-z_$][\\w$]*") && !KEYWORDS.contains(e)) {
                return head + ". Dort steht aber nur `" + b + "` – meintest du `return " + e + ";`?";
            }
        }
        if (!joined.matches("(?s).*\\breturn\\b.*")) {
            return head + ", enthält aber noch kein `return`. Schreib vor die schließende } ein `return …;` mit einem passenden `"
                    + m.returnType() + "`-Wert – oder ändere den Rückgabetyp in `void`, wenn die Methode nichts liefern soll.";
        }
        if (joined.matches("(?s).*\\bif\\s*\\(.*") && !joined.matches("(?s).*\\belse\\b.*")) {
            return head + ". Ein `return` gibt es aber nur innerhalb von `if`. Trifft die Bedingung nicht zu, kommt Java ohne "
                    + "return ans Ende. Ergänze ein `else { return …; }` oder ein `return …;` am Ende der Methode.";
        }
        if (joined.matches("(?s).*\\b(for|while)\\s*\\(.*")) {
            return head + ". Das `return` steht nur in einer Schleife – Java weiß nicht, ob die Schleife überhaupt läuft. "
                    + "Schreib nach der Schleife noch ein `return …;`.";
        }
        return head + ", aber nicht jeder Weg durch die Methode endet mit `return`. Prüfe jeden if-/else-Zweig.";
    }

    private static String cannotFindSymbol(Ctx c, String en) {
        Matcher s = Pattern.compile("symbol:\\s+(variable|method|class)\\s+([\\w$]+)").matcher(en);
        if (!s.find()) return null;
        String kind = s.group(1), name = s.group(2);
        Matcher loc = Pattern.compile("location:\\s+(.+)").matcher(en);
        String location = loc.find() ? loc.group(1).strip() : "";
        switch (kind) {
            case "variable" -> {
                String similar = similar(name, c.declaredNames());
                if (similar != null) {
                    return "Eine Variable `" + name + "` gibt es hier nicht. Meintest du `" + similar + "`?"
                            + (similar.equalsIgnoreCase(name) ? " Java unterscheidet Groß- und Kleinschreibung." : "");
                }
                if (UTIL.containsKey(name) || LANG.contains(name)) return classTip(c, name);
                Integer elsewhere = c.declarationLine(name);
                if (elsewhere != null) {
                    return "`" + name + "` ist in Zeile " + (elsewhere + 1) + " deklariert, aber nur innerhalb des Blocks { } "
                            + "dort sichtbar. Deklariere die Variable weiter außen (z. B. als Attribut der Klasse) oder übergib sie als Parameter.";
                }
                return "Eine Variable `" + name + "` wurde nirgends deklariert. Deklariere sie vorher (z. B. `int " + name
                        + " = 0;`) oder prüfe die Schreibweise.";
            }
            case "method" -> {
                if (location.contains("of type java.lang.String") || location.contains("of type String")) {
                    String sim = similar(name, STRING_METHODS);
                    return "Strings haben keine Methode `" + name + "`." + (sim != null ? " Meintest du `" + sim + "(…)`?"
                            : " Häufige String-Methoden: `length()`, `charAt(i)`, `equals(…)`, `substring(…)`.");
                }
                String sim = similar(name, c.methodNames());
                if (sim != null) return "Eine Methode `" + name + "` gibt es nicht. Meintest du `" + sim + "(…)`?";
                if (name.equals("println") || name.equals("print")) {
                    return "`" + name + "` gehört zu `System.out`. Schreib `System.out." + name + "(…);`.";
                }
                return "Die Methode `" + name + "` gibt es " + (location.isEmpty() ? "hier" : "in `" + location + "`")
                        + " nicht. Schreibe sie selbst oder prüfe Name und Groß-/Kleinschreibung.";
            }
            default -> {
                return classTip(c, name);
            }
        }
    }

    private static String classTip(Ctx c, String name) {
        if (UTIL.containsKey(name)) {
            return "`" + name + "` ist eine Klasse aus `java.util` und muss importiert werden. Schreib ganz oben in die Datei: `import "
                    + UTIL.get(name) + ";`";
        }
        List<String> known = new ArrayList<>(LANG);
        known.addAll(UTIL.keySet());
        known.addAll(List.of("int", "double", "boolean", "char", "long", "void"));
        String sim = similar(name, known);
        if (sim != null) {
            String imp = UTIL.containsKey(sim) && !c.joined().contains("import " + UTIL.get(sim)) && !c.joined().contains("import java.util.*")
                    ? " (und oben `import " + UTIL.get(sim) + ";`)" : "";
            return "Eine Klasse `" + name + "` gibt es nicht. Meintest du `" + sim + "`" + imp + "?";
        }
        return "Eine Klasse `" + name + "` kennt Java nicht. Gibt es sie in deinem Projekt? Prüfe die Schreibweise – Klassennamen "
                + "beginnen mit einem Großbuchstaben.";
    }

    private static String semicolon(Ctx c) {
        String code = c.code(c.line);
        if (code.isEmpty() || code.endsWith(";") || code.endsWith("{") || code.endsWith("}")) {
            return "Vor der markierten Stelle fehlt ein `;`. Oft fehlt es am Ende der Zeile davor.";
        }
        return "Am Ende von `" + code + "` fehlt das Semikolon: `" + code + ";`";
    }

    private static String incompatible(Ctx c, String from, String to) {
        String code = c.code(c.line);
        if (from.equals("int") && to.equals("boolean") && code.matches(".*\\b(if|while)\\s*\\(.*[^=!<>]=[^=].*")) {
            return "In der Bedingung steht ein einzelnes `=` – das ist eine Zuweisung. Für einen Vergleich brauchst du `==`.";
        }
        // Kein „x = …“, aber ein Methodenaufruf: Dann passt ein Argument nicht (javac vereinfacht die Meldung).
        boolean assignment = code.matches("^(return\\b.*|([\\w$<>\\[\\],.? ]+\\s+)?[\\w$.\\[\\]]+\\s*[-+*/]?=[^=].*)");
        Matcher call = Pattern.compile("([A-Za-z_$][\\w$]*)\\s*\\(").matcher(code);
        if (!assignment && !from.equals("void") && call.find() && !KEYWORDS.contains(call.group(1))) {
            return "Beim Aufruf von `" + call.group(1) + "(…)` passt ein Argument nicht: Du übergibst ein `" + from
                    + "`, erwartet wird an dieser Stelle ein `" + to + "`. Vergleiche Reihenfolge und Typen mit dem Methodenkopf.";
        }
        if (from.equals("String") && isNumber(to)) {
            return "Hier steht Text (`String`), gebraucht wird eine Zahl (`" + to + "`). Eine Zahl aus einem Text bekommst du mit `"
                    + (to.equals("int") ? "Integer.parseInt(text)" : to.equals("double") ? "Double.parseDouble(text)"
                    : capitalize(to) + ".parse" + capitalize(to) + "(text)") + "`. Oder sollte die Variable ein `String` sein?";
        }
        if (isNumber(from) && to.equals("String")) {
            return "Gebraucht wird Text (`String`), hier steht aber eine Zahl (`" + from + "`). Aus einer Zahl wird Text mit `String.valueOf(zahl)` oder `\"\" + zahl`.";
        }
        if (from.equals("void")) {
            Matcher vcall = Pattern.compile("([A-Za-z_$][\\w$]*)\\s*\\(").matcher(code.replaceFirst("^.*?=", ""));
            String name = vcall.find() ? vcall.group(1) : null;
            return (name != null ? "Die Methode `" + name + "`" : "Die aufgerufene Methode") + " ist `void` und liefert nichts zurück – "
                    + "du verwendest das Ergebnis aber als `" + to + "`. Entweder gibst du der Methode den Rückgabetyp `" + to
                    + "` und ein `return`, oder du rufst sie in einer eigenen Zeile auf, ohne das Ergebnis zu speichern.";
        }
        if (from.equals("boolean") && isNumber(to) || isNumber(from) && to.equals("boolean")) {
            return "In Java sind `boolean` (true/false) und Zahlen nicht austauschbar – anders als in manchen anderen Sprachen.";
        }
        Method m = c.enclosingMethod(c.line);
        if (code.startsWith("return") && m != null) {
            return "Die Methode `" + m.name() + "` soll laut Kopf ein `" + m.returnType() + "` zurückgeben, `" + code
                    + "` liefert aber `" + from + "`. Passe den Rückgabetyp oder den zurückgegebenen Wert an.";
        }
        return null;
    }

    private static String lossy(Ctx c, String from, String to) {
        return "`" + from + "` kann mehr (z. B. Nachkommastellen) als `" + to + "` – dabei ginge etwas verloren. Entweder die Variable als `"
                + from + "` deklarieren oder bewusst umwandeln: `(" + to + ") wert`" + (from.equals("double") && to.equals("int")
                ? " (schneidet ab) bzw. `(int) Math.round(wert)` (rundet)." : ".");
    }

    private static String notInitialized(Ctx c, String name) {
        Integer d = c.declarationLine(name);
        if (d == null) return null;
        String decl = c.code(d);
        Matcher t = Pattern.compile("([\\w$<>\\[\\]]+)\\s+" + Pattern.quote(name) + "\\s*;").matcher(decl);
        String type = t.find() ? t.group(1) : null;
        String start = type == null ? "…" : switch (type) {
            case "int", "long", "short", "byte" -> "0";
            case "double", "float" -> "0.0";
            case "boolean" -> "false";
            case "String" -> "\"\"";
            case "char" -> "' '";
            default -> "null";
        };
        String tail = c.joined().matches("(?s).*\\b(if|for|while)\\b.*") ? " Bekommt sie ihren Wert nur in einem `if` oder einer Schleife, "
                + "weiß Java nicht sicher, ob das passiert." : "";
        return "`" + name + "` wird in Zeile " + (d + 1) + " deklariert (`" + decl + "`), hat aber noch keinen Wert, wenn sie hier "
                + "benutzt wird. Gib ihr gleich einen Startwert: `" + (type == null ? "" : type + " ") + name + " = " + start + ";`." + tail;
    }

    private static String alreadyDefined(Ctx c, String name) {
        Integer d = c.declarationLine(name);
        if (d == null || d == c.line) return null;
        return "`" + name + "` wurde schon in Zeile " + (d + 1) + " deklariert (`" + c.code(d) + "`). Willst du nur einen neuen Wert "
                + "zuweisen, lass den Typ weg (`" + name + " = …;`). Sonst wähle einen anderen Namen.";
    }

    private static String nonStatic(Ctx c, boolean method, String name) {
        String cls = c.className();
        Method m = c.enclosingMethod(c.line);
        String where = m != null ? "`" + m.name() + "` ist `static`" : "Diese Stelle ist `static`";
        String obj = cls == null ? "obj" : Character.toLowerCase(cls.charAt(0)) + cls.substring(1);
        return where + " und gehört zu keinem Objekt – `" + name + (method ? "()" : "") + "` gehört aber zu einem Objekt. Erzeuge zuerst eins: `"
                + (cls == null ? "MeineKlasse" : cls) + " " + obj + " = new " + (cls == null ? "MeineKlasse" : cls) + "();` und schreib dann `"
                + obj + "." + name + (method ? "(…)" : "") + "`.";
    }

    private static String noReturnType(Ctx c) {
        Matcher n = Pattern.compile("([A-Za-z_$][\\w$]*)\\s*\\(").matcher(c.code(c.line));
        String name = n.find() ? n.group(1) : null;
        String cls = c.className();
        if (name != null && cls != null && name.equalsIgnoreCase(cls) || name != null && cls != null && distance(name, cls) <= 2) {
            return "Soll das der Konstruktor sein? Er muss genau wie die Klasse heißen: `" + cls + "` (gleiche Groß-/Kleinschreibung).";
        }
        return "Vor " + (name == null ? "dem Methodennamen" : "`" + name + "(`") + " fehlt der Rückgabetyp, z. B. `void "
                + (name == null ? "name" : name) + "(…)` (liefert nichts) oder `int " + (name == null ? "name" : name) + "(…)`.";
    }

    private static String elseWithoutIf(Ctx c) {
        for (int i = c.line - 1; i >= 0 && i >= c.line - 6; i--) {
            String code = c.code(i);
            if (code.isEmpty()) continue;
            if (code.matches("(\\}\\s*)?(else\\s+)?if\\s*\\(.*\\)\\s*;")) {
                return "In Zeile " + (i + 1) + " steht ein `;` direkt hinter `if (…)`. Dadurch ist das if dort schon zu Ende, und das "
                        + "`else` hat kein if mehr. Lösch das `;`.";
            }
        }
        return "Zwischen `if` und `else` stehen vermutlich mehrere Anweisungen ohne geschweifte Klammern. Setze sie in `{ … }`.";
    }

    private static String unreachable(Ctx c) {
        for (int i = c.line - 1; i >= 0; i--) {
            String code = c.code(i);
            if (code.isEmpty() || code.equals("}")) continue;
            Matcher r = Pattern.compile("^(return|break|continue|throw)\\b").matcher(code);
            if (r.find()) {
                return "Direkt davor (Zeile " + (i + 1) + ") steht `" + code + "` – danach geht es " + (r.group(1).equals("return")
                        ? "in der Methode" : "an dieser Stelle") + " nicht weiter. Verschiebe die Zeile vor das `" + r.group(1) + "` oder lösch sie.";
            }
            break;
        }
        return null;
    }

    private static String badOperands(String op, String en) {
        Matcher a = Pattern.compile("first type:\\s+(\\S+)").matcher(en), b = Pattern.compile("second type:\\s+(\\S+)").matcher(en);
        String t1 = a.find() ? simple(a.group(1)) : "?", t2 = b.find() ? simple(b.group(1)) : "?";
        if (t1.equals("String") && t2.equals("String") && List.of("<", ">", "<=", ">=").contains(op)) {
            return "Strings vergleichst du nicht mit `" + op + "`. Für die alphabetische Reihenfolge: `a.compareTo(b) " + op + " 0`.";
        }
        if ((op.equals("==") || op.equals("!=")) && (t1.equals("String") || t2.equals("String"))) {
            return "`" + t1 + "` und `" + t2 + "` lassen sich nicht mit `" + op + "` vergleichen. Prüfe die Typen – Strings vergleicht man mit `.equals(…)`.";
        }
        if (op.equals("&&") || op.equals("||")) {
            return "`" + op + "` verknüpft nur Wahrheitswerte (boolean), hier steht aber `" + t1 + "` " + op + " `" + t2
                    + "`. Fehlt ein Vergleich, z. B. `x > 0 " + op + " x < 10`?";
        }
        return "Der Operator `" + op + "` passt nicht zu `" + t1 + "` und `" + t2 + "`.";
    }

    private static String wrongArguments(boolean constructor, String name, String en) {
        Matcher r = Pattern.compile("required:\\s+(.+)").matcher(en), f = Pattern.compile("found:\\s+(.+)").matcher(en);
        if (!r.find() || !f.find()) return null;
        String req = r.group(1).strip().replace("no arguments", "keine Parameter");
        String found = f.group(1).strip().replace("no arguments", "keine Parameter");
        return (constructor ? "Der Konstruktor `new " + name + "(…)`" : "Die Methode `" + name + "(…)`") + " erwartet `" + req
                + "`, du übergibst aber `" + found + "`. Achte auf Anzahl, Reihenfolge und Typen.";
    }

    private static String missingBraces(Ctx c) {
        int diff = c.braceBalance();
        if (diff <= 0) return null;
        return diff == 1 ? "Es fehlt eine schließende `}`. Für jede `{` braucht es eine `}` – meist fehlt sie am Ende einer Methode oder der Klasse."
                : "Es fehlen " + diff + " schließende `}`. Für jede `{` braucht es eine `}`.";
    }

    private static String extraBraces(Ctx c) {
        int diff = -c.braceBalance();
        if (diff <= 0) return "Hier steht Code außerhalb der Klasse. Methoden müssen innerhalb von `class … { }` stehen.";
        return (diff == 1 ? "Es gibt eine `}` zu viel" : "Es gibt " + diff + " `}` zu viel")
                + " – dadurch ist die Klasse vor dieser Zeile schon zu Ende. Such die überzählige `}` weiter oben.";
    }

    // ---------------------------------------------------------------------------------------------
    // Hilfen

    /** Quelltext ohne Kommentare und Zeichenketten-Inhalte (für Klammern und Namen). */
    private static final class Ctx {
        final List<String> raw;
        final List<String> clean;
        final int line;   // ab 0
        final int column; // ab 1, 0 = unbekannt
        private String joined;

        Ctx(List<String> raw, int line, int column) {
            this.raw = raw;
            this.clean = strip(raw);
            this.line = line;
            this.column = column;
        }

        /** Code der Zeile ohne Kommentar, ohne Einrückung (Zeichenketten bleiben erhalten). */
        String code(int i) {
            if (i < 0 || i >= raw.size()) return "";
            String r = raw.get(i), c = clean.get(i);
            int cut = c.indexOf("//");
            if (cut >= 0) r = r.substring(0, Math.min(cut, r.length()));
            return r.strip();
        }

        String joined() {
            if (joined == null) joined = String.join("\n", clean);
            return joined;
        }

        /** Methode, in der Zeile i steht: nächster Methodenkopf darüber, dessen { bis Zeile i noch offen ist. */
        Method enclosingMethod(int i) {
            for (int h = Math.min(i, clean.size() - 1); h >= 0; h--) {
                String l = clean.get(h);
                Matcher m = METHOD_HEAD.matcher(l);
                boolean isMethod = m.matches() && !KEYWORDS.contains(m.group(3)) && !m.group(2).strip().equals("new")
                        && !KEYWORDS.contains(m.group(2).strip());
                Matcher k = CONSTRUCTOR_HEAD.matcher(l);
                boolean isCtor = !isMethod && k.matches() && !KEYWORDS.contains(k.group(1));
                if (!isMethod && !isCtor) continue;
                int depth = 0;
                boolean opened = false;
                for (int j = h; j < i; j++) {
                    for (char ch : clean.get(j).toCharArray()) {
                        if (ch == '{') { depth++; opened = true; }
                        else if (ch == '}') depth--;
                    }
                }
                if (opened && depth > 0) {
                    return isMethod ? new Method(m.group(2).strip(), m.group(3), h, m.group(1).contains("static"))
                            : new Method(null, k.group(1), h, false);
                }
                if (opened) return null; // Methode schon geschlossen: Zeile steht nicht in einer Methode
            }
            return null;
        }

        String className() {
            Matcher m = Pattern.compile("\\bclass\\s+([A-Za-z_$][\\w$]*)").matcher(joined());
            return m.find() ? m.group(1) : null;
        }

        /** Alle deklarierten Variablen-/Parameternamen. */
        Set<String> declaredNames() {
            Set<String> out = new LinkedHashSet<>();
            Matcher m = DECL.matcher(joined());
            while (m.find()) if (!KEYWORDS.contains(m.group(3))) out.add(m.group(3));
            return out;
        }

        Set<String> methodNames() {
            Set<String> out = new LinkedHashSet<>();
            for (String l : clean) {
                Matcher m = METHOD_HEAD.matcher(l);
                if (m.matches() && !KEYWORDS.contains(m.group(3))) out.add(m.group(3));
            }
            return out;
        }

        /** Erste Zeile (ab 0), in der name deklariert wird, sonst null. */
        Integer declarationLine(String name) {
            Pattern p = Pattern.compile("\\b(int|double|boolean|char|long|float|byte|short|String|[A-Z][\\w$]*(?:<[^>]*>)?)(\\[\\])*\\s+"
                    + Pattern.quote(name) + "\\s*(=|;|,|\\)|:)");
            for (int i = 0; i < clean.size(); i++) if (p.matcher(clean.get(i)).find()) return i;
            return null;
        }

        /** Anzahl { minus Anzahl } (ohne Kommentare und Zeichenketten). */
        int braceBalance() {
            int b = 0;
            for (char ch : joined().toCharArray()) b += ch == '{' ? 1 : ch == '}' ? -1 : 0;
            return b;
        }

        private static List<String> strip(List<String> lines) {
            List<String> out = new ArrayList<>();
            boolean block = false;
            for (String l : lines) {
                StringBuilder sb = new StringBuilder();
                for (int i = 0; i < l.length(); i++) {
                    char ch = l.charAt(i);
                    char next = i + 1 < l.length() ? l.charAt(i + 1) : 0;
                    // Längen bleiben gleich, damit Spalten in clean und raw übereinstimmen.
                    if (block) {
                        if (ch == '*' && next == '/') { block = false; i++; sb.append("  "); }
                        else sb.append(' ');
                    } else if (ch == '/' && next == '*') {
                        block = true; i++; sb.append("  ");
                    } else if (ch == '/' && next == '/') {
                        // Markierung „//“ bleibt, damit code() den Kommentar abschneiden kann.
                        sb.append("//").append(" ".repeat(l.length() - i - 2));
                        break;
                    } else if (ch == '"' || ch == '\'') {
                        sb.append(ch);
                        int j = i + 1;
                        while (j < l.length() && l.charAt(j) != ch) {
                            if (l.charAt(j) == '\\') { sb.append(' '); j++; }
                            sb.append(' ');
                            j++;
                        }
                        if (j < l.length()) sb.append(ch);
                        i = j;
                    } else {
                        sb.append(ch);
                    }
                }
                out.add(sb.toString());
            }
            return out;
        }
    }

    /** Ähnlicher Name (Groß-/Kleinschreibung oder höchstens 2 Tippfehler), sonst null. */
    private static String similar(String name, Iterable<String> candidates) {
        String best = null;
        int bestD = Integer.MAX_VALUE;
        for (String c : candidates) {
            if (c.equals(name)) continue;
            int d = c.equalsIgnoreCase(name) ? 0 : distance(c.toLowerCase(), name.toLowerCase());
            int limit = name.length() <= 3 ? 1 : 2;
            if (d <= limit && d < bestD) { best = c; bestD = d; }
        }
        return best;
    }

    private static int distance(String a, String b) {
        int[] prev = new int[b.length() + 1], cur = new int[b.length() + 1];
        for (int j = 0; j <= b.length(); j++) prev[j] = j;
        for (int i = 1; i <= a.length(); i++) {
            cur[0] = i;
            for (int j = 1; j <= b.length(); j++) {
                cur[j] = Math.min(Math.min(cur[j - 1] + 1, prev[j] + 1), prev[j - 1] + (a.charAt(i - 1) == b.charAt(j - 1) ? 0 : 1));
            }
            int[] t = prev; prev = cur; cur = t;
        }
        return prev[b.length()];
    }

    private static String simple(String type) {
        return type.replace("java.lang.", "").replace("java.util.", "");
    }

    private static boolean isNumber(String t) {
        return List.of("int", "double", "long", "float", "short", "byte").contains(t);
    }

    private static String capitalize(String s) {
        return s.isEmpty() ? s : Character.toUpperCase(s.charAt(0)) + s.substring(1);
    }
}
