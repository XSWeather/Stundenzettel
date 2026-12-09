#!/usr/bin/env bash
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
exec java -cp "build/run:$(ls lib/sqlite-jdbc-*.jar | head -1)" dev.yooproject.Main
