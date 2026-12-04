package geminiprompt;

import bluej.extensions2.BClass;
import bluej.extensions2.BPackage;
import bluej.extensions2.editor.JavaEditor;
import bluej.extensions2.editor.TextLocation;
import javafx.scene.control.TextInputDialog;
import javafx.stage.Window;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;
import java.util.stream.Stream;

/**
 * Code-Bausteine (Snippets) und Klassenvorlagen als Dateien im Benutzerordner.
 * Erste Zeile "// title: …" = Menütext. In Klassenvorlagen wird $NAME$ durch den Klassennamen ersetzt.
 */
final class Library {

    record Item(String title, String body) {}

    private final Path snippetDir;
    private final Path classDir;

    Library(Path snippetDir, Path classDir) {
        this.snippetDir = snippetDir;
        this.classDir = classDir;
    }

    Path snippetDir() { return snippetDir; }

    Path classDir() { return classDir; }

    List<Item> snippets() { return read(snippetDir, SNIPPETS); }

    List<Item> classTemplates() { return read(classDir, CLASSES); }

    // -------------------------------------------------------------- Snippets

    /** Fügt einen Baustein an der Cursorposition ein, eingerückt wie die aktuelle Zeile. */
    static void insertSnippet(BClass bClass, Item item) throws Exception {
        JavaEditor ed = bClass.getJavaEditor();
        if (ed == null) throw new IllegalStateException("Kein Java-Editor (Stride-Klassen werden nicht unterstützt).");
        TextLocation caret = ed.getCaretLocation();
        TextLocation lineStart = new TextLocation(caret.getLine(), 0);
        String before = ed.getText(lineStart, caret);
        String indent = before.replaceAll("^(\\s*).*$", "$1");
        String text = item.body().replace("\n", "\n" + indent);
        TextLocation b = ed.getSelectionBegin();
        TextLocation e = ed.getSelectionEnd();
        if (b != null && e != null) ed.setText(b, e, text);
        else ed.setText(caret, caret, text);
        ed.showMessage("Baustein „" + item.title() + "“ eingefügt");
    }

    // -------------------------------------------------------- Klassenvorlagen

    /** Fragt nach dem Namen, schreibt die .java-Datei und meldet die Klasse bei BlueJ an. */
    static void newClassFromTemplate(BPackage pkg, Item item, Window owner) throws Exception {
        TextInputDialog d = new TextInputDialog();
        d.setTitle("Neue Klasse: " + item.title());
        d.setHeaderText("Name der neuen Klasse:");
        if (owner != null) d.initOwner(owner);
        Optional<String> name = d.showAndWait().map(String::strip);
        if (name.isEmpty() || name.get().isEmpty()) return;
        String n = name.get();
        if (!n.matches("[A-Za-z_][A-Za-z0-9_]*")) {
            Actions.info(owner, "„" + n + "“ ist kein gültiger Klassenname.");
            return;
        }
        if (Character.isLowerCase(n.charAt(0))) n = Character.toUpperCase(n.charAt(0)) + n.substring(1);
        File file = new File(pkg.getDir(), n + ".java");
        if (file.exists()) {
            Actions.info(owner, "Die Datei " + file.getName() + " gibt es schon.");
            return;
        }
        String pkgName = pkg.getName();
        String src = (pkgName == null || pkgName.isEmpty() ? "" : "package " + pkgName + ";\n\n")
                + item.body().replace("$NAME$", n) + "\n";
        Files.writeString(file.toPath(), src, StandardCharsets.UTF_8);
        BClass c = pkg.newClass(n); // verlangt, dass die Datei bereits existiert
        JavaEditor ed = c.getJavaEditor();
        if (ed != null) ed.setVisible(true);
    }

    // ----------------------------------------------------------------- Laden

    private static List<Item> read(Path dir, String[][] defaults) {
        try {
            if (!Files.isDirectory(dir)) {
                Files.createDirectories(dir);
                for (String[] d : defaults) Files.writeString(dir.resolve(d[0]), d[1], StandardCharsets.UTF_8);
            }
        } catch (IOException e) {
            System.err.println("[Gemini Prompt Engine] " + dir + ": " + e);
        }
        List<Item> out = new ArrayList<>();
        try (Stream<Path> files = Files.list(dir)) {
            for (Path f : files.filter(p -> p.toString().endsWith(".txt") || p.toString().endsWith(".java"))
                    .sorted(Comparator.comparing(p -> p.getFileName().toString())).toList()) {
                String text = Files.readString(f, StandardCharsets.UTF_8).replace("\r", "");
                String title = f.getFileName().toString().replaceFirst("\\.(txt|java)$", "").replaceFirst("^\\d+[-_ ]*", "");
                if (text.startsWith("// title:")) {
                    int nl = text.indexOf('\n');
                    title = text.substring(9, nl < 0 ? text.length() : nl).strip();
                    text = nl < 0 ? "" : text.substring(nl + 1);
                }
                out.add(new Item(title, text.stripTrailing()));
            }
        } catch (IOException e) {
            System.err.println("[Gemini Prompt Engine] " + dir + ": " + e);
        }
        return out;
    }

    private static final String[][] SNIPPETS = {
            {"10-for.txt", "// title: for-Schleife (zählen)\nfor (int i = 0; i < 10; i++)\n{\n    \n}"},
            {"20-while.txt", "// title: while-Schleife\nwhile (bedingung)\n{\n    \n}"},
            {"30-if-else.txt", "// title: if / else\nif (bedingung)\n{\n    \n}\nelse\n{\n    \n}"},
            {"40-for-each.txt", "// title: for-each über Liste\nfor (Typ element : liste)\n{\n    \n}"},
            {"50-array.txt", "// title: Array durchlaufen\nfor (int i = 0; i < feld.length; i++)\n{\n    System.out.println(feld[i]);\n}"},
            {"60-arraylist.txt", "// title: ArrayList anlegen\njava.util.ArrayList<String> liste = new java.util.ArrayList<>();"},
            {"70-methode.txt", "// title: Methode mit Rückgabe\n/**\n * Beschreibung\n * @param wert Beschreibung\n * @return Beschreibung\n */\npublic int methode(int wert)\n{\n    return wert;\n}"},
            {"80-switch.txt", "// title: switch\nswitch (wert)\n{\n    case 1:\n        break;\n    default:\n        break;\n}"},
            {"90-try.txt", "// title: try / catch\ntry\n{\n    \n}\ncatch (Exception e)\n{\n    System.out.println(\"Fehler: \" + e.getMessage());\n}"},
            {"95-ausgabe.txt", "// title: Ausgabe (println)\nSystem.out.println(\"\");"},
    };

    private static final String[][] CLASSES = {
            {"10-leer.java", """
                    // title: Leere Klasse mit Kommentar
                    /**
                     * Beschreibe hier die Klasse $NAME$.
                     *
                     * @author (dein Name)
                     * @version (Datum)
                     */
                    public class $NAME$
                    {
                        /**
                         * Konstruktor für Objekte der Klasse $NAME$
                         */
                        public $NAME$()
                        {
                        }
                    }"""},
            {"20-main.java", """
                    // title: Klasse mit main-Methode
                    /**
                     * Startklasse $NAME$.
                     */
                    public class $NAME$
                    {
                        public static void main(String[] args)
                        {
                            System.out.println("Hallo Welt!");
                        }
                    }"""},
            {"30-daten.java", """
                    // title: Datenklasse (Attribute + Konstruktor)
                    /**
                     * Die Klasse $NAME$ speichert …
                     */
                    public class $NAME$
                    {
                        private String name;
                        private int wert;

                        public $NAME$(String name, int wert)
                        {
                            this.name = name;
                            this.wert = wert;
                        }

                        public String getName()
                        {
                            return name;
                        }

                        public int getWert()
                        {
                            return wert;
                        }
                    }"""},
            {"40-liste.java", """
                    // title: Verwaltungsklasse mit ArrayList
                    import java.util.ArrayList;

                    /**
                     * $NAME$ verwaltet eine Liste von Einträgen.
                     */
                    public class $NAME$
                    {
                        private ArrayList<String> eintraege;

                        public $NAME$()
                        {
                            eintraege = new ArrayList<>();
                        }

                        public void hinzufuegen(String eintrag)
                        {
                            eintraege.add(eintrag);
                        }

                        public int anzahl()
                        {
                            return eintraege.size();
                        }
                    }"""},
    };
}
