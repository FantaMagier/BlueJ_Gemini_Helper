package geminiprompt;

import bluej.extensions2.PreferenceGenerator;
import javafx.geometry.Insets;
import javafx.scene.control.Button;
import javafx.scene.control.CheckBox;
import javafx.scene.control.Label;
import javafx.scene.control.Spinner;
import javafx.scene.control.TextField;
import javafx.scene.layout.GridPane;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Pane;
import javafx.scene.layout.Priority;
import javafx.scene.layout.VBox;

import java.io.IOException;

/**
 * Seite unter BlueJ → Einstellungen → Erweiterungen.
 * BlueJ ruft loadValues() beim Öffnen und saveValues() bei OK auf (JavaFX-Thread).
 */
final class SettingsPane implements PreferenceGenerator {

    private final Settings settings;
    private final TemplateStore templates;
    private final VBox root = new VBox(10);
    private final TextField url = new TextField();
    private final CheckBox openBrowser = new CheckBox("Nach dem Kopieren die Webseite automatisch öffnen");
    private final CheckBox errorPopup = new CheckBox("Bei Compilerfehlern das Fenster „Fehlerhilfe“ anzeigen");
    private final CheckBox ladder = new CheckBox("Hilfe-Treppe: nächste Stufe erst nach Rückkehr aus Gemini freischalten");
    private final Spinner<Integer> ladderWait = new Spinner<>(0, 1800, 0, 15);
    private final CheckBox bar = new CheckBox("Schwebende Gemini-Leiste beim Start anzeigen");
    private final CheckBox backups = new CheckBox("Automatische Sicherung bei jedem Übersetzen");
    private final Spinner<Integer> maxBackups = new Spinner<>(1, 500, 30, 5);
    private final CheckBox stats = new CheckBox("Lernstatistik führen (nur lokal auf diesem Rechner)");
    private final Spinner<Integer> maxChars = new Spinner<>(10_000, 5_000_000, 300_000, 10_000);
    private final CheckBox injectUi = new CheckBox("Gemini-Buttons direkt in BlueJs Fenster einbauen (Hauptfenster, Editor-Leiste, Fehler-Popup)");
    private final CheckBox errorMarker = new CheckBox("„?“-Knopf neben der Fehlerzeile im Editor");
    private final CheckBox selectionPopup = new CheckBox("Nach dem Markieren von Code „Gemini: erklären“ anbieten");
    private final CheckBox shortcuts = new CheckBox("Tastenkürzel im Editor (" + UiHooks.shortcutText() + "+1/2/3 = Hilfestufen, +E = Fehler erklären)");
    private final CheckBox statusHints = new CheckBox("Kurzerklärung des Fehlers in der Statuszeile des Editors");
    private final Label status = new Label();

    SettingsPane(GeminiPromptExtension ext) {
        this.settings = ext.settings();
        this.templates = ext.templates();

        for (Spinner<Integer> s : java.util.List.of(ladderWait, maxBackups, maxChars)) {
            s.setEditable(true);
            s.setPrefWidth(110);
        }
        Button resetUrl = new Button("Standard");
        resetUrl.setOnAction(e -> url.setText(Settings.DEFAULT_URL));
        HBox urlRow = new HBox(6, url, resetUrl);
        HBox.setHgrow(url, Priority.ALWAYS);

        GridPane g = new GridPane();
        g.setHgap(8);
        g.setVgap(8);
        int r = 0;
        g.addRow(r++, new Label("Webseite:"), urlRow);
        g.addRow(r++, new Label("Max. Zeichen beim Kopieren:"), maxChars);
        g.addRow(r++, new Label("Zusätzliche Wartezeit zwischen Stufen (s):"), ladderWait);
        g.addRow(r++, new Label("Anzahl Sicherungen je Projekt:"), maxBackups);
        GridPane.setHgrow(urlRow, Priority.ALWAYS);

        Button openDir = new Button("Vorlagenordner öffnen");
        openDir.setOnAction(e -> {
            templates.all();
            Handoff.openFolder(templates.dir().toString());
        });
        Button restore = new Button("Standardvorlagen wiederherstellen");
        restore.setOnAction(e -> {
            try {
                templates.restoreDefaults();
                status.setText("Standardvorlagen wiederhergestellt (eigene zusätzliche Dateien bleiben erhalten).");
            } catch (IOException ex) {
                status.setText("Fehler: " + ex.getMessage());
            }
        });

        root.setPadding(new Insets(10));
        root.getChildren().addAll(
                new Label("Gemini Prompt Engine " + GeminiPromptExtension.VERSION
                        + " – kein API-Schlüssel nötig: Prompts werden kopiert und Gemini im Browser geöffnet."),
                g, openBrowser, errorPopup, ladder, bar, backups, stats,
                new Label("In BlueJs Oberfläche (inoffiziell – nach einem BlueJ-Update evtl. ohne Wirkung):"),
                injectUi, errorMarker, selectionPopup, shortcuts, statusHints,
                new Label("Vorlagen (*.prompt) liegen in: " + templates.dir()),
                new HBox(8, openDir, restore), status);
    }

    @Override
    public Pane getWindow() { return root; }

    @Override
    public void loadValues() {
        url.setText(settings.chatUrl());
        openBrowser.setSelected(settings.openBrowser());
        errorPopup.setSelected(settings.errorPopup());
        ladder.setSelected(settings.ladder());
        ladderWait.getValueFactory().setValue(settings.ladderWaitSeconds());
        bar.setSelected(settings.barOnStartup());
        backups.setSelected(settings.backups());
        maxBackups.getValueFactory().setValue(settings.maxBackups());
        stats.setSelected(settings.stats());
        maxChars.getValueFactory().setValue(settings.maxChars());
        injectUi.setSelected(settings.injectUi());
        errorMarker.setSelected(settings.errorMarker());
        selectionPopup.setSelected(settings.selectionPopup());
        shortcuts.setSelected(settings.shortcuts());
        statusHints.setSelected(settings.statusHints());
        status.setText("");
    }

    @Override
    public void saveValues() {
        settings.setChatUrl(url.getText());
        settings.setOpenBrowser(openBrowser.isSelected());
        settings.setErrorPopup(errorPopup.isSelected());
        settings.setLadder(ladder.isSelected());
        if (ladderWait.getValue() != null) settings.setLadderWaitSeconds(ladderWait.getValue());
        settings.setBarOnStartup(bar.isSelected());
        settings.setBackups(backups.isSelected());
        if (maxBackups.getValue() != null) settings.setMaxBackups(maxBackups.getValue());
        settings.setStats(stats.isSelected());
        if (maxChars.getValue() != null) settings.setMaxChars(maxChars.getValue());
        settings.setInjectUi(injectUi.isSelected());
        settings.setErrorMarker(errorMarker.isSelected());
        settings.setSelectionPopup(selectionPopup.isSelected());
        settings.setShortcuts(shortcuts.isSelected());
        settings.setStatusHints(statusHints.isSelected());
        templates.reload();
    }
}
