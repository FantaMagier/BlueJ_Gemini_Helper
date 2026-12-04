package geminiprompt;

import bluej.extensions2.BClass;
import bluej.extensions2.BObject;
import bluej.extensions2.BPackage;
import bluej.extensions2.BProject;
import bluej.extensions2.MenuGenerator;
import javafx.scene.control.CheckMenuItem;
import javafx.scene.control.Menu;
import javafx.scene.control.MenuItem;
import javafx.scene.control.SeparatorMenuItem;

import java.io.File;
import java.util.ArrayList;
import java.util.List;

/**
 * Hängt alle Funktionen in BlueJs Menüs ein. BlueJ ruft die get…MenuItem-Methoden bei jedem
 * Öffnen des Menüs auf dem JavaFX-Thread auf; MenuItems müssen jedes Mal neu erzeugt werden.
 *
 * <ul>
 *   <li>Werkzeuge → Gemini Prompt Engine: Projekt-Funktionen</li>
 *   <li>Rechtsklick auf Klasse → Gemini: Hilfe, Code erzeugen, Stil-Check</li>
 *   <li>Rechtsklick im Editor → Gemini: zusätzlich markierten Code und Bausteine</li>
 *   <li>Rechtsklick auf Objekt (Objektleiste) → Objekt anschaulich anzeigen</li>
 * </ul>
 */
final class GeminiMenus extends MenuGenerator {

    private final GeminiPromptExtension ext;

    GeminiMenus(GeminiPromptExtension ext) { this.ext = ext; }

    private Actions actions() { return ext.actions(); }

    // --------------------------------------------------------------- Werkzeuge

    @Override
    public MenuItem getToolsMenuItem(BPackage pkg) {
        Menu menu = new Menu("Gemini Prompt Engine");
        BProject project = projectOf(pkg);
        File dir = dirOf(project);
        Actions.ContextSupplier ctx = () -> PromptContext.forProject(require(project), ext.errors(), ext.settings().maxChars());

        CheckMenuItem bar = new CheckMenuItem("Schwebende Gemini-Leiste");
        bar.setSelected(ext.bar().isShowing());
        bar.setOnAction(e -> ext.bar().toggle());
        MenuItem helpTab = new MenuItem("Hilfe-Tab öffnen (im BlueJ-Fenster)");
        helpTab.setDisable(project == null);
        helpTab.setOnAction(e -> actions().run(() -> ext.helpServer().openTab(require(project))));
        menu.getItems().addAll(bar, helpTab, new SeparatorMenuItem());

        // Hilfe mit Gemini
        Menu help = new Menu("Hilfe mit Gemini");
        for (PromptTemplate t : ext.templates().byScope(PromptTemplate.Scope.PROJECT, dir)) {
            if (ext.ladder().shown(dir, t.level())) help.getItems().add(item(t, ctx, dir));
        }
        help.setDisable(project == null);
        MenuItem explain = new MenuItem("Fehler erklären (offline, ohne KI)");
        explain.setDisable(project == null);
        explain.setOnAction(e -> actions().run(() -> actions().explainErrorsOffline(require(project))));
        MenuItem copyAll = new MenuItem("Ganzes Projekt kopieren (Code + Fehler)");
        copyAll.setDisable(project == null);
        copyAll.setOnAction(e -> actions().run(() -> actions().copyProject(ctx.get())));
        MenuItem openGemini = new MenuItem("Gemini im Browser öffnen");
        openGemini.setOnAction(e -> Handoff.openUrl(ext.settings().chatUrl()));
        menu.getItems().addAll(help, explain, copyAll, openGemini, new SeparatorMenuItem());

        // Prüfen
        MenuItem check = new MenuItem("Aufgabe prüfen (Auto-Checker)");
        check.setDisable(project == null);
        check.setOnAction(e -> actions().run(() -> AutoChecker.run(ext, require(project), ext.bluej().getCurrentWindow())));
        MenuItem style = new MenuItem("Stil-Check (ganzes Projekt)");
        style.setDisable(project == null);
        style.setOnAction(e -> actions().run(() ->
                TextWindow.show(ext.bluej().getCurrentWindow(), "Stil-Check", StyleCheck.report(require(project)))));
        menu.getItems().addAll(check, style, new SeparatorMenuItem());

        // Neue Klasse aus Vorlage
        Menu newClass = new Menu("Neue Klasse aus Vorlage");
        newClass.setDisable(pkg == null);
        for (Library.Item it : ext.library().classTemplates()) {
            MenuItem mi = new MenuItem(it.title());
            mi.setOnAction(e -> actions().run(() -> Library.newClassFromTemplate(pkg, it, ext.bluej().getCurrentWindow())));
            newClass.getItems().add(mi);
        }
        menu.getItems().add(newClass);

        // Abgabe, Sicherungen, Statistik
        MenuItem export = new MenuItem("Abgabe exportieren (ZIP + HTML) …");
        export.setDisable(project == null);
        export.setOnAction(e -> actions().run(() -> Exporter.export(ext, require(project), ext.bluej().getCurrentWindow())));
        MenuItem backups = new MenuItem("Sicherungen dieses Projekts öffnen");
        backups.setDisable(project == null);
        backups.setOnAction(e -> actions().run(() -> {
            File d = ext.backup().dirFor(require(project).getDir(), project.getName()).toFile();
            if (!d.isDirectory()) {
                Actions.info(ext.bluej().getCurrentWindow(), "Noch keine Sicherung vorhanden – sie entsteht beim nächsten Übersetzen.");
                return;
            }
            Handoff.openFolder(d.getAbsolutePath());
        }));
        MenuItem statsItem = new MenuItem("Lernstatistik");
        statsItem.setOnAction(e -> StatsWindow.show(ext, ext.bluej().getCurrentWindow()));
        menu.getItems().addAll(export, backups, statsItem, new SeparatorMenuItem());

        // Verwaltung
        Menu folders = new Menu("Ordner öffnen");
        MenuItem tplDir = new MenuItem("Prompt-Vorlagen");
        tplDir.setOnAction(e -> {
            ext.templates().all();
            Handoff.openFolder(ext.templates().dir().toString());
        });
        MenuItem snipDir = new MenuItem("Code-Bausteine");
        snipDir.setOnAction(e -> {
            ext.library().snippets();
            Handoff.openFolder(ext.library().snippetDir().toString());
        });
        MenuItem clsDir = new MenuItem("Klassenvorlagen");
        clsDir.setOnAction(e -> {
            ext.library().classTemplates();
            Handoff.openFolder(ext.library().classDir().toString());
        });
        MenuItem teacher = new MenuItem("Lehrkraft-Ordner dieses Projekts (gemini-prompts)");
        teacher.setDisable(project == null);
        teacher.setOnAction(e -> actions().run(() -> openTeacherFolder(require(project))));
        folders.getItems().addAll(tplDir, snipDir, clsDir, teacher);
        MenuItem reload = new MenuItem("Vorlagen neu laden");
        reload.setOnAction(e -> {
            ext.templates().reload();
            Notifier.show(ext, ext.templates().all().size() + " Vorlagen geladen.");
        });
        menu.getItems().addAll(folders, reload);
        return menu;
    }

    // ------------------------------------------------------------------ Klasse

    @Override
    public MenuItem getClassMenuItem(BClass bClass) {
        Menu menu = classMenu(bClass, false);
        return menu.getItems().isEmpty() ? null : menu;
    }

    // ------------------------------------------------------------------ Editor

    @Override
    public List<MenuItem> getJavaEditorContextMenuItems(BClass bClass) {
        List<MenuItem> items = new ArrayList<>();
        Menu menu = classMenu(bClass, true);
        if (!menu.getItems().isEmpty()) items.add(menu);

        Menu snippets = new Menu("Code-Baustein einfügen");
        for (Library.Item it : ext.library().snippets()) {
            MenuItem mi = new MenuItem(it.title());
            mi.setOnAction(e -> actions().run(() -> Library.insertSnippet(bClass, it)));
            snippets.getItems().add(mi);
        }
        if (!snippets.getItems().isEmpty()) items.add(snippets);
        return items;
    }

    // ------------------------------------------------------------------ Objekt

    @Override
    public MenuItem getObjectMenuItem(BObject obj) {
        MenuItem mi = new MenuItem("Objekt anschaulich anzeigen");
        mi.setOnAction(e -> actions().run(() -> ObjectView.show(ext, obj, ext.bluej().getCurrentWindow())));
        return mi;
    }

    // ------------------------------------------------------------------ Helfer

    /** Gemeinsames Untermenü für Klassen- und Editor-Kontextmenü. */
    private Menu classMenu(BClass bClass, boolean inEditor) {
        Menu menu = new Menu("Gemini");
        File dir = null;
        try {
            dir = bClass.getPackage().getProject().getDir();
        } catch (Exception ignored) {
            // ohne Projektvorlagen
        }
        Actions.ContextSupplier forClass = () -> PromptContext.forClass(bClass, ext.errors(), ext.settings().maxChars());

        if (inEditor) {
            for (PromptTemplate t : ext.templates().byScope(PromptTemplate.Scope.SELECTION, dir)) menu.getItems().add(item(t, forClass));
            if (!menu.getItems().isEmpty()) menu.getItems().add(new SeparatorMenuItem());
        }
        // Projekt-Vorlagen (Hilfestufen) – mit Fokus auf diese Klasse und ihre Fehler.
        for (PromptTemplate t : ext.templates().byScope(PromptTemplate.Scope.PROJECT, dir)) {
            if (ext.ladder().shown(dir, t.level())) menu.getItems().add(item(t, forClass, dir));
        }
        List<PromptTemplate> classTemplates = ext.templates().byScope(PromptTemplate.Scope.CLASS, dir);
        if (!classTemplates.isEmpty()) {
            menu.getItems().add(new SeparatorMenuItem());
            for (PromptTemplate t : classTemplates) menu.getItems().add(item(t, forClass));
        }
        menu.getItems().add(new SeparatorMenuItem());

        Menu gen = new Menu("Code erzeugen");
        for (CodeGen.Kind k : CodeGen.Kind.values()) {
            MenuItem mi = new MenuItem(k.label);
            mi.setOnAction(e -> actions().run(() -> CodeGen.generate(bClass, k, ext.bluej().getCurrentWindow())));
            gen.getItems().add(mi);
        }
        MenuItem style = new MenuItem("Stil-Check");
        style.setOnAction(e -> actions().run(() -> {
            List<String> issues = StyleCheck.check(PromptContext.currentSource(bClass));
            TextWindow.show(ext.bluej().getCurrentWindow(), "Stil-Check – " + bClass.getName(),
                    issues.isEmpty() ? "Keine Hinweise – sauber! ✓" : String.join("\n", issues));
        }));
        MenuItem copyAll = new MenuItem("Ganzes Projekt kopieren (Code + Fehler)");
        copyAll.setOnAction(e -> actions().run(() -> actions().copyProject(forClass.get())));
        menu.getItems().addAll(gen, style, copyAll);
        return menu;
    }

    /** Wie {@link #item(PromptTemplate, Actions.ContextSupplier)}, aber gesperrte Hilfestufen mit 🔒. */
    private MenuItem item(PromptTemplate t, Actions.ContextSupplier ctx, File dir) {
        MenuItem mi = item(t, ctx);
        if (t.level() > 0 && ext.ladder().blockReason(dir, t.level()) != null) mi.setText("🔒 " + t.title());
        return mi;
    }

    private MenuItem item(PromptTemplate t, Actions.ContextSupplier ctx) {
        MenuItem mi = new MenuItem(t.title());
        mi.setOnAction(e -> actions().runTemplate(t, ctx));
        return mi;
    }

    /** Legt den Lehrkraft-Ordner mit Beispieldateien an (falls nötig) und öffnet ihn. */
    private static void openTeacherFolder(BProject project) throws Exception {
        File d = new File(project.getDir(), TemplateStore.PROJECT_DIR_NAME);
        if (!d.isDirectory() && d.mkdirs()) {
            java.nio.file.Files.writeString(new File(d, "LIESMICH.txt").toPath(), """
                    Lehrkraft-Modus der Gemini Prompt Engine
                    =========================================
                    Dateien in diesem Ordner gelten nur für dieses Projekt und werden mit dem Projekt weitergegeben:

                    aufgabe.txt      Aufgabenstellung – wird als {{TASK}} in die Hilfe-Prompts eingesetzt.
                    pruefungen.txt   Prüfungen für den Auto-Checker, eine pro Zeile, z. B.
                                         Rechner.addiere(2, 3) == 5
                                         new Konto(100).getStand() == 100
                    *.prompt         eigene Prompt-Vorlagen. Gleicher Dateiname wie eine Standardvorlage
                                     (z. B. 30-hilfe-viel.prompt) ersetzt diese – so lässt sich z. B.
                                     „Viel Hilfe“ für eine Klausurübung entschärfen.
                    """, java.nio.charset.StandardCharsets.UTF_8);
            java.nio.file.Files.writeString(new File(d, "aufgabe.txt").toPath(),
                    "Beschreibe hier die Aufgabe für die Schülerinnen und Schüler.\n", java.nio.charset.StandardCharsets.UTF_8);
            java.nio.file.Files.writeString(new File(d, AutoChecker.FILE_NAME).toPath(),
                    "# Eine Prüfung pro Zeile: Klasse.methode(argumente) == erwartet\n"
                            + "# Beispiel (Raute entfernen):\n# Rechner.addiere(2, 3) == 5\n",
                    java.nio.charset.StandardCharsets.UTF_8);
        }
        Handoff.openFolder(d.getAbsolutePath());
    }

    private static BProject projectOf(BPackage pkg) {
        try {
            return pkg == null ? null : pkg.getProject();
        } catch (Exception e) {
            return null;
        }
    }

    private static File dirOf(BProject p) {
        try {
            return p == null ? null : p.getDir();
        } catch (Exception e) {
            return null;
        }
    }

    private static BProject require(BProject p) {
        if (p == null) throw new IllegalStateException("Kein BlueJ-Projekt geöffnet.");
        return p;
    }
}
