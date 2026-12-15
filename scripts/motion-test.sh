#!/bin/sh
# Sight's motion model (src/live/fsttm/app/Motion.java) against made frames: plain Java, no Android or Gradle.
set -e
cd "$(dirname "$0")/.."
out=$(mktemp -d)
javac -nowarn -d "$out" src/live/fsttm/app/Motion.java src-test/live/fsttm/app/MotionTest.java
java -cp "$out" live.fsttm.app.MotionTest
rm -rf "$out"
