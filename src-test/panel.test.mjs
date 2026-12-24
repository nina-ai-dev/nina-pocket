// node --test src-test/panel.test.mjs (scripts/report-test.sh): the card's panel is her own page's, never another
// Nina's on 8770. CONTROL: the line it replaced (:8770 always) fails the first test.
import test from "node:test";
import assert from "node:assert/strict";
import { readFileSync } from "node:fs";
import { panelOf } from "../plugin/web/panel.js";

const page = (origin, extra = {}) => { const u = new URL(origin); return { location: { origin: u.origin, port: u.port, hostname: u.hostname }, ...extra }; };

test("on her own page from a panel on another port (nina-local, Nina Qt): that panel, not 8770", () => {
  assert.equal(panelOf(page("http://127.0.0.1:41187", { NINA_PANEL: "http://127.0.0.1:41187" })), "http://127.0.0.1:41187");
});
test("on her panel's page on 8770: its origin", () => {
  assert.equal(panelOf(page("http://192.0.2.7:8770")), "http://192.0.2.7:8770");
});
test("on another page of the host (Home Assistant's): the host's 8770", () => {
  assert.equal(panelOf(page("http://192.0.2.7:8123")), "http://192.0.2.7:8770");
});
test("the card asks her panel only through panelOf, and builds no :8770 of its own", () => {
  const card = readFileSync(new URL("../plugin/web/android-card.js", import.meta.url), "utf8");
  assert.match(card, /import \{ panelOf \} from "\.\/panel\.js"/);
  assert.doesNotMatch(card, /8770/);
});
