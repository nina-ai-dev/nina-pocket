#!/bin/sh
# A plugin's look (src/live/fsttm/app/ScanFound.java: the types it takes, each service's JSON): plain Java, no Android.
set -e
cd "$(dirname "$0")/.."
out=$(mktemp -d)
javac -nowarn -d "$out" src/live/fsttm/app/ScanFound.java src-test/live/fsttm/app/ScanFoundTest.java
java -cp "$out" live.fsttm.app.ScanFoundTest
rm -rf "$out"
