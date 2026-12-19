#!/bin/sh
# her panel hung (src/live/fsttm/app/Watchdog.java): the watchdog that dumps and restarts her: plain Java, no Android or Gradle.
set -e
cd "$(dirname "$0")/.."
out=$(mktemp -d)
javac -nowarn -d "$out" src/live/fsttm/app/Watchdog.java src-test/live/fsttm/app/WatchdogTest.java
java -cp "$out" live.fsttm.app.WatchdogTest
rm -rf "$out"
