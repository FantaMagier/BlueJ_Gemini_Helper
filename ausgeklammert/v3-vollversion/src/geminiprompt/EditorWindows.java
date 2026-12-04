package geminiprompt;

import bluej.extensions2.BClass;
import bluej.extensions2.BPackage;
import bluej.extensions2.BProject;
import bluej.extensions2.BlueJ;
import javafx.scene.Node;
import javafx.scene.Parent;
import javafx.scene.control.Label;
import javafx.scene.control.Labeled;
import javafx.scene.control.Tab;
import javafx.scene.control.TabPane;
import javafx.stage.Stage;
import javafx.stage.Window;

import java.util.ArrayList;
import java.util.List;

/**
 * Findet BlueJs Editorfenster im JavaFX-Szenengraphen – INOFFIZIELL, nicht über die Extension-API.
 *
 * Grundlage ist BlueJs Quellcode (BlueJ 6.0.x, github.com/k-pet-group/BlueJ-Greenfoot):
 * <ul>
 *   <li>bluej.editor.stride.FXTabbedEditor: Stage mit einer TabPane; Fenstertitel = "Tabtitel - Projekt …"</li>
 *   <li>bluej.editor.stride.FlowFXTab: Tab-Text leer, Titel steht als Label in tab.getGraphic()</li>
 *   <li>bluej.editor.flow.FlowEditor: Tab-Inhalt; oben BorderPane ".flow-top-bar" mit TilePane ".flow-top-bar-buttons"</li>
 * </ul>
 * Ändert BlueJ diese Struktur, liefern die Methoden leere Ergebnisse – das Plugin fällt dann
 * auf die offiziellen Wege (Menüs, schwebende Leiste) zurück.
 */
final class EditorWindows {

    static final String TOOLBAR = ".flow-top-bar-buttons";

    private EditorWindows() {}

    /** Alle sichtbaren BlueJ-Java-Editorfenster. */
    static List<Stage> editorStages() {
        List<Stage> out = new ArrayList<>();
        for (Window w : List.copyOf(Window.getWindows())) {
            if (w instanceof Stage st && st.isShowing() && st.getScene() != null
                    && st.getScene().getRoot().lookup(TOOLBAR) != null) {
                out.add(st);
            }
        }
        return out;
    }

    static TabPane tabPane(Stage st) {
        if (st.getScene() == null) return null;
        Node n = st.getScene().getRoot().lookup(".tab-pane");
        return n instanceof TabPane tp ? tp : null;
    }

    /** Titel des ausgewählten Tabs (= Klassenname), sonst Teil des Fenstertitels vor " - ". */
    static String selectedTitle(Stage st) {
        TabPane tp = tabPane(st);
        if (tp != null && tp.getSelectionModel().getSelectedItem() != null) {
            String t = tabTitle(tp.getSelectionModel().getSelectedItem());
            if (t != null && !t.isBlank()) return t.strip();
        }
        String title = st.getTitle();
        if (title == null) return null;
        int i = title.indexOf(" - ");
        return (i > 0 ? title.substring(0, i) : title).strip();
    }

    /** Titel des Tabs, der den Knoten enthält. */
    static String titleOfTabContaining(Node node) {
        Stage st = node.getScene() != null && node.getScene().getWindow() instanceof Stage s ? s : null;
        if (st == null) return null;
        TabPane tp = tabPane(st);
        if (tp != null) {
            for (Tab t : tp.getTabs()) {
                if (t.getContent() != null && isAncestor(t.getContent(), node)) return tabTitle(t);
            }
        }
        return selectedTitle(st);
    }

    private static String tabTitle(Tab t) {
        if (t.getText() != null && !t.getText().isBlank()) return t.getText();
        Node g = t.getGraphic();
        if (g instanceof Labeled l) return l.getText();
        if (g instanceof Parent p) {
            for (Node n : p.lookupAll(".label")) if (n instanceof Label l && l.getText() != null) return l.getText();
        }
        return null;
    }

    private static boolean isAncestor(Node ancestor, Node node) {
        for (Node n = node; n != null; n = n.getParent()) if (n == ancestor) return true;
        return false;
    }

    /** Projektname aus dem Fenstertitel "Klasse - Projekt …" (für die Zuordnung bei gleichen Klassennamen). */
    static String projectHint(Stage st) {
        String title = st.getTitle();
        if (title == null) return null;
        int i = title.indexOf(" - ");
        return i > 0 ? title.substring(i + 3).strip() : null;
    }

    /** Sucht die BClass zu einem Tabtitel unter den offenen Projekten; bevorzugt geöffnete Editoren. */
    static BClass findClass(BlueJ bluej, String title, String projectHint) {
        if (title == null) return null;
        BClass fallback = null;
        try {
            for (BProject p : bluej.getOpenProjects()) {
                boolean projectMatches = projectHint != null && projectHint.startsWith(p.getName());
                for (BPackage pkg : p.getPackages()) {
                    for (BClass c : pkg.getClasses()) {
                        String n = c.getName();
                        if (!(n.equals(title) || n.endsWith("." + title) || title.endsWith("." + n))) continue;
                        boolean open = c.getJavaEditorIfOpen() != null;
                        if (open && projectMatches) return c;
                        if (fallback == null || open) fallback = c;
                    }
                }
            }
        } catch (Exception ignored) {
            // Projekt evtl. geschlossen
        }
        return fallback;
    }

    /** Editorfenster, in dem die Klasse gerade im ausgewählten Tab angezeigt wird. */
    static Stage stageShowing(BClass c) {
        for (Stage st : editorStages()) {
            String t = selectedTitle(st);
            if (t != null && (t.equals(c.getName()) || c.getName().endsWith("." + t))) return st;
        }
        return null;
    }
}
