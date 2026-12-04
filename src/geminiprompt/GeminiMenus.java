package geminiprompt;

import bluej.extensions2.BPackage;
import bluej.extensions2.BProject;
import bluej.extensions2.MenuGenerator;
import javafx.scene.control.Menu;
import javafx.scene.control.MenuItem;

import java.io.File;

/**
 * Offizieller Rückfallweg, falls der Gemini-Knopf in der Editor-Leiste (inoffiziell) einmal fehlt:
 * Werkzeuge → Gemini-Hilfe → Hilfestufen. BlueJ ruft das bei jedem Öffnen auf (JavaFX-Thread).
 */
final class GeminiMenus extends MenuGenerator {

    private final GeminiPromptExtension ext;

    GeminiMenus(GeminiPromptExtension ext) { this.ext = ext; }

    @Override
    public MenuItem getToolsMenuItem(BPackage pkg) {
        Menu menu = new Menu("Gemini-Hilfe");
        BProject project = null;
        try {
            project = pkg == null ? null : pkg.getProject();
        } catch (Exception ignored) {
            // kein Projekt
        }
        if (project == null) {
            menu.setDisable(true);
            return menu;
        }
        BProject p = project;
        File dir = UiHooks.dirOf(p);
        menu.getItems().addAll(ext.actions().helpItems(dir, () -> ext.actions().contextForProject(p)));
        return menu;
    }
}
