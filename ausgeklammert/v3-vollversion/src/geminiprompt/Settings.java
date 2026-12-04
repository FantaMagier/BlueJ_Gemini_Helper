package geminiprompt;

import bluej.extensions2.BlueJ;

import java.nio.file.Path;

/**
 * Einstellungen des Plugins (gespeichert über die Extension-API in BlueJs bluej.properties).
 * Es gibt bewusst KEINEN API-Schlüssel: Das Plugin ruft Gemini nicht selbst auf, sondern
 * kopiert den Prompt in die Zwischenablage und öffnet die Gemini-Webseite.
 */
final class Settings {

    static final String DEFAULT_URL = "https://gemini.google.com/app";

    private static final String KEY_URL = "chatUrl";
    private static final String KEY_OPEN_BROWSER = "openBrowser";
    private static final String KEY_ERROR_POPUP = "errorPopup";
    private static final String KEY_MAX_CHARS = "maxChars";

    private final BlueJ bluej;
    private final Path baseDir;

    Settings(BlueJ bluej) {
        this.bluej = bluej;
        this.baseDir = bluej.getUserConfigDir().toPath().resolve("gemini-prompt-engine");
    }

    Path baseDir() { return baseDir; }

    Path templateDir() { return baseDir.resolve("templates"); }

    Path snippetDir() { return baseDir.resolve("snippets"); }

    Path classTemplateDir() { return baseDir.resolve("klassenvorlagen"); }

    Path backupDir() { return baseDir.resolve("sicherungen"); }

    Path statsFile() { return baseDir.resolve("statistik.csv"); }

    // ------------------------------------------------------------ Hilfe-Treppe

    /** Hilfestufe n erst nach Stufe n-1 (und Wartezeit) freigeben. */
    boolean ladder() { return bool("ladder", true); }

    void setLadder(boolean b) { put("ladder", b); }

    int ladderWaitSeconds() { return integer("ladderWait", 0); }

    void setLadderWaitSeconds(int s) { put("ladderWait", s); }

    // ------------------------------------------------------ weitere Funktionen

    boolean backups() { return bool("backups", true); }

    void setBackups(boolean b) { put("backups", b); }

    int maxBackups() { return integer("maxBackups", 30); }

    void setMaxBackups(int n) { put("maxBackups", n); }

    boolean stats() { return bool("stats", true); }

    void setStats(boolean b) { put("stats", b); }

    boolean barOnStartup() { return bool("barOnStartup", false); }

    void setBarOnStartup(boolean b) { put("barOnStartup", b); }

    // ------------------------------------------- Eingriffe in BlueJs Oberfläche

    /** Buttons in BlueJs eigene Fenster einbauen (inoffiziell, über den Szenengraphen). */
    boolean injectUi() { return bool("injectUi", true); }

    void setInjectUi(boolean b) { put("injectUi", b); }

    /** "?"-Knopf neben der Fehlerzeile. */
    boolean errorMarker() { return bool("errorMarker", true); }

    void setErrorMarker(boolean b) { put("errorMarker", b); }

    /** Kleines Popup "Gemini: erklären" nach dem Markieren von Code. */
    boolean selectionPopup() { return bool("selectionPopup", true); }

    void setSelectionPopup(boolean b) { put("selectionPopup", b); }

    /** Tastenkürzel ⌘/Strg+Alt+1/2/3/E im Editor. */
    boolean shortcuts() { return bool("shortcuts", true); }

    void setShortcuts(boolean b) { put("shortcuts", b); }

    /** Kurzerklärung des Fehlers in der Statuszeile des Editors. */
    boolean statusHints() { return bool("statusHints", true); }

    void setStatusHints(boolean b) { put("statusHints", b); }

    private void put(String key, Object v) { bluej.setExtensionPropertyString(key, String.valueOf(v)); }

    private int integer(String key, int def) {
        try {
            return Integer.parseInt(bluej.getExtensionPropertyString(key, Integer.toString(def)).trim());
        } catch (RuntimeException e) {
            return def;
        }
    }

    /** Webseite, die nach dem Kopieren geöffnet wird (z. B. Gemini, oder ein anderer Chat). */
    String chatUrl() {
        String u = bluej.getExtensionPropertyString(KEY_URL, DEFAULT_URL);
        return (u == null || u.isBlank()) ? DEFAULT_URL : u.trim();
    }

    void setChatUrl(String url) { bluej.setExtensionPropertyString(KEY_URL, url == null ? "" : url.trim()); }

    boolean openBrowser() { return bool(KEY_OPEN_BROWSER, true); }

    void setOpenBrowser(boolean b) { bluej.setExtensionPropertyString(KEY_OPEN_BROWSER, Boolean.toString(b)); }

    /** Fenster "Fehlerhilfe" automatisch zeigen, wenn beim Übersetzen ein Fehler auftritt. */
    boolean errorPopup() { return bool(KEY_ERROR_POPUP, true); }

    void setErrorPopup(boolean b) { bluej.setExtensionPropertyString(KEY_ERROR_POPUP, Boolean.toString(b)); }

    /** Obergrenze für den kopierten Text (Gemini verkraftet viel, die Zwischenablage auch). */
    int maxChars() {
        try {
            return Integer.parseInt(bluej.getExtensionPropertyString(KEY_MAX_CHARS, "300000"));
        } catch (NumberFormatException e) {
            return 300_000;
        }
    }

    void setMaxChars(int n) { bluej.setExtensionPropertyString(KEY_MAX_CHARS, Integer.toString(n)); }

    private boolean bool(String key, boolean def) {
        String v = bluej.getExtensionPropertyString(key, Boolean.toString(def));
        return v == null ? def : Boolean.parseBoolean(v.trim());
    }
}
