package geminiprompt;

import javafx.scene.Node;
import javafx.scene.paint.Color;
import javafx.scene.paint.CycleMethod;
import javafx.scene.paint.LinearGradient;
import javafx.scene.paint.Stop;
import javafx.scene.shape.SVGPath;

/** Kleine Vektor-Icons (keine Bilddateien nötig). */
final class Icons {

    private Icons() {}

    /** Vierzackiger Funkel-Stern mit Blau-Violett-Verlauf, Größe in Pixeln. */
    static Node sparkle(double size) {
        SVGPath p = new SVGPath();
        p.setContent("M12 0 C12.6 6.4 17.6 11.4 24 12 C17.6 12.6 12.6 17.6 12 24 "
                + "C11.4 17.6 6.4 12.6 0 12 C6.4 11.4 11.4 6.4 12 0 Z");
        p.setFill(new LinearGradient(0, 1, 1, 0, true, CycleMethod.NO_CYCLE,
                new Stop(0, Color.web("#4285f4")), new Stop(0.55, Color.web("#9b72cb")), new Stop(1, Color.web("#d96570"))));
        double s = size / 24.0;
        p.setScaleX(s);
        p.setScaleY(s);
        // Skalierung ändert die Layoutgröße nicht – daher in eine feste Gruppe packen.
        javafx.scene.Group g = new javafx.scene.Group(p);
        javafx.scene.layout.StackPane box = new javafx.scene.layout.StackPane(g);
        box.setMinSize(size, size);
        box.setPrefSize(size, size);
        box.setMaxSize(size, size);
        return box;
    }
}
