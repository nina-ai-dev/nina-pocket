// Report an answer (Google Play's rule for an app that makes content with AI; the maintainer, 2026-12-16): the
// person's concern and the last turns of the conversation, as the text they see in full before they send it with their
// own app (Android's share sheet or email, or a GitHub issue prefilled). Nothing is sent from here: there is no server
// (PRIVACY.md). No keys, tokens or device identifiers: only what was heard and said, and what looks like a secret in it
// is removed.

export const TURNS = 10; // the last turns (heard and said) at most
export const WITHIN_S = 5 * 60; // and only those of the last five minutes before the newest one
export const ISSUE_URL = "https://github.com/nina-ai-dev/nina-pocket/issues/new";
export const ISSUE_MAX = 6000; // a GitHub address carries some 8 KB: the body cut to fit, said so

// SECRET: what looks like a key or a token in a turn (a Google API key, a bearer or OAuth token, an OpenAI-style key,
// a long run of hex or base64): removed from the report.
const SECRET = /AIza[0-9A-Za-z_-]{20,}|ya29\.[0-9A-Za-z_.-]+|\bsk-[0-9A-Za-z_-]{16,}|\bBearer\s+[0-9A-Za-z._~+/=-]{12,}|\b[0-9a-f]{32,}\b|\b[0-9A-Za-z+/_-]{40,}={0,2}/g;

export const scrub = (s) => String(s ?? "").replace(SECRET, "[removed]");

// turns: from her panel's /api/conversation events, the heard ("turn") and said ("reply_done") lines, oldest first:
// the last TURNS of those within WITHIN_S of the newest.
export function turns(events) {
  const all = (Array.isArray(events) ? events : [])
    .filter((e) => (e?.ev === "turn" && String(e.text || "").trim()) || (e?.ev === "reply_done" && String(e.said || "").trim()))
    .map((e) => ({ at: Number(e.at) || 0, who: e.ev === "turn" ? "heard" : "said", text: String(e.ev === "turn" ? e.text : e.said).trim() }));
  if (!all.length) return [];
  const newest = Math.max(...all.map((t) => t.at));
  return all.filter((t) => !t.at || newest - t.at <= WITHIN_S).slice(-TURNS);
}

const hhmm = (at, zone) => {
  if (!at) return "--:--";
  try { return new Date(at * 1000).toLocaleTimeString("en-GB", { hour: "2-digit", minute: "2-digit", second: "2-digit", timeZone: zone }); }
  catch { return new Date(at * 1000).toISOString().slice(11, 19); }
};

// reportText: the report as the person sees it and sends it. concern: their words; events: /api/conversation's;
// app: the app's version ("0.1.135-arm64"); persona: who answered ("Nina", "Juliette"); zone: for the times (a test's
// fixed one); now: when (seconds).
export function reportText({ concern, events, app, persona, zone, now }) {
  const ts = turns(events);
  const lines = [
    "Report an answer: Nina Pocket",
    `App: ${app || "unknown version"}${persona ? ` · answered as ${persona}` : ""}`,
    `Sent: ${now ? new Date(now * 1000).toISOString().slice(0, 16).replace("T", " ") + " UTC" : "now"}`,
    "",
    "The person's concern:",
    scrub(String(concern || "").trim()) || "(none written)",
    "",
    ts.length ? `The last ${ts.length === 1 ? "turn" : ts.length + " turns"} (heard: the person, said: Nina):` : "No turns in the conversation yet.",
    ...ts.map((t) => `${hhmm(t.at, zone)} ${t.who}: ${scrub(t.text)}`),
  ];
  return lines.join("\n");
}

// issueURL: a GitHub issue prefilled with the report (the person reviews it there and presses submit).
export function issueURL(text, title = "Report an answer") {
  let body = String(text);
  if (body.length > ISSUE_MAX) body = body.slice(0, ISSUE_MAX) + "\n[cut to fit the address: the rest is in the app]";
  return `${ISSUE_URL}?title=${encodeURIComponent(title)}&labels=${encodeURIComponent("report")}&body=${encodeURIComponent(body)}`;
}
