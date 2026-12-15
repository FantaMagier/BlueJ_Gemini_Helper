#!/bin/sh
# Baut build/GeminiPromptEngine.jar gegen die BlueJ-Installation.
# Optional: BLUEJ_LIB=/pfad/zu/BlueJ/lib ./build.sh   (Windows/Linux: <BlueJ>/lib)
set -e
cd "$(dirname "$0")"
BLUEJ_LIB="${BLUEJ_LIB:-/Applications/BlueJ.app/Contents/Java}"
[ -f "$BLUEJ_LIB/bluej.jar" ] || { echo "bluej.jar nicht gefunden in $BLUEJ_LIB (BLUEJ_LIB setzen)"; exit 1; }

# Die Extension-API (bluej.extensions2) steckt in bluej.jar; JavaFX liegt als Jars daneben.
CP="$BLUEJ_LIB/bluej.jar"
for j in "$BLUEJ_LIB"/javafx-*.jar; do CP="$CP:$j"; done

rm -rf build/classes && mkdir -p build/classes
# Hinweise "OnThread/Tag.Any" stammen aus BlueJs eigenen Annotationen und sind harmlos.
javac --release 17 -encoding UTF-8 -Xlint:all,-serial,-classfile -cp "$CP" -d build/classes $(find src -name '*.java')
# Ressourcen (z. B. javac-messages.properties, erzeugt von tools/GenerateJavacMessages.java) mitnehmen.
(cd src && find . -type f ! -name '*.java' ! -name '.DS_Store' -exec cp {} ../build/classes/{} \;)

printf 'Main-Class: geminiprompt.GeminiPromptExtension\nImplementation-Title: Gemini Prompt Engine\nImplementation-Version: 4.1.0\n' > build/MANIFEST.MF
jar --create --file build/GeminiPromptEngine.jar --manifest build/MANIFEST.MF -C build/classes .
echo "OK: build/GeminiPromptEngine.jar"
