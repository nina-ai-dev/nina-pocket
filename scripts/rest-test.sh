#!/bin/sh
# Her wake word resting while nobody is seen (src/live/fsttm/app/Rest.java): plain Java, no Android.
set -e
cd "$(dirname "$0")/.."
out=$(mktemp -d)
javac -nowarn -d "$out" src/live/fsttm/app/Rest.java src-test/live/fsttm/app/RestTest.java
java -cp "$out" live.fsttm.app.RestTest
rm -rf "$out"
