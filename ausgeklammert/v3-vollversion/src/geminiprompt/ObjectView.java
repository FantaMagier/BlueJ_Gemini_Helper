package geminiprompt;

import bluej.extensions2.BArray;
import bluej.extensions2.BClass;
import bluej.extensions2.BField;
import bluej.extensions2.BObject;
import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.Scene;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.control.ScrollPane;
import javafx.scene.layout.GridPane;
import javafx.scene.layout.HBox;
import javafx.scene.layout.VBox;
import javafx.stage.Stage;
import javafx.stage.Window;

import java.lang.reflect.Modifier;

/**
 * Zeigt ein Objekt der Objektleiste anschaulich: Attribute als Tabelle, Arrays als Kästchenreihe
 * mit Index – wie an der Tafel. Plus Button "Gemini: Zustand erklären". JavaFX-Thread.
 */
final class ObjectView {

    private static final int MAX_ARRAY = 60;

    private ObjectView() {}

    static void show(GeminiPromptExtension ext, BObject obj, Window owner) throws Exception {
        BClass cls = obj.getBClass();
        StringBuilder plain = new StringBuilder();
        plain.append("Objekt ").append(obj.getInstanceName()).append(" der Klasse ").append(cls.getName()).append(":\n");

        GridPane grid = new GridPane();
        grid.setHgap(12);
        grid.setVgap(8);
        grid.addRow(0, bold("Attribut"), bold("Typ"), bold("Wert"));
        int row = 1;
        for (BField f : cls.getFields()) {
            if (Modifier.isStatic(f.getModifiers())) continue;
            Class<?> type = f.getType();
            Object value;
            try {
                value = f.getValue(obj);
            } catch (Exception e) {
                value = "(nicht lesbar)";
            }
            javafx.scene.Node valueNode;
            String valueText;
            if (type.isArray() && value instanceof BObject arr) {
                HBox boxes = new HBox(-1); // -1: Ränder der Kästchen überlappen
                StringBuilder at = new StringBuilder("[");
                int i = 0;
                for (; i < MAX_ARRAY; i++) {
                    Object v;
                    try {
                        v = BArray.getValue(arr, i);
                    } catch (Exception | Error end) {
                        break; // Ende des Arrays
                    }
                    boxes.getChildren().add(cell(i, show(v)));
                    at.append(i == 0 ? "" : ", ").append(show(v));
                }
                if (i == MAX_ARRAY) boxes.getChildren().add(new Label("  …"));
                if (i == 0) boxes.getChildren().add(new Label("(leeres Array)"));
                valueNode = boxes;
                valueText = at.append(i == MAX_ARRAY ? ", …]" : "]").toString();
            } else {
                valueText = show(value);
                valueNode = new Label(valueText);
            }
            grid.addRow(row++, new Label(f.getName()), new Label(type.getSimpleName()), valueNode);
            plain.append("- ").append(type.getSimpleName()).append(' ').append(f.getName()).append(" = ")
                    .append(valueText).append('\n');
        }
        if (row == 1) grid.add(new Label("(keine Attribute)"), 0, 1, 3, 1);

        Stage st = new Stage();
        st.setTitle("Objekt " + obj.getInstanceName() + " : " + cls.getName());
        if (owner != null) st.initOwner(owner);

        Button gemini = new Button("Gemini: Zustand erklären");
        gemini.setOnAction(e -> ext.actions().run(() -> {
            String prompt = "Du bist ein geduldiger Java-Tutor. Erkläre mir auf Deutsch, was der folgende Objektzustand "
                    + "bedeutet und wie er durch den Code zustande gekommen sein könnte. Weise auf auffällige Werte "
                    + "(z. B. null, 0, negative Zahlen) hin.\n\n" + plain
                    + "\nQuelltext der Klasse:\n```java\n" + PromptContext.currentSource(cls) + "\n```";
            Handoff.copyAndOpen(ext, prompt, "Objektzustand erklären", "Objekt " + obj.getInstanceName() + " : " + cls.getName());
        }));
        Button close = new Button("Schließen");
        close.setOnAction(e -> st.close());
        HBox buttons = new HBox(8, gemini, close);
        buttons.setAlignment(Pos.CENTER_RIGHT);

        VBox root = new VBox(12, new ScrollPane(grid), buttons);
        root.setPadding(new Insets(12));
        st.setScene(new Scene(root, 640, 400));
        st.show();
    }

    private static String show(Object v) {
        if (v == null) return "null";
        if (v instanceof String s) return "\"" + s + "\"";
        if (v instanceof Character c) return "'" + c + "'";
        if (v instanceof BObject b) return "→ Objekt " + b.getInstanceName();
        return String.valueOf(v);
    }

    private static Label bold(String s) {
        Label l = new Label(s);
        l.setStyle("-fx-font-weight: bold;");
        return l;
    }

    private static VBox cell(int index, String value) {
        Label v = new Label(value);
        v.setMinWidth(36);
        v.setAlignment(Pos.CENTER);
        v.setPadding(new Insets(4, 6, 4, 6));
        v.setStyle("-fx-border-color: #555; -fx-border-width: 1; -fx-font-family: 'Menlo', 'Consolas', monospace;");
        Label i = new Label(String.valueOf(index));
        i.setStyle("-fx-text-fill: #888; -fx-font-size: 10px;");
        VBox box = new VBox(2, v, i);
        box.setAlignment(Pos.CENTER);
        return box;
    }
}
