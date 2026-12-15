import java.io.FileOutputStream;
import java.io.OutputStream;
import java.util.Collections;
import java.util.Properties;
import java.util.ResourceBundle;
import java.util.TreeSet;

/**
 * Erzeugt src/geminiprompt/javac-messages.properties: alle javac-Meldungsvorlagen auf Deutsch und Englisch
 * (aus den Ressourcen des laufenden JDK). Damit übersetzt {@code JavacTranslator} eine deutsche
 * Compilermeldung zurück in das englische Original.
 *
 * <p>Aufruf (nur nötig, wenn sich javac-Texte ändern, z. B. bei einem neuen BlueJ mit neuem JDK):
 * <pre>
 * java --add-exports jdk.compiler/com.sun.tools.javac.resources=ALL-UNNAMED \
 *      tools/GenerateJavacMessages.java src/geminiprompt/javac-messages.properties
 * </pre>
 */
public class GenerateJavacMessages {
    public static void main(String[] args) throws Exception {
        String out = args.length > 0 ? args[0] : "src/geminiprompt/javac-messages.properties";
        ResourceBundle en = load("com.sun.tools.javac.resources.compiler");
        ResourceBundle de = load("com.sun.tools.javac.resources.compiler_de");
        Properties p = new Properties();
        int n = 0;
        for (String key : new TreeSet<>(Collections.list(de.getKeys()))) {
            if (!en.containsKey(key)) continue;
            if (!(de.getObject(key) instanceof String d) || !(en.getObject(key) instanceof String e)) continue;
            if (d.equals(e)) continue;
            String k = key.replaceFirst("^compiler\\.", "");
            p.setProperty("de." + k, d);
            p.setProperty("en." + k, e);
            n++;
        }
        try (OutputStream os = new FileOutputStream(out)) {
            p.store(os, "javac-Meldungen DE/EN aus JDK " + System.getProperty("java.version")
                    + " - erzeugt von tools/GenerateJavacMessages.java, nicht von Hand bearbeiten");
        }
        System.out.println(n + " Meldungspaare -> " + out);
    }

    private static ResourceBundle load(String cls) throws Exception {
        return (ResourceBundle) Class.forName(cls).getDeclaredConstructor().newInstance();
    }
}
