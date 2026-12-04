package geminiprompt;

import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.Scene;
import javafx.scene.chart.BarChart;
import javafx.scene.chart.CategoryAxis;
import javafx.scene.chart.NumberAxis;
import javafx.scene.chart.XYChart;
import javafx.scene.control.Button;
import javafx.scene.control.ComboBox;
import javafx.scene.control.Label;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.VBox;
import javafx.stage.Stage;
import javafx.stage.Window;

import java.io.IOException;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.stream.Collectors;

/** Lernstatistik: Übersetzungen, häufigste Fehlerarten, genutzte Hilfestufen. JavaFX-Thread. */
final class StatsWindow {

    private static final String ALL = "Alle Projekte";

    private StatsWindow() {}

    static void show(GeminiPromptExtension ext, Window owner) {
        List<Stats.Entry> entries = ext.stats().read();
        Stage st = new Stage();
        st.setTitle("Lernstatistik (nur auf diesem Rechner)");
        if (owner != null) st.initOwner(owner);

        ComboBox<String> project = new ComboBox<>();
        project.getItems().add(ALL);
        project.getItems().addAll(new TreeSet<>(entries.stream().map(Stats.Entry::project).toList()));
        project.setValue(ALL);

        Label summary = new Label();
        BarChart<String, Number> errorsChart = chart("Häufigste Fehlerarten");
        BarChart<String, Number> helpChart = chart("Genutzte Hilfe");
        VBox.setVgrow(errorsChart, Priority.ALWAYS);

        Runnable refresh = () -> {
            String p = project.getValue();
            List<Stats.Entry> sel = entries.stream().filter(e -> ALL.equals(p) || e.project().equals(p)).toList();
            long ok = sel.stream().filter(e -> e.event() == Stats.Event.COMPILE_OK).count();
            long err = sel.stream().filter(e -> e.event() == Stats.Event.COMPILE_ERROR).count();
            long help = sel.stream().filter(e -> e.event() == Stats.Event.HELP).count();
            summary.setText("Übersetzungen ohne Fehler: " + ok + "   ·   mit Fehler: " + err
                    + (ok + err > 0 ? String.format("   (%.0f %% fehlerfrei)", 100.0 * ok / (ok + err)) : "")
                    + "   ·   Hilfe angefordert: " + help);
            fill(errorsChart, top(sel, Stats.Event.COMPILE_ERROR, 8));
            fill(helpChart, top(sel, Stats.Event.HELP, 6));
        };
        project.setOnAction(e -> refresh.run());
        refresh.run();

        Button clear = new Button("Statistik löschen");
        clear.setOnAction(e -> {
            try {
                ext.stats().clear();
                st.close();
            } catch (IOException ex) {
                summary.setText("Fehler: " + ex.getMessage());
            }
        });
        Button close = new Button("Schließen");
        close.setOnAction(e -> st.close());
        HBox top = new HBox(10, new Label("Projekt:"), project);
        top.setAlignment(Pos.CENTER_LEFT);
        HBox bottom = new HBox(10, clear, close);
        bottom.setAlignment(Pos.CENTER_RIGHT);

        VBox root = new VBox(10, top, summary, errorsChart, helpChart, bottom);
        root.setPadding(new Insets(12));
        if (entries.isEmpty()) root.getChildren().add(1, new Label("Noch keine Daten – übersetze ein Projekt in BlueJ."));
        st.setScene(new Scene(root, 720, 640));
        st.show();
    }

    private static Map<String, Long> top(List<Stats.Entry> sel, Stats.Event ev, int n) {
        Map<String, Long> counts = sel.stream().filter(e -> e.event() == ev)
                .collect(Collectors.groupingBy(Stats.Entry::detail, TreeMap::new, Collectors.counting()));
        return counts.entrySet().stream().sorted(Map.Entry.<String, Long>comparingByValue().reversed()).limit(n)
                .collect(Collectors.toMap(Map.Entry::getKey, Map.Entry::getValue, (a, b) -> a, LinkedHashMap::new));
    }

    private static BarChart<String, Number> chart(String title) {
        NumberAxis y = new NumberAxis();
        y.setMinorTickVisible(false);
        y.setTickUnit(1);
        BarChart<String, Number> c = new BarChart<>(new CategoryAxis(), y);
        c.setTitle(title);
        c.setLegendVisible(false);
        c.setAnimated(false);
        c.setPrefHeight(240);
        return c;
    }

    private static void fill(BarChart<String, Number> c, Map<String, Long> data) {
        XYChart.Series<String, Number> s = new XYChart.Series<>();
        data.forEach((k, v) -> s.getData().add(new XYChart.Data<>(k, v)));
        c.getData().setAll(List.of(s));
    }
}
