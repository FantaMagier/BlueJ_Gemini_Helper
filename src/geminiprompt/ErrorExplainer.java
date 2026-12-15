package geminiprompt;

import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Offline-Erklärungen der häufigsten javac-Fehlermeldungen – ohne KI und ohne Internet.
 * Erkennt englische und deutsche Meldungen (javac folgt der Systemsprache); deutsche werden notfalls über
 * {@link JavacTranslator} ins Englische übersetzt und dann erkannt.
 */
final class ErrorExplainer {

    private record Rule(Pattern pattern, String category, String explanation) {}

    private static Rule r(String regex, String category, String explanation) {
        return new Rule(Pattern.compile(regex, Pattern.CASE_INSENSITIVE | Pattern.DOTALL), category, explanation);
    }

    private static final List<Rule> RULES = List.of(
            r("';' expected|';' erwartet", "Semikolon fehlt",
                    "Am Ende einer Anweisung fehlt ein Semikolon ;. Schau in die angegebene Zeile – oft fehlt es aber "
                    + "am Ende der Zeile DAVOR, weil Java erst in der nächsten Zeile merkt, dass etwas fehlt."),
            r("cannot find symbol|Symbol nicht gefunden", "Unbekannter Name",
                    "Java kennt einen Namen nicht (Variable, Methode oder Klasse). Häufige Ursachen: Tippfehler, "
                    + "falsche Groß-/Kleinschreibung (string statt String), Variable wurde nie deklariert oder "
                    + "ist in diesem Block nicht sichtbar, oder eine Klasse wurde nicht importiert."),
            r("void cannot be converted|void.*not allowed here|void.*hier nicht zulässig", "void-Methode als Wert",
                    "Eine Methode ohne Rückgabewert (void) wird benutzt, als ob sie etwas liefern würde."),
            r("incompatible types|inkompatible Typen", "Typen passen nicht",
                    "Du weist einen Wert einem Typ zu, der nicht passt – z. B. einen String an eine int-Variable oder "
                    + "eine Kommazahl (double) an int. Prüfe, welchen Typ die Variable hat und welchen der Ausdruck liefert."),
            r("missing return statement|Rückgabeanweisung fehlt", "return fehlt",
                    "Die Methode verspricht im Kopf einen Rückgabewert (z. B. int), aber nicht jeder Weg durch die "
                    + "Methode endet mit return. Achte besonders auf if/else: Auch der else-Fall braucht ein return."),
            r("reached end of file while parsing|Dateiende erreicht", "Klammer fehlt",
                    "Java ist am Dateiende angekommen, aber eine geschweifte Klammer } wurde nie geschlossen. "
                    + "Zähle die { und }. BlueJs farbige Bereiche helfen beim Finden."),
            r("class, interface, enum, or record expected|class, interface.*erwartet|unnamed classes are a preview|implicitly declared class",
                    "Code außerhalb der Klasse",
                    "Hier steht Code außerhalb der Klasse – meist ist vorher eine } zu viel, die die Klasse zu früh beendet."),
            r("'\\)'( or '[^']+')? expected|'\\)'( oder '[^']+')? erwartet", "Klammer ) fehlt",
                    "Eine runde Klammer wurde geöffnet, aber nicht geschlossen – z. B. bei einem Methodenaufruf oder einer Bedingung."),
            r("illegal start of expression|Ungültiger Ausdrucksbeginn", "Ungültiger Ausdruck",
                    "An dieser Stelle erwartet Java etwas anderes. Oft fehlt eine Klammer davor, oder eine Methode "
                    + "wurde innerhalb einer anderen Methode geschrieben."),
            r("not a statement|keine Anweisung", "Keine Anweisung",
                    "Diese Zeile tut nichts Sinnvolles, z. B. nur 'x + 1;' oder ein Vergleich ohne if. "
                    + "Meintest du eine Zuweisung wie x = x + 1;?"),
            r("might not have been initialized|nicht initialisiert", "Variable ohne Wert",
                    "Eine lokale Variable wird benutzt, bevor sie sicher einen Wert bekommen hat. Gib ihr bei der "
                    + "Deklaration einen Startwert, z. B. int summe = 0;"),
            r("already defined|bereits.*definiert", "Doppelter Name",
                    "Der Name wurde in diesem Bereich schon einmal deklariert. Benenne eine der beiden Variablen/Methoden um "
                    + "oder lass den Typ beim zweiten Mal weg (Zuweisung statt neuer Deklaration)."),
            r("non-static (method|variable).*static context|nicht-statische.*statischen Kontext", "static-Problem",
                    "Aus einer static-Methode (z. B. main) heraus kannst du nicht direkt auf Objekt-Methoden oder "
                    + "-Attribute zugreifen. Erzeuge zuerst ein Objekt mit new und rufe die Methode darauf auf."),
            r("constructor .* cannot be applied|Konstruktor .* kann nicht", "Falscher Konstruktoraufruf",
                    "Bei new … stimmen die Parameter nicht mit einem Konstruktor der Klasse überein."),
            r("cannot be applied to|kann nicht auf.*angewendet werden|method .* in class .* cannot be applied",
                    "Falsche Parameter",
                    "Die Methode wird mit falschen Parametern aufgerufen: falsche Anzahl, falsche Reihenfolge oder falsche Typen. "
                    + "Vergleiche den Aufruf mit dem Methodenkopf."),
            r("unreachable statement|nicht erreichbare Anweisung", "Toter Code",
                    "Diese Zeile kann nie ausgeführt werden – meist steht sie direkt nach einem return oder break."),
            r("possible lossy conversion|möglicher Verlust", "Genauigkeitsverlust",
                    "Du speicherst z. B. einen double in einem int. Dabei gingen Nachkommastellen verloren. "
                    + "Entweder den Typ der Variable ändern oder bewusst casten: (int) wert."),
            r("unclosed string literal|nicht geschlossenes String-Literal", "Anführungszeichen fehlt",
                    "Ein Text in \"…\" wurde nicht geschlossen. Jeder String braucht ein Anführungszeichen am Anfang und am Ende."),
            r("bad operand types|Ungültige Operandentypen", "Falscher Operator",
                    "Der Operator passt nicht zu den Typen, z. B. Strings mit == oder < vergleichen, oder boolean + int. "
                    + "Strings vergleicht man mit .equals(...)."),
            r("is not abstract and does not override|ist nicht abstrakt und überschreibt", "Methode fehlt",
                    "Die Klasse erbt von einer abstrakten Klasse oder implementiert ein Interface, hat aber nicht alle "
                    + "geforderten Methoden. Ergänze die fehlende Methode mit genau passendem Methodenkopf."),
            r("unreported exception|nicht gemeldete Ausnahme", "Exception nicht behandelt",
                    "Hier kann eine geprüfte Exception auftreten. Umgib den Aufruf mit try/catch oder ergänze "
                    + "'throws …' im Methodenkopf."),
            r("has private access|private Zugriff", "Privates Element",
                    "Das Attribut oder die Methode ist private und von außen nicht sichtbar. Nutze eine öffentliche "
                    + "Methode (z. B. einen Getter) der Klasse."),
            r("<identifier> expected|<Bezeichner> erwartet", "Name erwartet",
                    "Java erwartet hier einen Namen. Häufig: Anweisung steht direkt in der Klasse statt in einer Methode, "
                    + "oder bei einer Deklaration fehlt der Variablenname."),
            r("'?else'? without '?if'?|\"?else\"? ohne \"?if", "else ohne if",
                    "Vor dem else steht kein passendes if – oft wegen eines Semikolons direkt nach if(...); "
                    + "oder einer fehlenden geschweiften Klammer."),
            r("array required|Array erforderlich", "Kein Array",
                    "Du benutzt [ ] auf etwas, das kein Array ist. Bei ArrayList heißt es liste.get(i)."),
            r("int cannot be dereferenced|kann nicht dereferenziert werden", "Methode auf primitivem Typ",
                    "Auf einfachen Typen wie int, double oder boolean kann man keine Methoden mit Punkt aufrufen.")
    );

    private ErrorExplainer() {}

    /** Kategorie (kurz) oder "Sonstiger Fehler". */
    static String category(String message) {
        Rule r = find(message);
        return r == null ? "Sonstiger Fehler" : r.category();
    }

    /** Erklärung oder null, wenn die Meldung unbekannt ist. */
    static String explain(String message) {
        Rule r = find(message);
        return r == null ? null : r.category() + ": " + r.explanation();
    }

    /** Gibt es zu dieser Meldung eine deutsche Fassung oder Erklärung (= Hilfestufe „Auf Deutsch“)? */
    static boolean hasGermanStage(String message) {
        return german(message) != null || explain(message) != null;
    }

    /** Englische Originalmeldung von javac (bei deutschem BlueJ übersetzt); unbekannte Meldungen unverändert. */
    static String english(String message) {
        String en = JavacTranslator.toEnglish(message);
        return en != null ? en : message == null ? "" : message.strip();
    }

    /** Deutsche Fassung der Meldung oder null, wenn es keine gibt. */
    static String german(String message) {
        if (JavacTranslator.toEnglish(message) != null) return message.strip(); // ist schon deutsch
        return JavacTranslator.toGerman(message);
    }

    private static Rule find(String message) {
        if (message == null) return null;
        // Zuerst das englische Original (exakte Rückübersetzung): Die deutschen Muster oben treffen javacs
        // deutsche Texte nicht immer (z. B. „Dateiende beim Parsen erreicht“).
        Rule r = match(JavacTranslator.toEnglish(message));
        return r != null ? r : match(message);
    }

    private static Rule match(String message) {
        if (message == null) return null;
        for (Rule r : RULES) {
            Matcher m = r.pattern().matcher(message);
            if (m.find()) return r;
        }
        return null;
    }
}
