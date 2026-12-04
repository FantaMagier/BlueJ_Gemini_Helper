# Gemini Prompt Engine – BlueJ-Erweiterung

Kopiert den **gesamten Quellcode des BlueJ-Projekts samt Compilerfehlern** zusammen mit einem
didaktischen Prompt in die Zwischenablage und öffnet **gemini.google.com**. Dort fügt man den Text mit
⌘V bzw. Strg+V ein. Ein API-Schlüssel ist nicht nötig. Das Plugin funktioniert also auch mit
Schulkonten, bei denen die Gemini-API gesperrt ist.

## Funktionen

### Hilfe mit Gemini (ohne API-Schlüssel)
| Wo | Was |
|---|---|
| **Fenster „Fehlerhilfe“** (erscheint beim Übersetzen mit Fehler) | Offline-Erklärung des Fehlers und die Buttons **Wenig Hilfe · Mittlere Hilfe · Viel Hilfe**. Jeder Button kopiert einen Prompt mit Projektcode, Fehlern und Aufgabenstellung und öffnet Gemini. |
| **Schwebende Gemini-Leiste** (Werkzeuge → Gemini Prompt Engine) | Ersatz für Toolbar-Buttons: bleibt immer im Vordergrund und bietet Hilfestufen, „Fehler erklären“, „Stil-Check“, „Aufgabe prüfen“ und „Projekt kopieren“. |
| Rechtsklick auf Klasse bzw. im Editor → **Gemini** | Hilfestufen mit Fokus auf die Klasse, eigene Frage, Klasse oder markierten Code erklären |

Die **Hilfe-Treppe** schaltet die Stufen nacheinander frei: „Mittlere Hilfe“ erst nach „Wenig Hilfe“,
„Viel Hilfe“ erst nach „Mittlerer Hilfe“, jeweils mit einer Wartezeit dazwischen (Standard 60 s).
Sobald das Projekt fehlerfrei übersetzt, beginnt die Treppe wieder bei Stufe 1. Abschaltbar in den Einstellungen.

### Weitere Werkzeuge
| Funktion | Wo |
|---|---|
| **Fehler erklären (offline)**: 26 häufige javac-Fehler auf Deutsch erklärt, deutsche und englische Meldungen werden erkannt | Fehlerhilfe, Leiste, Werkzeuge |
| **Code erzeugen**: Konstruktor mit allen Attributen, Getter/Setter, `toString()`, `equals()`/`hashCode()` (mit Vorschau) | Rechtsklick Klasse/Editor → Gemini → Code erzeugen |
| **Code-Bausteine**: for, while, if/else, for-each, switch, try/catch …, eingefügt an der Cursorposition | Rechtsklick im Editor → Code-Baustein einfügen |
| **Neue Klasse aus Vorlage**: leere Klasse, Klasse mit main, Datenklasse, Verwaltungsklasse mit ArrayList | Werkzeuge → Gemini Prompt Engine |
| **Stil-Check**: Namenskonventionen, fehlende Kommentare, public-Attribute, lange Methoden, leere catch-Blöcke, `System.exit` | Klasse, Projekt, Leiste |
| **Auto-Checker**: ruft Methoden auf und vergleicht die Ergebnisse mit den Vorgaben der Lehrkraft | Werkzeuge, Leiste |
| **Objekt anschaulich anzeigen**: Attribute als Tabelle, Arrays als Kästchenreihe mit Index, Button „Gemini: Zustand erklären“ | Rechtsklick auf ein Objekt in der Objektleiste |
| **Automatische Sicherung**: bei jedem Übersetzen, nur bei Änderungen, die letzten 30 je Projekt | Werkzeuge → Sicherungen öffnen |
| **Abgabe exportieren**: ZIP (ohne .class) plus HTML mit allen Quelltexten, Name und Datum (im Browser als PDF druckbar) | Werkzeuge |
| **Lernstatistik**: Übersetzungen, Fehlerquote, häufigste Fehlerarten, genutzte Hilfestufen. Bleibt nur lokal. | Werkzeuge |

### Gemini direkt in BlueJs Oberfläche
| # | Element | Weg |
|---|---|---|
| 1 | **„?“-Knopf an der Fehlerzeile**: oranger Knopf rechts neben der Zeile mit dem Compilerfehler; folgt beim Scrollen; Klick öffnet die Hilfestufen | offizielle API `getLocationFromScreenPos` plus Fenstersuche |
| 2 | **Hilfe-Tab im BlueJ-Fenster**: Fehler mit Erklärung, farbige Hilfestufen-Buttons, Werkzeuge, Stil-Hinweise, Aufgabe; aktualisiert sich nach jedem Übersetzen | offiziell: `BProject.openWebViewTab` + lokaler Mini-Webserver (nur 127.0.0.1, mit Zufallsschlüssel) |
| 3 | **Kleine Einblendungen**: „✨ Gemini: erklären“ nach dem Markieren von Code, Kurzerklärung des Fehlers in der Statuszeile des Editors | Statuszeile offiziell, Auswahl-Popup über Nr. 4 |
| 4 | **Buttons in BlueJs eigenen Fenstern**: „Gemini“ unter „Übersetzen“ im Hauptfenster, „Gemini“ in der Editor-Werkzeugleiste, Hilfe-Buttons und Offline-Erklärung **direkt im Fehler-Popup des Editors**, Tastenkürzel ⌘⌥1/2/3 (Windows: Strg+Alt) und ⌘⌥E | **inoffiziell** über den JavaFX-Szenengraphen |

**Zu Nr. 4:** Die Extension-API sieht Eingriffe in BlueJs Fenster nicht vor. Plugin und BlueJ laufen aber in derselben
Java-Umgebung, deshalb erreicht das Plugin alle Fenster über `javafx.stage.Window.getWindows()`.
Die Ankerpunkte stammen aus BlueJs Quellcode (github.com/k-pet-group/BlueJ-Greenfoot), Stand BlueJ 6.0.x:

| Ort | Klasse in BlueJ | Anker |
|---|---|---|
| Hauptfenster, Werkzeugspalte links | `bluej.pkgmgr.PkgMgrFrame` (`toolPanel`/`topButtons`) | VBox `.pmf-tools-top` |
| Editor-Werkzeugleiste | `bluej.editor.flow.FlowEditor#createToolbar` | TilePane `.flow-top-bar-buttons` |
| Fehler-Popup im Editor | `FlowEditor.ErrorDisplay#createPopup` (`PopupControl`) | VBox `.java-error-popup`, Text in `.error-label` |
| Klassenname eines Editor-Tabs | `bluej.editor.stride.FlowFXTab` (Titel als Label im Tab-Graphic), `FXTabbedEditor` (TabPane, Fenstertitel „Klasse - Projekt“) | `.tab-pane` |

Fehlt ein Anker, etwa weil ein BlueJ-Update etwas umgebaut hat, wird der Eingriff einfach übersprungen. Menüs, schwebende Leiste,
Fehlerhilfe-Fenster und Hilfe-Tab funktionieren unabhängig davon. Alles lässt sich in den Einstellungen einzeln abschalten.

Gut zu wissen: Laut BlueJ-Quellcode (`FlowEditorPane.getLineBoundsOnScreen`) liefert die API Bildschirmkoordinaten in
Geräte-Pixeln, also JavaFX-Koordinaten × `renderScale` (auf dem Retina-Mac × 2). Das Plugin rechnet das um.

### Lehrkraft-Modus
Legt man im BlueJ-Projekt einen Ordner `gemini-prompts/` an (Werkzeuge → Ordner öffnen → Lehrkraft-Ordner),
wird er mit dem Projekt an die Schülerinnen und Schüler weitergegeben:

- `aufgabe.txt`: die Aufgabenstellung. Sie landet als `{{TASK}}` in den Hilfe-Prompts. Ohne diese Datei wird BlueJs `README.TXT` verwendet.
- `pruefungen.txt`: die Prüfungen für den Auto-Checker, eine pro Zeile:
  ```
  Rechner.addiere(2, 3) == 5
  Begruessung.text("Anna") == "Hallo Anna"
  new Konto(100).getStand() == 100
  ```
  Nicht-statische Methoden ohne `new …(…)` werden auf einem Objekt aus dem parameterlosen Konstruktor aufgerufen.
  Jeder Aufruf hat ein Zeitlimit von 5 Sekunden (Schutz vor Endlosschleifen).
- `*.prompt`: eigene Vorlagen. Bei gleichem Dateinamen ersetzt eine Projektvorlage die Standardvorlage,
  z. B. `30-hilfe-viel.prompt` mit „keine fertige Lösung“ für eine Klausurvorbereitung.

## Bauen und installieren (macOS)

```sh
./install.sh        # baut build/GeminiPromptEngine.jar und kopiert sie nach ~/Library/Preferences/org.bluej/extensions2
```

Danach BlueJ **neu starten**. Unter *Hilfe → Installierte Erweiterungen* sollte „Gemini Prompt Engine 3.0.0“ stehen.

Zum Bauen braucht man nur ein JDK ab Version 17 und eine BlueJ-Installation. Maven oder Gradle sind nicht nötig.
Unter Windows oder Linux setzt man `BLUEJ_LIB=<BlueJ>/lib ./build.sh` und kopiert die JAR an einen der folgenden Orte.

| Geltungsbereich | macOS | Windows | Linux |
|---|---|---|---|
| Nur ich | `~/Library/Preferences/org.bluej/extensions2/` | `%USERPROFILE%\bluej\extensions2\` | `~/.bluej/extensions2/` |
| Alle Benutzer (z. B. Schul-Image) | `/Applications/BlueJ.app/Contents/Java/extensions2/` | `<BlueJ>\lib\extensions2\` | `<BlueJ>/lib/extensions2/` |
| Nur ein Projekt | `<Projekt>/extensions2/` | ebenso | ebenso |

## Vorlagen anpassen (Prompt Engine)

Die Vorlagen liegen in `~/Library/Preferences/org.bluej/gemini-prompt-engine/templates/*.prompt`.
Code-Bausteine (`snippets/`) und Klassenvorlagen (`klassenvorlagen/`, Platzhalter `$NAME$`) liegen daneben.
Bei allen ist die erste Zeile `// title: …` der Menütext.
Beim ersten Start werden sie automatisch angelegt. Jede Datei, die man dort ablegt, erscheint nach
*Vorlagen neu laden* als eigener Menüeintrag.

```
# title: Hilfe: wenig (nur ein Denkanstoß)   ← Menütext
# scope: project                             ← project | class | selection
# button: Wenig Hilfe                        ← optional: Button im Fehlerhilfe-Fenster
# input: Deine Frage                         ← optional: fragt vorher nach {{INPUT}}
# level: 1                                   ← optional: Stufe 1–3 für die Hilfe-Treppe
---
Prompt-Text …
```

| Platzhalter | Inhalt |
|---|---|
| `{{PROJECT_SOURCES}}` | Quelltext aller Klassen aller Pakete, mit Zeilennummern wie in BlueJ. Ungespeicherte Änderungen aus offenen Editoren sind enthalten. |
| `{{ERRORS}}` | alle bekannten Compilermeldungen im Projekt |
| `{{FOCUS}}` | der konkrete Fehler (aus dem Fehlerhilfe-Fenster) bzw. „Ich arbeite gerade an Klasse X“ |
| `{{PROJECT_NAME}}`, `{{CLASS_NAME}}` | Namen |
| `{{SOURCE}}`, `{{CLASS_ERRORS}}` | Quelltext bzw. Fehler nur der gewählten Klasse |
| `{{SELECTION}}` | im Editor markierter Text |
| `{{INPUT}}` | Eingabe des Benutzers |
| `{{TASK}}` | Aufgabenstellung (`gemini-prompts/aufgabe.txt` oder `README.TXT`) |

---

## Recherche: Was eine BlueJ-Erweiterung kann und was nicht

Grundlage: BlueJ 6.0.1 (lokal per `javap` analysiert), Extension-API **3.4**, die Doku
<https://bluej.org/extensions/writingextensions2.html> und der BlueJ-Quellcode
<https://github.com/k-pet-group/BlueJ-Greenfoot>.

### Was man braucht

- **JDK 17+** zum Kompilieren. BlueJ 6 läuft selbst auf einem mitgelieferten Temurin 21 mit JavaFX 23.
- **`bluej.jar`** aus der BlueJ-Installation enthält die API (`bluej.extensions2.*`). Eine separate
  `bluejext2.jar` gibt es in BlueJ 6 nicht mehr. Außerdem werden die `javafx-*.jar` aus demselben Ordner benötigt.
  Beides dient nur zum Kompilieren und wird nicht mit ausgeliefert.
- Eine Klasse, die von `bluej.extensions2.Extension` erbt, mit
  `isCompatible()`, `startup(BlueJ)`, `getName()`, `getVersion()` und optional `terminate()`, `getDescription()`, `getURL()`.
- Eine **JAR mit `Main-Class: <Extension-Klasse>`** im Manifest.
- **Fremdbibliotheken** muss man selbst in die JAR packen. Der Classloader der Extension lässt von BlueJ nur `bluej.*`
  durch, dazu JDK und JavaFX. Guava, HttpClient usw. aus BlueJ sind unsichtbar.
  Dieses Plugin kommt deshalb ganz ohne Abhängigkeiten aus.
- Die API-Version liefern `getExtensionsAPIVersionMajor()` und `getExtensionsAPIVersionMinor()`; in BlueJ 6.0.1 ist das 3.4.
  Die alten Konstanten `VERSION_MAJOR` und `VERSION_MINOR` gibt es nicht mehr.
- Die alte API `bluej.extensions` (Swing, BlueJ ≤ 4) läuft in BlueJ 5/6 **nicht**.

### Was man bearbeiten kann ✅

- **Menüs:** Werkzeuge-Menü, Paket-Kontextmenü, Klassen-Kontextmenü und Objekt-Kontextmenü (Objektleiste).
  Seit API 3.4 kommt das **Rechtsklick-Menü im Java-Editor** dazu. Untermenüs sind möglich.
- **Einstellungsseite** unter Einstellungen → Erweiterungen (`PreferenceGenerator`, JavaFX-`Pane`).
  Werte speichert man mit `get/setExtensionPropertyString`; sie landen im Klartext in `bluej.properties`.
- **Ereignisse:** BlueJ bereit, Paket geöffnet und geschlossen, Übersetzung gestartet, Fehler, Warnung, Erfolg
  (mit Datei, Zeile und Meldung), Klassenstatus geändert, umbenannt oder gelöscht, Methodenaufruf beendet (mit Ergebnis).
- **Projekte und Pakete:** öffnen, anlegen, speichern, schließen, Pakete anlegen, Klassen auflisten und anlegen
  (die `.java`-Datei muss vorher existieren), übersetzen, die VM neu starten.
- **Klassen:** Quelldatei, `.class`-Datei, Reflection (Methoden, Konstruktoren, Felder, Oberklasse), Umwandlung Java ↔ Stride, Löschen.
- **Objektleiste:** Objekte erzeugen, Methoden aufrufen, Feldwerte lesen, Objekte hinzufügen und entfernen.
- **Java-Editor:** Text lesen und ersetzen, Auswahl und Cursor lesen und setzen, schreibgeschützt schalten,
  Meldung in der Statuszeile, speichern und neu laden, Bildschirmposition, `DocumentListener` für Textänderungen.
  Zeilen und Spalten von `TextLocation` zählen ab 0.
- **Eigene Fenster:** beliebige JavaFX-`Stage`s, z. B. das Fehlerhilfe-Fenster dieses Plugins, sowie
  `BProject.openWebViewTab(url)` für einen Web-Tab im Editorfenster.
- **Dateizuordnungen:** `ExternalFileLauncher` legt fest, welches Programm fremde Dateitypen öffnet.

### Was man nicht bearbeiten kann ❌

- **Keine Buttons in der Werkzeugleiste**, keine Seitenleisten oder Panels im Hauptfenster, keine Einträge im Ansicht-Menü.
- **Keine Buttons oder Markierungen neben Fehlermeldungen** im Editor und keine Inline-Hinweise.
  Dieses Plugin nutzt deshalb ein eigenes „Fehlerhilfe“-Fenster.
- **Keine Tastenkürzel im Editor.** Dafür gibt es einen offenen Feature-Request: BlueJ-Greenfoot-Issue #2487.
- **Kein Syntax-Highlighting** und keine eigene Editor-Oberfläche. Einstellbar ist nur die Stärke der Scope-Farben.
- **Kein Ändern des Klassendiagramms**, also weder Darstellung noch Farben der Klassenkästen.
- **Stride-Editor:** kein Zugriff auf den Text, nur Position und XPath eines Elements.
- **Nur die erste Fehlermeldung je Übersetzung:** BlueJ meldet Extensions pro Klasse meist nur den ersten Fehler,
  nicht alle Folgefehler.
- **Kein Hot-Reload:** Nach dem Austauschen der JAR muss BlueJ neu gestartet werden.
- **Threading:** Die ganze API ist für den JavaFX-Thread gedacht. Lange Arbeiten laufen in eigenen Threads,
  die Ergebnisse kommen per `Platform.runLater` zurück. `startup()` muss schnell zurückkehren.

### Entscheidung: kein API-Client

Gemini wird bewusst **nicht über die API** angesprochen. Ein API-Schlüssel ist in der Schule meist nicht
verfügbar oder erlaubt. Ein vorbefülltes Eingabefeld per URL bietet gemini.google.com offiziell nicht an.
Deshalb läuft die Übergabe über die Zwischenablage und den Standardbrowser. Der Browser wird per `open`,
`rundll32` oder `xdg-open` gestartet, nicht über AWT, damit es auf macOS nicht mit JavaFX kollidiert.
