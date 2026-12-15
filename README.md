<p align="center">
  <img src="docs/logo.svg" width="140" alt="Logo: Code-Klammern mit Funkel-Stern und drei Stufen">
</p>

<h1 align="center">BlueJ Gemini Helper</h1>

<p align="center">
  <b>Didaktische KI-Hilfe für BlueJ – erst ein Denkanstoß, dann mehr.</b><br>
  Kopiert Projektcode und Compilerfehler mit einer passenden Hilfe-Anweisung und öffnet Gemini.<br>
  Ohne API-Schlüssel, ohne Konto im Plugin, ohne Zusatzbibliotheken.
</p>

<p align="center">
  <a href="https://github.com/FantaMagier/BlueJ_Gemini_Helper/releases/latest"><img src="https://img.shields.io/github/v/release/FantaMagier/BlueJ_Gemini_Helper?label=Download&color=6f5bd6" alt="Download"></a>
  <img src="https://img.shields.io/badge/BlueJ-5.2.1%20%7C%206.x-2f6fb6" alt="BlueJ 5.2.1 und 6.x">
  <img src="https://img.shields.io/badge/Java-17%2B-e76f00" alt="Java 17+">
  <img src="https://img.shields.io/badge/API--Schl%C3%BCssel-nicht%20n%C3%B6tig-3a9a5b" alt="Kein API-Schlüssel nötig">
  <a href="LICENSE"><img src="https://img.shields.io/badge/Lizenz-MIT-555" alt="Lizenz: MIT"></a>
</p>

<p align="center">
  <img src="docs/screenshots/02-fehlerkarte.png" width="820" alt="BlueJ-Editor mit Compilerfehler, Hilfe-Knopf an der Zeile und aufgeklappter Fehlerkarte">
</p>

---

## Worum geht's?

Schülerinnen und Schüler sollen bei Fehlern nicht sofort die fertige Lösung bekommen. Der Helper baut deshalb eine
**Hilfe-Treppe** in BlueJ ein:

0. **Auf Deutsch** (nur bei Compilerfehlern, offline) – die deutsche Fassung der Fehlermeldung und eine Kurzerklärung.
   Zuerst sieht man nur die englische Originalmeldung von javac.
1. **Wenig Hilfe** – nur ein Denkanstoß, keine Lösung
2. **Mittlere Hilfe** – die Ursache wird an deinem Code erklärt, der Lösungsweg nur in Worten. Am Ende eine kurze Verständnisfrage.
3. **Viel Hilfe** – Lösung mit Erklärung jeder Änderung. Am Ende eine Transferfrage, damit nicht nur abgeschrieben wird.

Gemini führt dabei ein kurzes **Gespräch** statt einer einzigen Antwort: Ist das Problem klar (etwa bei einer
Compilermeldung), legt es direkt los. Nur wenn es unklar ist, fragt es zuerst kurz nach. Antworten im Gemini-Chat
greift es konkret auf. Ab Stufe 2 fragt der Helper vorher (freiwillig): „Was hast du bisher verstanden oder schon
ausprobiert?“. So knüpft Gemini am Stand an, statt alles von vorn zu erklären.

Die nächste Stufe wird erst frei, wenn man die vorige benutzt hat **und** aus Gemini zurück in BlueJ gekommen ist.
**Jeder Fehler hat seine eigene Treppe**, eigene Fragen (ohne Compilerfehler) ebenfalls. Wer bei einem Fehler bis
„Viel Hilfe“ gekommen ist, fängt beim nächsten Fehler wieder unten an. Übersetzt das Projekt fehlerfrei, beginnen alle
Treppen wieder unten.

Das Plugin ruft Gemini **nicht** selbst auf. Es legt einen fertigen Prompt in die Zwischenablage (Hilfe-Anweisung,
Compilermeldungen, kompletter Quellcode mit Zeilennummern, ggf. Aufgabenstellung) und öffnet
[gemini.google.com](https://gemini.google.com/app). Dort nur noch <kbd>⌘</kbd>+<kbd>V</kbd> bzw.
<kbd>Strg</kbd>+<kbd>V</kbd> drücken. Das funktioniert auch dort, wo ein API-Zugang nicht erlaubt ist, etwa an Schulen.

## Funktionen

### ✦ Hilfe direkt an der Fehlerzeile
Nach dem Übersetzen erscheint hinter dem fehlerhaften Code ein kleiner **„✦ Hilfe“**-Knopf. Ein Klick zeigt die
**englische Originalmeldung von javac** (bei deutschem BlueJ exakt zurückübersetzt) und die freigeschalteten
Hilfestufen. Die erste Stufe **„Auf Deutsch“** ergänzt die deutsche Meldung und eine **Kurzerklärung (offline, ohne
KI)**; danach erscheint „Wenig Hilfe“.

<p align="center"><img src="docs/screenshots/01-editor-hilfe.png" width="760" alt="Hilfe-Knopf hinter der fehlerhaften Zeile"></p>

### Gemini-Knopf in der Editor-Leiste
Gleich groß wie BlueJs eigene Knöpfe, mit den Hilfestufen. Die Stufen erscheinen **nach und nach**: anfangs nur
„Wenig Hilfe“, danach kommt „Mittlere Hilfe“ dazu (🔒 bis man aus Gemini zurück ist), dann „Viel Hilfe“.

<p align="center">
  <img src="docs/screenshots/03-gemini-menue.png" width="400" alt="Gemini-Menü am Anfang: nur Wenig Hilfe">
  &nbsp;
  <img src="docs/screenshots/05-treppe.png" width="400" alt="Gemini-Menü danach: Mittlere Hilfe noch gesperrt">
</p>

### Rückmeldung nach dem Kopieren
Ein kurzer Hinweis zeigt, was in der Zwischenablage liegt. Gemini öffnet sich gut eine Sekunde später.

<p align="center"><img src="docs/screenshots/04-toast.png" width="760" alt="Hinweis: Kopiert, Projekt, Klassen, Fehler, Zeichen"></p>

### Fragefeld, wenn es keinen Compilerfehler gibt
Läuft das Programm, tut aber nicht das Richtige, fragt der Helper zuerst nach: „Was möchtest du wissen?“.
Die Frage geht zusammen mit dem Projektcode an Gemini. Bei der nächsten Stufe ist sie schon vorausgefüllt.

<p align="center"><img src="docs/screenshots/06-fragefeld.png" width="620" alt="Dialog: Was möchtest du wissen?"></p>

### 📋 Ganzen Code als Kontext kopieren
Unter den Hilfestufen steht in jedem Gemini-Menü „Ganzen Code als Kontext kopieren“. Das legt den kompletten
Projektcode (mit Zeilennummern, Compilermeldungen und ggf. Aufgabenstellung) in die Zwischenablage, ohne neuen Chat zu
öffnen und ohne die Hilfe-Treppe zu verändern. So lässt sich ein schon offener Gemini-Chat auf den neuesten Stand
bringen. Gemini wird darin gebeten, nur mit „Verstanden“ zu antworten und auf die nächste Frage zu warten.

### Rückfallweg
**Werkzeuge → Gemini-Hilfe** bietet dieselben Stufen über BlueJs offizielles Menü an, falls der Knopf in der
Editor-Leiste nach einem BlueJ-Update einmal fehlt.

## Installation

1. **[GeminiPromptEngine.jar herunterladen](https://github.com/FantaMagier/BlueJ_Gemini_Helper/releases/latest/download/GeminiPromptEngine.jar)**
2. **BlueJ beenden.**
3. Die JAR in den Ordner `extensions2` legen (gibt es ihn nicht, einfach anlegen):

   | System | nur für mich (ohne Admin-Rechte) | für alle Benutzer |
   |---|---|---|
   | **macOS** | `~/Library/Preferences/org.bluej/extensions2/` | `BlueJ.app` → Rechtsklick „Paketinhalt zeigen“ → `Contents/Java/extensions2/` |
   | **Windows** | `C:\Users\<Name>\bluej\extensions2\` | `C:\Program Files\BlueJ\lib\extensions2\` |
   | **Linux** | `~/.bluej/extensions2/` | `<BlueJ>/lib/extensions2/` |

4. BlueJ starten. Unter **Hilfe → Installierte Erweiterungen** steht jetzt „Gemini Prompt Engine“.

> [!TIP]
> Auf dem Mac ist `Library` versteckt: im Finder <kbd>⇧</kbd>+<kbd>⌘</kbd>+<kbd>G</kbd> drücken und den Pfad einfügen.
> Die JAR nur an **einem** Ort ablegen und nie ersetzen, während BlueJ läuft.

**Voraussetzung:** BlueJ 5.2.1 oder neuer (Extension-API 3.4), entwickelt mit BlueJ 6.0.1. Die JAR läuft auf macOS,
Windows und Linux gleich.

## Einstellungen

BlueJ → **Einstellungen → Erweiterungen**:

- Webseite (Standard: Gemini; jeder andere Chat geht auch)
- Webseite nach dem Kopieren automatisch öffnen
- Hilfe-Treppe an/aus, optional zusätzliche Wartezeit zwischen den Stufen
- Gemini-Knopf und „✦ Hilfe“-Knopf einzeln abschaltbar
- Vorlagenordner öffnen / Standardvorlagen wiederherstellen

## Für Lehrkräfte: Prompts anpassen

Die drei Hilfestufen sind einfache Textdateien in `<BlueJ-Einstellungsordner>/gemini-prompt-engine/templates/`:

```text
# title: Hilfe: wenig (nur ein Denkanstoß)
# scope: project
# button: Wenig Hilfe
# level: 1
---
Du bist ein geduldiger Informatik-Tutor … Gib mir NUR WENIG HILFE …

{{FOCUS}}
{{#QUESTION}}Meine Frage: {{QUESTION}}{{/QUESTION}}
{{#TASK}}Aufgabenstellung: {{TASK}}{{/TASK}}
{{#ERRORS}}Compilermeldungen: {{ERRORS}}{{/ERRORS}}
{{PROJECT_SOURCES}}
```

| Platzhalter | Inhalt |
|---|---|
| `{{FOCUS}}` | der aktuelle Fehler (Datei, Zeile, Meldung) bzw. die Klasse, an der gearbeitet wird |
| `{{QUESTION}}` | die eingetippte Frage (nur ohne Compilerfehler) |
| `{{REFLECTION}}` | „Was hast du bisher verstanden oder ausprobiert?“ (ab Stufe 2, freiwillig) |
| `{{ERRORS}}` | alle bekannten Compilermeldungen des Projekts |
| `{{PROJECT_SOURCES}}` | alle Klassen mit Zeilennummern |
| `{{TASK}}` | Aufgabenstellung (siehe unten) |
| `{{PROJECT_NAME}}`, `{{CLASS_NAME}}`, `{{SOURCE}}` | Projektname, Klassenname, Quelltext der Klasse |

Fehlen `{{QUESTION}}` oder `{{REFLECTION}}` in einer Vorlage, stehen Frage und Rückblick in `{{FOCUS}}`.

**Bedingte Abschnitte:** `{{#ERRORS}} … {{/ERRORS}}` erscheint nur bei Compilerfehlern, `{{^ERRORS}} … {{/ERRORS}}`
nur ohne. Genauso gibt es `QUESTION`, `REFLECTION`, `TASK` und `SELECTION`. Stehen die Markierungen allein in einer
Zeile, verschwinden diese Zeilen mit. So kann eine Vorlage für Fehler und für eigene Fragen unterschiedlich formuliert
sein.

**Updates:** Unveränderte Standardvorlagen werden bei einem Update automatisch auf die neue Fassung gebracht.
Angepasste Vorlagen bleiben unangetastet. Die neuen Texte gibt es dann über *Standardvorlagen wiederherstellen*.

**Pro Projekt:** Legt man im BlueJ-Projekt einen Ordner `gemini-prompts/` an, ersetzen gleichnamige `.prompt`-Dateien
darin die Standardvorlagen. So lässt sich z. B. „Viel Hilfe“ für eine Übungsklausur entschärfen. Eine Datei
`gemini-prompts/aufgabe.txt` wird als `{{TASK}}` mitgeschickt.

## Selbst bauen

```sh
./build.sh     # → build/GeminiPromptEngine.jar  (braucht ein JDK 17+ und eine BlueJ-Installation)
./install.sh   # baut und kopiert die JAR nach ~/Library/Preferences/org.bluej/extensions2/ (macOS)
```

Unter Windows/Linux `BLUEJ_LIB=<BlueJ>/lib ./build.sh`. Es gibt keine Abhängigkeiten außer BlueJ und JavaFX.

<details>
<summary><b>Wie funktioniert das technisch?</b></summary>

- **Offiziell (Extension-API `bluej.extensions2`):** Compiler-Ereignisse, Werkzeuge-Menü, Einstellungsseite,
  Editor-Zugriff, Position einer Zeile auf dem Bildschirm (`JavaEditor.getLocationFromScreenPos`).
- **Inoffiziell:** Die API sieht keine eigenen Knöpfe in BlueJs Fenstern vor. Plugin und BlueJ laufen aber in derselben
  JVM, daher findet das Plugin die Editor-Leiste über den JavaFX-Szenengraphen. Anker aus BlueJs Quellcode
  (6.0.x): `FlowEditor.createToolbar()` → TilePane `.flow-top-bar-buttons`. Fehlt der Anker, passiert nichts.
- Die API liefert Bildschirmkoordinaten in Geräte-Pixeln (× `renderScale`, Retina × 2); das Plugin rechnet um.
- Zwischenablage über JavaFX, Browser über `open` / `rundll32` / `xdg-open` (ohne AWT).
</details>

## Grenzen

- Der Gemini-Knopf und der Hilfe-Knopf hängen von BlueJs interner Fensterstruktur ab und können nach einem
  BlueJ-Update fehlen. **Werkzeuge → Gemini-Hilfe** funktioniert immer.
- BlueJ meldet Erweiterungen nur den **ersten** Fehler je Klasse.
- Nur Java-Klassen; Stride wird nicht unterstützt.
- Gemini bietet keinen offiziellen Weg, das Eingabefeld vorzubefüllen, deshalb der Weg über die Zwischenablage.

## Weitere Funktionen (ausgeklammert)

Eine frühere, große Version (schwebende Leiste, Hilfe-Tab im BlueJ-Fenster, Code-Generator, Code-Bausteine,
Stil-Check, Auto-Checker, Objektansicht, Sicherungen, Abgabe-Export, Lernstatistik …) liegt unverändert unter
[`ausgeklammert/v3-vollversion/`](ausgeklammert/v3-vollversion/) und wird nicht mitgebaut.

## Lizenz

[MIT](LICENSE) – frei nutzbar, veränderbar und weitergebbar, auch im Unterricht und in eigenen Projekten.
Bitte den Lizenzhinweis beibehalten.

---

<sub>Kein offizielles Produkt von Google oder dem BlueJ-Team. „Gemini“ ist eine Marke von Google LLC, „BlueJ“ gehört
dem BlueJ-Team (King's College London). Die Screenshots stammen aus BlueJ 6.0.1 mit einem Demo-Projekt.</sub>
