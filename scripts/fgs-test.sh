#!/bin/sh
# BackgroundService's start and stop (src-near/live/fsttm/app/ForegroundStart.java: never a stop before its
# startForeground): plain Java, no Android.
set -e
cd "$(dirname "$0")/.."
out=$(mktemp -d)
javac -nowarn -d "$out" src-near/live/fsttm/app/ForegroundStart.java src-test/live/fsttm/app/ForegroundStartTest.java
java -cp "$out" live.fsttm.app.ForegroundStartTest
rm -rf "$out"
