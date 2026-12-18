#!/bin/sh
# Her start screen's words (src/live/fsttm/app/Waking.java), and her own pages loaded as written (NoLoadDataTest):
# plain Java, no Android.
set -e
cd "$(dirname "$0")/.."
out=$(mktemp -d)
javac -nowarn -d "$out" src/live/fsttm/app/Waking.java src-test/live/fsttm/app/WakingTest.java src-test/live/fsttm/app/NoLoadDataTest.java
java -cp "$out" live.fsttm.app.WakingTest
java -cp "$out" live.fsttm.app.NoLoadDataTest
rm -rf "$out"
