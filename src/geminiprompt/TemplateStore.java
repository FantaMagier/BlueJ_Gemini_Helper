package geminiprompt;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Set;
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
     * Bringt Standardvorlagen im Benutzerordner auf den aktuellen Stand:
     * <ul>
     *   <li>Version 1 kannte noch keine Hilfestufen ("# level:"): ersetzen, alte Datei bleibt als *.prompt.alt.</li>
     *   <li>Unveränderte Standardvorlagen früherer Versionen (erkannt an der Prüfsumme): still ersetzen.</li>
     *   <li>Von der Lehrkraft angepasste Vorlagen bleiben unangetastet („Standardvorlagen wiederherstellen“
     *       holt die neuen Texte trotzdem).</li>
     * </ul>
     */
    private void upgradeOldDefaults() throws IOException {
        for (String[] t : DEFAULTS) {
            Path f = dir.resolve(t[0]);
            if (!Files.isRegularFile(f)) continue;
            String old = Files.readString(f, StandardCharsets.UTF_8);
            if (!old.contains("# level:") && !old.contains("# stufe:")) {
                Files.writeString(dir.resolve(t[0] + ".alt"), old, StandardCharsets.UTF_8);
                Files.writeString(f, t[1], StandardCharsets.UTF_8);
            } else if (OLD_DEFAULT_HASHES.getOrDefault(t[0], Set.of()).contains(sha256(old))) {
                Files.writeString(f, t[1], StandardCharsets.UTF_8);
            }
        }
    }

    /** Prüfsummen (SHA-256 über den Text ohne \r und Rand-Leerraum) früherer Standardvorlagen. */
    private static final Map<String, Set<String>> OLD_DEFAULT_HASHES = Map.of(
            // jeweils: 4.0, 4.1.0 (Entwürfe)
            "10-hilfe-wenig.prompt", Set.of(
                    "d8d0291f8c7ac2b50e542fa7ef45fab81e34056e86fcbd1b821376d3e432296f",
                    "4595cba6a9d1087bf647483f1dbfc80c3f8882ac7668ccb826ae52abf2619af0",
                    "936cb25a8d70a235f8993dd578ae4c79cc16d7003ec47caac2773bb59668e22b",
                    "4f6a6acbc6dc2e0235ff9d4c477b2661afdd91e96b84c480521afa77e57c61b9",
                    "e7d5ce2c25628300c0d96a7e602145994c2ebd6fbed0a7f7b9ba53532361b5ba"),
            "20-hilfe-mittel.prompt", Set.of(
                    "3eda2b720661a0b4230e1106f771fbc47c385c2f409cb84676bec08e0d6fcd6a",
                    "718df38cd4c39424ea276db0a4982bf28da31db505b9623f860433f2c0af3d94",
                    "9062417ca9a6ab0dcf91fa1d874d1f9680e4090990c8f1a43e2bac5b3c936a89",
                    "f80da25d5933cdb63027843e0ec08bc425b470fb6bb21ee242cad8c9b64ca722",
                    "837786ccdc71a22605a1de1d9463d46bb310919cb6173a9694f10ff026f1e998"),
            "30-hilfe-viel.prompt", Set.of(
                    "681d50b2502246d045fcfc154f6a1f48cd09e200feff72856a0f9d4c3c884af4",
                    "a87a66079e40790cfc4ab350797eabd4277913022ee508c10187e09975ad4925",
                    "e60eb423d1590590d167f883bc92be4e8c8c45765cf50bca48ce62862b706a5e",
                    "af2de6c419f2a8698ba0bb29df985b52ea9aa666dc349a0d127f72d6a92197e2",
                    "6ff67ac89303a1e84cc890c623c4a9a8635eefd03eeffb99517bb3601777ce0a"));

    static String sha256(String text) {
        try {
            byte[] d = MessageDigest.getInstance("SHA-256")
                    .digest(text.replace("\r", "").strip().getBytes(StandardCharsets.UTF_8));
            StringBuilder sb = new StringBuilder();
            for (byte b : d) sb.append(String.format("%02x", b));
            return sb.toString();
        } catch (NoSuchAlgorithmException e) {
            return "";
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
    // selbst denken, Stufe 2 erklärt die Ursache, erst Stufe 3 zeigt eine Lösung. Ab Stufe 2 prüft
    // eine Verständnis- bzw. Transferfrage am Ende, ob es angekommen ist.
    //
    // Bewusst als normale Bitte einer Schülerin formuliert, nicht wie ein System-Prompt: keine Rolle
    // („Du bist …“), keine Regel-Überschriften, keine Großbuchstaben, keine Vorgaben für spätere
    // Nachrichten und keine Anweisungen nach dem Code. Solche Muster ließen Gemini mit „Ich bin nur
    // ein Sprachmodell …“ ablehnen. Erst Problem und Code, die Bitte steht am Ende.
    // Bedingte Abschnitte ({{#ERRORS}} …) siehe PromptContext.

    /** Gemeinsamer Teil aller Stufen: Problem, ggf. Rückblick und Aufgabe, dann der Code. */
    private static final String CONTEXT = """
            {{#ERRORS}}
            Ich lerne Java mit BlueJ und komme bei einem Compilerfehler nicht weiter.

            {{FOCUS}}

            Alle Compilermeldungen im Projekt:
            {{ERRORS}}
            {{/ERRORS}}
            {{^ERRORS}}
            Ich lerne Java mit BlueJ. Mein Projekt lässt sich übersetzen, aber ich komme nicht weiter.

            {{FOCUS}}

            Meine Frage: {{QUESTION}}
            {{/ERRORS}}
            {{#REFLECTION}}

            Was ich bisher verstanden oder schon ausprobiert habe: {{REFLECTION}}
            {{/REFLECTION}}
            {{#TASK}}

            Die Aufgabenstellung:
            {{TASK}}
            {{/TASK}}

            Mein Code (Projekt „{{PROJECT_NAME}}“):

            {{PROJECT_SOURCES}}

            """;

    private static final String[][] DEFAULTS = {
            {"10-hilfe-wenig.prompt", """
                    # title: Hilfe: wenig (nur ein Denkanstoß)
                    # scope: project
                    # button: Wenig Hilfe
                    # level: 1
                    ---
                    """ + CONTEXT + """
                    Ich möchte {{#ERRORS}}den Fehler{{/ERRORS}}{{^ERRORS}}die Lösung{{/ERRORS}} selbst finden. Bitte gib mir deshalb nur einen kleinen
                    Denkanstoß – keine Lösung und keinen korrigierten Code. Du kannst mir sagen, in welcher Zeile
                    ich suchen soll, und mir eine Frage stellen, die mich auf die richtige Spur bringt. Falls nicht
                    klar ist, was ich meine, frag einfach kurz nach. Bitte antworte auf Deutsch, benutze die Namen
                    aus meinem Code und schreib nur so viel wie nötig – wenn ich mehr wissen will, frage ich nach.
                    """},
            {"20-hilfe-mittel.prompt", """
                    # title: Hilfe: mittel (Ursache erklären)
                    # scope: project
                    # button: Mittlere Hilfe
                    # level: 2
                    ---
                    """ + CONTEXT + """
                    Ich möchte verstehen, warum das passiert, und es dann selbst lösen. Bitte erkläre mir{{#ERRORS}}, was die
                    Fehlermeldung bedeutet und warum sie an dieser Stelle in meinem Code entsteht{{/ERRORS}}{{^ERRORS}}, welche
                    Stelle in meinem Code dafür entscheidend ist und warum sie sich so verhält{{/ERRORS}}. Beschreib in Worten,
                    was ich ändern muss, aber schreib die Lösung nicht hin – ein kleines allgemeines Beispiel, das nicht
                    aus meinem Code stammt, ist okay.{{#REFLECTION}} Knüpf an das an, was ich oben geschrieben habe, und sag
                    mir, wo ich richtig oder falsch liege.{{/REFLECTION}} Stell mir zum Schluss eine kurze Frage, mit der ich
                    prüfen kann, ob ich es verstanden habe. Bitte antworte auf Deutsch, ohne Überschriften und nur so
                    ausführlich wie nötig – wenn ich mehr wissen will, frage ich nach.
                    """},
            {"30-hilfe-viel.prompt", """
                    # title: Hilfe: viel (Lösung mit Erklärung)
                    # scope: project
                    # button: Viel Hilfe
                    # level: 3
                    ---
                    """ + CONTEXT + """
                    Bitte zeig mir jetzt die Lösung, damit ich sie verstehe und nicht nur abschreibe: den korrigierten
                    Code der betroffenen Methode in einem Java-Codeblock, nur mit den nötigen Änderungen. Erklär mir in
                    je einem Satz, was du geändert hast und warum{{#ERRORS}} der Fehler entstanden ist{{/ERRORS}}.{{#REFLECTION}} Geh
                    dabei auf das ein, was ich oben geschrieben habe.{{/REFLECTION}} Stell mir zum Schluss eine kurze
                    Frage, mit der ich das Gelernte auf eine ähnliche Stelle übertragen kann. Bitte antworte auf
                    Deutsch, ohne lange Einleitung und nur so ausführlich wie nötig – wenn ich mehr wissen will,
                    frage ich nach.
                    """},
    };
}
