package geminiprompt;

import java.nio.file.Path;
import java.util.Arrays;
import java.util.Locale;

/**
 * Eine Prompt-Vorlage aus dem Vorlagen-Ordner (Lehrkräfte können sie frei anpassen).
 *
 * Dateiformat (*.prompt, UTF-8):
 * <pre>
 * # title: Hilfe: wenig (nur ein Tipp)
 * # scope: project        (project | class | selection)
 * # button: Wenig Hilfe   (optional: erscheint als Button im Fenster "Fehlerhilfe")
 * # input: Deine Frage    (optional: fragt vorher nach {{INPUT}})
 * # level: 1              (optional: Hilfestufe 1–3 für die Hilfe-Treppe)
 * ---
 * Prompt-Text mit Platzhaltern …
 * </pre>
 */
record PromptTemplate(String title, Scope scope, String button, String inputLabel, int level, String body, Path file) {

    enum Scope {
        /** Ganzes Projekt: Werkzeuge-Menü, Klassenmenü, Editor-Menü und Fehlerhilfe. */
        PROJECT,
        /** Eine Klasse: Klassen-Kontextmenü und Editor-Kontextmenü. */
        CLASS,
        /** Markierter Text im Editor: nur Editor-Kontextmenü. */
        SELECTION;

        static Scope parse(String s) {
            if (s == null) return PROJECT;
            return switch (s.trim().toLowerCase(Locale.ROOT)) {
                case "class", "klasse" -> CLASS;
                case "selection", "auswahl" -> SELECTION;
                default -> PROJECT;
            };
        }
    }

    boolean needsInput() { return body.contains("{{INPUT}}"); }

    boolean isButton() { return button != null && !button.isBlank(); }

    /**
     * Ältere Vorlagen (vor Version 2) haben keine "# level:"-Zeile. Dann die Stufe aus dem
     * Button-Text bzw. Dateinamen ableiten, damit die Hilfe-Treppe trotzdem greift.
     */
    private static int guessLevel(String button, Path file) {
        String s = ((button == null ? "" : button) + " " + file.getFileName()).toLowerCase(Locale.ROOT);
        if (s.contains("wenig")) return 1;
        if (s.contains("mittel")) return 2;
        if (s.contains("viel")) return 3;
        return 0;
    }

    static PromptTemplate parse(String text, Path file) {
        String title = null, scope = null, button = null, input = null;
        int level = -1;
        String[] lines = text.replace("\r", "").split("\n", -1);
        int i = 0;
        boolean hasHeader = false;
        for (; i < lines.length; i++) {
            String line = lines[i];
            if (line.trim().equals("---")) { hasHeader = true; i++; break; }
            if (!line.startsWith("#")) break;
            String kv = line.substring(1).trim();
            int colon = kv.indexOf(':');
            if (colon < 0) continue;
            String key = kv.substring(0, colon).trim().toLowerCase(Locale.ROOT);
            String val = kv.substring(colon + 1).trim();
            switch (key) {
                case "title", "titel" -> title = val;
                case "scope", "bereich" -> scope = val;
                case "button" -> button = val;
                case "input", "eingabe" -> input = val;
                case "level", "stufe" -> {
                    try {
                        level = Math.max(0, Math.min(3, Integer.parseInt(val)));
                    } catch (NumberFormatException ignored) {
                        level = 0;
                    }
                }
                default -> { }
            }
        }
        if (level < 0) level = guessLevel(button, file);
        String body = hasHeader ? String.join("\n", Arrays.copyOfRange(lines, i, lines.length)).strip() : text.strip();
        if (title == null || title.isBlank()) {
            title = file.getFileName().toString().replaceFirst("\\.prompt$", "").replaceFirst("^\\d+[-_ ]*", "");
        }
        return new PromptTemplate(title, Scope.parse(scope), button, input == null ? "Eingabe" : input, level, body, file);
    }
}
