package geminiprompt;

import bluej.extensions2.BClass;
import bluej.extensions2.BProject;
import bluej.extensions2.editor.JavaEditor;
import javafx.animation.FadeTransition;
import javafx.animation.KeyFrame;
import javafx.animation.ParallelTransition;
import javafx.animation.ScaleTransition;
import javafx.animation.SequentialTransition;
import javafx.animation.Timeline;
import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.geometry.Rectangle2D;
import javafx.geometry.Side;
import javafx.scene.Cursor;
import javafx.scene.control.ContextMenu;
import javafx.scene.control.CustomMenuItem;
import javafx.scene.control.Label;
import javafx.scene.control.SeparatorMenuItem;
import javafx.scene.control.Tooltip;
import javafx.scene.layout.HBox;
import javafx.scene.layout.VBox;
import javafx.stage.Popup;
import javafx.stage.Stage;
import javafx.util.Duration;

import java.io.File;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Nr. 1: Ein kleiner „✦ Hilfe“-Knopf direkt hinter dem Code der Zeile mit dem (ersten) Compilerfehler –
 * in jedem Editorfenster, dessen ausgewählter Tab einen bekannten Fehler hat.
 *
 * Position über die OFFIZIELLE API {@code JavaEditor.getLocationFromScreenPos} (Zeile + Zeilenrechteck).
 * Laut BlueJ-Quellcode (FlowEditorPane.getLineBoundsOnScreen) arbeitet sie in Geräte-Pixeln, also
 * JavaFX-Koordinaten × renderScale (Retina = 2) – daher die Umrechnung. Das Textende der Zeile wird per
 * Intervallhalbierung gesucht (Spalte ≥ Zeilenlänge ⇒ rechts vom Text). Ein Timer führt die Position nach.
 */
final class ErrorMarker {

    /** Wo der Knopf zuletzt stand; textEndX wird nur neu gesucht, wenn sich Zeile/Lage geändert hat. */
    private record Placement(int line, double probeY, double minX, double minY, int length, double textEndX) {}

    private static final String STYLE = "-fx-background-color: linear-gradient(to right, #eef3ff, #f5edff); "
            + "-fx-background-radius: 999; -fx-border-color: #b7a2e8; -fx-border-radius: 999; -fx-border-width: 1; "
            + "-fx-padding: 1 9 1 7; -fx-effect: dropshadow(gaussian, rgba(80,60,140,0.25), 6, 0, 0, 1);";
    private static final String STYLE_HOVER = "-fx-background-color: linear-gradient(to right, #dfe8ff, #ecdfff); "
            + "-fx-background-radius: 999; -fx-border-color: #8c6bd6; -fx-border-radius: 999; -fx-border-width: 1; "
            + "-fx-padding: 1 9 1 7; -fx-effect: dropshadow(gaussian, rgba(80,60,140,0.4), 8, 0, 0, 1);";

    private final GeminiPromptExtension ext;
    private final Map<Stage, Popup> markers = new HashMap<>();
    private final Map<Stage, Placement> lastPlacement = new HashMap<>();
    /** Nach erfolgloser Suche (Zeile weggescrollt) erst später wieder komplett suchen – spart Rechenzeit. */
    private final Map<Stage, Long> nextFullScan = new HashMap<>();
    /** Für welchen Fehler der Knopf zuletzt "gewunken" hat (Puls nur bei neuem Fehler). */
    private final Map<Stage, String> announced = new HashMap<>();
    private Timeline timer;

    ErrorMarker(GeminiPromptExtension ext) { this.ext = ext; }

    void start() {
        if (timer != null) return;
        timer = new Timeline(new KeyFrame(Duration.millis(350), e -> update()));
        timer.setCycleCount(Timeline.INDEFINITE);
        timer.play();
    }

    void stop() {
        if (timer != null) timer.stop();
        markers.values().forEach(Popup::hide);
    }

    private void update() {
        List<Stage> stages = ext.settings().errorMarker() ? EditorWindows.editorStages() : List.of();
        markers.keySet().removeIf(st -> {
            if (!stages.contains(st)) {
                markers.get(st).hide();
                lastPlacement.remove(st);
                nextFullScan.remove(st);
                announced.remove(st);
                return true;
            }
            return false;
        });
        for (Stage st : stages) {
            try {
                placeFor(st);
            } catch (RuntimeException | LinkageError ex) {
                hide(st);
            }
        }
    }

    private void placeFor(Stage st) {
        if (!st.isShowing() || st.isIconified()) {
            hide(st);
            return;
        }
        BClass c = EditorWindows.findClass(ext.bluej(), EditorWindows.selectedTitle(st), EditorWindows.projectHint(st));
        if (c == null) {
            hide(st);
            return;
        }
        List<ErrorTracker.CompileMessage> errs;
        JavaEditor ed;
        try {
            errs = ext.errors().messagesFor(c.getJavaFile()).stream().filter(m -> !m.warning()).toList();
            ed = c.getJavaEditorIfOpen();
        } catch (Exception e) {
            hide(st);
            return;
        }
        if (errs.isEmpty() || ed == null || ed.getScreenBounds() == null) { // null = Tab nicht ausgewählt
            hide(st);
            return;
        }
        ErrorTracker.CompileMessage err = errs.get(0);
        int target = err.line() - 1; // TextLocation zählt ab 0
        if (target < 0 || target >= ed.getLineCount()) {
            hide(st);
            return;
        }
        Placement pl = findLine(st, ed, target);
        if (pl == null) { // Zeile gerade nicht sichtbar (weggescrollt)
            hide(st);
            return;
        }

        Popup p = markers.computeIfAbsent(st, s -> createPopup());
        HBox pill = (HBox) p.getContent().get(0);
        pill.setUserData(new Target(c, err, errs.size()));
        String tipKey = err.line() + ":" + err.message() + ":" + errs.size();
        if (!tipKey.equals(pill.getProperties().get("tipKey"))) { // nicht bei jedem Timer-Tick neu
            pill.getProperties().put("tipKey", tipKey);
            if (pill.getProperties().get("tip") instanceof Tooltip old) Tooltip.uninstall(pill, old);
            Tooltip tip = tooltipFor(err, errs.size());
            pill.getProperties().put("tip", tip);
            Tooltip.install(pill, tip);
        }

        pill.applyCss();
        double w = pill.prefWidth(-1);
        double h = pill.prefHeight(-1);
        Rectangle2D line = currentLineRect(st, ed, pl);
        if (line == null) {
            hide(st);
            return;
        }
        double maxX = line.getMaxX() - w - 22; // Platz für die Scrollleiste
        double x = Math.max(line.getMinX() + 4, Math.min(pl.textEndX() + 14, maxX));
        double y = line.getMinY() + (line.getHeight() - h) / 2;

        if (!p.isShowing()) {
            p.show(st, x, y);
            String key = err.file() + ":" + err.line() + ":" + err.message();
            boolean isNew = !key.equals(announced.put(st, key));
            appear(pill, isNew);
        } else if (Math.abs(p.getX() - x) > 0.5 || Math.abs(p.getY() - y) > 0.5) {
            p.setX(x);
            p.setY(y);
        }
    }

    // ------------------------------------------------------------------ Position

    /** Sucht die Zeile auf dem Bildschirm und das Ende ihres Textes; null, wenn nicht sichtbar. */
    private Placement findLine(Stage st, JavaEditor ed, int targetLine) {
        double sx = scaleX(st), sy = scaleY(st);
        double probeX = st.getX() + st.getWidth() / 2;
        int length = visibleLength(ed, targetLine);

        Placement last = lastPlacement.get(st);
        if (last != null && last.line() == targetLine) {
            Rectangle2D r = probe(ed, probeX, last.probeY(), targetLine, sx, sy);
            if (r != null) {
                if (Math.abs(r.getMinY() - last.minY()) < 0.5 && Math.abs(r.getMinX() - last.minX()) < 0.5
                        && last.length() == length) {
                    return last; // nichts bewegt
                }
                return remember(st, ed, targetLine, last.probeY(), r, length, sx, sy);
            }
        }
        long now = System.currentTimeMillis();
        if (now < nextFullScan.getOrDefault(st, 0L)) return null;
        double step = Math.max(4, ed.getFontSizeInPixels() / sy * 0.6);
        for (double y = st.getY() + 30; y < st.getY() + st.getHeight() - 10; y += step) {
            Rectangle2D r = probe(ed, probeX, y, targetLine, sx, sy);
            if (r != null) return remember(st, ed, targetLine, y, r, length, sx, sy);
        }
        lastPlacement.remove(st);
        nextFullScan.put(st, now + 1000);
        return null;
    }

    /**
     * Länge der Zeile ohne Zeilenumbruch und Leerzeichen am Ende. (getLineLength zählt den Umbruch mit –
     * dann würde die Spalte hinter dem Text nie erreicht und der Knopf landete am rechten Rand.)
     */
    private static int visibleLength(JavaEditor ed, int line) {
        try {
            int end = line + 1 < ed.getLineCount()
                    ? ed.getOffsetFromTextLocation(new bluej.extensions2.editor.TextLocation(line + 1, 0))
                    : ed.getTextLength();
            String s = ed.getText(new bluej.extensions2.editor.TextLocation(line, 0), ed.getTextLocationFromOffset(end));
            return s.stripTrailing().length();
        } catch (RuntimeException e) {
            return ed.getLineLength(line);
        }
    }

    private Placement remember(Stage st, JavaEditor ed, int line, double probeY, Rectangle2D r, int length,
                               double sx, double sy) {
        double end = textEnd(ed, line, r, probeY, length, sx, sy);
        Placement p = new Placement(line, probeY, r.getMinX(), r.getMinY(), length, end);
        lastPlacement.put(st, p);
        return p;
    }

    /**
     * X-Koordinate, an der der Text der Zeile endet: kleinstes x, dessen Spalte ≥ Zeilenlänge ist.
     * Intervallhalbierung, ca. 12 Abfragen – nur wenn sich die Zeile verändert hat.
     */
    private static double textEnd(JavaEditor ed, int line, Rectangle2D r, double probeY, int length,
                                  double sx, double sy) {
        double lo = r.getMinX(), hi = r.getMaxX();
        if (length <= 0) return lo + 40;
        for (int i = 0; i < 14 && hi - lo > 1; i++) {
            double mid = (lo + hi) / 2;
            if (pastEnd(ed, mid, probeY, line, length, sx, sy)) hi = mid;
            else lo = mid;
        }
        return hi;
    }

    private static boolean pastEnd(JavaEditor ed, double fxX, double fxY, int line, int length, double sx, double sy) {
        try {
            JavaEditor.LocationDetails d = ed.getLocationFromScreenPos((int) Math.round(fxX * sx), (int) Math.round(fxY * sy));
            if (d == null || d.getTextLocation() == null) return true;
            if (d.getTextLocation().getLine() != line) return true;
            return d.getTextLocation().getColumn() >= length;
        } catch (RuntimeException e) {
            return true;
        }
    }

    private Rectangle2D currentLineRect(Stage st, JavaEditor ed, Placement pl) {
        return probe(ed, st.getX() + st.getWidth() / 2, pl.probeY(), pl.line(), scaleX(st), scaleY(st));
    }

    /** Zeilenrechteck in JavaFX-Koordinaten, wenn an (x, y) die gesuchte Zeile liegt. */
    private static Rectangle2D probe(JavaEditor ed, double fxX, double fxY, int targetLine, double sx, double sy) {
        JavaEditor.LocationDetails d;
        try {
            d = ed.getLocationFromScreenPos((int) Math.round(fxX * sx), (int) Math.round(fxY * sy));
        } catch (RuntimeException e) {
            return null;
        }
        if (d == null || d.getTextLocation() == null || d.getTextLocation().getLine() != targetLine) return null;
        Rectangle2D r = d.getLineBoundsOnScreen();
        if (r == null) return null;
        return new Rectangle2D(r.getMinX() / sx, r.getMinY() / sy, r.getWidth() / sx, r.getHeight() / sy);
    }

    private static double scaleX(Stage st) { return st.getRenderScaleX() <= 0 ? 1 : st.getRenderScaleX(); }

    private static double scaleY(Stage st) { return st.getRenderScaleY() <= 0 ? 1 : st.getRenderScaleY(); }

    // ------------------------------------------------------------------ Aussehen

    private record Target(BClass bClass, ErrorTracker.CompileMessage error, int count) {}

    private Popup createPopup() {
        Popup p = new Popup();
        p.setAutoFix(false);
        p.setAutoHide(false);

        Label text = new Label("Hilfe");
        text.setStyle("-fx-text-fill: #3f2f86; -fx-font-size: 12px; -fx-font-weight: bold;");
        HBox pill = new HBox(5, Icons.sparkle(12), text);
        pill.setAlignment(Pos.CENTER);
        pill.setStyle(STYLE);
        pill.setCursor(Cursor.HAND);
        pill.setOnMouseEntered(e -> pill.setStyle(STYLE_HOVER));
        pill.setOnMouseExited(e -> pill.setStyle(STYLE));
        pill.setOnMouseClicked(e -> {
            if (pill.getUserData() instanceof Target t) showMenu(pill, t);
        });
        p.getContent().add(pill);
        return p;
    }

    private static Tooltip tooltipFor(ErrorTracker.CompileMessage err, int count) {
        String cat = ErrorExplainer.category(err.message());
        Tooltip t = new Tooltip("Zeile " + err.line() + ": " + cat
                + (count > 1 ? "  (" + count + " Fehler in dieser Klasse)" : "")
                + "\nKlicken für Erklärung und Hilfe mit Gemini");
        t.setShowDelay(Duration.millis(250));
        return t;
    }

    /** Sanftes Einblenden; bei einem neuen Fehler zusätzlich kurz "winken". */
    private static void appear(HBox pill, boolean pulse) {
        pill.setOpacity(0);
        pill.setScaleX(0.8);
        pill.setScaleY(0.8);
        FadeTransition fade = new FadeTransition(Duration.millis(180), pill);
        fade.setToValue(1);
        ScaleTransition grow = new ScaleTransition(Duration.millis(180), pill);
        grow.setToX(1);
        grow.setToY(1);
        ParallelTransition in = new ParallelTransition(fade, grow);
        if (!pulse) {
            in.play();
            return;
        }
        ScaleTransition up = new ScaleTransition(Duration.millis(160), pill);
        up.setToX(1.15);
        up.setToY(1.15);
        ScaleTransition down = new ScaleTransition(Duration.millis(160), pill);
        down.setToX(1);
        down.setToY(1);
        SequentialTransition all = new SequentialTransition(in, up, down);
        all.play();
    }

    /** Klick: Karte mit Fehler + Kurzerklärung, darunter die (freigeschalteten) Hilfestufen. */
    private void showMenu(HBox pill, Target t) {
        BProject proj = UiHooks.projectOf(t.bClass());
        File dir = UiHooks.dirOf(proj);
        ErrorTracker.CompileMessage err = t.error();

        Label head = new Label("Zeile " + err.line() + " · " + ErrorExplainer.category(err.message()));
        head.setStyle("-fx-font-weight: bold; -fx-font-size: 13px; -fx-text-fill: #222;");
        Label msg = new Label(err.message());
        msg.setWrapText(true);
        msg.setPrefWidth(360);
        msg.setMinHeight(javafx.scene.layout.Region.USE_PREF_SIZE); // sonst kürzt das Menü auf eine Zeile
        msg.setStyle("-fx-font-family: monospace; -fx-font-size: 11px; -fx-text-fill: #a03030;");
        VBox card = new VBox(4, head, msg);
        String ex = ErrorExplainer.explain(err.message());
        if (ex != null) {
            String shortEx = ex.length() > 260 ? ex.substring(0, ex.lastIndexOf(' ', 257)) + " …" : ex;
            Label exl = new Label("💡 " + shortEx);
            exl.setWrapText(true);
            exl.setPrefWidth(360);
            exl.setMinHeight(javafx.scene.layout.Region.USE_PREF_SIZE);
            exl.setStyle("-fx-font-size: 12px; -fx-text-fill: #333;");
            card.getChildren().add(exl);
        }
        if (t.count() > 1) {
            Label more = new Label("+ " + (t.count() - 1) + " weitere Fehler in dieser Klasse");
            more.setStyle("-fx-font-size: 11px; -fx-text-fill: #777;");
            card.getChildren().add(more);
        }
        card.setPrefWidth(360);
        card.setMaxWidth(360);
        card.setPadding(new Insets(4, 2, 6, 2));
        CustomMenuItem header = new CustomMenuItem(card, false);
        header.getStyleClass().add("gemini-error-card");

        ContextMenu menu = new ContextMenu();
        menu.getItems().addAll(header, new SeparatorMenuItem());
        menu.getItems().addAll(ext.actions().helpItems(dir, () -> ext.actions().contextForClass(t.bClass())));
        menu.show(pill, Side.BOTTOM, 0, 4);
    }

    private void hide(Stage st) {
        Popup p = markers.get(st);
        if (p != null && p.isShowing()) p.hide();
    }
}
