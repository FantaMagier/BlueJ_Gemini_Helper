package geminiprompt;

import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.Node;
import javafx.scene.Scene;
import javafx.scene.control.Button;
import javafx.scene.control.TextArea;
import javafx.scene.input.Clipboard;
import javafx.scene.input.ClipboardContent;
import javafx.scene.layout.BorderPane;
import javafx.scene.layout.HBox;
import javafx.stage.Stage;
import javafx.stage.Window;

/** Einfaches Ergebnisfenster (Berichte, Erklärungen, Vorschauen). JavaFX-Thread. */
final class TextWindow {

    private TextWindow() {}

    static Stage show(Window owner, String title, String text, Node... extraButtons) {
        Stage st = new Stage();
        st.setTitle(title);
        if (owner != null) st.initOwner(owner);
        TextArea area = new TextArea(text);
        area.setEditable(false);
        area.setWrapText(true);
        area.setStyle("-fx-font-family: 'Menlo', 'Consolas', monospace; -fx-font-size: 12px;");

        Button copy = new Button("Kopieren");
        copy.setOnAction(e -> {
            ClipboardContent c = new ClipboardContent();
            c.putString(area.getText());
            Clipboard.getSystemClipboard().setContent(c);
        });
        Button close = new Button("Schließen");
        close.setCancelButton(true);
        close.setOnAction(e -> st.close());

        HBox buttons = new HBox(8);
        buttons.getChildren().addAll(extraButtons);
        buttons.getChildren().addAll(copy, close);
        buttons.setAlignment(Pos.CENTER_RIGHT);
        buttons.setPadding(new Insets(8, 0, 0, 0));

        BorderPane root = new BorderPane(area);
        root.setBottom(buttons);
        root.setPadding(new Insets(10));
        st.setScene(new Scene(root, 640, 480));
        st.show();
        return st;
    }
}
