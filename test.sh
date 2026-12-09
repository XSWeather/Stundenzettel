#!/usr/bin/env bash
# Kompiliert Programm und Tests und startet alle JUnit-Tests (ohne Maven).
# Mit Maven geht dasselbe mit:  mvn test
set -euo pipefail
cd "$(dirname "$0")"
JDK_HOME=$(./find-jdk.sh 22)
export JAVA_HOME="$JDK_HOME"
export PATH="$JDK_HOME/bin:$PATH"
./deps.sh --test

rm -rf build/test && mkdir -p build/test/classes build/test/test-classes
find src/main/java -name '*.java' > build/test/main-sources.txt
javac --release 22 -encoding UTF-8 -d build/test/classes @build/test/main-sources.txt
cp -R src/main/resources/. build/test/classes/
find src/test/java -name '*.java' > build/test/test-sources.txt
CONSOLE=$(ls lib/test/junit-platform-console-standalone-*.jar | head -1)
javac --release 22 -encoding UTF-8 -cp "build/test/classes:$CONSOLE" -d build/test/test-classes @build/test/test-sources.txt

java -Dfile.encoding=UTF-8 -Djava.awt.headless=true -jar "$CONSOLE" execute \
  --class-path "build/test/classes:build/test/test-classes:$(ls lib/sqlite-jdbc-*.jar | head -1)" \
  --scan-class-path build/test/test-classes --details=tree --disable-banner
