#!/usr/bin/env sh
set -eu
SCRIPT_DIR="$(cd "$(dirname "$0")" && pwd)"
WRAPPER_JAR="$SCRIPT_DIR/gradle/wrapper/gradle-wrapper.jar"

if [ -f "$WRAPPER_JAR" ]; then
  exec "${JAVA_HOME:+$JAVA_HOME/bin/}java" -Xmx1536m -jar "$WRAPPER_JAR" "$@"
elif command -v gradle >/dev/null 2>&1; then
  exec gradle "$@"
else
  echo "ERROR: Neither gradle/wrapper/gradle-wrapper.jar nor system 'gradle' was found." >&2
  echo "Open this project in Android Studio or run via GitHub Actions (.github/workflows/build-apk.yml)." >&2
  exit 1
fi
