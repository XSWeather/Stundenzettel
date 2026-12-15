#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")"

APP="Stundenzettel"
VERSION="2.4.0"
VENDOR="YooProject"
MAIN="dev.yooproject.Main"
MODULES="java.base,java.desktop,java.logging,java.net.http,java.sql,jdk.httpserver,jdk.crypto.ec,jdk.localedata"
JLINK="--strip-debug --no-header-files --no-man-pages --include-locales=de,en,ru,uk"

fail() { echo "Fehler: $*" >&2; exit 1; }
JDK_HOME=$("$(dirname "$0")/find-jdk.sh" 22) || fail "JDK 22 nicht gefunden. Bitte installieren oder JAVA_HOME setzen."
export JAVA_HOME="$JDK_HOME"
export PATH="$JDK_HOME/bin:$PATH"
command -v jpackage >/dev/null || fail "jpackage nicht gefunden. Bitte ein vollständiges JDK 22 installieren."
major=$(javac -version 2>&1 | grep -Eo '[0-9]+' | head -1)
[ "$major" -ge 22 ] || fail "JDK 22 oder neuer wird benötigt (gefunden: $major)."

./deps.sh
echo "› Kompilieren"
rm -rf build dist
mkdir -p build/classes build/input dist
find src/main/java -name '*.java' > build/sources.txt
javac --release 22 -encoding UTF-8 -Xlint:all -Xlint:-serial -d build/classes @build/sources.txt
cp -R src/main/resources/. build/classes/
cp lib/sqlite-jdbc-*.jar build/input/
printf 'Class-Path: %s\n' "$(cd build/input && ls sqlite-jdbc-*.jar)" > build/manifest.txt
jar --create --file "build/input/$APP.jar" --main-class "$MAIN" --manifest build/manifest.txt -C build/classes .
cp build/input/*.jar dist/

common=(
  --name "$APP" --app-version "$VERSION" --vendor "$VENDOR"
  --description "Arbeitszeiterfassung mit Stempeluhr und signierten Monatsberichten"
  --copyright "© $(date +%Y) $VENDOR"
  --input build/input --main-jar "$APP.jar" --main-class "$MAIN"
  --add-modules "$MODULES" --jlink-options "$JLINK"
  --java-options "-Dfile.encoding=UTF-8" --java-options "-Xmx512m"
  --dest dist
)

case "$(uname -s)" in
  Darwin)
    echo "› macOS-App"
    jpackage "${common[@]}" --type app-image --icon packaging/macos/Stundenzettel.icns --mac-package-name "$APP"
    echo "› DMG-Installer"
    jpackage "${common[@]}" --type dmg --icon packaging/macos/Stundenzettel.icns --mac-package-name "$APP"
    ;;
  Linux)
    echo "› Linux-App (portabel)"
    jpackage "${common[@]}" --type app-image --icon packaging/linux/Stundenzettel.png
    if command -v dpkg-deb >/dev/null && ! command -v fakeroot >/dev/null; then
      echo "Hinweis: Für das DEB-Paket fehlt fakeroot →  sudo apt install fakeroot"
    fi
    if command -v dpkg-deb >/dev/null && command -v fakeroot >/dev/null; then
      echo "› DEB-Paket (Ubuntu/Debian)"
      jpackage "${common[@]}" --type deb --icon packaging/linux/Stundenzettel.png \
        --linux-shortcut --linux-menu-group "Office" --linux-app-category "office" \
        --linux-package-name stundenzettel --linux-deb-maintainer "support@yooproject.dev"
    fi
    if command -v rpmbuild >/dev/null; then
      echo "› RPM-Paket (Fedora/openSUSE)"
      jpackage "${common[@]}" --type rpm --icon packaging/linux/Stundenzettel.png \
        --linux-shortcut --linux-menu-group "Office" --linux-package-name stundenzettel
    fi
    ;;
  *) fail "Unbekanntes System. Unter Windows bitte build.cmd verwenden." ;;
esac

echo
echo "Fertig. Ergebnis im Ordner dist/:"
ls -1 dist
