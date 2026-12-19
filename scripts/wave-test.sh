#!/bin/sh
# Sight's wave (src/live/fsttm/app/Wave.java): a hand waved at her camera beckons her: plain Java, no Android or Gradle.
set -e
cd "$(dirname "$0")/.."
out=$(mktemp -d)
javac -nowarn -d "$out" src/live/fsttm/app/Wave.java src-test/live/fsttm/app/WaveTest.java
java -cp "$out" live.fsttm.app.WaveTest
rm -rf "$out"
