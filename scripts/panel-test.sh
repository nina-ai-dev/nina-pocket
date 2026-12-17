#!/bin/sh
# Her panel waited for before her page loads (src/live/fsttm/app/PanelWait.java): plain Java, no Android. Its panel
# comes 10 s late by default (an argument: another delay in ms).
set -e
cd "$(dirname "$0")/.."
out=$(mktemp -d)
javac -nowarn -d "$out" src/live/fsttm/app/PanelWait.java src-test/live/fsttm/app/PanelWaitTest.java
java -cp "$out" live.fsttm.app.PanelWaitTest "$@"
rm -rf "$out"
