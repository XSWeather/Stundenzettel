#!/usr/bin/env bash
min="${1:-22}"
best=""
best_major=0

consider() {
  local home="$1" major
  [ -n "$home" ] && [ -x "$home/bin/javac" ] || return 0
  major=$("$home/bin/javac" -version 2>&1 | grep -Eo '[0-9]+' | head -1)
  [ -n "$major" ] || return 0
  if [ "$major" -ge "$min" ] && [ "$major" -gt "$best_major" ]; then
    best="$home"
    best_major="$major"
  fi
}

consider "${JAVA_HOME:-}"
if command -v javac >/dev/null 2>&1; then
  real=$(readlink -f "$(command -v javac)" 2>/dev/null || command -v javac)
  consider "$(dirname "$(dirname "$real")")"
fi
if [ -x /usr/libexec/java_home ]; then
  consider "$(/usr/libexec/java_home -v "$min"+ 2>/dev/null)"
fi
for dir in /usr/lib/jvm/* /usr/java/* /opt/* /opt/homebrew/opt/*/libexec/openjdk.jdk/Contents/Home \
           /Library/Java/JavaVirtualMachines/*/Contents/Home "$HOME"/.jdks/* "$HOME"/.sdkman/candidates/java/* \
           "$HOME"/Library/Java/JavaVirtualMachines/*/Contents/Home "$HOME"/.gradle/jdks/*; do
  consider "$dir"
done

if [ -z "$best" ]; then
  echo "JDK $min oder neuer nicht gefunden. Bitte installieren (z. B. Temurin $min) oder JAVA_HOME setzen." >&2
  exit 1
fi
echo "JDK $best_major: $best" >&2
echo "$best"
