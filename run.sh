#!/usr/bin/env bash
# Startet Stundenzettel aus dem Quellcode.
#   ./run.sh         normal starten (echte Daten)
#   ./run.sh demo    mit Beispieldaten in build/demo-data (Anmeldung: anna@demo.de / Demo-Zugang-2026)
set -euo pipefail
cd "$(dirname "$0")"
JDK_HOME=$(./find-jdk.sh 22)
export JAVA_HOME="$JDK_HOME"
export PATH="$JDK_HOME/bin:$PATH"
./deps.sh
rm -rf build/run && mkdir -p build/run
find src/main/java -name '*.java' > build/run-sources.txt
javac --release 22 -encoding UTF-8 -d build/run @build/run-sources.txt
cp -R src/main/resources/. build/run/
OPTS=(-Dfile.encoding=UTF-8)
if [ "${1:-}" = "demo" ]; then
  OPTS+=(-Dstundenzettel.demo=true "-Dstundenzettel.home=$PWD/build/demo-data")
  echo "Demo-Modus: anna@demo.de / Demo-Zugang-2026 (Administrator)"
fi
exec java "${OPTS[@]}" -cp "build/run:$(ls lib/sqlite-jdbc-*.jar | head -1)" dev.yooproject.Main
