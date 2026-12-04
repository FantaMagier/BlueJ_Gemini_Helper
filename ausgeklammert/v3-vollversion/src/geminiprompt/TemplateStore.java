package geminiprompt;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.stream.Stream;

/**
 * Lädt Prompt-Vorlagen aus dem Benutzer-Vorlagenordner. Beim ersten Start werden die
 * Standard-Vorlagen angelegt; danach gehören die Dateien dem Benutzer (bzw. der Lehrkraft).
 */
final class TemplateStore {

    /** Unterordner im BlueJ-Projekt, in dem Lehrkräfte aufgabenspezifische Vorlagen mitliefern. */
    static final String PROJECT_DIR_NAME = "gemini-prompts";

    private final Path dir;
    private volatile List<PromptTemplate> cache;

    TemplateStore(Path dir) { this.dir = dir; }

    Path dir() { return dir; }

    /** Nur die Vorlagen des Benutzers. */
    List<PromptTemplate> all() {
        List<PromptTemplate> c = cache;
        if (c == null) {
            c = load();
            cache = c;
        }
        return c;
    }

    /**
     * Benutzer-Vorlagen plus Vorlagen aus {@code <Projekt>/gemini-prompts/}. Eine Projektvorlage
     * mit gleichem Dateinamen ersetzt die Benutzer-Vorlage (Lehrkraft-Modus).
     */
    List<PromptTemplate> all(File projectDir) {
        if (projectDir == null) return all();
        Path pd = projectDir.toPath().resolve(PROJECT_DIR_NAME);
        if (!Files.isDirectory(pd)) return all();
        Map<String, PromptTemplate> byName = new TreeMap<>();
        for (PromptTemplate t : all()) byName.put(t.file().getFileName().toString(), t);
        for (PromptTemplate t : readDir(pd)) byName.put(t.file().getFileName().toString(), t);
        return List.copyOf(byName.values());
    }

    List<PromptTemplate> byScope(PromptTemplate.Scope scope, File projectDir) {
        return all(projectDir).stream().filter(t -> t.scope() == scope).toList();
    }

    List<PromptTemplate> buttons(File projectDir) {
        return all(projectDir).stream().filter(PromptTemplate::isButton).toList();
    }

    void reload() { cache = null; }

    /** Schreibt die Standardvorlagen neu (überschreibt gleichnamige Dateien). */
    void restoreDefaults() throws IOException {
        Files.createDirectories(dir);
        for (String[] t : DEFAULTS) Files.writeString(dir.resolve(t[0]), t[1], StandardCharsets.UTF_8);
        reload();
    }

    private List<PromptTemplate> load() {
        try {
            if (!Files.isDirectory(dir)) restoreDefaults();
            else upgradeOldDefaults();
        } catch (IOException e) {
            System.err.println("[Gemini Prompt Engine] Vorlagenordner nicht anlegbar: " + e);
        }
        return readDir(dir);
    }

    /**
     * Standardvorlagen aus Version 1 kannten noch keine Hilfestufen ("# level:"). Solche Dateien werden
     * durch die aktuelle Fassung ersetzt; die alte Datei bleibt als *.prompt.alt daneben liegen.
     */
    private void upgradeOldDefaults() throws IOException {
        for (String[] t : DEFAULTS) {
            if (!t[1].contains("# level:")) continue;
            Path f = dir.resolve(t[0]);
            if (!Files.isRegularFile(f)) continue;
            String old = Files.readString(f, StandardCharsets.UTF_8);
            if (old.contains("# level:") || old.contains("# stufe:")) continue;
            Files.writeString(dir.resolve(t[0] + ".alt"), old, StandardCharsets.UTF_8);
            Files.writeString(f, t[1], StandardCharsets.UTF_8);
        }
    }

    private static List<PromptTemplate> readDir(Path d) {
        List<PromptTemplate> result = new ArrayList<>();
        try (Stream<Path> files = Files.list(d)) {
            for (Path f : files.filter(p -> p.toString().endsWith(".prompt"))
                    .sorted(Comparator.comparing(p -> p.getFileName().toString()))
                    .toList()) {
                try {
                    result.add(PromptTemplate.parse(Files.readString(f, StandardCharsets.UTF_8), f));
                } catch (IOException | RuntimeException e) {
                    System.err.println("[Gemini Prompt Engine] Vorlage nicht lesbar: " + f + ": " + e);
                }
            }
        } catch (IOException e) {
            System.err.println("[Gemini Prompt Engine] Vorlagenordner nicht lesbar: " + e);
        }
        return List.copyOf(result);
    }

    // Die drei Hilfestufen sind didaktisch gestaffelt: Stufe 1 lässt die Schülerin/den Schüler
    // selbst denken, Stufe 2 erklärt die Ursache, erst Stufe 3 zeigt eine Lösung.
    private static final String[][] DEFAULTS = {
            {"10-hilfe-wenig.prompt", """
                    # title: Hilfe: wenig (nur ein Denkanstoß)
                    # scope: project
                    # button: Wenig Hilfe
                    # level: 1
                    ---
                    Du bist ein geduldiger Informatik-Tutor für Schülerinnen und Schüler, die mit BlueJ Java lernen.
                    Ich möchte so viel wie möglich SELBST herausfinden. Gib mir deshalb NUR WENIG HILFE:

                    - Verrate KEINE Lösung und schreibe KEINEN korrigierten Code.
                    - Nenne höchstens, in welcher Klasse und ungefähr in welcher Zeile ich suchen sollte.
                    - Gib mir einen einzigen kurzen Denkanstoß oder eine Rückfrage, die mich auf die Spur bringt.
                    - Antworte auf Deutsch, in höchstens 4 Sätzen.

                    {{FOCUS}}

                    Aufgabenstellung (aus der Projektbeschreibung):
                    {{TASK}}

                    Compilermeldungen aus BlueJ:
                    {{ERRORS}}

                    Hier ist der komplette Quellcode meines BlueJ-Projekts "{{PROJECT_NAME}}":

                    {{PROJECT_SOURCES}}
                    """},
            {"20-hilfe-mittel.prompt", """
                    # title: Hilfe: mittel (Ursache erklären)
                    # scope: project
                    # button: Mittlere Hilfe
                    # level: 2
                    ---
                    Du bist ein geduldiger Informatik-Tutor für Schülerinnen und Schüler, die mit BlueJ Java lernen.
                    Gib mir MITTLERE HILFE:

                    - Erkläre in einfachen Worten, was die Fehlermeldung bedeutet und WARUM der Fehler auftritt.
                    - Zeige mir die betroffene Stelle (Klasse und Zeile).
                    - Beschreibe in Worten, was ich ändern muss – aber schreibe NICHT die fertige Lösung hin.
                      Ein kleines allgemeines Beispiel, das NICHT aus meinem Code stammt, ist erlaubt.
                    - Antworte auf Deutsch.

                    {{FOCUS}}

                    Aufgabenstellung (aus der Projektbeschreibung):
                    {{TASK}}

                    Compilermeldungen aus BlueJ:
                    {{ERRORS}}

                    Hier ist der komplette Quellcode meines BlueJ-Projekts "{{PROJECT_NAME}}":

                    {{PROJECT_SOURCES}}
                    """},
            {"30-hilfe-viel.prompt", """
                    # title: Hilfe: viel (Lösung mit Erklärung)
                    # scope: project
                    # button: Viel Hilfe
                    # level: 3
                    ---
                    Du bist ein geduldiger Informatik-Tutor für Schülerinnen und Schüler, die mit BlueJ Java lernen.
                    Gib mir VIEL HILFE:

                    - Erkläre jeden Fehler: was er bedeutet, warum er auftritt und wie man ihn künftig vermeidet.
                    - Zeige den korrigierten Code der betroffenen Methoden bzw. Klassen in ```java-Blöcken.
                    - Erkläre jede Änderung in einem Satz, damit ich sie verstehe und nicht nur abschreibe.
                    - Ändere nur, was für die Korrektur nötig ist.
                    - Antworte auf Deutsch.

                    {{FOCUS}}

                    Aufgabenstellung (aus der Projektbeschreibung):
                    {{TASK}}

                    Compilermeldungen aus BlueJ:
                    {{ERRORS}}

                    Hier ist der komplette Quellcode meines BlueJ-Projekts "{{PROJECT_NAME}}":

                    {{PROJECT_SOURCES}}
                    """},
            {"40-projekt-frage.prompt", """
                    # title: Eigene Frage zum Projekt …
                    # scope: project
                    # input: Deine Frage an Gemini
                    ---
                    Du bist ein geduldiger Informatik-Tutor für Schülerinnen und Schüler, die mit BlueJ Java lernen.
                    Beantworte meine Frage auf Deutsch. Gib Hinweise statt fertiger Lösungen, außer ich bitte ausdrücklich darum.

                    Meine Frage: {{INPUT}}

                    {{FOCUS}}

                    Aufgabenstellung (aus der Projektbeschreibung):
                    {{TASK}}

                    Compilermeldungen aus BlueJ:
                    {{ERRORS}}

                    Hier ist der komplette Quellcode meines BlueJ-Projekts "{{PROJECT_NAME}}":

                    {{PROJECT_SOURCES}}
                    """},
            {"50-klasse-erklaeren.prompt", """
                    # title: Klasse erklären
                    # scope: class
                    ---
                    Erkläre mir als Java-Anfänger/in die folgende Klasse "{{CLASS_NAME}}" auf Deutsch:
                    Wozu dient sie, welche Attribute, Konstruktoren und Methoden hat sie? Jeweils 1–2 Sätze.

                    {{SOURCE}}
                    """},
            {"60-auswahl-erklaeren.prompt", """
                    # title: Markierten Code erklären
                    # scope: selection
                    ---
                    Erkläre mir als Java-Anfänger/in diesen Ausschnitt aus der Klasse "{{CLASS_NAME}}" Zeile für Zeile auf Deutsch:

                    ```java
                    {{SELECTION}}
                    ```
                    """},
    };
}
