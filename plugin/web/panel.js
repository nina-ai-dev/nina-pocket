// panelOf: her panel, for this plugin's card. Her own page's first (NINA_PANEL: the page is her panel's, whatever its
// port: nina-local's on a desktop, Nina Qt's window), else the page's own origin on :8770, else this host's :8770 (a
// Home Assistant page beside her). It was :8770 always: on her page from a panel on another port the card asked
// another Nina on this machine (the house's on 8770), its state read and its presses sent there (claudia, 2026-12-24).
// The same order as nina-kiosk's nina-port.js panelOf.
export const panelOf = (g = globalThis) => g.NINA_PANEL ||
  (g.location.port === "8770" ? g.location.origin : `http://${g.location.hostname}:8770`);
