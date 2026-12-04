#!/bin/sh
# Baut die Extension und installiert sie für den aktuellen Benutzer (macOS).
# Danach BlueJ neu starten. Andere Orte: siehe README.md.
set -e
cd "$(dirname "$0")"
./build.sh
DEST="$HOME/Library/Preferences/org.bluej/extensions2"
mkdir -p "$DEST"
# Erst daneben kopieren, dann umbenennen: Ein laufendes BlueJ liest weiter die alte Datei,
# statt an einer halb überschriebenen JAR zu scheitern (NoClassDefFoundError / "invalid LOC header").
cp build/GeminiPromptEngine.jar "$DEST/.GeminiPromptEngine.jar.neu"
mv -f "$DEST/.GeminiPromptEngine.jar.neu" "$DEST/GeminiPromptEngine.jar"
echo "Installiert nach: $DEST/GeminiPromptEngine.jar"
if pgrep -f "BlueJ.app/Contents/MacOS/BlueJ\|bluej.Boot" >/dev/null 2>&1; then
  echo "Hinweis: BlueJ läuft gerade – die neue Version gilt erst nach einem Neustart von BlueJ."
else
  echo "BlueJ jetzt starten."
fi
