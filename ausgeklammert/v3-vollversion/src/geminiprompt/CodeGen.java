package geminiprompt;

import bluej.extensions2.BClass;
import bluej.extensions2.BMethod;
import bluej.extensions2.editor.JavaEditor;
import bluej.extensions2.editor.TextLocation;
import javafx.scene.control.Alert;
import javafx.scene.control.ButtonType;
import javafx.scene.control.TextArea;
import javafx.stage.Window;

import java.lang.reflect.Field;
import java.lang.reflect.Modifier;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * Code-Generator: Konstruktor, Getter/Setter, toString, equals/hashCode aus den Attributen.
 * Die Attribute kommen per Reflection aus der übersetzten Klasse – die Klasse muss also übersetzt sein.
 * Der Code wird vor der letzten schließenden Klammer der Klasse eingefügt. JavaFX-Thread.
 */
final class CodeGen {

    enum Kind {
        CONSTRUCTOR("Konstruktor mit allen Attributen"),
        GETTERS_SETTERS("Getter und Setter"),
        TO_STRING("toString()"),
        EQUALS_HASHCODE("equals() und hashCode()");

        final String label;

        Kind(String label) { this.label = label; }
    }

    private CodeGen() {}

    static void generate(BClass bClass, Kind kind, Window owner) throws Exception {
        if (!bClass.isCompiled()) {
            Actions.info(owner, "Bitte die Klasse " + bClass.getName() + " zuerst übersetzen –\n"
                    + "der Generator liest die Attribute aus der übersetzten Klasse.");
            return;
        }
        Class<?> cls = bClass.getJavaClass();
        List<Field> fields = new ArrayList<>();
        for (Field f : cls.getDeclaredFields()) {
            if (!Modifier.isStatic(f.getModifiers()) && !f.isSynthetic()) fields.add(f);
        }
        if (fields.isEmpty()) {
            Actions.info(owner, "Die Klasse " + bClass.getName() + " hat keine (nicht-statischen) Attribute.");
            return;
        }
        Set<String> existing = new HashSet<>();
        for (BMethod m : bClass.getDeclaredMethods()) existing.add(m.getName() + "/" + m.getParameterTypes().length);

        String code = switch (kind) {
            case CONSTRUCTOR -> constructor(cls.getSimpleName(), fields);
            case GETTERS_SETTERS -> gettersSetters(fields, existing);
            case TO_STRING -> existing.contains("toString/0") ? "" : toStringCode(cls.getSimpleName(), fields);
            case EQUALS_HASHCODE -> existing.contains("equals/1") ? "" : equalsHash(cls.getSimpleName(), fields);
        };
        if (code.isBlank()) {
            Actions.info(owner, "Es gibt nichts zu erzeugen – die Methoden existieren schon.");
            return;
        }
        if (!confirm(owner, kind.label + " einfügen in " + bClass.getName() + "?", code)) return;
        insertBeforeLastBrace(bClass, code);
    }

    /** Fügt Text vor der letzten '}' der Datei ein (Ende der Klasse). */
    static void insertBeforeLastBrace(BClass bClass, String code) throws Exception {
        JavaEditor ed = bClass.getJavaEditor();
        if (ed == null) throw new IllegalStateException("Kein Java-Editor (Stride-Klassen werden nicht unterstützt).");
        String all = ed.getText(ed.getTextLocationFromOffset(0), ed.getTextLocationFromOffset(ed.getTextLength()));
        int brace = all.lastIndexOf('}');
        if (brace < 0) throw new IllegalStateException("Ende der Klasse nicht gefunden.");
        TextLocation at = ed.getTextLocationFromOffset(brace);
        ed.setText(at, at, "\n" + code + "\n");
        ed.setVisible(true);
        ed.setCaretLocation(ed.getTextLocationFromOffset(brace + 1));
        ed.showMessage("Code eingefügt (Rückgängig: ⌘/Strg+Z)");
    }

    // ------------------------------------------------------------------ Code

    private static String constructor(String cls, List<Field> fields) {
        StringBuilder params = new StringBuilder();
        StringBuilder body = new StringBuilder();
        StringBuilder doc = new StringBuilder("    /**\n     * Erzeugt ein Objekt der Klasse " + cls + ".\n");
        for (Field f : fields) {
            if (params.length() > 0) params.append(", ");
            params.append(type(f)).append(' ').append(f.getName());
            body.append("        this.").append(f.getName()).append(" = ").append(f.getName()).append(";\n");
            doc.append("     * @param ").append(f.getName()).append(" Startwert für ").append(f.getName()).append('\n');
        }
        doc.append("     */\n");
        return doc + "    public " + cls + "(" + params + ")\n    {\n" + body + "    }\n";
    }

    private static String gettersSetters(List<Field> fields, Set<String> existing) {
        StringBuilder sb = new StringBuilder();
        for (Field f : fields) {
            String n = f.getName();
            String cap = Character.toUpperCase(n.charAt(0)) + n.substring(1);
            String t = type(f);
            String getter = (f.getType() == boolean.class ? "is" : "get") + cap;
            if (!existing.contains(getter + "/0")) {
                sb.append("    /**\n     * @return ").append(n).append("\n     */\n")
                        .append("    public ").append(t).append(' ').append(getter).append("()\n    {\n")
                        .append("        return ").append(n).append(";\n    }\n\n");
            }
            if (!Modifier.isFinal(f.getModifiers()) && !existing.contains("set" + cap + "/1")) {
                sb.append("    /**\n     * @param ").append(n).append(" neuer Wert für ").append(n).append("\n     */\n")
                        .append("    public void set").append(cap).append('(').append(t).append(' ').append(n).append(")\n    {\n")
                        .append("        this.").append(n).append(" = ").append(n).append(";\n    }\n\n");
            }
        }
        return sb.toString().stripTrailing() + (sb.length() > 0 ? "\n" : "");
    }

    private static String toStringCode(String cls, List<Field> fields) {
        StringBuilder sb = new StringBuilder("    @Override\n    public String toString()\n    {\n        return \"")
                .append(cls).append("[");
        for (int i = 0; i < fields.size(); i++) {
            String n = fields.get(i).getName();
            sb.append(i == 0 ? "" : ", ").append(n).append("=\" + ").append(n).append(" + \"");
        }
        return sb.append("]\";\n    }\n").toString();
    }

    private static String equalsHash(String cls, List<Field> fields) {
        StringBuilder eq = new StringBuilder();
        StringBuilder names = new StringBuilder();
        for (Field f : fields) {
            String n = f.getName();
            if (eq.length() > 0) eq.append("\n            && ");
            eq.append(f.getType().isPrimitive() ? n + " == other." + n : "java.util.Objects.equals(" + n + ", other." + n + ")");
            if (names.length() > 0) names.append(", ");
            names.append(n);
        }
        return "    @Override\n    public boolean equals(Object o)\n    {\n"
                + "        if (this == o) return true;\n"
                + "        if (!(o instanceof " + cls + ")) return false;\n"
                + "        " + cls + " other = (" + cls + ") o;\n"
                + "        return " + eq + ";\n    }\n\n"
                + "    @Override\n    public int hashCode()\n    {\n"
                + "        return java.util.Objects.hash(" + names + ");\n    }\n";
    }

    /** java.util.ArrayList<java.lang.String> → ArrayList<String> */
    private static String type(Field f) {
        return f.getGenericType().getTypeName().replaceAll("\\b(?:[a-z_][a-z0-9_]*\\.)+(?=[A-Za-z_])", "")
                .replace('$', '.');
    }

    private static boolean confirm(Window owner, String header, String code) {
        Alert a = new Alert(Alert.AlertType.CONFIRMATION, null, ButtonType.OK, ButtonType.CANCEL);
        a.setHeaderText(header);
        TextArea ta = new TextArea(code);
        ta.setEditable(false);
        ta.setPrefRowCount(Math.min(20, code.split("\n").length + 1));
        ta.setStyle("-fx-font-family: 'Menlo', 'Consolas', monospace;");
        a.getDialogPane().setContent(ta);
        if (owner != null) a.initOwner(owner);
        return a.showAndWait().orElse(ButtonType.CANCEL) == ButtonType.OK;
    }
}
