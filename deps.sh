#!/usr/bin/env bash
# Lädt die Bibliotheken von Maven Central nach lib/ und prüft die SHA-1-Prüfsumme.
#   ./deps.sh          SQLite-JDBC-Treiber (für Programm und Installer)
#   ./deps.sh --test   zusätzlich JUnit (für test.sh)
set -euo pipefail
cd "$(dirname "$0")"

SQLITE_VERSION="3.54.1.0"
JUNIT_VERSION="6.1.3"
CENTRAL="https://repo1.maven.org/maven2"

fetch() { # $1 = Pfad in Maven Central, $2 = Zieldatei
  local url="$CENTRAL/$1" target="$2"
  if [ -f "$target" ]; then return 0; fi
  mkdir -p "$(dirname "$target")"
  echo "› Lade $(basename "$target")"
  curl -fsSL --retry 3 -o "$target.part" "$url"
  local expected actual
  expected=$(curl -fsSL --retry 3 "$url.sha1" | cut -c1-40)
  if command -v sha1sum >/dev/null; then actual=$(sha1sum "$target.part" | cut -c1-40)
  else actual=$(shasum -a 1 "$target.part" | cut -c1-40); fi
  if [ "$expected" != "$actual" ]; then
    rm -f "$target.part"
    echo "Fehler: Prüfsumme von $(basename "$target") stimmt nicht ($actual ≠ $expected)." >&2
    exit 1
  fi
  mv "$target.part" "$target"
}

fetch "org/xerial/sqlite-jdbc/$SQLITE_VERSION/sqlite-jdbc-$SQLITE_VERSION.jar" "lib/sqlite-jdbc-$SQLITE_VERSION.jar"
if [ "${1:-}" = "--test" ]; then
  fetch "org/junit/platform/junit-platform-console-standalone/$JUNIT_VERSION/junit-platform-console-standalone-$JUNIT_VERSION.jar" \
        "lib/test/junit-platform-console-standalone-$JUNIT_VERSION.jar"
fi
