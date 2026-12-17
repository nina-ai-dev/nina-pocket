#!/bin/sh
# Her start screen's words (src/live/fsttm/app/Waking.java): plain Java, no Android.
set -e
cd "$(dirname "$0")/.."
out=$(mktemp -d)
javac -nowarn -d "$out" src/live/fsttm/app/Waking.java src-test/live/fsttm/app/WakingTest.java
java -cp "$out" live.fsttm.app.WakingTest
rm -rf "$out"
