#!/bin/sh
# In auto she holds her display's rotation and follows the device's own turning (src/live/fsttm/app/Turn.java): plain
# Java, no Android or Gradle.
set -e
cd "$(dirname "$0")/.."
out=$(mktemp -d)
javac -nowarn -d "$out" src/live/fsttm/app/Turn.java src-test/live/fsttm/app/TurnTest.java
java -cp "$out" live.fsttm.app.TurnTest
rm -rf "$out"
