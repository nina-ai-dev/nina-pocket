#!/bin/sh
# Report an answer's text (plugin/web/report.js) from a fixture conversation: Node's test runner, no Android.
set -e
cd "$(dirname "$0")/.."
node --test src-test/report.test.mjs src-test/panel.test.mjs
