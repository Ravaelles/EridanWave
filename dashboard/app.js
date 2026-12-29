/* Results dashboard: table + per-row win-rate bars, zero dependencies.
 *
 * Sections (keep them separate as this file grows into the research base):
 *   LOAD    - fetch data/history.jsonl, parse one JSON object per line.
 *   MODEL   - group rows per map (per bot in ladder mode), win rates.
 *   TABLE   - render the summary and the full run list.
 *   MODE    - big UMS-maps / Ladder-bots toggle: ums mode shows the
 *             run.sh rows (kind ums|melee), ladder mode shows the
 *             kind=ladder rows scripts/ladder.sh records (map and
 *             enemy both the bot display name, so the per-map summary
 *             IS the per-bot win rate, overall and last-5).
 *
 * Row schema (written by scripts/ums-batch.sh, dashboard-record.sh,
 * and ladder.sh):
 *   {date, kind, map, enemy, result, frames, killed, lost, times_hit,
 *    duration_s, errors}
 * result is VICTORY | DEFEAT | TIMEOUT | NOATTACH | UNKNOWN.
 */
"use strict";

const DATA_URL = "data/history.jsonl";
const WIN = new Set(["VICTORY"]);
const LOSS = new Set(["DEFEAT"]);

/* ---------- LOAD ---------- */

function snapshotRows() {
  return typeof window.HISTORY_DATA !== "undefined" ? window.HISTORY_DATA : [];
}

/* Tolerant JSONL parse (review fix): one corrupt line must not
 * reject the whole history - the Python writers skip bad lines,
 * the browser now matches them. Non-object lines drop too. */
function parseJsonLines(text) {
  const rows = [];
  for (const raw of String(text).split("\n")) {
    const line = raw.trim();
    if (line.length === 0) continue;
    try {
      const row = JSON.parse(line);
      if (row !== null && typeof row === "object") rows.push(row);
    } catch (e) { /* corrupt line: skip, matching the writers */ }
  }
  return rows;
}

async function loadRows() {
  // file:// blocks fetch (CORS) and Chrome logs the blocked request as an
  // error, so never attempt it there: the history.js snapshot that
  // scripts/dashboard-record.sh writes next to this file is loadable from
  // disk, and the file picker covers a dashboard opened without one.
  if (window.location.protocol === "file:") {
    if (snapshotRows().length > 0) return snapshotRows();
    throw new Error("file:// cannot read data/history.jsonl");
  }
  try {
    const res = await fetch(DATA_URL);
    if (!res.ok) throw new Error("HTTP " + res.status);
    const text = await res.text();
    return parseJsonLines(text);
  } catch (e) {
    if (snapshotRows().length > 0) return snapshotRows();
    throw e;
  }
}

/* ---------- MODEL ---------- */

function summarize(rows) {
  // Group by (kind, map) (review fix): UMS and melee rows on a map
  // of the same name no longer merge into one summary line with
  // the earliest row's kind labelled.
  const byMap = new Map();
  for (const r of rows) {
    const key = (r.kind || "?") + "\u0000" + (r.map ?? "");
    if (!byMap.has(key)) byMap.set(key, []);
    byMap.get(key).push(r);
  }

  return [...byMap.entries()].map(([, rs]) => {
    const map = rs[0].map;
    rs.sort((a, b) => (a.date < b.date ? -1 : 1));
    const wins = rs.filter((r) => WIN.has(r.result)).length;
    const losses = rs.filter((r) => LOSS.has(r.result)).length;
    const decided = wins + losses;
    // Form of the last 5 runs, oldest first: V = win, X = loss,
    // · = undecided (TIMEOUT / NOATTACH / UNKNOWN).
    const last5 = rs.slice(-5).map((r) =>
      WIN.has(r.result) ? "V" : (LOSS.has(r.result) ? "X" : "·"));
    const last5Wins = last5.filter((m) => m === "V").length;
    const last5Decided = last5.filter((m) => m !== "·").length;
    return {
      map,
      kind: rs[0].kind || "?",
      runs: rs.length,
      wins,
      losses,
      winPct: decided > 0 ? (100 * wins / decided) : null,
      last5,
      last5Pct: last5Decided > 0 ? (100 * last5Wins / last5Decided) : null,
      last: rs[rs.length - 1].result,
      lastDate: rs[rs.length - 1].date,
    };
  }).sort((a, b) =>
    // Worst-first: lowest Last-5 rate on top, ties broken by lowest
    // overall Win %, undecided maps sink below every known rate.
    cmpRateAsc(a.last5Pct, b.last5Pct) ||
    cmpRateAsc(a.winPct, b.winPct) ||
    String(a.map ?? "").localeCompare(String(b.map ?? "")));
}

// Ascending rate comparison with unknown (null) sinking below every
// known rate: a map with no decided games carries no losing signal,
// so it must not top the "where we lose" list.
function cmpRateAsc(a, b) {
  if (a === null && b === null) return 0;
  if (a === null) return 1;
  if (b === null) return -1;
  return a - b;
}

function fmt(v) {
  return v === null || v === undefined ? "–" : String(v);
}

/* Date-only display (owner order 2026-12-29): recorded stamps are
 * full ISO instants; the tables read the calendar day. */
function fmtDate(v) {
  return v === null || v === undefined ? "–" : String(v).slice(0, 10);
}

/* Recent-matches stamp (owner order 2026-12-29): date + HH:mm. */
function fmtDateTime(v) {
  return v === null || v === undefined ? "–" : String(v).slice(0, 16).replace("T", " ");
}

/* Display name only (owner order 2026-12-29): strip the repo path
 * prefixes writers record, so the tables read bare map names.
 * Grouping keys keep the raw recorded map value. */
function cleanMapName(map) {
  return String(map ?? "")
    .replace(/^maps\/ums\/rav\//, "")
    .replace(/^ums\/rav\//, "")
    .replace(/^(protoss|terran|zerg)\//i, "");
}

/* ---------- TABLE ---------- */

/* Every interpolated row field is escaped: map/bot names come from
 * launcher display names and user-picked JSONL files, never markup. */
function escapeHtml(value) {
  return String(value ?? "").replace(/[&<>"']/g, (c) =>
    ({ "&": "&amp;", "<": "&lt;", ">": "&gt;", '"': "&quot;", "'": "&#39;" }[c]));
}

function renderSummary(rows) {
  const tb = document.querySelector("#summary tbody");
  tb.innerHTML = "";
  for (const s of summarize(rows)) {
    const tr = document.createElement("tr");
    const cls = WIN.has(s.last) ? "win" : (LOSS.has(s.last) ? "loss" : "other");
    tr.className = cls;
    tr.innerHTML =
      `<td>${escapeHtml(cleanMapName(s.map))}</td><td>${escapeHtml(s.kind)}</td>` +
      `<td class="num">${s.runs}</td><td class="num">${s.wins}</td>` +
      `<td class="num">${s.losses}</td>` +
      `<td class="winrate">${winBar(s.winPct)}</td>` +
      `<td class="form">${formHtml(s.last5)}</td>` +
      `<td class="result">${escapeHtml(s.last)}</td><td>${escapeHtml(fmtDate(s.lastDate))}</td>`;
    tb.appendChild(tr);
  }
}

function winBar(winPct) {
  if (winPct === null) return "–";
  const pct = Math.round(winPct);
  const cls = winPct >= 50 ? "fill hi" : "fill lo";
  return `<span class="bar"><span class="${cls}" style="width:${pct}%"></span></span> ` +
    `<span class="num">${pct}%</span>`;
}

function formHtml(last5) {
  return last5.map((m) =>
    m === "V" ? `<span class="fwin">V</span>`
      : m === "X" ? `<span class="floss">X</span>`
        : `<span class="fother">·</span>`).join(" ");
}

/* data-key encoding must survive lone-surrogate strings (a picked
 * JSONL can carry \ud800): encodeURIComponent throws on those. */
function encodeRunKey(key) {
  try {
    return encodeURIComponent(key);
  } catch (e) {
    return encodeURIComponent(key.replace(/[\uD800-\uDFFF]/g, "?"));
  }
}

/* Numeric cells go through escapeHtml too (review fix): a picked or
 * hand-edited history file can carry string-typed values, and fmt
 * alone would inject them as markup. */
function fmtNum(v) {
  return escapeHtml(fmt(v));
}

function renderRuns(rows) {
  const tb = document.querySelector("#runs tbody");
  tb.innerHTML = "";
  const sorted = [...rows].sort((a, b) => (a.date < b.date ? 1 : -1));
  for (const r of sorted) {
    const tr = document.createElement("tr");
    tr.className = WIN.has(r.result) ? "win" : (LOSS.has(r.result) ? "loss" : "other");
    tr.innerHTML =
      `<td>${escapeHtml(fmtDateTime(r.date))}</td><td>${escapeHtml(cleanMapName(r.map))}</td><td class="result">${escapeHtml(r.result)}</td>` +
      `<td class="num">${fmtNum(r.frames)}</td><td class="num">${fmtNum(r.killed)}</td>` +
      `<td class="num">${fmtNum(r.lost)}</td><td class="num times-hit">${fmtNum(r.times_hit)}</td>` +
      `<td class="num">${fmtNum(r.duration_s)}</td>` +
      `<td class="actions"><button class="trash" title="Remove this run from the dashboard" ` +
      `data-key="${encodeRunKey(runKey(r))}">\u{1F5D1}</button></td>`;
    tb.appendChild(tr);
  }
  renderCounts(rows);
}

function renderCounts(rows) {
  const hidden = hiddenRunKeys().size;
  const counts = document.querySelector("#counts");
  counts.textContent = `${rows.length} runs shown` + (hidden > 0 ? ` (${hidden} removed)` : "");
  const restore = document.querySelector("#restore");
  restore.style.display = hidden > 0 ? "inline" : "none";
  restore.textContent = `Restore ${hidden} removed`;
}

/* ---------- main ---------- */

let ALL_ROWS = [];

/* A run the owner removed from the dashboard. The history file itself is
 * never touched (the browser cannot rewrite it); the key lives in
 * localStorage, so the removal survives reloads in this browser. */
const HIDDEN_KEY = "eridanwave.dashboard.removedRuns";

/* Run identity (review fix): JSON-encoded fields (a "|" inside a
 * map name cannot collide two runs into one key) with lone
 * surrogates sanitized HERE - the single truth both the filter
 * check and the trash button's stored key go through, so the
 * encode fallback can never diverge from the compared key. */
function runKey(r) {
  const clean = (v) => String(v ?? "").replace(/[\uD800-\uDFFF]/g, "?");

  return JSON.stringify([clean(r.date), clean(r.map), clean(r.result), r.frames]);
}

function hiddenRunKeys() {
  try {
    return new Set(JSON.parse(localStorage.getItem(HIDDEN_KEY) || "[]"));
  } catch (e) {
    return new Set();
  }
}

function saveHiddenRunKeys(keys) {
  try {
    localStorage.setItem(HIDDEN_KEY, JSON.stringify([...keys]));
  } catch (e) { /* quota/private mode: removal lasts this session only */ }
}

function removeRun(key) {
  const keys = hiddenRunKeys();
  keys.add(key);
  saveHiddenRunKeys(keys);
  applyFilter();
}

function restoreRemovedRuns() {
  saveHiddenRunKeys(new Set());
  applyFilter();
}

/* ---------- MODE (UMS maps vs ladder bots) ---------- */

const MODE_KEY = "eridanwave.dashboard.mode";
let MODE = "ums";

function storedMode() {
  try {
    return localStorage.getItem(MODE_KEY) === "ladder" ? "ladder" : "ums";
  } catch (e) {
    return "ums";
  }
}

function setMode(mode) {
  MODE = mode === "ladder" ? "ladder" : "ums";
  document.body.dataset.mode = MODE;
  try { localStorage.setItem(MODE_KEY, MODE); } catch (e) { /* private mode: the toggle still works for the session */ }
  document.querySelector("#mode-ums").classList.toggle("active", MODE === "ums");
  document.querySelector("#mode-ladder").classList.toggle("active", MODE === "ladder");
  document.querySelector("#summary-title").textContent =
    MODE === "ladder" ? "Per-bot summary (ladder)" : "Per-map summary";
  document.querySelector("#summary-first-col").textContent =
    MODE === "ladder" ? "Bot" : "Map";
  applyFilter();
}

function applyFilter() {
  const q = document.querySelector("#filter").value.toLowerCase();
  const hidden = hiddenRunKeys();
  const rows = ALL_ROWS.filter((r) =>
    !hidden.has(runKey(r)) &&
    (MODE === "ladder" ? r.kind === "ladder" : (r.kind === "ums" || r.kind === "melee")) &&
    (q === "" || String(r.map ?? "").toLowerCase().includes(q)));
  renderSummary(rows);
  renderRuns(rows);
}

async function refresh() {
  try {
    ALL_ROWS = await loadRows();
  } catch (e) {
    document.querySelector("#counts").textContent =
      "No data yet (" + e.message + "). Play a game through scripts/run.sh, " +
      "serve over HTTP, or pick the file below.";
    document.querySelector("#localfile").style.display = "block";
    return;
  }
  document.querySelector("#localfile").style.display = "none";
  applyFilter();
}

function loadFile(file) {
  const reader = new FileReader();
  reader.onload = () => {
    try {
      ALL_ROWS = parseJsonLines(String(reader.result));
      applyFilter();
    } catch (e) {
      document.querySelector("#counts").textContent = "Could not parse file: " + e.message;
    }
  };
  reader.readAsText(file);
}

document.querySelector("#filepicker").addEventListener("change", (ev) => {
  if (ev.target.files.length > 0) loadFile(ev.target.files[0]);
});

// Trash button per run row: event delegation, so re-rendering never stacks
// listeners on fresh rows.
document.querySelector("#runs").addEventListener("click", (ev) => {
  const button = ev.target.closest("button.trash");
  if (button) removeRun(decodeURIComponent(button.dataset.key));
});

document.querySelector("#restore").addEventListener("click", restoreRemovedRuns);

document.querySelector("#reload").addEventListener("click", refresh);
document.querySelector("#filter").addEventListener("input", applyFilter);
document.querySelector("#mode-ums").addEventListener("click", () => setMode("ums"));
document.querySelector("#mode-ladder").addEventListener("click", () => setMode("ladder"));
// One init path (review fix): setMode owns the toggle/title writes
// and applies the filter; refresh() then loads rows under that mode.
setMode(storedMode());
refresh();
