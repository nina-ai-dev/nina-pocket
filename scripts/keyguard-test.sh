#!/bin/sh
# A tablet's swipe lock screen lifted while she runs (src/live/fsttm/app/Keyguard.java): plain Java, no Android.
set -e
cd "$(dirname "$0")/.."
out=$(mktemp -d)
javac -nowarn -d "$out" src/live/fsttm/app/Keyguard.java src-test/live/fsttm/app/KeyguardTest.java
java -cp "$out" live.fsttm.app.KeyguardTest
rm -rf "$out"
