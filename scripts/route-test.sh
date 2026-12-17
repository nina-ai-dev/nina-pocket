#!/bin/sh
# Her call's sound routed to the headset that is there (src/live/fsttm/app/Route.java): plain Java, no Android.
set -e
cd "$(dirname "$0")/.."
out=$(mktemp -d)
javac -nowarn -d "$out" src/live/fsttm/app/Route.java src-test/live/fsttm/app/RouteTest.java
java -cp "$out" live.fsttm.app.RouteTest
rm -rf "$out"
