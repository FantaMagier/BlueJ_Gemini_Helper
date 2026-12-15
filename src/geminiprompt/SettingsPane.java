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

/** Seite unter BlueJ → Einstellungen → Erweiterungen. JavaFX-Thread. */
final class SettingsPane implements PreferenceGenerator {

    private final Settings settings;
    private final TemplateStore templates;
    private final VBox root = new VBox(10);
    private final TextField url = new TextField();
    private final CheckBox openBrowser = new CheckBox("Nach dem Kopieren die Webseite automatisch öffnen");
    private final CheckBox ladder = new CheckBox("Hilfe-Treppe: nächste Stufe erst nach Rückkehr aus Gemini freischalten");
    private final Spinner<Integer> ladderWait = new Spinner<>(0, 1800, 0, 15);
    private final Spinner<Integer> maxChars = new Spinner<>(10_000, 5_000_000, 300_000, 10_000);
    private final CheckBox injectUi = new CheckBox("Gemini-Knopf in der Editor-Leiste");
    private final CheckBox errorMarker = new CheckBox("„✦ Hilfe“-Knopf an der Fehlerzeile");
    private final Label status = new Label();

    SettingsPane(GeminiPromptExtension ext) {
        this.settings = ext.settings();
        this.templates = ext.templates();

        for (Spinner<Integer> s : java.util.List.of(ladderWait, maxChars)) {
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
        g.addRow(0, new Label("Webseite:"), urlRow);
        g.addRow(1, new Label("Max. Zeichen beim Kopieren:"), maxChars);
        g.addRow(2, new Label("Zusätzliche Wartezeit zwischen Stufen (s):"), ladderWait);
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
                status.setText("Standardvorlagen wiederhergestellt.");
            } catch (IOException ex) {
                status.setText("Fehler: " + ex.getMessage());
            }
        });

        root.setPadding(new Insets(10));
        root.getChildren().addAll(
                new Label("Gemini Prompt Engine " + GeminiPromptExtension.VERSION
                        + " – kopiert Projektcode und Fehler und öffnet Gemini (kein API-Schlüssel nötig)."),
                g, openBrowser, ladder,
                new Label("In BlueJs Oberfläche (inoffiziell – nach einem BlueJ-Update evtl. ohne Wirkung):"),
                injectUi, errorMarker,
                new Label("Vorlagen (*.prompt) liegen in: " + templates.dir()),
                new HBox(8, openDir, restore), status);
        // WICHTIG: BlueJ 6 ruft loadValues() beim Öffnen der Einstellungen NIE auf
        // (ExtensionPrefManager.beginEditing ist leer), sondern nur bei „Abbrechen“. Bei „OK“ ruft es aber
        // immer saveValues() auf – egal welcher Reiter offen war. Ohne diese Vorbelegung würde jedes OK
        // die leeren Felder speichern: alle Schalter aus, Webseite leer.
        loadValues();
    }

    @Override
    public Pane getWindow() { return root; }

    @Override
    public void loadValues() {
        url.setText(settings.chatUrl());
        openBrowser.setSelected(settings.openBrowser());
        ladder.setSelected(settings.ladder());
        ladderWait.getValueFactory().setValue(settings.ladderWaitSeconds());
        maxChars.getValueFactory().setValue(settings.maxChars());
        injectUi.setSelected(settings.injectUi());
        errorMarker.setSelected(settings.errorMarker());
        status.setText("");
    }

    @Override
    public void saveValues() {
        String u = url.getText() == null ? "" : url.getText().trim();
        settings.setChatUrl(u.isEmpty() ? Settings.DEFAULT_URL : u);
        settings.setOpenBrowser(openBrowser.isSelected());
        settings.setLadder(ladder.isSelected());
        if (ladderWait.getValue() != null) settings.setLadderWaitSeconds(ladderWait.getValue());
        if (maxChars.getValue() != null) settings.setMaxChars(maxChars.getValue());
        settings.setInjectUi(injectUi.isSelected());
        settings.setErrorMarker(errorMarker.isSelected());
        templates.reload();
    }
}
