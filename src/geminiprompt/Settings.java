package geminiprompt;

import bluej.extensions2.BlueJ;

import java.nio.file.Path;

/**
 * Einstellungen (über die Extension-API in BlueJs bluej.properties gespeichert).
 * Bewusst KEIN API-Schlüssel: Das Plugin kopiert den Prompt und öffnet die Gemini-Webseite.
 */
final class Settings {

    static final String DEFAULT_URL = "https://gemini.google.com/app";

    private final BlueJ bluej;
    private final Path baseDir;

    Settings(BlueJ bluej) {
        this.bluej = bluej;
        this.baseDir = bluej.getUserConfigDir().toPath().resolve("gemini-prompt-engine");
    }

    Path templateDir() { return baseDir.resolve("templates"); }

    /** Webseite, die nach dem Kopieren geöffnet wird. */
    String chatUrl() {
        String u = bluej.getExtensionPropertyString("chatUrl", DEFAULT_URL);
        return (u == null || u.isBlank()) ? DEFAULT_URL : u.trim();
    }

    void setChatUrl(String url) { put("chatUrl", url == null ? "" : url.trim()); }

    boolean openBrowser() { return bool("openBrowser", true); }

    void setOpenBrowser(boolean b) { put("openBrowser", b); }

    /** Obergrenze für den kopierten Text. */
    int maxChars() { return integer("maxChars", 300_000); }

    void setMaxChars(int n) { put("maxChars", n); }

    /** Hilfe-Treppe: nächste Stufe erst nach der vorigen und nach Rückkehr aus Gemini. */
    boolean ladder() { return bool("ladder", true); }

    void setLadder(boolean b) { put("ladder", b); }

    /** Zusätzliche Mindestwartezeit zwischen zwei Stufen (0 = keine). */
    int ladderWaitSeconds() { return integer("ladderWait", 0); }

    void setLadderWaitSeconds(int s) { put("ladderWait", s); }

    /** Gemini-Knopf in BlueJs Editor-Leiste (inoffiziell, über den Szenengraphen). */
    boolean injectUi() { return bool("injectUi", true); }

    void setInjectUi(boolean b) { put("injectUi", b); }

    /** „✦ Hilfe“-Knopf an der Fehlerzeile. */
    boolean errorMarker() { return bool("errorMarker", true); }

    void setErrorMarker(boolean b) { put("errorMarker", b); }

    private void put(String key, Object v) { bluej.setExtensionPropertyString(key, String.valueOf(v)); }

    private boolean bool(String key, boolean def) {
        String v = bluej.getExtensionPropertyString(key, Boolean.toString(def));
        return v == null ? def : Boolean.parseBoolean(v.trim());
    }

    private int integer(String key, int def) {
        try {
            return Integer.parseInt(bluej.getExtensionPropertyString(key, Integer.toString(def)).trim());
        } catch (RuntimeException e) {
            return def;
        }
    }
}
