# Project Drishti · Any data. Any domain. One grammar.
#
# Copyright (c) 2026 Ashutosh Sinha <ajsinha@gmail.com>.
# All rights reserved.
#
# PROPRIETARY AND CONFIDENTIAL.
#
# This file is the confidential and proprietary property of Ashutosh Sinha.
# Unauthorised copying, use, modification, distribution or disclosure of this
# file, via any medium, is strictly prohibited except with the express prior
# written permission of the copyright holder.
#
# See the LICENSE file in the root of this repository for the full terms.

"""A live report whose answers are slower than its updates (400 ms against one update every 250 ms): the figure keeps changing, at most one quiet question
of a visual is out, and the last update is shown. The real drishti_rupaka-report.js, -report-board.js and -live.js run in Node (skipped when Node is not
installed) over a small window with a clock of its own, so the times are exact and the test waits for nothing."""
import json
import shutil
import subprocess
from pathlib import Path

import pytest

JS = Path(__file__).resolve().parent.parent / "static" / "js"
node = shutil.which("node")
pytestmark = pytest.mark.skipif(node is None, reason="needs Node to run the report page's scripts")

# The window, the kernel scripts the page calls (faked: the api answers the value the server holds when it is ASKED, after `delay` ms) and the clock.
WORLD = r"""
const fs = require('fs'), vm = require('vm');
const JS = process.argv[1] + '/', KIND = process.argv[2].replace('live-', '').replace('-past', ''), LIVE = process.argv[2].startsWith('live-');          // live-*: the page shows a live table
// ---- the clock
let now = 1000000, seq = 0, timers = [];
const setT = (f, ms) => { timers.push({ at: now + (ms || 0), n: ++seq, f }); return seq; };
const clearT = (n) => { timers = timers.filter((t) => t.n !== n); };
const settle = async () => { for (let i = 0; i < 5; i++) { await new Promise((r) => setImmediate(r)); } };
async function run(ms) {
  const end = now + ms;
  await settle();
  for (;;) {
    timers.sort((a, b) => a.at - b.at || a.n - b.n);
    if (!timers.length || timers[0].at > end) { break; }
    const t = timers.shift();
    now = t.at; t.f(); await settle();
  }
  now = end;
}
class FakeDate extends Date { constructor(...a) { super(...(a.length ? a : [now])); } static now() { return now; } }
// ---- the page
class El {
  constructor() { this.attrs = {}; this.kids = []; this.style = {}; this.isConnected = true; this.textContent = ''; this.value = ''; const set = new Set();
    this.classList = { add: (...c) => c.forEach((x) => set.add(x)), remove: (...c) => c.forEach((x) => set.delete(x)), contains: (c) => set.has(c), toggle: (c, on) => (on ? set.add(c) : set.delete(c)) }; }
  setAttribute(k, v) { this.attrs[k] = String(v); } getAttribute(k) { return k in this.attrs ? this.attrs[k] : null; } removeAttribute(k) { delete this.attrs[k]; } hasAttribute(k) { return k in this.attrs; }
  appendChild(c) { this.kids.push(c); return c; } append(...c) { this.kids.push(...c); } get children() { return this.kids; }
  addEventListener() {} querySelector() { return null; } querySelectorAll() { return []; } remove() {} focus() {}
}
const canvas = new El();
canvas.setAttribute('data-bi-page', 'report'); canvas.setAttribute('data-item', 'r1'); canvas.setAttribute('data-live-min', '250');
const found = {};
const outBy = {};
const server = { value: 0, delay: 400, most: 0, asks: 0, fail: 0, last: null };
const lastBy = {}, chips = [];
const drawn = [], errors = [], stale = [], follows = [];
let handlers = null, picked = 'all';
const query = (path, body) => {
  const id = body.visual || 'x';
  server.asks++; outBy[id] = (outBy[id] || 0) + 1; server.most = Math.max(server.most, outBy[id]); server.last = body;
  const value = server.value, slicers = (body.state || {}).slicers || {}, bad = server.fail > 0 && server.fail-- > 0;
  return new Promise((ok, no) => setT(() => { outBy[id]--;
    if (bad) { no({ code: 'DRS-9999', detail: 'timed out', message: 'timed out' }); } else { ok({ columns: [{ name: 'v' }], rows: [[value]], rowCount: 1, totals: {}, mq: { q: 1 }, slicer: slicers.s || 'none', meta: {} }); } }, server.delay));
};
const visual = KIND === 'python' ? { id: 'v1', type: 'python', wells: {}, at: { x: 0, y: 0, w: 1, h: 1 } } : KIND === 'board' ? { id: 'v1', type: 'board', from: { visual: 'x' }, wells: {}, at: { x: 0, y: 0, w: 1, h: 1 } } : { id: 'v1', type: 'card', wells: {}, at: { x: 0, y: 0, w: 1, h: 1 } };
const page = { id: 'p1', title: 'P', layout: KIND === 'board' ? 'board' : 'grid', visuals: [visual] }, other = { id: 'p2', title: 'P2', visuals: [Object.assign({}, visual, { id: 'v2' })] };
for (let i = 2; LIVE && KIND === 'visual' && i <= 10; i++) { page.visuals.push(Object.assign({}, visual, { id: 'n' + i })); }          // a live page of ten visuals
const tile = { report: 'r2', page: 'tp', visual: 'x', live: LIVE };
const rep = { title: 'R', report: { pages: [page, other] }, dataset: { tables: [{ mode: LIVE && KIND !== 'board' ? 'live' : 'lake' }] }, tiles: { 'p1/v1': tile } };
let bind = null;
const shown = (res) => { const r = res.rows ? res : res.res; drawn.push({ at: now, v: r.rows[0][0], slicer: r.slicer }); return { dispose() {}, resize() {} }; };
const B = {
  h: (tag, at, ...k) => { const e = new El(); Object.keys(at || {}).forEach((n) => { if (n.startsWith('data-')) { e.setAttribute(n, at[n]); } }); return e; },
  q: (s, sc) => { if (sc && sc !== canvas) { return new El(); } return found[s] || (found[s] = new El()); }, qa: () => [], clear: (e) => { e.kids = []; return e; }, icon: () => new El(), say() {}, near() {}, label: (x) => x, clone: (x) => JSON.parse(JSON.stringify(x)),
  id2path: (x) => x, index: () => ({ hierarchies: {}, columns: {} }), tokens: () => ({}), publishedBanner() {}, terminalKind: () => null, enqueue: (f) => f(),
  theme: { spec: (s) => s, palette: () => ({}), apply() {} },
  phone: { MAX: 640, TABLET_MAX: 1024, layoutOf: () => null, arrange: (p) => p.visuals.map((spec) => ({ spec, rows: 1 })) },
  api: (method, path, body) => {
    if (path.endsWith('/query')) { return query(path, body); }
    if (path.endsWith('/view')) { return Promise.resolve({ slicers: { s: picked }, controlIds: {}, view: { controls: [{ id: 'c' }] } }); }
    if (path === '/reports/catalogue') { return Promise.resolve({ visuals: { card: { group: 'card' }, python: { group: 'python' }, board: { group: 'board' } }, families: {} }); }
    if (path === '/reports/r2') { return Promise.resolve({ report: { pages: [{ id: 'tp', visuals: [{ id: 'x', type: 'card', wells: {} }] }] }, dataset: {} }); }
    return Promise.resolve(path.startsWith('/reports/') ? rep : {});
  },
  python: { run: (spec, o) => query('python', o).then((res) => ({ res })), footer() {} },
  frame: () => { const el = new El(), f = { el, body: new El(), head: new El(), foot: new El(), tools: new El(), title: new El(),
    busy() { el.classList.add('bi-vis-busy'); }, result(res, draw) { el.classList.remove('bi-vis-busy'); draw(f.body, res); }, error(e) { el.classList.remove('bi-vis-busy'); errors.push(e.code || String(e)); }, resize() {}, dispose() { el.isConnected = false; } }; return f; },
  visuals: { draw: (host, s, c, res) => { lastBy[s.id] = (res.rows ? res : res.res).rows[0][0]; return shown(res); }, drawHost: (host, s, c, res, body) => (body ? body(host) : shown(res)), asOfLine: () => '' },
  consume: { datesOf: () => null, withParams: (mq) => mq, pinned: () => null, followable: () => !process.argv[2].endsWith('-past'), timePicker: () => ({ reset() {} }), chip: () => ({ el: new El(), set(s) { chips.push(s); } }),
    follow: (mq, o) => { const f = { o, close() { f.closed = true; } }; follows.push(f); return f; } }
};
const document = { getElementById: (id) => (id === 'biCanvas' ? canvas : null), querySelector: () => null, addEventListener() {}, dispatchEvent() {}, createTextNode: () => new El(), body: new El(), title: '' };
const window = { document, addEventListener() {}, dispatchEvent() {}, history: { pushState() {}, replaceState() {}, back() {} }, location: { pathname: '/bi/r/r1', search: '' }, setTimeout: setT, clearTimeout: clearT, setInterval: () => 0, clearInterval() {},
  Drishti: { bi: B, keys: { describe() {}, register() {} }, Channel: { subscribe: (key, h) => { handlers = h; return () => {}; } }, pace: (f) => ({ push: f, cancel() {} }),
    elements: { views_core: { paint: (host, view, o) => { bind = o.host.bind; return { controlValues: {}, update() {}, dispose() {} }; } } } } };
window.matchMedia = undefined;
window.addEventListener = (name, f) => { if (name === 'popstate') { window.onpop = () => { window.location.pathname = '/bi/r/r1/p2'; f(); }; } };
let caught = null;                                                                   // the page's live watch, as its Pause button holds it
const ctx = { window, document, console, setTimeout: setT, clearTimeout: clearT, setInterval: () => 0, clearInterval() {}, Date: FakeDate, URLSearchParams, CustomEvent: function () {}, Event: function () {}, drishti_url: (p) => p, Promise, Object, JSON };
vm.createContext(ctx);
const load = (n) => vm.runInContext(fs.readFileSync(JS + 'drishti_rupaka-' + n + '.js', 'utf8'), ctx, { filename: n });
load('live');
const realWatch = B.live.watch;
B.live.watch = (...a) => (caught = realWatch(...a));
load('report-board'); load('report');
// ---- what a test does
const push = () => { server.value++; if (LIVE) { handlers.tick({}); } else { follows.filter((f) => !f.closed).forEach((f) => f.o.onAnswer({})); } };
const pushes = async (n, each) => { for (let i = 0; i < n; i++) { push(); if (each) { await each(i); } await run(250); } };
const pick = (v) => { picked = v; return bind({ controls: {} }); };
const last = () => drawn[drawn.length - 1];
(async () => {
  await run(2000);
  if (handlers && handlers.hello) { handlers.hello({ state: 'live' }); await run(2000); }
  const first = { errors: errors.slice(), drawn: drawn.length, problem: (found['[data-msg]'] || {}).textContent };
  drawn.length = 0; server.most = 0; server.asks = 0;
  const out = await (async () => { /*TEST*/ })();
  process.stdout.write(JSON.stringify(Object.assign({ first, errors, drawn, most: server.most, asks: server.asks, value: server.value, lastBy, chips, follows: follows.length, rounds: Number(canvas.getAttribute('data-live-round')) || 0 }, out)));
  process.exit(0);
})().catch((e) => { console.error(e); process.exit(1); });
"""


def page(test: str, kind: str = "visual") -> dict:
    out = subprocess.run([node, "-e", WORLD.replace("/*TEST*/", test), str(JS), kind], capture_output=True, text=True, timeout=60)
    assert out.returncode == 0, out.stderr
    got = json.loads(out.stdout)
    assert got["first"]["drawn"] >= 1 and not got["first"]["errors"], got["first"]          # the page opened and drew its first answer
    return got


@pytest.mark.parametrize("kind", ["visual", "board", "live-python"])
def test_updates_faster_than_the_answers_keep_the_figure_changing_and_the_last_one_is_shown(kind):
    got = page("await pushes(20); const during = drawn.length; await run(3000); return { during };", kind)
    assert got["during"] >= 8, "5 s of updates every 250 ms, answered in 400 ms each"
    values = [d["v"] for d in got["drawn"]]
    assert values == sorted(values) and len(set(values[:8])) == 8, "each picture is newer than the one before"
    assert values[-1] == got["value"] == 20, "the last update is shown"
    assert got["most"] == 1, "one question of a visual at a time"


def test_a_single_update_is_asked_once():
    got = page("await pushes(1); await run(3000);")
    assert got["asks"] == 1 and got["drawn"][-1]["v"] == 1


def test_each_update_still_counts_as_a_round_of_the_live_page():
    assert page("const r = Number(canvas.getAttribute('data-live-round')) || 0; await pushes(20); return { added: Number(canvas.getAttribute('data-live-round')) - r };")["added"] == 20


def test_a_readers_pick_wins_at_once_and_no_older_answer_paints_over_it():
    got = page("""let asked = 0; await pushes(20, async (i) => { if (i === 9) { await run(100); await pick('EUR'); asked = now; } }); await run(3000); return { asked };""")
    after = [d for d in got["drawn"] if d["at"] >= got["asked"]]
    assert after and all(d["slicer"] == "EUR" for d in after), "nothing of the older state is drawn after the pick"
    assert after[0]["at"] - got["asked"] <= 400, "the pick waits for no live question"
    assert after[-1]["v"] == got["value"] == 20


def test_an_update_during_the_readers_own_question_is_not_lost():
    got = page("await pick('EUR'); await run(100); push(); await run(3000);")
    assert got["drawn"][-1] == {"at": got["drawn"][-1]["at"], "v": 1, "slicer": "EUR"}
    assert got["asks"] == 2


def test_a_question_that_fails_lets_the_next_one_go():
    got = page("server.fail = 3; await pushes(12); await run(3000);")
    assert got["drawn"][-1]["v"] == got["value"] == 12 and not got["errors"], "a failed live redraw keeps the picture"


def test_a_paused_page_asks_nothing_more_and_resume_shows_the_last_update():
    got = page("""const w = caught; push(); await run(100); w.pause(); push(); await run(3000);
      const still = server.asks; w.resume(); await run(3000); return { still };""", "live-python")          # only a page over a live table has the Pause button
    assert got["still"] == 1 and got["drawn"][-1]["v"] == 2


def test_another_page_ends_the_old_pages_questions():
    got = page("""push(); await run(100); push(); window.onpop(); await run(3000); return { asked: server.last.visual };""")
    assert got["asked"] == "v2" and got["asks"] == 2 and not got["errors"], "one live question of the old page, one of the new page"


@pytest.mark.parametrize("kind", ["live-visual", "live-board"])
def test_a_page_over_a_live_table_opens_no_standing_query_and_is_redrawn_by_rounds(kind):
    got = page("""const r = Number(canvas.getAttribute('data-live-round')) || 0; await pushes(40);
      const added = Number(canvas.getAttribute('data-live-round')) - r; await run(3000); return { added };""", kind)
    assert got["follows"] == 0 and "connecting" not in got["chips"]
    assert 8 <= got["added"] <= 40, "10 s of ticks: the page keeps redrawing, at most four rounds a second however many visuals it has"
    assert got["most"] == 1, "one question of a visual at a time"
    assert len(got["lastBy"]) == (10 if kind == "live-visual" else 1) and set(got["lastBy"].values()) == {40}, "every visual shows the last update"


@pytest.mark.parametrize("kind", ["live-visual-past", "live-board-past"])
def test_a_past_day_of_a_live_page_says_it_was_asked_once(kind):
    got = page("", kind)
    assert got["follows"] == 0 and set(got["chips"]) == {"asof"}
