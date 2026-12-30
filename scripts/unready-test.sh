#!/bin/sh
# What the device lacks before her page can show (src/live/fsttm/app/Unready.java): plain Java, no Android.
set -e
cd "$(dirname "$0")/.."
out=$(mktemp -d)
javac -nowarn -d "$out" src/live/fsttm/app/Unready.java src-test/live/fsttm/app/UnreadyTest.java
java -cp "$out" live.fsttm.app.UnreadyTest
rm -rf "$out"
