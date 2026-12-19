#!/bin/sh
# Sight keeps the screen on only for her page (src/live/fsttm/app/Lit.java): plain Java, no Android or Gradle.
set -e
cd "$(dirname "$0")/.."
out=$(mktemp -d)
javac -nowarn -d "$out" src/live/fsttm/app/Lit.java src-test/live/fsttm/app/LitTest.java
java -cp "$out" live.fsttm.app.LitTest
rm -rf "$out"
