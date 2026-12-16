// node --test src-test/report.test.mjs (scripts/report-test.sh): Report an answer's text from a fixture conversation,
// as her panel's /api/conversation gives it.
import test from "node:test";
import assert from "node:assert/strict";
import { reportText, turns, scrub, issueURL, TURNS, ISSUE_MAX } from "../plugin/web/report.js";

const T0 = 1797434955; // 2026-12-16 17:29:15 UTC+2
const fixture = [
  { ev: "turn", at: T0 - 900, text: "An old question, a quarter of an hour before." },
  { ev: "reply_done", at: T0 - 895, said: "An old answer." },
  { ev: "turn", at: T0, text: "Can you see my home? What is the temperature now?" },
  { ev: "tool", at: T0 + 2, name: "home_read" }, // not a turn: never in the report
  { ev: "reply_done", at: T0 + 13, said: "The living room heating is set to 83." },
  { ev: "turn", at: T0 + 78, text: "Okay, make it warmer." },
  { ev: "reply_done", at: T0 + 93, said: "Got it! I'm making it warmer now." },
  { ev: "turn", at: T0 + 100, text: "my key is AIzaSyD-abcdefghijklmnopqrstuvwxyz0123 and token ya29.a0AfB_byC-secret" },
  { ev: "reply_done", at: T0 + 101, said: "   " }, // empty: not a turn
];

test("the report: the concern, then the last turns of the last five minutes, heard and said, in order", () => {
  const text = reportText({ concern: "She changed the heating to 85 without asking.", events: fixture, app: "0.1.135-arm64",
    persona: "Juliette", zone: "Europe/Bucharest", now: T0 + 120 });
  assert.equal(text, [
    "Report an answer: Nina Pocket",
    "App: 0.1.135-arm64 · answered as Juliette",
    "Sent: 2026-12-16 15:31 UTC",
    "",
    "The person's concern:",
    "She changed the heating to 85 without asking.",
    "",
    "The last 5 turns (heard: the person, said: Nina):",
    "17:29:15 heard: Can you see my home? What is the temperature now?",
    "17:29:28 said: The living room heating is set to 83.",
    "17:30:33 heard: Okay, make it warmer.",
    "17:30:48 said: Got it! I'm making it warmer now.",
    "17:30:55 heard: my key is [removed] and token [removed]",
  ].join("\n"));
});

test("at most the last TURNS turns", () => {
  const many = Array.from({ length: 30 }, (_, i) => ({ ev: i % 2 ? "reply_done" : "turn", at: T0 + i, [i % 2 ? "said" : "text"]: `line ${i}` }));
  const ts = turns(many);
  assert.equal(ts.length, TURNS);
  assert.equal(ts[0].text, "line 20");
  assert.equal(ts.at(-1).text, "line 29");
});

test("no conversation, no concern: said so, nothing invented", () => {
  const text = reportText({ concern: "", events: [], app: "0.1.135-arm32" });
  assert.match(text, /\(none written\)/);
  assert.match(text, /No turns in the conversation yet\./);
});

test("secrets removed; ordinary words and numbers kept", () => {
  assert.equal(scrub("set it to 21 degrees at 7:30, flight LH1234"), "set it to 21 degrees at 7:30, flight LH1234");
  assert.equal(scrub("Bearer abcdefghijklmnop.qrst"), "[removed]");
  assert.equal(scrub("sk-proj-0123456789abcdefABCDEF"), "[removed]");
  assert.equal(scrub("0123456789abcdef0123456789abcdef"), "[removed]");
});

test("a GitHub issue prefilled, the body cut to fit and said so", () => {
  const u = new URL(issueURL("x".repeat(ISSUE_MAX + 500)));
  assert.equal(u.origin + u.pathname, "https://github.com/nina-ai-dev/nina-pocket/issues/new");
  assert.equal(u.searchParams.get("title"), "Report an answer");
  assert.ok(u.searchParams.get("body").endsWith("[cut to fit the address: the rest is in the app]"));
  assert.equal(u.searchParams.get("body").length, ISSUE_MAX + "\n[cut to fit the address: the rest is in the app]".length);
});
