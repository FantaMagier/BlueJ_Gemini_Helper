package geminiprompt;

import javafx.scene.input.Clipboard;
import javafx.scene.input.ClipboardContent;

import java.io.IOException;
import java.util.Locale;

/**
 * Übergabe an Gemini: Prompt in die Zwischenablage legen und die Gemini-Webseite öffnen.
 * Der Benutzer fügt dort nur noch mit ⌘V / Strg+V ein. (Gemini bietet keinen offiziellen
 * URL-Parameter zum Vorbefüllen des Eingabefelds – daher der Weg über die Zwischenablage.)
 * Muss auf dem JavaFX-Thread aufgerufen werden.
 */
final class Handoff {

    private Handoff() {}

    static void copyAndOpen(GeminiPromptExtension ext, String text, String what, String details) {
        putClipboard(text);
        boolean open = ext.settings().openBrowser();
        Notifier.copied(ext, what, details, text.length(),
                "In Gemini mit " + pasteKey() + " einfügen" + (open ? " – Gemini öffnet sich gleich …" : "."));
        if (open) {
            // Kurz warten, damit der Toast zu sehen ist, bevor der Browser nach vorne kommt.
            javafx.animation.PauseTransition t = new javafx.animation.PauseTransition(javafx.util.Duration.millis(1300));
            t.setOnFinished(e -> {
                if (!openUrl(ext.settings().chatUrl()))
                    Notifier.show(ext, "Browser konnte nicht geöffnet werden: " + ext.settings().chatUrl());
            });
            t.play();
        }
    }

    /** Nur kopieren, keinen Browser öffnen (zum Einfügen in einen schon offenen Chat). */
    static void copyOnly(GeminiPromptExtension ext, String text, String what, String details) {
        putClipboard(text);
        Notifier.copied(ext, what, details, text.length(), "In deinen Gemini-Chat mit " + pasteKey() + " einfügen.");
    }

    private static void putClipboard(String text) {
        ClipboardContent c = new ClipboardContent();
        c.putString(text);
        Clipboard.getSystemClipboard().setContent(c);
    }

    static String pasteKey() {
        return System.getProperty("os.name", "").toLowerCase(Locale.ROOT).contains("mac") ? "⌘V" : "Strg+V";
    }

    /** Öffnet eine URL im Standardbrowser (ohne AWT, das sich auf macOS mit JavaFX beißen kann). */
    static boolean openUrl(String url) {
        String os = System.getProperty("os.name", "").toLowerCase(Locale.ROOT);
        String[] cmd = os.contains("mac") ? new String[]{"open", url}
                : os.contains("win") ? new String[]{"rundll32", "url.dll,FileProtocolHandler", url}
                : new String[]{"xdg-open", url};
        try {
            new ProcessBuilder(cmd).start();
            return true;
        } catch (IOException e) {
            return false;
        }
    }

    /** Öffnet einen Ordner im Finder/Explorer. */
    static void openFolder(String dir) {
        String os = System.getProperty("os.name", "").toLowerCase(Locale.ROOT);
        String[] cmd = os.contains("mac") ? new String[]{"open", dir}
                : os.contains("win") ? new String[]{"explorer", dir}
                : new String[]{"xdg-open", dir};
        try {
            new ProcessBuilder(cmd).start();
        } catch (IOException ignored) {
            // Pfad steht zusätzlich in den Einstellungen
        }
    }
}
