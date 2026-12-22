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
"""The canvas's StudioHost (static/js/drishti_rupaka-studio-host.js, port 1), run in Node over a stub of the console's /bi/api: an old report opens converted (a LOAD:
nothing is written), is written only on save and as a NEW item in the same workspace; a Sutra item saves bytes in = bytes out with the item's etag as the version (a stale
one is the server's own refusal); preview is the posted text with the abort signal; offer reads the model the text names; the page, route and plugin files agree."""
import json
import shutil
import subprocess
from pathlib import Path

import pytest

PLUGIN = Path(__file__).resolve().parent.parent
node = shutil.which("node")
needs_node = pytest.mark.skipif(node is None, reason="needs Node to run the host")

SCRIPT = r"""
global.window = global; global.drishti_url = (p) => p;
const calls = []; const items = { 'old-1': { id: 'old-1', workspace: 'ws1', title: 'Old', description: 'd', body: 'report: x\n', etag: 'e1', can: { edit: true } },
  'sutra-1': { id: 'sutra-1', workspace: 'ws1', title: 'New', description: '', body: 'rachana: 1.7\r\nsutra: a\r\nmodel: trades@1', etag: 'e1', can: { edit: true } } };
global.fetch = async (u, o) => {
  o = o || {}; const body = o.body ? JSON.parse(o.body) : undefined; calls.push([o.method || 'GET', u, body, !!o.signal]);
  const ok = (d, s) => ({ ok: (s || 200) < 300, status: s || 200, statusText: 'x', json: async () => d });
  let m;
  if ((m = /^\/bi\/api\/items\/([^/]+)$/.exec(u)) && (o.method || 'GET') === 'GET') return ok(items[m[1]]);
  if (u === '/bi/api/studio/open') return ok(body.body.startsWith('report:') ? { text: 'rachana: 1.7\nsutra: converted\n', migrated: true, notes: [] } : { text: body.body, migrated: false, notes: [] });
  if (u === '/bi/api/workspaces/ws1/items') { items['new-1'] = { id: 'new-1', workspace: 'ws1', title: body.title, body: body.body, etag: 'n1' }; return ok(items['new-1'], 201); }
  if (u === '/bi/api/workspaces/me/items') { items['new-2'] = { id: 'new-2', workspace: 'me', title: body.title, body: body.body, etag: 'm1' }; return ok(items['new-2'], 201); }
  if ((m = /^\/bi\/api\/items\/([^/]+)$/.exec(u)) && o.method === 'PUT') {
    const it = items[m[1]]; if (it.status === 'proposed') return ok({ code: 'DRS-9004', detail: 'proposed for review: it is frozen' }, 409);
    if (body.baseEtag !== it.etag) return ok({ code: 'DRS-9007', detail: 'was saved since you opened it' }, 409);
    it.body = body.body; it.etag = 'e' + (Number(it.etag.slice(1)) + 1); return ok(it); }
  if ((m = /^\/bi\/api\/items\/([^/]+)\/(propose|publish)$/.exec(u)) && o.method === 'POST') return ok({ id: m[1], status: m[2] === 'propose' ? 'proposed' : 'published' });
  if ((m = /^\/bi\/api\/items\/([^/]+)\/tests$/.exec(u)) && o.method === 'POST') return ok({ total: 1, passed: 1, failed: 0, errors: 0, results: [] });
  if (u === '/bi/api/studio/preview') return ok({ viewModel: { panels: [{ id: 'p', srcLine: 3 }] }, marks: [] });
  if (u === '/bi/api/studio/check') return ok({ problems: [] });
  if (u === '/bi/api/studio/visuals') return ok({ visuals: [{ id: 'card', label: 'Card', panel: { kind: 'metric' }, wells: ['values', 'target'] }] });
  if (u === '/bi/api/studio/format-schemas') return ok({ types: { card: 'card' }, families: { card: { types: ['card'], order: [], properties: {} } } });
  if (u === '/bi/api/studio/passage') return global.__deny ? ok({ code: 'DRS-1403', detail: 'no' }, 403) : ok({ state: 'ready', echo: body });
  if (u === '/bi/model-api/datasets') return ok({ models: [{ kind: 'model', name: 'trades', id: 'file:model:trades' }, { kind: 'compat', name: 'old', id: 'x' }] });
  if (u.startsWith('/bi/model-api/fields?ref=') && global.__fail) return ok({ detail: 'gone' }, 500);
  if (u.endsWith('&perspective=Risk')) return ok({ tables: [{ name: 'trade', columns: [{ name: 'desk' }, { name: 'mtm' }] }], measures: [{ name: 'MTM' }] });
  if (u.startsWith('/bi/model-api/fields?ref=')) return ok({ tables: [{ name: 'trade', title: 'Trade', columns: [{ name: 'desk', display: 'Trading desk', description: 'Who booked it', folder: 'Who', type: 'string' }, { name: 'cpty', type: 'string', masked: true, hidden: true }, { name: 'mtm', type: 'decimal', role: 'measure', key: true }] }], measures: [{ name: 'MTM', description: 'Mark to market', folder: 'Value' }], hierarchies: { 'Desk and book': ['trade.desk', 'trade.book'] },
    perspectives: { Risk: { title: 'Risk view' }, Desk: { fields: ['trade.desk'], measures: ['MTM'] } } });
  return ok({ detail: 'no route ' + u }, 404);
};
require(%(host)s);
(async () => {
  const H = window.Drishti.rupakaStudioHost, out = {};
  out.modelOf = [H.modelOf('x\nmodel: trading-risk@1\n'), H.modelOf('model: "dataset:p.t"  # c'), H.modelOf('a: 1')];
  const old = H.make({ item: 'old-1' }); out.port = old.port; out.delay = old.previewDelay;
  const o = await old.open('old-1'); out.open = [o.path, o.text, o.version, o.migrated]; out.openLabel = o.label;
  out.writtenOnOpen = calls.filter(([m]) => m !== 'GET' && !/studio\/(open|check|preview)/.test(calls[0][1])).length;
  out.postsOnOpen = calls.filter(([m, u]) => m !== 'GET' && u !== '/bi/api/studio/open').length;
  const saved = await old.save('old-1', o.text + '# edited\n', { version: o.version });
  out.saveAsNew = [saved.saved, saved.path, saved.version]; out.oldUntouched = items['old-1'].body; out.newBytes = items['new-1'].body;
  items['sample-1'] = { id: 'sample-1', workspace: 'shipped', title: 'Sample', description: 'd', body: 'rachana: 1.7\nsutra: sample\n', etag: 's1', shipped: true, can: { edit: false } };
  const sm = H.make({ item: 'sample-1' }); const smo = await sm.open('sample-1'); const smc = await sm.save('sample-1', smo.text + '# mine\n', { version: smo.version, copy: true });
  out.sample = [smo.readOnly, smc.path, items['sample-1'].body, items['new-2'] && items['new-2'].body, calls.filter(([m, u]) => m === 'POST' && /workspaces\/me\/items$/.test(u)).length];
  const s = H.make({ item: 'sutra-1' }); const so = await s.open('sutra-1'); out.sutra = [so.text === items['sutra-1'].body, so.migrated];
  const s2 = await s.save('sutra-1', so.text + '\r\n# crlf, no final newline', { version: so.version }); out.sutraSave = [s2.version, items['sutra-1'].body];
  try { await s.save('sutra-1', 'x', { version: so.version }); out.stale = 'saved'; } catch (e) { out.stale = e.message; }
  const ac = new AbortController(); await s.preview('rachana: 1.7\nmodel: trades@1\n', { path: 'sutra-1' }, { signal: ac.signal });
  out.previewSignal = calls.filter(([, u]) => u === '/bi/api/studio/preview').map((c) => c[3]);
  const f = await s.offer({ path: 'sutra-1' }); out.offer = f.tables.map((t) => [t.name, t.columns.map((c) => [c.name, c.masked, c.role].join('/'))]);
  out.extra = [f.tables[0].columns.map(function (c) { return [c.label, c.description, c.folder, c.hidden, c.key].join('/'); }), f.tables[1].columns[0].description + '/' + f.tables[1].columns[0].folder, f.perspectives];
  out.modelHref = f.modelHref; out.hierarchies = f.hierarchies;
  const vis = await s.visuals(), fmt = await s.formatSchemas(); out.visuals = [vis.visuals[0].id, vis.visuals[0].wells]; out.formats = [fmt.types.card, Object.keys(fmt.families)];
  out.methods = ['visuals', 'formatSchemas', 'suggest', 'check', 'preview'].filter((m) => typeof s[m] === 'function');
  const none = await H.make({ item: 'x' }).offer({}); out.noModel = [none.tables.length, none.words];
  global.__fail = true; const lost = await s.offer({ path: 'sutra-1' }); out.fields = lost.tables.length;
  global.__fail = false;
  const pr = await s.passage('read', { passage: '- bar: MTM by desk' }); out.passage = [pr.state, pr.echo.op, pr.echo.models, pr.echo.passage, pr.echo.text === 'rachana: 1.7\nmodel: trades@1\n', /^[0-9a-f]{64}$/.test(pr.echo.textDigest)];
  const pc = await s.passage('compose', { passage: 'p', text: 'mine', models: ['other'] }); out.passageArgs = [pc.echo.op, pc.echo.text, pc.echo.models];
  global.__deny = true; const pd = await s.passage('read', { passage: 'p' }); out.passageDenied = [pd.state, pd.words];
  items['sutra-2'] = { id: 'sutra-2', workspace: 'ws1', title: 'Free', body: 'rachana: 1.7\nsutra: b\n', etag: 'e1', can: { edit: true }, workspaceReviewRequired: false };
  const o2 = await H.make({ item: 'sutra-2' }).open('sutra-2'); const o1 = await s.open('sutra-1');
  global.window.Drishti.rupakaStudioStart = { starter: (t, r) => 'S:' + t + ':' + r };
  const mk = await s.create('report', { title: 'Fresh' }), th = await s.create('theme', {}), bo = await s.create('board', {}), tb = await s.create('table', {}), xx = await s.create('chart', {});
  out.create = [mk.path, mk.label, items[mk.path].body, items[mk.path].workspace, th.href, bo.href, tb.href, xx.words];
  const pa = await s.propose('sutra-1', 'x', 'please look at the bars'); const pb = await H.make({ item: 'sutra-2' }).propose('sutra-2', 'x', 'n');
  out.propose = [o1.reviewRequired, o2.reviewRequired, pa.proposed, pb.proposed, pb.published, calls.filter(([m, u]) => m === 'POST' && /\/(propose|publish)$/.test(u)).map((c) => [c[1], c[2]])];
  items['sutra-3'] = { id: 'sutra-3', workspace: 'ws1', title: 'Waiting', body: 'rachana: 1.7\nsutra: c\n', etag: 'e1', can: { edit: true }, status: 'proposed' };
  const o3 = await H.make({ item: 'sutra-3' }).open('sutra-3'); let refused = ''; try { await H.make({ item: 'sutra-3' }).save('sutra-3', 'x', { version: 'e1' }); } catch (e) { refused = String(e.message || e); }
  out.reopen = [o1.proposed, o3.proposed, /frozen/.test(refused)];
  const tt = await s.tests('rachana: 1.7\ntests: []\n', { path: 'sutra-1' }, { role: 'reader' }); const t0 = await s.tests('x', {}); out.tests = [tt.total, t0.total, calls.filter(([m, u]) => m === 'POST' && /\/tests$/.test(u)).map((c) => [c[1], c[2]])];
  console.log(JSON.stringify(out));
})();
"""


@needs_node
def test_the_host_opens_converts_saves_as_a_new_item_and_keeps_the_bytes_of_a_sutra():
    r = subprocess.run([node, "-e", SCRIPT % {"host": json.dumps(str(PLUGIN / "static/js/drishti_rupaka-studio-host.js"))}], capture_output=True, text=True, timeout=60)
    assert r.returncode == 0, r.stderr
    o = json.loads(r.stdout.strip().splitlines()[-1])
    assert o["modelOf"] == ["trading-risk@1", "dataset:p.t", ""]
    assert (o["port"], o["delay"]) == (1, 600)
    assert o["create"] == ["new-1", "Fresh", "S:Fresh:trades@1", "ws1", "/bi/design/theme/new", "/bi/designer", "/build/tables?new=table", "The canvas does not make a chart."], "a report is a new item on the open one's model; the other kinds are named pages in words"
    assert o["open"] == ["old-1", "rachana: 1.7\nsutra: converted\n", "e1", True]
    assert o["openLabel"] == "Old", "the item is shown by its title (the id only when it has none)"
    assert o["postsOnOpen"] == 0, "opening an old report converts it for the canvas and writes nothing"
    assert o["saveAsNew"] == ["new-1", "new-1", "n1"]
    assert o["oldUntouched"] == "report: x\n", "the old item is never converted in place"
    assert o["newBytes"] == "rachana: 1.7\nsutra: converted\n# edited\n", "bytes in = bytes out"
    assert o["sutra"] == [True, False]
    assert o["sutraSave"] == ["e2", "rachana: 1.7\r\nsutra: a\r\nmodel: trades@1\r\n# crlf, no final newline"]
    assert "DRS-9007" in o["stale"], "the item's etag is the version: a stale one is refused in the server's words"
    assert o["previewSignal"] == [True]
    assert o["visuals"] == ["card", ["values", "target"]] and o["formats"] == ["card", ["card"]] and o["methods"] == ["visuals", "formatSchemas", "suggest", "check", "preview"], "the picker and the Format pane have their two calls"
    assert o["noModel"][0] == 0 and "names no model" in o["noModel"][1], "a text with no model says why there are no fields, in words"
    assert o["fields"] == 0
    assert o["passage"] == ["ready", "read", ["trades@1"], "- bar: MTM by desk", True, True], "the port posts the passage with the draft text, its SHA-256 and the model the text names"
    assert o["passageArgs"] == ["compose", "mine", ["other"]], "what the pane sends wins over the defaults"
    assert o["passageDenied"][0] == "denied" and "rupaka:passage" in o["passageDenied"][1], "no permission is said in words, not a failed pane"
    assert o["sample"] == [True, "new-2", "rachana: 1.7\nsutra: sample\n", "rachana: 1.7\nsutra: sample\n# mine\n", 1], "a shipped sample opens read-only; Save a copy writes a NEW item in the person's own workspace and never the sample"
    assert o["reopen"] == [False, True, True], "open answers proposed from the item's status; a save of a proposed item is refused by the server (DRS-9004), not by the button"
    assert o["propose"] == [True, False, True, False, True, [["/bi/api/items/sutra-1/propose", {"note": "please look at the bars"}], ["/bi/api/items/sutra-2/publish", {}]]], "four eyes: the note goes to /propose where the workspace needs a review, else the item is published"
    assert o["tests"][2] == [["/bi/api/items/sutra-1/tests", {"yaml": "rachana: 1.7\ntests: []\n", "role": "reader"}]] and o["tests"][1] == 0, "the Sutra's tests: the draft text and the role go to the one tests endpoint of the item; without a path nothing is asked"
    assert o["modelHref"] == "/build/tables?kind=model&item=file:model:trades", "the offer carries the model's page: Studio's Move to the model link"
    assert o["hierarchies"] == [{"name": "Desk and book", "levels": ["trade.desk", "trade.book"]}], "the offer lists the model's hierarchies: Studio's Drill choice"
    assert o["extra"] == [["Trading desk/Who booked it/Who//", "///true/", "////true"], "Mark to market/Value",
        [{"name": "Risk", "title": "Risk view", "fields": ["trade.desk", "trade.mtm"], "measures": ["MTM"]}, {"name": "Desk", "title": "Desk", "fields": ["trade.desk"], "measures": ["MTM"]}]], \
        "the offer carries what the model says of each field (display name, description, folder, hidden, key) and the perspectives with their lists (asked of the server when the answer names only the perspective)"
    assert o["offer"] == [["trade", ["desk/false/dimension", "cpty/true/dimension", "mtm/false/measure"]], ["Measures", ["MTM/false/measure"]]]


LIBRARIES_SCRIPT = r"""
global.window = global; global.drishti_url = (p) => p;
const calls = [];
global.fetch = async (u, o) => {
  calls.push([(o && o.method) || 'GET', u]);
  return { ok: true, status: 200, statusText: 'x', json: async () => ({ libraries: [{ name: 'core', version: '1.0.0', source: 'bundled', files: { 'core.rachana-lib.yaml': 'name: core\n' } }], problems: [] }) };
};
require(%(host)s);
(async () => {
  const r = await window.Drishti.rupakaStudioHost.make({ item: 'x' }).libraries();
  console.log(JSON.stringify({ calls, names: r.libraries.map((l) => l.name), problems: r.problems }));
})();
"""


@needs_node
def test_the_host_reads_the_fragment_libraries_from_the_server_not_an_empty_list():
    r = subprocess.run([node, "-e", LIBRARIES_SCRIPT % {"host": json.dumps(str(PLUGIN / "static/js/drishti_rupaka-studio-host.js"))}], capture_output=True, text=True, timeout=60)
    assert r.returncode == 0, r.stderr
    o = json.loads(r.stdout.strip().splitlines()[-1])
    assert o["calls"] == [["GET", "/bi/api/studio/libraries"]] and o["names"] == ["core"] and o["problems"] == []
    assert "Promise.resolve({ libraries: [], problems: [] })" not in (PLUGIN / "static/js/drishti_rupaka-studio-host.js").read_text(encoding="utf-8")


def test_the_page_the_route_and_the_plugin_files_agree():
    plugin = (PLUGIN / "plugin.yaml").read_text(encoding="utf-8")
    assert "rupaka/studio_canvas.html" in plugin and "/bi/studio/" in plugin and "js/drishti_rupaka-studio-*.js" in plugin and "studio/*" in plugin
    page = (PLUGIN / "templates/rupaka/studio_canvas.html").read_text(encoding="utf-8")
    for needle in ("drishti_rachana-studio.js", "drishti_rupaka-studio-host.js", "drishti_rupaka-studio-home.js", "drishti_rupaka-studio-start.js", "js-yaml.min.js", "drishti_adddata.js", "/bi/design/", 'data-base="{{ BASE }}"'):
        assert needle in page, needle
    assert "<script>" not in page and " style=" not in page, "the console's policy allows no inline script or style"
    assert "startStudio" in (PLUGIN / "static/js/drishti_rupaka-studio-start.js").read_text(encoding="utf-8")
    routes = (PLUGIN / "routes/pages_routes.py").read_text(encoding="utf-8")
    assert '"/bi/studio/{item:path}"' in routes and 'STUDIO_ELEMENTS = "' in routes
    pin = routes.split('STUDIO_ELEMENTS = "')[1].split('"')[0]
    assert pin.count("+") == 0 and "-dev" not in pin, "a release pins the released pack (X.Y.Z), never a dev pack, and a label has no +"
    assert 'data-open-canvas' in (PLUGIN / "templates/rupaka/design.html").read_text(encoding="utf-8"), "the old designer links to the canvas"


HOME = PLUGIN / "static/js/drishti_rupaka-studio-home.js"
HOME_SCRIPT = r"""
global.window = global; global.Drishti = {};
require(%(host)s); require(%(home)s);
const S = window.Drishti.rupakaStudioStart, out = {};
out.slug = [S.slug('Sales by Region'), S.slug('2026 plan'), S.slug('x'), S.slug('  '), S.slug('A'.repeat(80)).length <= 64];
out.starter = S.starter('Sales "by" region', 'trades@1');
out.choices = S.choicesOf({ models: [{ name: 'trades', title: 'Trades', query: 'trades@2' }, { name: 'old', kind: 'compat' }], items: [{ name: 'mine', title: 'Mine' }], packs: [{ pack: 'eco', name: 'eco.gdp', title: 'GDP', columns: 3 }, { pack: 'eco', name: 'eco.none', columns: 0 }] }).map((c) => [c.group, c.ref, c.label]);
out.writable = S.writable([{ id: 'ws1', name: 'Risk', role: 'member' }, { id: 'p', name: 'Me', personal: true, role: 'admin' }, { id: 's', name: 'Shipped', shipped: true, role: 'admin' }, { id: 'v', name: 'View', role: 'viewer' }]);
out.drafts = S.draftsOf([{ ws: { id: 'me', name: 'Me (private)' }, items: [{ id: 'a', kind: 'report', title: 'A', status: 'draft' }, { id: 'b', kind: 'dataset', title: 'B' }] }]);
console.log(JSON.stringify(out));
"""


@needs_node
def test_the_start_page_makes_a_kebab_name_a_starter_sutra_and_lists_what_the_person_may_use():
    r = subprocess.run([node, "-e", HOME_SCRIPT % {"host": json.dumps(str(PLUGIN / "static/js/drishti_rupaka-studio-host.js")), "home": json.dumps(str(HOME))}], capture_output=True, text=True, timeout=60)
    assert r.returncode == 0, r.stderr
    o = json.loads(r.stdout.strip().splitlines()[-1])
    assert o["slug"] == ["sales-by-region", "report-2026-plan", "report-x", "report", True], "the Sutra name is kebab, starts with a letter, at most 64"
    assert o["starter"] == 'rachana: 1.7\nsutra: sales-by-region\nversion: 1\nmodel: "trades@1"\npage:\n  title: "Sales \\"by\\" region"\npanels: []\n'
    assert o["choices"] == [["Models", "trades@2", "Trades (trades@2)"], ["Your datasets", "dataset:mine", "Mine (dataset:mine)"], ["Pack eco", "dataset:eco.gdp", "GDP (dataset:eco.gdp)"]], "models first, a compat model and an empty dataset left out"
    assert o["writable"] == [{"id": "me", "name": "Me (private)"}, {"id": "ws1", "name": "Risk"}], "the shipped folder and a viewer's workspace are not offered; the private one first"
    assert o["drafts"] == [{"id": "a", "title": "A", "status": "draft", "workspace": "Me (private)"}]


def test_the_start_page_route_template_and_plugin_files_agree():
    routes = (PLUGIN / "routes/pages_routes.py").read_text(encoding="utf-8")
    assert '@router.get("/bi/studio")' in routes and "rupaka/studio_start.html" in routes
    plugin = (PLUGIN / "plugin.yaml").read_text(encoding="utf-8")
    assert "/bi/studio," in plugin and "rupaka/studio_start.html" in plugin and "css/drishti_rupaka-studio-start.css" in plugin
    page = (PLUGIN / "templates/rupaka/studio_start.html").read_text(encoding="utf-8")
    for needle in ("drishti_rupaka-studio-home.js", "drishti_rupaka-studio-host.js", "drishti_rupaka-studio-start.css", 'id="studio-start"', "STUDIO_ELEMENTS"):
        assert needle in page, needle
    assert "<script>" not in page and " style=" not in page, "the console's policy allows no inline script or style"


LEVEL_SCRIPT = r"""
global.window = global;
require(%(host)s);
const H = window.Drishti.rupakaStudioHost;
const libs = { level: '1.8', libraries: [{ name: 'core', files: { 'fragments/data-table.v1.fragment.yaml': 'rachana: 1.8\nfragment: data-table\n' } }] };
const frag = { library: 'core', name: 'data-table', major: 1 };
const need = H.fragmentLevel(libs, frag), most = H.levelOf('rachana: 1.8');
const out = { need, up: H.raise('rachana: 1.7  # level\r\nsutra: a\r\n', need, most), same: H.raise('rachana: 1.8\nsutra: a\n', need, most),
  never: H.raise('rachana: 1.9\n', need, most).text, over: H.raise('rachana: 1.7\n', [1, 9], most).error };
class W { constructor(t) { this._text = t; this.cmds = 0; } change(label, p, a) { const r = p(this._text, a); if (r.error) return r; this._text = r.text; this.cmds++; return r; }
  insertFragment(f) { return this.change('Insert', (t) => ({ text: t + 'panels:\n  - use: core/data-table@1\n' })); } }
const w = new W('rachana: 1.7\nsutra: a\n'), said = [];
H.followLevels({ writer: w }, { levels: () => libs }, (t) => said.push(t));
w.insertFragment(frag);
out.writer = [w._text, w.cmds, said, Object.prototype.hasOwnProperty.call(w, 'change')];
const w2 = new W('rachana: 1.7\n'); H.followLevels({ writer: w2 }, { levels: () => ({ level: '1.7', libraries: libs.libraries }) }, (t) => said.push(t));
out.refused = [w2.insertFragment(frag).error, w2._text];
console.log(JSON.stringify(out));
"""


@needs_node
def test_inserting_a_fragment_raises_the_reports_level_to_what_it_needs_in_the_same_command_and_says_so():
    r = subprocess.run([node, "-e", LEVEL_SCRIPT % {"host": json.dumps(str(PLUGIN / "static/js/drishti_rupaka-studio-host.js"))}], capture_output=True, text=True, timeout=60)
    assert r.returncode == 0, r.stderr
    o = json.loads(r.stdout.strip().splitlines()[-1])
    assert o["need"] == [1, 8], "the level is the fragment file's own rachana: line"
    assert o["up"] == {"text": "rachana: 1.8  # level\r\nsutra: a\r\n", "from": "1.7", "to": "1.8"}, "only the number changes: comment and line ending stay"
    assert o["same"] == {"text": "rachana: 1.8\nsutra: a\n"} and o["never"] == "rachana: 1.9\n", "never lowered"
    assert "reads up to 1.8" in o["over"], "never above what the server's Rachana reads"
    assert o["writer"] == ["rachana: 1.8\nsutra: a\npanels:\n  - use: core/data-table@1\n", 1, ["The report now reads at language level 1.8 (it was 1.7): data-table needs it."], False], \
        "one command (one undo) raises and inserts; the person is told; the writer is left as it was"
    assert o["refused"] == ["this fragment needs Rachana 1.8; this server reads up to 1.7: it was not inserted", "rachana: 1.7\n"]
    start = (PLUGIN / "static/js/drishti_rupaka-studio-start.js").read_text(encoding="utf-8")
    assert "H.followLevels(g.__studio, host" in start
