package geminiprompt;

import javafx.animation.FadeTransition;
import javafx.animation.PauseTransition;
import javafx.animation.SequentialTransition;
import javafx.geometry.Insets;
import javafx.scene.control.Label;
import javafx.scene.layout.VBox;
import javafx.stage.Popup;
import javafx.stage.Stage;
import javafx.stage.Window;
import javafx.util.Duration;

import java.util.List;

/** Kleine Einblendung ("Toast") unten im gerade aktiven BlueJ-Fenster. JavaFX-Thread. */
final class Notifier {

    private static Popup current;

    private Notifier() {}

    /** Einfache Meldung. */
    static void show(GeminiPromptExtension ext, String text) {
        Label l = new Label(text);
        l.setWrapText(true);
        l.setStyle("-fx-text-fill: white; -fx-font-size: 13px;");
        VBox box = new VBox(l);
        present(ext, box, Duration.seconds(4));
    }

    /** Toast nach dem Kopieren: was genau in der Zwischenablage liegt. */
    static void copied(GeminiPromptExtension ext, String what, String details, int chars, String hint) {
        Label title = new Label("📋 Kopiert: " + what);
        title.setStyle("-fx-text-fill: white; -fx-font-size: 14px; -fx-font-weight: bold;");
        String info = (details == null || details.isBlank() ? "" : details + " · ")
                + String.format("%,d Zeichen", chars);
        Label detail = new Label(info);
        detail.setWrapText(true);
        detail.setStyle("-fx-text-fill: #dfe6ff; -fx-font-size: 12px;");
        Label next = new Label(hint);
        next.setWrapText(true);
        next.setStyle("-fx-text-fill: #9fd0ff; -fx-font-size: 12px;");
        VBox box = new VBox(3, title, detail, next);
        present(ext, box, Duration.seconds(5));
    }

    private static void present(GeminiPromptExtension ext, VBox box, Duration visible) {
        Window w = activeWindow(ext);
        if (w == null) return;
        if (current != null) current.hide();

        box.setPadding(new Insets(10, 16, 10, 16));
        box.setMaxWidth(560);
        box.setStyle("-fx-background-color: rgba(28,32,48,0.94); -fx-background-radius: 10; "
                + "-fx-border-color: #4c8bf5; -fx-border-radius: 10; -fx-border-width: 1.5; "
                + "-fx-effect: dropshadow(gaussian, rgba(0,0,0,0.35), 12, 0, 0, 3);");
        box.setMouseTransparent(false);

        Popup p = new Popup();
        p.getContent().add(box);
        p.setAutoFix(true);
        box.setOnMouseClicked(e -> p.hide());
        current = p;

        // Erst messen, dann mittig unten im Fenster platzieren.
        box.applyCss();
        double width = Math.min(560, box.prefWidth(-1));
        box.setPrefWidth(width);
        double height = box.prefHeight(width);
        p.show(w, w.getX() + (w.getWidth() - width) / 2, w.getY() + w.getHeight() - height - 50);

        FadeTransition out = new FadeTransition(Duration.millis(400), box);
        out.setToValue(0);
        SequentialTransition t = new SequentialTransition(new PauseTransition(visible), out);
        t.setOnFinished(e -> {
            p.hide();
            if (current == p) current = null;
        });
        t.play();
    }

    /** Das fokussierte BlueJ-Fenster (z. B. der Editor), sonst BlueJs aktuelles Fenster. */
    private static Window activeWindow(GeminiPromptExtension ext) {
        for (Window w : Window.getWindows()) {
            if (w instanceof Stage && w.isShowing() && w.isFocused()) return w;
        }
        // BlueJ gerade nicht vorne: lieber im Editor anzeigen als im Hauptfenster.
        List<Stage> editors = EditorWindows.editorStages();
        return editors.isEmpty() ? ext.bluej().getCurrentWindow() : editors.get(0);
    }
}
