package geminiprompt;

import bluej.extensions2.BProject;
import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import javafx.application.Platform;

import java.io.IOException;
import java.io.OutputStream;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.security.SecureRandom;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicLong;

/**
 * Nr. 2: Hilfe-Seite als Tab IM BlueJ-Fenster.
 *
 * Offizieller Weg: {@code BProject.openWebViewTab(url)} öffnet eine Webseite als Editor-Tab.
 * Die Seite kommt von einem Mini-Webserver im Plugin (jdk.httpserver, in BlueJs Java enthalten).
 * Sicherheit: nur an 127.0.0.1 gebunden, und jede URL enthält einen zufälligen Schlüssel –
 * andere Webseiten im Browser können die Aktionen daher nicht auslösen.
 *
 * Buttons auf der Seite sind normale Links auf /aktion/…; der Server führt die Aktion auf dem
 * JavaFX-Thread aus und leitet zurück auf die Übersicht. Die Seite lädt sich neu, sobald sich
 * Compilerfehler ändern (Abfrage von /version alle 2 Sekunden).
 */
final class HelpServer {

    private final GeminiPromptExtension ext;
    private final String token = newToken();
    private final AtomicLong version = new AtomicLong();
    private HttpServer server;

    HelpServer(GeminiPromptExtension ext) { this.ext = ext; }

    private static String newToken() {
        byte[] b = new byte[16];
        new SecureRandom().nextBytes(b);
        return HexFormat.of().formatHex(b);
    }

    /** Bei jeder Übersetzung aufrufen – offene Hilfe-Tabs laden dann neu. */
    void bumpVersion() { version.incrementAndGet(); }

    /** Öffnet den Hilfe-Tab für ein Projekt. JavaFX-Thread. */
    void openTab(BProject project) throws Exception {
        ensureStarted();
        project.openWebViewTab(baseUrl() + "?p=" + enc(project.getDir().getAbsolutePath()));
    }

    synchronized void stop() {
        if (server != null) server.stop(0);
        server = null;
    }

    private synchronized void ensureStarted() throws IOException {
        if (server != null) return;
        server = HttpServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0);
        server.setExecutor(Executors.newSingleThreadExecutor(r -> {
            Thread t = new Thread(r, "gemini-prompt-engine-http");
            t.setDaemon(true);
            return t;
        }));
        server.createContext("/" + token + "/", this::handle);
        server.start();
    }

    private String baseUrl() {
        return "http://127.0.0.1:" + server.getAddress().getPort() + "/" + token + "/";
    }

    // ------------------------------------------------------------- Routing

    private void handle(HttpExchange ex) throws IOException {
        try {
            String path = ex.getRequestURI().getPath().substring(token.length() + 2); // ohne "/token/"
            Map<String, String> q = query(ex.getRequestURI().getRawQuery());
            switch (path) {
                case "" -> send(ex, 200, "text/html", onFx(() -> page(q)));
                case "version" -> send(ex, 200, "text/plain", Long.toString(version.get()));
                case "aktion" -> {
                    String msg = onFx(() -> action(q));
                    redirect(ex, "./?p=" + enc(q.getOrDefault("p", "")) + "&msg=" + enc(msg));
                }
                default -> send(ex, 404, "text/plain", "nicht gefunden");
            }
        } catch (Exception e) {
            send(ex, 500, "text/plain", "Fehler: " + e);
        }
    }

    /** Führt Code auf dem JavaFX-Thread aus (BlueJ-API) und wartet auf das Ergebnis. */
    private static String onFx(java.util.concurrent.Callable<String> c) throws Exception {
        CompletableFuture<String> f = new CompletableFuture<>();
        Platform.runLater(() -> {
            try {
                f.complete(c.call());
            } catch (Throwable t) {
                f.completeExceptionally(t);
            }
        });
        return f.get(10, TimeUnit.SECONDS);
    }

    // -------------------------------------------------------------- Aktionen

    /** Läuft auf dem JavaFX-Thread. Lange Dialoge werden per runLater entkoppelt, damit die Seite nicht hängt. */
    private String action(Map<String, String> q) throws Exception {
        BProject p = project(q.get("p"));
        if (p == null) return "Projekt nicht gefunden – ist es noch geöffnet?";
        String what = q.getOrDefault("was", "");
        switch (what) {
            case "hilfe" -> {
                int level = Integer.parseInt(q.getOrDefault("stufe", "1"));
                String blocked = ext.ladder().blockReason(p.getDir(), level);
                if (blocked != null) return blocked.replace("\n", " ");
                PromptTemplate t = ext.templates().all(p.getDir()).stream().filter(x -> x.level() == level).findFirst().orElse(null);
                if (t == null) return "Keine Vorlage für diese Stufe.";
                Platform.runLater(() -> ext.actions().runTemplate(t, () -> ext.actions().currentContextFor(p)));
                return "Prompt kopiert – Gemini öffnet sich im Browser. Dort mit " + pasteKey() + " einfügen.";
            }
            case "kopieren" -> {
                ext.actions().copyProject(PromptContext.forProject(p, ext.errors(), ext.settings().maxChars()));
                return "Ganzes Projekt mit Fehlern kopiert.";
            }
            case "pruefen" -> {
                Platform.runLater(() -> ext.actions().run(() -> AutoChecker.run(ext, p, ext.bluej().getCurrentWindow())));
                return "Auto-Checker läuft – das Ergebnis erscheint in einem eigenen Fenster.";
            }
            case "gemini" -> {
                Handoff.openUrl(ext.settings().chatUrl());
                return "Gemini wird im Browser geöffnet.";
            }
            case "leiste" -> {
                ext.bar().toggle();
                return "Schwebende Leiste umgeschaltet.";
            }
            default -> {
                return "Unbekannte Aktion.";
            }
        }
    }

    // ----------------------------------------------------------------- Seite

    private String page(Map<String, String> q) throws Exception {
        BProject p = project(q.get("p"));
        StringBuilder h = new StringBuilder();
        h.append("<!DOCTYPE html><html lang=\"de\"><head><meta charset=\"utf-8\"><title>Gemini-Hilfe</title><style>")
                .append("body{font-family:-apple-system,'Segoe UI',sans-serif;margin:0;padding:18px 22px;color:#222;background:#fafafa}")
                .append("h1{font-size:20px;margin:0 0 4px}.sub{color:#777;margin-bottom:16px}")
                .append(".card{background:#fff;border:1px solid #e2e2e2;border-radius:8px;padding:12px 14px;margin-bottom:12px}")
                .append(".card h2{font-size:15px;margin:0 0 8px}.err{border-left:4px solid #d33;padding-left:10px;margin:8px 0}")
                .append(".err b{color:#b00020}.tip{color:#444;font-size:13px;margin-top:4px}")
                .append("a.btn{display:inline-block;text-decoration:none;padding:7px 12px;margin:3px 6px 3px 0;border-radius:6px;")
                .append("background:#4a7bd0;color:#fff;font-size:13px}a.btn:hover{background:#3a64ad}")
                .append("a.btn.l1{background:#3a9d5d}a.btn.l2{background:#d08a1c}a.btn.l3{background:#c0392b}")
                .append("a.btn.off{opacity:.45}a.btn.grey{background:#777}")
                .append(".msg{background:#fff8d6;border:1px solid #e8d77a;border-radius:6px;padding:8px 12px;margin-bottom:12px}")
                .append("pre{white-space:pre-wrap;font-size:12px;background:#f3f3f3;padding:8px;border-radius:4px;margin:0}")
                .append(".ok{color:#2a7d46}</style></head><body>");
        if (p == null) {
            return h.append("<h1>Gemini-Hilfe</h1><p>Das Projekt ist nicht mehr geöffnet.</p></body></html>").toString();
        }
        String pq = "p=" + enc(p.getDir().getAbsolutePath());
        h.append("<h1>✨ Gemini-Hilfe</h1><div class=\"sub\">Projekt „").append(esc(p.getName()))
                .append("“ – diese Seite aktualisiert sich nach jedem Übersetzen.</div>");
        String msg = q.get("msg");
        if (msg != null && !msg.isBlank()) h.append("<div class=\"msg\">").append(esc(msg)).append("</div>");

        // Fehler
        List<ErrorTracker.CompileMessage> errs = ext.errors().messagesUnder(p.getDir());
        h.append("<div class=\"card\"><h2>Compilerfehler</h2>");
        if (errs.isEmpty()) {
            h.append("<div class=\"ok\">✓ Keine Fehler bekannt. (Übersetze das Projekt, um es zu prüfen.)</div>");
        }
        for (ErrorTracker.CompileMessage m : errs) {
            h.append("<div class=\"err\"><b>").append(esc(m.format())).append("</b>");
            String exp = ErrorExplainer.explain(m.message());
            if (exp != null) h.append("<div class=\"tip\">💡 ").append(esc(exp)).append("</div>");
            h.append("</div>");
        }
        h.append("</div>");

        // Hilfe-Treppe
        h.append("<div class=\"card\"><h2>Hilfe mit Gemini</h2>");
        for (PromptTemplate t : ext.templates().all(p.getDir())) {
            if (t.level() <= 0 || !ext.ladder().shown(p.getDir(), t.level())) continue;
            String blocked = ext.ladder().blockReason(p.getDir(), t.level());
            h.append("<a class=\"btn l").append(t.level()).append(blocked != null ? " off" : "")
                    .append("\" title=\"").append(esc(blocked != null ? blocked : t.title())).append("\" href=\"aktion?")
                    .append(pq).append("&was=hilfe&stufe=").append(t.level()).append("\">")
                    .append(blocked != null ? "🔒 " : "").append(esc(t.button() != null ? t.button() : t.title())).append("</a>");
        }
        h.append("<div class=\"tip\">Der Prompt enthält deinen ganzen Projektcode, die Fehler und die Aufgabenstellung. ")
                .append("Gemini öffnet sich im Browser – dort mit ").append(pasteKey()).append(" einfügen.<br>")
                .append("Tastenkürzel im Editor: ").append(UiHooks.shortcutText()).append("+1 / 2 / 3</div></div>");

        // Werkzeuge
        h.append("<div class=\"card\"><h2>Werkzeuge</h2>")
                .append(btn(pq, "pruefen", "Aufgabe prüfen")).append(btn(pq, "kopieren", "Projekt kopieren"))
                .append(btn(pq, "gemini", "Gemini öffnen")).append(btn(pq, "leiste", "Schwebende Leiste"))
                .append("</div>");

        // Stil-Hinweise
        h.append("<div class=\"card\"><h2>Stil-Hinweise</h2><pre>").append(esc(StyleCheck.report(p))).append("</pre></div>");

        // Aufgabe
        String task = PromptContext.taskText(p.getDir());
        if (!task.startsWith("(keine")) h.append("<div class=\"card\"><h2>Aufgabe</h2><pre>").append(esc(task)).append("</pre></div>");

        h.append("<script>var v='").append(version.get()).append("';setInterval(function(){fetch('version')")
                .append(".then(function(r){return r.text()}).then(function(t){if(t!==v){location.href='./?")
                .append(pq).append("';}}).catch(function(){})},2000);</script></body></html>");
        return h.toString();
    }

    private static String btn(String pq, String what, String label) {
        return "<a class=\"btn grey\" href=\"aktion?" + pq + "&was=" + what + "\">" + esc(label) + "</a>";
    }

    private BProject project(String dir) {
        if (dir == null) return ext.actions().currentProject();
        try {
            for (BProject p : ext.bluej().getOpenProjects()) {
                if (p.getDir().getAbsolutePath().equals(dir)) return p;
            }
        } catch (Exception ignored) {
            // geschlossen
        }
        return null;
    }

    // ----------------------------------------------------------------- HTTP

    private static void send(HttpExchange ex, int code, String type, String body) throws IOException {
        byte[] b = body.getBytes(StandardCharsets.UTF_8);
        ex.getResponseHeaders().set("Content-Type", type + "; charset=utf-8");
        ex.getResponseHeaders().set("Cache-Control", "no-store");
        ex.sendResponseHeaders(code, b.length);
        try (OutputStream os = ex.getResponseBody()) {
            os.write(b);
        }
    }

    private static void redirect(HttpExchange ex, String location) throws IOException {
        ex.getResponseHeaders().set("Location", location);
        ex.sendResponseHeaders(303, -1);
        ex.close();
    }

    private static Map<String, String> query(String raw) {
        Map<String, String> m = new LinkedHashMap<>();
        if (raw == null || raw.isEmpty()) return m;
        for (String part : raw.split("&")) {
            int i = part.indexOf('=');
            String k = URLDecoder.decode(i < 0 ? part : part.substring(0, i), StandardCharsets.UTF_8);
            String v = i < 0 ? "" : URLDecoder.decode(part.substring(i + 1), StandardCharsets.UTF_8);
            m.put(k, v);
        }
        return m;
    }

    private static String enc(String s) { return java.net.URLEncoder.encode(s, StandardCharsets.UTF_8); }

    private static String esc(String s) {
        return s == null ? "" : s.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;").replace("\"", "&quot;");
    }

    private static String pasteKey() {
        return System.getProperty("os.name", "").toLowerCase().contains("mac") ? "⌘V" : "Strg+V";
    }
}
