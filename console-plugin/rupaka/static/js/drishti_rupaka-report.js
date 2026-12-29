/*
 * Project Drishti · Any data. Any domain. One grammar.
 *
 * Copyright (c) 2026 Ashutosh Sinha <ajsinha@gmail.com>.
 * All rights reserved.
 *
 * PROPRIETARY AND CONFIDENTIAL.
 *
 * This file is the confidential and proprietary property of Ashutosh Sinha.
 * Unauthorised copying, use, modification, distribution or disclosure of this
 * file, via any medium, is strictly prohibited except with the express prior
 * written permission of the copyright holder.
 *
 * See the LICENSE file in the root of this repository for the full terms.
 */
(function (g) { g.Drishti = g.Drishti || {}; })(typeof window !== 'undefined' ? window : globalThis); /* one namespace for everything the console puts on window (tools/dev/asset_prefix.py) */
/* Rupaka phase 3 (ARCHITECTURE.md §28 › Rūpaka: the original design and every phase as built, section 8): the report viewer at /bi/r/<id>[/<page>]. It asks the server for the report once (/bi/api/reports/<id>: the model, the
   problems and the dataset's fields), lays each page out on its 12-column grid, and asks for each visual's data one query at a time (at most three at once:
   the server allows three per person; a refusal for busy is retried), under the state the person has built: slicers, the marks selected on other visuals,
   the drill-down path of each visual, the values carried by a drill-through and the business date. The slicers are the page's controls row (A9b): Elements'
   controls painted from the page route's ViewModel, the slicers' state the server's answer. Interactions: clicking (or Enter on) a mark selects it,
   which filters or highlights the other visuals; the buttons in a visual's header then drill down, drill through to another page, show the rows behind it, or
   open the entity in the terminal. Same-origin JSON only; the server applies the reader's row rules and masks. */
(function () {
  'use strict';
  const canvas = document.getElementById('biCanvas');
  if (!canvas || canvas.getAttribute('data-bi-page') !== 'report') { return; }
  const B = window.Drishti.bi;
  const h = B.h, q = (s, sc) => B.q(s, sc || canvas);
  if (document.querySelector('[data-personal-data][data-refused]')) { return; }         // the page says in words why the numbers are not shown to this reader (core/personal_data.py)
  const reportId = canvas.getAttribute('data-item');
  // a visual's own keys (visualKey, bound on each frame): described to the one keymap so ? lists them
  [['bi.visual.walk', ['Tab'], 'Next visual, in reading order'], ['bi.visual.marks', ['ArrowLeft', 'ArrowRight'], 'In a chart: the next mark; Enter selects it'],
    ['bi.visual.clear', ['Escape'], 'Clear the selection of a visual'], ['bi.visual.table', ['T', 'R'], 'In a visual: show as a table; show the rows'],
    ['bi.visual.drill', ['D', 'U'], 'In a visual: drill down; drill up']].forEach((d) => {
    window.Drishti.keys.describe({ id: d[0], keys: d[1], scope: 'panel', area: 'bi-visual', group: 'Report', description: d[2] });
  });

  const state = { selections: [], drills: {}, carry: [], dates: null, mode: 'filter', rows: {}, all: {}, asTable: {}, time: { mode: 'now' } };
  // A9b (the page host, controls first): the slicers are the page's controls row, Elements' own controls painted from the page route's ViewModel
  // (POST .../pages/{page}/view with panels: []). `resolved` is the server's answer of the slicers' state (typed, sync groups applied, relative windows
  // as the server wrote them): ONE read-only value, replaced whole by each answer, never written by this page, sent as state.slicers of every question.
  let resolved = {};
  let row = null, rowView = null, rowIds = {}, rowAsk = 0;     // the controls row's view handle, its last ViewModel, slicer id -> control id, the newest ask
  let pbar = null, picker = null;           // wave B: the parameter slicers and Show as (drishti_rupaka-consume.js), the time picker
  let rep = null, idx = null, pageId = null, palette = null, tokens = null;
  let theme = null, families = {}, board = null, tips = null;        // 2.4.0: the report's theme, the format family of each type, its board pages, its tooltip pages
  const themed = (spec) => B.theme.spec(spec, theme, families);
  const frames = new Map();                 // visual id -> {frame, spec, token, res, mq, follow, chip}
  // A visual's questions are numbered per visual id for the whole page, across grid redraws (Reset, a bookmark): an answer is drawn only when its
  // question is the newest of that visual and its frame is still on the page, so a stale answer never paints over, or blocks, a newer one.
  const askSeq = new Map();                 // visual id -> the number of its newest question
  function nextAsk(id) { const t = (askSeq.get(id) || 0) + 1; askSeq.set(id, t); return t; }
  function newestAsk(id, entry, token) { return frames.get(id) === entry && entry.token === token && askSeq.get(id) === token; }
  /** The server cancelled this question because another question of the same visual reached it later (that one may be the older, stale one). */
  function replacedByNewer(e) { return !!e && e.code === 'DRS-9083' && /newer selection/.test(String(e.detail || e.reason || '')); }
  const rolling = {};                       // visual id -> the points a rolling chart has collected since the page opened
  let watch = null, indicator = null, refresher = null, seenGeneration = 0, wasOff = false;
  let linked = null;                        // the page's linked frame (drishti_rupaka-linked.js): one coordinator, clock and painter for the visuals the Sutra painter draws
  const owned = {};                         // visual id -> the answer's column of each field of its view, for a visual that is a linked panel
  const live = q('[data-live]');
  const say = (t, bad) => B.say(q('[data-msg]'), t, bad);

  // ---- state ---------------------------------------------------------------------------------------------------------
  const pageOf = (id) => rep.report.pages.find((p) => p.id === id);
  const visualOf = (id) => pageOf(pageId).visuals.find((v) => v.id === id);

  /** The index of the dataset a visual reads: its own when it names one (the server sends the models of the report's other datasets), else the report's. */
  const idxs = {};
  function idxOf(spec) {
    if (spec && spec.dataset && rep && rep.datasets && rep.datasets[spec.dataset]) { return idxs[spec.dataset] || (idxs[spec.dataset] = B.index(rep.datasets[spec.dataset])); }
    return idx;
  }
  function levels(spec) { const ix = idxOf(spec); return spec.hierarchy && ix.hierarchies[spec.hierarchy] ? ix.hierarchies[spec.hierarchy] : null; }
  function firstWell(spec) { return spec.wells.axis ? 'axis' : spec.wells.rows ? 'rows' : null; }
  function startLevel(spec) { const lv = levels(spec); const w = firstWell(spec); return lv && w ? Math.max(0, lv.indexOf(spec.wells[w][0])) : 0; }

  /** The visual as it is drawn now: the first field of its axis moved down the hierarchy by the values drilled into. */
  function drawSpec(spec) {
    const path = state.drills[spec.id] || [];
    const lv = levels(spec), w = firstWell(spec);
    if (!path.length || !lv || !w) { return spec; }
    const c = B.clone(spec);
    c.wells[w][0] = lv[Math.min(lv.length - 1, startLevel(spec) + path.length)];
    return c;
  }

  function stateFor(spec) {
    const st = { dates: state.dates || undefined, carry: state.carry };
    st.slicers = Object.assign({}, resolved);                                       // the server's resolved slicers, as the page route last answered them
    st.selections = state.selections.map((s) => ({ visual: s.visual, field: s.field, values: s.values, range: !!s.range, highlight: state.mode === 'highlight' }));
    st.drill = state.drills[spec.id] || [];
    if (state.rows[spec.id]) { st.rows = state.rows[spec.id] === true ? true : state.rows[spec.id]; }
    if (state.all && state.all[spec.id]) { st.limit = 5000; }                       // "Show all" of a visual that said it was cut
    if (pbar && pbar.active()) { const pv = pbar.params(); if (Object.keys(pv).length) { st.params = pv; } }   // a field parameter's choice: the server draws the field chosen (2.6.0)
    return st;
  }

  // ---- drawing -------------------------------------------------------------------------------------------------------
  function ctxFor(spec) {
    const sel = state.selections.find((s) => s.visual === spec.id);
    return {
      index: idxOf(spec), palette, t: tokens, interactive: true, selected: sel || null, rolling, entity: true, selections: state.selections, theme,
      onMark: (mark) => selectMark(spec, mark), onBrush: (b) => selectRange(spec, b), navigate: (a) => navigate(a),
      linked: linked ? linked.painter : null, quiet: (fn) => (linked ? linked.quiet(fn) : fn()),
      owned: (id, names, on) => { if (on) { owned[id] = names; } else { delete owned[id]; } }
    };
  }

  // ---- the controls row (A9b): a pick -> Elements' host.bind -> the page route -> answer.slicers --------------------------------------------------
  const viewsLib = () => window.Drishti && window.Drishti.elements && window.Drishti.elements.views_core;

  /**
   * Asks the page route for the controls row of the page shown (panels: [], so no visual is answered there: the visuals keep asking /query).
   * `o.controls`: the reader's control values (Elements' controlValues); `o.slicers`: the slicers' state to start from (a bookmark's, Reset's none),
   * else the last answer's. Only the newest ask's answer is taken; it replaces `resolved` whole.
   */
  function askRow(o) {
    const mine = ++rowAsk;
    const st = stateFor({ id: '' });
    delete st.drill;
    if (o && o.slicers) { st.slicers = o.slicers; }
    const body = { state: st, panels: [] };
    if (o && o.controls) { body.controls = o.controls; }
    const host = q('[data-controls]');
    host.setAttribute('data-row-busy', '');                                         // an ask is out (tests and the page's own state wait on it)
    const done = () => { if (mine === rowAsk) { host.removeAttribute('data-row-busy'); } };
    return B.api('POST', '/reports/' + B.id2path(reportId) + '/pages/' + encodeURIComponent(pageId) + '/view', body).then((ans) => {
      done();
      if (mine !== rowAsk) { return null; }
      resolved = (ans && ans.slicers) || {};
      rowIds = (ans && ans.controlIds) || {};
      rowView = (ans && ans.view) || null;
      return ans;
    }, (e) => { done(); if (mine !== rowAsk) { return null; } throw e; });
  }

  /** Paints the row from the answer's view: in place (a new page's controls keep the reader's values), or a new handle (`fresh`: a bookmark or Reset shows the server's values only). */
  function paintRow(view, fresh) {
    const host = q('[data-controls]');
    const has = !!(view && Array.isArray(view.controls) && view.controls.length);
    host.hidden = !has;
    host.removeAttribute('data-ctl-failed');
    { const old = host.querySelector('.bi-ctl-failed'); if (old) { old.remove(); } }
    if (row && (!has || fresh)) { row.dispose(); row = null; B.clear(host); }
    if (!has) { return; }
    if (row) { row.update(view); return; }
    const E = viewsLib();
    if (!E || typeof E.paint !== 'function') { rowFailed('the controls library did not load'); return; }
    row = E.paint(host, view, { complete: true, header: 'none', shadow: false, validate: 'off', controls: true, label: 'Slicers', host: { bind: bindRow } });
  }

  /** A pick in the row: the page route answers the slicers under every value the reader set; the visuals are asked again under them; the row is reconciled in place. */
  function bindRow(req) {
    return askRow({ controls: req.controls || (row ? row.controlValues : {}) }).then((ans) => {
      if (!ans) { return null; }
      refreshAll(null, null, true);
      return ans.view;
    });
  }

  /** The page route did not answer outside a pick (a pick's failure Elements says in the row itself): said in words; the visuals keep the slicers they had. */
  function rowFailed(why) {
    const host = q('[data-controls]');
    host.hidden = false;
    host.setAttribute('data-ctl-failed', '');
    let p = host.querySelector('.bi-ctl-failed');
    if (!p) { p = h('p', { class: 'bi-ctl-failed', role: 'status' }); host.appendChild(p); }
    p.textContent = 'The slicers could not be read: ' + why;
  }

  /** The row asked again under the state now (a selection, a date, a parameter narrow the slicers' lists), drawn in place. */
  function rowAgain() {
    if (!rowView) { return Promise.resolve(); }
    const was = JSON.stringify(resolved);
    return askRow({ controls: row ? row.controlValues : undefined }).then((ans) => {
      if (!ans) { return; }
      paintRow(ans.view, false);
      if (JSON.stringify(resolved) !== was) { refreshAll(null, null, true); }      // this answer overtook a pick's: the visuals follow the newest slicers
    }, (e) => rowFailed(e.message));
  }

  /** The row for the page shown (opening it, a tab, a drill-through, a bookmark, Reset), then the visuals as before. */
  function openRow(o) {
    return askRow(o).then((ans) => { if (ans) { paintRow(ans.view, !!(o && o.fresh)); } }, (e) => { rowView = null; paintRow(null, true); rowFailed(e.message); });
  }

  function buttons(spec) {
    const out = [];
    const mk = (cls, icon, label, fn, extra) => {
      const b = h('button', Object.assign({ type: 'button', class: 'bi-vis-btn ' + cls, 'aria-label': label, title: label }, extra || {}), B.icon(icon));
      b.addEventListener('click', fn);
      return b;
    };
    const group = VGROUP[spec.type];
    if (group === 'static' || group === 'entity' || group === 'board' || spec.type === 'slicer') { return out; }
    if (group === 'python') { return out; }                                        // a Python result is drawn from rows Python was handed: no alert, drill or marks
    const known = frames.get(spec.id);
    if (!known || known.mq !== null) { out.push(mk('bi-plan', 'diagram-3', 'How this was answered: tiers, layers, times', () => { const e = frames.get(spec.id); if (e) { B.consume.explain(e.frame, askedMq(e)); } }, { 'data-act': 'explain-plan' })); }          // a visual with no model query (a 2.1 dataset's) has no plan to explain
    out.push(alertButton(spec, mk));                                               // Alert me: every visual that shows numbers, live ones too (a live source can alert on change)
    if (group === 'perspective' || group === 'live') { return out; }
    const sel = state.selections.find((s) => s.visual === spec.id);
    const current = () => state.selections.find((s) => s.visual === spec.id);       // at the click: a mark chosen since these buttons were drawn counts
    const path = state.drills[spec.id] || [];
    const lv = levels(spec);
    if (lv) {
      out.push(mk('bi-drill-up', 'arrow-up-circle', 'Drill up', () => { drill(spec, 'up'); }, { 'data-act': 'drill-up', disabled: !path.length }));
      out.push(mk('bi-drill-down', 'arrow-down-circle', 'Drill down into the selected mark', () => { drill(spec, 'down'); },
        { 'data-act': 'drill-down', disabled: !sel || startLevel(spec) + path.length + 1 >= lv.length }));
    }
    const targets = throughTargets(spec, sel);
    targets.forEach((t) => out.push(mk('bi-through', 'box-arrow-up-right', 'Drill through to ' + t.title, () => { drillThrough(t, current() || sel); }, { 'data-act': 'drill-through', 'data-page': t.id })));
    const key = terminalTarget(spec, sel);
    if (key) { out.push(mk('bi-toterm', 'terminal', 'Open ' + key.value + ' in the terminal', () => { window.location.href = window.Drishti.entityHref(key.kind, String(key.value)) || window.Drishti.pagePath(key.kind, String(key.value)); }, { 'data-act': 'open-terminal' })); }
    out.push(mk('bi-rows', 'list-ul', state.rows[spec.id] ? 'Back to the visual' : 'Show the rows behind this visual', () => toggleRows(spec, current()), { 'data-act': 'rows', 'aria-pressed': state.rows[spec.id] ? 'true' : 'false' }));
    out.push(mk('bi-astable', 'table', state.asTable[spec.id] ? 'Show as a chart' : 'Show as a table', () => { state.asTable[spec.id] = !state.asTable[spec.id]; redraw(spec.id); }, { 'data-act': 'as-table', 'aria-pressed': state.asTable[spec.id] ? 'true' : 'false' }));
    if (chartable(spec)) { out.push(mk('bi-chart', 'bar-chart-line', 'Chart this table (K)', (ev) => chartOf(spec, ev.currentTarget), { 'data-act': 'chart', 'aria-keyshortcuts': 'K' })); }
    if (sel) { out.push(mk('bi-clear', 'x-circle', 'Clear the selection', () => { clearSelection(spec.id); }, { 'data-act': 'clear' })); }
    return out;
  }
  /** Chart any table (RACHANA_REFERENCE.md): a table or matrix visual, or any visual shown as a table or as its rows, charts its last answer. */
  function chartable(spec) { return spec.type === 'table' || spec.type === 'matrix' || !!state.asTable[spec.id] || !!state.rows[spec.id]; }
  function chartOf(spec, opener) {
    const T = (window.Drishti.modules || {}).tables, e = frames.get(spec.id);
    if (!T || !e || !e.res || !e.res.columns) { return; }
    T.openChart((S) => S.bi(e.res, { title: spec.title || spec.id, identity: 'bi:' + reportId + '/' + pageId + '/' + spec.id }), opener || e.frame.el);
  }
  /** Opens the alert form for this visual with the report, page, visual and the filters on the screen filled in. */
  function alertButton(spec, mk) {
    return mk('bi-alert', 'bell', 'Alert me about this visual', (ev) => {
      const p = new URLSearchParams({ source: 'visual', report: reportId, page: pageId, visual: spec.id, title: (rep.title || reportId) + ': ' + (spec.title || spec.id) });
      const keep = stateFor(spec);
      delete keep.dates;                                                         // an alert follows the data's own date, not the day pinned on the screen
      delete keep.rows;
      const st = JSON.stringify(keep);
      const long = st.length > 15000;
      if (!long) { p.set('state', st); }
      const btn = ev && ev.currentTarget;
      if (long && btn) { B.near(btn, 'The filters on the screen were too long to carry, so the alert starts without them.', false); }
      window.setTimeout(() => window.location.assign(drishti_url('/alerts/new?' + p.toString())), long ? 1800 : 0);
    }, { 'data-act': 'alert-me' });
  }
  const VGROUP = {};
  function setGroups(cat) { Object.keys(cat.visuals).forEach((t) => { VGROUP[t] = cat.visuals[t].group; }); }

  /** The pages that take the selected mark's field as a drill-through filter (a visual's own `drillthrough:` names the one it points at). */
  function throughTargets(spec, sel) {
    if (!sel) { return []; }
    return rep.report.pages.filter((p) => p.id !== pageId && p.drillthrough && p.drillthrough.fields.indexOf(sel.field) >= 0)
      .map((p) => ({ id: p.id, title: p.title, field: sel.field }));
  }

  function terminalTarget(spec, sel) {
    if (!sel || sel.values.length !== 1) { return null; }
    const kind = B.terminalKind(idxOf(spec).columns[sel.field]);            // a key of an entity's table, or a column that references a kind
    return kind ? { kind, value: sel.values[0] } : null;
  }

  function buildFrame(spec, y) {
    const f = B.frame(themed(spec), { buttons: buttons(spec), onRetry: () => load(spec), onShowAll: () => { state.all[spec.id] = true; load(spec); } });
    f.el.style.gridColumn = (spec.at.x + 1) + ' / span ' + spec.at.w;
    f.el.style.gridRow = ((y == null ? spec.at.y : y) + 1) + ' / span ' + spec.at.h;          // y: the row once the rows only slicers held are dropped
    f.el.tabIndex = 0;
    f.el.addEventListener('keydown', (e) => visualKey(spec, e));
    return f;
  }

  /** Asks for a visual's data and draws it. `opts.quiet` is a live redraw: the picture stays, is drawn over in place, and a failure only marks it as old. */
  function load(spec, opts) {
    const quiet = !!(opts && opts.quiet);
    const entry = frames.get(spec.id);
    if (!entry) { return Promise.resolve(); }
    entry.pending = false;
    if (VGROUP[spec.type] === 'board') { return board ? board.load(entry, pageId, spec, quiet) : Promise.resolve(); }          // a tile (R7): asked of the report it shows
    const page = pageId, sig = stateSig(spec);
    return B.live.inTurn(entry, { sig, quiet, ask: () => askAndDraw(spec, entry, quiet, sig),
      again: () => {
        if (frames.get(spec.id) !== entry || pageId !== page) { return null; }
        if (watch && watch.paused()) { entry.pending = true; return null; }                          // Resume asks it
        return load(spec, { quiet: true });
      } });
  }
  /** The reader's state a visual is asked under, as one word to compare. */
  function stateSig(spec) { return JSON.stringify([pageId, stateFor(spec), state.mode, state.asTable[spec.id] || false]); }

  function askAndDraw(spec, entry, quiet, sig, retried) {
    const token = entry.token = nextAsk(spec.id);
    const current = () => newestAsk(spec.id, entry, token);
    if (VGROUP[spec.type] === 'static' || VGROUP[spec.type] === 'entity') { entry.frame.result(null, (host) => B.visuals.draw(host, themed(spec), ctxFor(spec), null)); return Promise.resolve(); }
    if (VGROUP[spec.type] === 'python') { return loadPython(spec, entry, token, quiet); }
    if (!quiet) { entry.frame.busy(); }
    const done = ask(spec, entry, token, quiet, retried).then((res) => {
      if (!res || !current()) { return null; }
      entry.mq = res.mq || null;
      // parameter values and Show as items ride on the model query (MQ v2): the report's own answer gave the query, the server answers it with them
      const asked = askedMq(entry);
      const named = (cols) => (res.period ? cols.map((c) => (c.name && c.name.endsWith('.' + res.period + '_start') ? Object.assign({}, c, { name: c.name.slice(0, -('.' + res.period + '_start').length) }) : c)) : cols);   // a series asked by period keeps its axis's name
      const formats = (cols) => { const f = {}; (cols || []).forEach((c) => { if (c.kind === 'measure' && c.format) { f[c.name] = c.format; } }); return f; };   // a calculation item's format (a Share reads as a percent)
      if (asked !== entry.mq && entry.mq && !DISTRIBUTIONS[spec.type] && JSON.stringify(asked) !== JSON.stringify(entry.mq)) { return B.enqueue(() => B.mq.ask(asked)).then((a) => [Object.assign({}, res, { columns: named(a.columns), rows: a.rows, rowCount: a.rowCount, totals: undefined, highlight: null, formats: formats(a.columns), meta: Object.assign({}, res.meta, a.meta) })]); }
      return [res];
    }).then((got) => {
      if (!got || !current()) { return; }
      const res = got[0];
      if (state.all[spec.id]) { res.allShown = true; }
      entry.res = res;
      asOfNote(res);
      sawLive(res);
      B.live.markStale(entry.frame, false);
      draw(spec.id, quiet);
      if (!quiet) { follow(spec, entry); }
    }, (e) => {
      if (!current()) { return; }                                               // a stale question: its failure is not this visual's any more
      if (replacedByNewer(e) && !retried) { return askAndDraw(spec, entry, quiet, sig, true); }          // the newest question was cancelled by a stale one that reached the server later: asked once more
      if (quiet && entry.res) { B.live.markStale(entry.frame, true, e.code ? e.code + ' ' + e.detail : e.message); } else { entry.frame.error(e); }
    });
    entry.issued = { sig, promise: done };                                      // a question out under this state: the linked coordinator's ask waits for it, it does not ask again
    return done;
  }

  /**
   * A visual's question (ARCHITECTURE.md §28 › BI runs: every BI query as a bounded, visible job (built in 2.6.7), section 6): asked with the inline wait, so a slow one becomes a run card and frees its place in the queue at once; a live
   * redraw asks as before (live views stay streams). The first draw of a page is not an interaction; a later ask (a slicer, a cross-filter, a drill) is, and an
   * interaction that would need a background run is refused at once with the way forward. A ?run=<id> in the address draws its visual from the stored result.
   */
  function ask(spec, entry, token, quiet, retried) {
    const path = drishti_url('/reports/') + B.id2path(reportId) + '/query';
    const body = { page: pageId, visual: spec.id, state: stateFor(spec) };
    const R = B.runs;
    if (!R || !B.ask || quiet) { return B.enqueue(() => B.api('POST', path, body)); }
    const interaction = retried ? !!entry.interaction : !!entry.asked;          // asked once more after a replacement: the same kind of question as before
    entry.asked = true;
    entry.interaction = interaction;
    return R.fromUrl(spec.id, q('[data-run-banner]')).then((stored) => stored || R.settings().then((st) => {
      const again = (wait, extra) => B.enqueue(() => B.ask(path, Object.assign({}, body, { interaction, supersedes: reportId + '/' + pageId + '/' + spec.id }, extra || {}), wait));
      return again(R.seconds(st.inlineWait)).then((got) => R.settle(got, entry.frame, { title: spec.title, reask: again, wait: R.seconds(st.inlineWait), alive: () => newestAsk(spec.id, entry, token),
        narrow: () => { const d = q('[data-date]'); if (d) { d.focus(); } } }));
    }));
  }

  /** The date the data is as of, beside the Business date control: what the engine read (the newest date of the answer), which may be older than the day in the top bar. */
  // ---- wave B: standing queries, the state chip, parameters, time (drishti_rupaka-consume.js) ------------------------------------
  const DISTRIBUTIONS = { histogram: 1, box: 1 };
  /** The model query a visual is answered by now: the report's answer's own query with the parameter values and Show as items on it. */
  function askedMq(entry) { return entry && entry.mq ? B.consume.withParams(entry.mq, pbar ? pbar.params() : {}, pbar ? pbar.calc() : {}) : null; }
  /** A pushed answer redraws the visual in place when its rows are the whole picture; one with totals, highlights or bins is asked again (quietly). */
  function pushed(spec, entry, d) {
    if (!frames.get(spec.id) || frames.get(spec.id) !== entry) { return; }
    // a new question is out (a selection, a slicer, a drill): a pushed answer to the old one must not paint over it, nor end its busy state
    if (entry.frame.el.classList.contains('bi-vis-busy')) { if (entry.out) { entry.out.marked = true; } return; }          // asked once more after it
    if (watch && watch.paused()) { entry.pending = true; return; }
    canvas.setAttribute('data-pushed', String((Number(canvas.getAttribute('data-pushed')) || 0) + 1));
    canvas.setAttribute('data-live-round', String((Number(canvas.getAttribute('data-live-round')) || 0) + 1));          // a pushed redraw is a round of the live page too
    const whole = d.rows && entry.res && !entry.res.totals && !entry.res.highlight && !DISTRIBUTIONS[spec.type] && !state.rows[spec.id] && entry.res.columns && (!d.rows.length || d.rows[0].length === entry.res.columns.length);
    if (!whole || entry.res.paintedBy === 'sutra') { load(spec, { quiet: true }); return; }          // a visual the Sutra painter draws is drawn from the server's view of its rows: it is asked again, never patched here
    entry.res = Object.assign({}, entry.res, { rows: d.rows, rowCount: d.rows.length });
    entry.frame.el.setAttribute('data-updated', new Date().toISOString());
    entry.frame.el.setAttribute('data-cursor', d.cursor || '');
    draw(spec.id, true);
  }
  /** Follows the visual's query when the time can be followed (now, a window, today); says so in its chip either way. */
  function follow(spec, entry) {
    const chip = entry.chip || (entry.chip = B.consume.chip(entry.frame));
    const mq = askedMq(entry);
    const key = mq ? JSON.stringify(mq) : '';
    if (entry.follow && entry.followKey === key) { return; }
    if (entry.follow) { entry.follow.close(); entry.follow = null; }
    entry.followKey = key;
    if (!mq) { chip.el.remove(); entry.chip = null; return; }
    const at = B.consume.pinned(mq) || state.time;                                  // a report's as-of rule may pin a past date (2.6.7 patch)
    if (!B.consume.followable(at)) { chip.set('asof', 'A past day never changes: it was asked once.', at); return; }
    if (liveIds().length) { chip.el.remove(); entry.chip = null; return; }             // a page over live tables is redrawn by its rounds (startLive)
    chip.set('connecting');
    entry.follow = B.consume.follow(mq, {
      throttle: Math.max(250, Number(canvas.getAttribute('data-live-min')) || 250) + 'ms', minMs: Number(canvas.getAttribute('data-live-min')) || 250, deliver: 'rows', staleSeconds: Number(canvas.getAttribute('data-live-stale')) || 30,
      onAnswer: (d) => pushed(spec, entry, d),
      onState: (s, why, info) => { chip.set(state.time.mode === 'window' && (s === 'live' || s === 'quiet') ? 'window' : s, why, Object.assign({}, info, state.time)); B.live.markStale(entry.frame, s === 'stale' || s === 'failed', why); }
    });
  }
  function closeFollows() { frames.forEach((e) => { if (e.follow) { e.follow.close(); e.follow = null; } }); }
  window.addEventListener('pagehide', closeFollows);

  function asOfNote(res) {
    const note = q('[data-asof-note]');
    if (!note || !res || !res.meta) { return; }
    const top = document.getElementById('asofDate');
    const asked = state.dates ? '' : (state.time && state.time.mode === 'asof' && state.time.asOf) || (top && top.value) || '';
    const line = B.visuals.asOfLine(state.dates ? { dates: res.meta.dates } : res.meta, asked);   // a window of the report's own dates: the last day read
    if (line) { note.textContent = line; note.setAttribute('data-asof-aligned', String(!(res.meta.dataAsOf && res.meta.dataAsOf.aligned === false))); }
  }

  /** A python visual (drishti_rupaka-python.js): the Python item runs on the rows this person may see, on the server or in the browser, and what it returns is drawn. */
  function loadPython(spec, entry, token, quiet) {
    if (!B.python) { entry.frame.error({ code: 'DRS-9074', detail: 'The Python visual script did not load.' }); return Promise.resolve(); }
    if (!quiet) { entry.frame.busy(); }
    return B.python.run(spec, { report: reportId, page: pageId, state: stateFor(spec) }).then((res) => {
      if (!newestAsk(spec.id, entry, token)) { return; }
      entry.frame.result(null, (host) => B.visuals.drawHost(host, spec, ctxFor(spec), res), quiet ? { keep: true } : undefined);          // the python visual is a host panel of the Sutra page: its run is what the kind's painter draws
      B.python.footer(entry.frame.foot, res);
      B.live.markStale(entry.frame, false);
    }, (e) => {
      if (!newestAsk(spec.id, entry, token)) { return; }
      if (quiet && entry.frame.body.querySelector('.bi-py-chart,.bi-py-img,drishti-chart')) { B.live.markStale(entry.frame, true, e.code ? e.code + ' ' + e.detail : e.message); return; }
      entry.frame.error(e);
      if (e.traceback) { entry.frame.body.appendChild(B.h('pre', { class: 'bi-py-trace', 'data-py-trace': '', text: e.traceback })); }
    });
  }

  function sawLive(res) { if (res && res.live && res.live.generation > seenGeneration) { seenGeneration = res.live.generation; } }

  function draw(id, live) {
    const entry = frames.get(id);
    if (!entry || !entry.res) { return; }
    const spec = entry.spec;
    const ds = themed(drawSpec(spec));
    const res = entry.res;
    entry.frame.result(res, (host) => {
      const c = ctxFor(ds);
      c.update = !!live;
      if (res.formats) { c.formats = res.formats; }
      if (state.rows[id] || state.asTable[id]) { return B.visuals.dataTable(host, ds, c, res, true); }
      return B.visuals.draw(host, ds, c, res);
    }, live ? { keep: true } : undefined);
    refreshButtons(spec);
    if (linked && owned[id]) { linked.marks(id, res); linked.mirror(state.selections); }          // the pills of the answer just drawn; a redrawn panel is given its brush again
    if (entry.chip && !entry.chip.el.isConnected) { entry.frame.foot.appendChild(entry.chip.el); }          // a redraw writes the foot again: the state chip stays
    const chartOrCard = entry.frame.body.querySelector('.bi-chart');
    if (chartOrCard) { chartOrCard.setAttribute('data-ready', '1'); }
  }
  const redraw = (id) => draw(id);

  function refreshButtons(spec) {
    const entry = frames.get(spec.id);
    B.clear(entry.frame.tools);
    buttons(spec).forEach((b) => entry.frame.tools.appendChild(b));
    entry.frame.title.textContent = (spec.title || '') + ((state.drills[spec.id] || []).length ? ' › ' + state.drills[spec.id].join(' › ') : '') + (state.rows[spec.id] ? ' (rows)' : '');
  }

  /** Whether a visual names the field parameter `name` in a well or its sort (`param.<name>`): only such a visual draws a different field when it changes. */
  function readsParam(spec, name) {
    const word = 'param.' + name, wells = spec.wells || {};
    return Object.keys(wells).some((k) => [].concat(wells[k] || []).some((x) => x === word)) || (spec.sort && spec.sort.by === word);
  }

  /** A parameter's choice changed: a field parameter redraws only the visuals that read it (the server writes the chosen field into those panels); any other kind, or a calculation group, asks every visual. */
  function refreshParams(changed, kinds) {
    const fieldOnly = changed.length > 0 && changed.every((n) => kinds[n] === 'field') && !(pbar && Object.keys(pbar.calc() || {}).length);
    if (!fieldOnly) { refreshAll(null); return; }
    pageOf(pageId).visuals.forEach((v) => { if (changed.some((n) => readsParam(v, n))) { load(v); } });
  }

  /** Every visual asked again (but `exceptId`; `quietId` quietly); the controls row too, unless the row's own pick asked (`rowDone`). */
  function refreshAll(exceptId, quietId, rowDone) {
    syncClock();
    pageOf(pageId).visuals.forEach((v) => { if (v.id !== exceptId) { load(v, v.id === quietId ? { quiet: true } : undefined); } });
    if (!rowDone) { rowAgain(); }
    syncChips();
  }

  /** The page clock follows the day the reader asked for (the time picker's as-of day), so the panels' marks say "as of" and a panel that keeps no history says so. */
  function syncClock() { if (linked) { linked.asOf(state.time && state.time.mode === 'asof' && state.time.asOf ? state.time.asOf : null); } }

  /** The linked coordinator asks a panel again (a brush of another panel): the page's own question of the visual, once, under the state now (a question already out under it is waited for). */
  function linkedAnswer(id) {
    const entry = frames.get(id);
    if (!entry) { return Promise.resolve(null); }
    const sig = stateSig(entry.spec);
    return (entry.issued && entry.issued.sig === sig ? entry.issued.promise : load(entry.spec)).then(() => entry.res);
  }

  /** The brushes the coordinator holds are the report's selections of the visuals it owns; the others' selections stay as they are. */
  function linkedSelect(list, info) {
    let mine = list;
    if (!crossfilter() && info && info.id && list.some((s) => s.visual === info.id)) { mine = list.filter((s) => s.visual === info.id); }   // one selection at a time: the newest brush
    const keep = state.selections.filter((s) => !owned[s.visual] && !list.some((x) => x.visual === s.visual));
    const next = crossfilter() || !mine.length ? keep.concat(mine) : mine;
    if (JSON.stringify(next) === JSON.stringify(state.selections)) { return; }
    state.selections = next;
    live.textContent = mine.length ? 'Selected ' + mine.map((s) => s.field + ': ' + (s.range ? s.label : s.values.join(', '))).join('; ') + '.' : 'Selection cleared.';
    syncChips();
    pageOf(pageId).visuals.forEach((v) => { if (!owned[v.id]) { load(v); } else { refreshButtons(v); } });      // the coordinator asks the owned panels itself
    rowAgain();
  }

  // ---- live: the page follows the report's live tables (ARCHITECTURE.md §28 › Rūpaka: the original design and every phase as built, section 12) -----------------------------------------------
  /** A tick: every visual of the page that draws data is asked again, quietly, three at a time; a burst of ticks is one round (drishti_rupaka-live.js coalesce). */
  function refreshLive() {
    if (watch && watch.paused()) { return Promise.resolve(); }      // a round asked just before Pause (waiting out the coalescing) does not redraw a paused page
    const specs = pageOf(pageId).visuals.filter((v) => ['static', 'entity'].indexOf(VGROUP[v.type]) < 0 && frames.has(v.id));
    canvas.setAttribute('data-live-busy', '');                         // a round under way (its answers may land just after a Pause)
    return Promise.all(specs.map((v) => load(v, { quiet: true }))).then(() => { canvas.setAttribute('data-live-round', String((Number(canvas.getAttribute('data-live-round')) || 0) + 1)); })
      .finally(() => canvas.removeAttribute('data-live-busy'));
  }

  /** The reports whose live tables this page shows; with any, the whole page is redrawn in rounds, at most one per data-live-min, and no visual holds a standing query. */
  function liveIds() {
    const ids = (rep.dataset && (rep.dataset.tables || []).some((t) => t.mode === 'live')) ? [reportId] : [];
    if (board) { board.liveIds().forEach((id) => { if (ids.indexOf(id) < 0) { ids.push(id); } }); }          // the reports a board page's tiles show
    return ids;
  }

  function startLive() {
    const ids = liveIds();
    if (!ids.length) { return; }
    const min = Number(canvas.getAttribute('data-live-min')) || 250;
    refresher = B.live.coalesce(refreshLive, min);
    watch = B.live.watch(ids, {
      staleSeconds: Number(canvas.getAttribute('data-live-stale')) || 30,
      onHello: (id, d) => { if (wasOff || Number(d.generation) > seenGeneration) { refresher.request(); } wasOff = false; },
      onTick: (id, d) => { if ((d && d.resumed) || !Array.from(frames.values()).some((e) => e.follow)) { refresher.request(); } },          // pushed answers redraw the followed visuals; Resume catches up
      onState: (info) => { if (info.state === 'live') { frames.forEach((e) => { if (e.pending) { load(e.spec, { quiet: true }); } }); } if (info.state === 'disconnected' || info.state === 'hidden') { wasOff = true; } if (info.state === 'paused' && refresher) { refresher.cancel(); } if (indicator) { indicator.draw(); } },
      onSignal: () => { if (indicator) { indicator.draw(); } }
    });
    indicator = B.live.indicator(q('[data-live-bar]'), () => watch);
  }

  // ---- interactions --------------------------------------------------------------------------------------------------
  function selectMark(spec, mark) {
    const multi = !!(window.event && (window.event.ctrlKey || window.event.metaKey || window.event.shiftKey));
    const cur = state.selections.find((s) => s.visual === spec.id);
    const field = mark.field;
    if (cur && cur.values.some((v) => String(v) === String(mark.value))) {
      cur.values = cur.values.filter((v) => String(v) !== String(mark.value));
      if (!cur.values.length) { state.selections = state.selections.filter((s) => s !== cur); }
    } else if (cur && multi) {
      cur.values.push(mark.value);
    } else {
      state.selections = crossfilter() ? state.selections.filter((s) => s.visual !== spec.id) : [];
      state.selections.push({ visual: spec.id, field, values: [mark.value], label: mark.label });
    }
    live.textContent = (state.selections.find((s) => s.visual === spec.id) ? 'Selected ' + mark.label : 'Cleared ' + mark.label) + '.';
    if (spec.tooltip && tips) { if (state.selections.find((s) => s.visual === spec.id)) { tips.open(spec, mark); } else { tips.close(); } }          // a tap or Enter on a mark opens its tooltip page as a card (Elements' markCard)
    pageOf(pageId).visuals.forEach((v) => { if (v.id !== spec.id) { load(v); } else { refreshButtons(v); load(v, { quiet: true }); } });          // the marked visual updates in place: its answer carries the selection (the server's `selected` field)
    rowAgain();
    syncChips();
  }

  /** Crossfilter (a report setting): a selection per visual, each chart ignoring only its own; otherwise one selection at a time. */
  function crossfilter() { return rep.report.selection === 'crossfilter'; }

  /** A brushed range: the report's one selection (or this visual's, under crossfilter); the other visuals ask the server again. */
  function selectRange(spec, b) {
    state.selections = crossfilter() ? state.selections.filter((s) => s.visual !== spec.id) : [];
    state.selections.push({ visual: spec.id, field: b.field, values: b.values, range: !!b.range, label: b.label });
    live.textContent = 'Selected ' + b.label + '.';
    pageOf(pageId).visuals.forEach((v) => { if (v.id !== spec.id) { load(v); } else { refreshButtons(v); load(v, { quiet: true }); } });
    rowAgain();
    syncChips();
  }

  function clearAllSelections() {
    if (!state.selections.length) { return; }
    state.selections = [];
    refreshAll(null);
    syncChips();
  }

  function clearSelection(id) {
    state.selections = state.selections.filter((s) => s.visual !== id);
    refreshAll(null, id);
  }

  function drill(spec, dir) {
    const path = (state.drills[spec.id] || []).slice();
    const sel = state.selections.find((s) => s.visual === spec.id);
    if (dir === 'up') { path.pop(); } else if (sel) { path.push(sel.values[0]); state.selections = state.selections.filter((s) => s.visual !== spec.id); }
    state.drills[spec.id] = path;
    pageOf(pageId).visuals.forEach((v) => load(v));
    syncChips();
  }

  function toggleRows(spec, sel) {
    if (state.rows[spec.id]) { delete state.rows[spec.id]; } else { state.rows[spec.id] = sel ? { field: sel.field, values: sel.values } : true; }
    load(spec);
  }

  function drillThrough(t, sel) {
    const carry = state.carry.concat([{ field: t.field, values: sel.values }]);
    go(t.id, carry);
  }

  function navigate(a) {
    if (a.navigate) { go(String(a.navigate), []); } else if (a.bookmark) { applyBookmark(String(a.bookmark)); }
  }

  function visualKey(spec, e) {
    if (e.target.closest('input,select,textarea') || e.ctrlKey || e.metaKey || e.altKey) { return; }
    if (e.key === 'Escape') { if (state.selections.some((x) => x.visual === spec.id)) { clearSelection(spec.id); } else { clearAllSelections(); } } else if (e.key === 't' || e.key === 'T') { state.asTable[spec.id] = !state.asTable[spec.id]; redraw(spec.id); }
    else if (e.key === 'r' || e.key === 'R') { toggleRows(spec, state.selections.find((s) => s.visual === spec.id)); }
    else if ((e.key === 'k' || e.key === 'K') && chartable(spec)) { e.preventDefault(); chartOf(spec, e.currentTarget); }          // before the board's kiosk K, which then stands aside
    else if (e.key === 'd' && levels(spec)) { drill(spec, 'down'); } else if (e.key === 'u' && levels(spec)) { drill(spec, 'up'); }
  }

  // ---- the page, the tabs, the bar -----------------------------------------------------------------------------------
  function visiblePages() { return rep.report.pages.filter((p) => (!p.drillthrough && !p.tooltip) || p.id === pageId); }          // drill-through and tooltip pages are opened from a visual

  function drawTabs() {
    const nav = B.clear(q('[data-pages]'));
    visiblePages().forEach((p) => {
      const a = h('a', { href: drishti_url('/bi/r/' + B.id2path(reportId) + '/' + encodeURIComponent(p.id)), class: 'bi-tab', role: 'tab', 'data-page': p.id, 'aria-selected': p.id === pageId ? 'true' : 'false', text: p.title });
      if (p.id === pageId) { a.setAttribute('aria-current', 'page'); }
      a.addEventListener('click', (e) => { if (e.ctrlKey || e.metaKey || e.shiftKey) { return; } e.preventDefault(); go(p.id, []); });
      nav.appendChild(a);
    });
  }

  /** The page's layout for this screen (a phone, 640 px and narrower, or a tablet, 1024 px and narrower) when the report declares one (ARCHITECTURE.md §28 › Rūpaka: the original design and every phase as built, section 20.6): {device, lay}; else null. */
  function deviceLayout() {
    if (!window.matchMedia) { return null; }
    const mm = (px) => window.matchMedia('(max-width: ' + px + 'px)').matches;
    const device = mm(B.phone.MAX) ? 'phone' : mm(B.phone.TABLET_MAX) ? 'tablet' : null;
    const lay = device ? B.phone.layoutOf(rep.report, pageId, device) : null;
    return lay ? { device, lay } : null;
  }

  function drawGrid() {
    frames.forEach((e) => { e.frame.dispose(); if (e.follow) { e.follow.close(); } });
    frames.clear();
    const grid = B.clear(q('[data-grid]'));
    const page = pageOf(pageId);
    const dl = deviceLayout(), lay = dl && dl.lay;                      // on a phone or tablet, the report's own arrangement (order, hidden, width, heights) when it has one
    const ordered = B.phone.arrange(page, lay).filter(({ spec }) => spec.type !== 'slicer');          // else the keyboard reading order is the picture's; a slicer is a control of the row above
    const rowOf = packedRows(ordered.map((o) => o.spec));
    grid.classList.toggle('bi-board-grid', page.layout === 'board');
    canvas.setAttribute('data-layout', page.layout || 'grid');
    canvas.setAttribute('data-page-id', page.id);
    grid.setAttribute('data-phone', dl && dl.device === 'phone' ? 'layout' : 'auto');
    grid.setAttribute('data-device', dl ? dl.device : 'desktop');
    ordered.forEach(({ spec, rows }) => {
      const frame = buildFrame(spec, rowOf[spec.id]);
      if (dl && dl.device === 'tablet') {
        frame.el.style.gridColumn = B.phone.tabletColumn(spec, lay);
        frame.el.style.gridRow = B.phone.tabletRow(spec, rows);
      } else if (lay && rows) { frame.el.style.height = B.phone.height(rows) + 'px'; }
      frames.set(spec.id, { frame, spec, token: 0, res: null });
      grid.appendChild(frame.el);
    });
    ordered.forEach(({ spec }) => load(spec));
    q('[data-page-title]').textContent = page.title;
    document.title = rep.title + ' · ' + page.title + ' · BI';
    syncChips();
  }

  /** The grid row of each visual once the rows no drawn visual occupies (the slicers' old rows) are dropped: row arithmetic only, sizes and order kept. */
  function packedRows(specs) {
    const used = new Set();
    specs.forEach((v) => { for (let y = v.at.y; y < v.at.y + v.at.h; y++) { used.add(y); } });
    const out = {};
    specs.forEach((v) => { let n = 0; used.forEach((y) => { if (y < v.at.y) { n++; } }); out[v.id] = n; });
    return out;
  }

  /**
   * Shows a page: the controls row is asked first (the slicers' state the visuals are asked under is the server's answer), then the grid is drawn as before.
   * `rowFrom`: {slicers, fresh} for a bookmark (its slicers, no control values) or Reset (none); else the reader's control values go with the ask.
   */
  function go(page, carry, push, rowFrom) {
    if (tips) { tips.close(); }
    pageId = page;
    state.carry = carry || [];
    state.selections = [];
    state.rows = {};
    state.asTable = {};
    Object.keys(state.drills).forEach((k) => { delete state.drills[k]; });
    const url = drishti_url('/bi/r/') + B.id2path(reportId) + '/' + encodeURIComponent(page) + (state.carry.length ? '?carry=' + encodeURIComponent(JSON.stringify(state.carry)) : '');
    if (push !== false) { window.history.pushState({ page, carry: state.carry }, '', drishti_url(url)); }
    drawTabs();
    q('[data-back]').hidden = !state.carry.length;
    frames.forEach((e) => e.frame.busy());                                         // the page's figures are not the new page's until its grid is drawn
    return openRow(rowFrom || { controls: row ? row.controlValues : undefined }).then(() => {
      if (pageId !== page) { return; }                                             // another page was asked for meanwhile: its own go draws it
      drawGrid();
      document.dispatchEvent(new CustomEvent('drishti:report-page'));
    });
  }

  function syncChips() {
    if (linked) { linked.mirror(state.selections); }
    const box = B.clear(q('[data-chips]'));
    state.carry.forEach((c) => box.appendChild(h('span', { class: 'bi-chip', 'data-chip': 'carry' }, B.icon('funnel'), ' ' + c.field + ': ' + c.values.join(', '))));
    state.selections.forEach((s) => box.appendChild(h('span', { class: 'bi-chip', 'data-chip': 'selection' }, B.icon('cursor'), ' ' + s.field + ': ' + (s.range ? s.label : s.values.join(', ')),
      h('button', { type: 'button', class: 'bi-chip-x', 'aria-label': 'Clear ' + s.field, text: '×', onclick: () => clearSelection(s.visual) }))));
    if (state.selections.length > 1) { box.appendChild(h('button', { type: 'button', class: 'bi-chip-clear', 'data-chip-clear': '', text: 'Clear all', onclick: clearAllSelections })); }
    const ctlLabel = (k) => { const c = rowView && (rowView.controls || []).find((x) => x.id === rowIds[k]); return c && c.label ? c.label : null; };      // the control's label of the view
    const shown = new Set();                                                       // a sync group's slicers say the same: one chip
    Object.keys(resolved).forEach((k) => {
      const v = resolved[k];
      if (v == null) { return; }
      const sp = rep.report.pages.map((p) => p.visuals.find((x) => x.id === k)).find(Boolean);
      const text = ' ' + (ctlLabel(k) || (sp ? sp.title || B.label(sp.wells.field[0]) : k)) + ': ' + (Array.isArray(v) ? v.join(', ') : v.relative ? B.visuals.relativeLabel(v.relative) : (v.from == null ? '' : v.from) + ' to ' + (v.to == null ? '' : v.to));
      if (shown.has(text)) { return; }
      shown.add(text);
      box.appendChild(h('span', { class: 'bi-chip', 'data-chip': 'slicer' }, B.icon('sliders'), text));
    });
    if (pbar && pbar.active()) {
      const p = pbar.params(), c = pbar.calc();
      Object.keys(p).forEach((k) => box.appendChild(h('span', { class: 'bi-chip', 'data-chip': 'param' }, B.icon('sliders2'), ' ' + k + ': ' + p[k])));
      Object.keys(c).forEach((k) => box.appendChild(h('span', { class: 'bi-chip', 'data-chip': 'calc' }, B.icon('layers'), ' ' + k + ': ' + c[k])));
    }
    q('[data-reset]').hidden = !box.children.length && !state.dates;
  }

  function applyBookmark(name) {
    const b = (rep.report.bookmarks || []).find((x) => x.name === name);
    if (!b) { return; }
    // the bookmark's slicers go to the page route as the state to start from (no control values): the row shows the values the server answers
    go(b.page, (b.filters || []).map((f) => ({ field: f.field, op: f.op, values: f.values || [] })), undefined, { slicers: Object.assign({}, b.slicers || {}), fresh: true })
      .then(() => say('Bookmark "' + name + '" applied.'));
  }

  function reset() {
    state.selections = [];
    state.rows = {};
    state.asTable = {};
    state.dates = null;
    state.time = { mode: 'now' };
    if (picker) { picker.reset(); }
    if (pbar) { pbar.reset(); }
    q('[data-date]').value = '';
    { const t = document.getElementById('asofDate'); if (t && t.value) { q('[data-date]').value = t.value; } }
    Object.keys(state.drills).forEach((k) => { delete state.drills[k]; });
    // Reset: no slicer state and no control values; the row shows the server's defaults. The grid is drawn once and asks each visual once (asking every
    // visual and then drawing the grid sent two questions per visual, and the older one could cancel the newer at the server).
    return openRow({ slicers: {}, fresh: true }).then(() => {
      syncClock();
      drawGrid();
    });
  }

  function bar() {
    const date = q('[data-date]');
    const topDate = document.getElementById('asofDate');
    if (topDate && topDate.value && !date.value) { date.value = topDate.value; date.setAttribute('data-from-topbar', ''); }          // the control shows the day the top bar has; it asks for nothing until it is changed
    date.addEventListener('change', () => date.removeAttribute('data-from-topbar'));
    picker = B.consume.timePicker(q('[data-time]'), (t) => { state.time = t; state.dates = B.consume.datesOf(t); syncChips(); refreshAll(null); });
    const mode = q('[data-mode]');
    mode.addEventListener('change', () => { state.mode = mode.value; if (state.selections.length) { refreshAll(null); } });
    q('[data-reset]').addEventListener('click', reset);
    q('[data-back]').addEventListener('click', () => { window.history.back(); });
    q('[data-bookmarks-wrap]').hidden = !(rep.report.bookmarks || []).length;          // the star: its menu is wired with the tooltip host (tips.star)
    window.addEventListener('popstate', () => { const m = window.location.pathname.split('/bi/r/' + B.id2path(reportId))[1]; const p = m ? decodeURIComponent(m.replace(/^\//, '')) : rep.report.pages[0].id; if (pageOf(p)) { go(p, readCarry(), false); } });
    if (window.matchMedia) {                                              // crossing the phone or tablet width swaps between the report's device layout and the grid
      [B.phone.MAX, B.phone.TABLET_MAX].forEach((px) => window.matchMedia('(max-width: ' + px + 'px)').addEventListener('change', () => {
        if (B.phone.layoutOf(rep.report, pageId, 'phone') || B.phone.layoutOf(rep.report, pageId, 'tablet')) { drawGrid(); }
      }));
    }
    if (window.ResizeObserver) { new ResizeObserver(() => frames.forEach((e) => e.frame.resize())).observe(q('[data-grid]')); }
    q('[data-design]').href = drishti_url('/bi/design/' + B.id2path(reportId));
  }

  /** The model's parameters and calculation groups as slicers above the page (a report on a model; a 2.1 dataset has none). */
  function paramBar(r) {
    const host = q('[data-param-bar]');
    const ref = (r.report && r.report.model) || (r.dataset && r.dataset.model && r.dataset.model.ref) || '';
    if (!host || !ref) { return; }
    B.api('GET', '/models/' + encodeURIComponent(ref) + '/describe').then((d) => {
      const kinds = {};
      (d.parameters || []).forEach((x) => { kinds[x.name] = x.kind; });
      let last = {};
      pbar = B.consume.paramBar(host, d, () => {
        const now = pbar.params(), changed = Object.keys(Object.assign({}, last, now)).filter((k) => JSON.stringify(last[k]) !== JSON.stringify(now[k]));
        last = Object.assign({}, now);
        syncChips();
        refreshParams(changed, kinds);
      });
      canvas.setAttribute('data-params', pbar.active() ? 'set' : (d.parameters || []).length || (d.calcGroups || []).length ? 'ready' : 'none');
    }).catch(() => { host.hidden = true; });
  }

  function readCarry() {
    try { const c = new URLSearchParams(window.location.search).get('carry'); return c ? JSON.parse(c) : []; } catch (e) { return []; }
  }

  // ---- start ---------------------------------------------------------------------------------------------------------
  Promise.all([B.api('GET', '/reports/' + B.id2path(reportId)), B.api('GET', '/reports/catalogue')]).then(async ([r, cat]) => {
    rep = r;
    setGroups(cat);
    q('[data-title]').textContent = r.title;
    q('[data-desc]').textContent = r.description || '';
    const badges = q('[data-badges]');
    if (r.sample) { badges.appendChild(h('span', { class: 'bi-badge' }, B.icon('mortarboard'), ' sample')); }
    if (r.shipped) { badges.appendChild(h('span', { class: 'bi-badge' }, B.icon('lock'), ' shipped, read-only')); }
    const errors = (r.problems || []).filter((p) => p.level === 'error');
    const tilesOnly = !!(r.report && r.report.pages.some((p) => p.layout === 'board') && !r.report.model && !r.report.dataset);      // a wall of tiles (R7) reads no data of its own
    if (errors.length || !r.report) {
      const box = q('[data-problems]');
      box.hidden = false;
      const ul = q('ul', box);
      errors.forEach((p) => ul.appendChild(h('li', {}, h('strong', { text: p.code + ' ' }), h('code', { text: p.path }), ': ' + p.message)));
      if (!r.report || (!r.dataset && !tilesOnly)) { q('[data-report]').hidden = true; return; }
    }
    B.publishedBanner(reportId, document.getElementById('biCanvas'));
    B.api('POST', '/items/' + B.id2path(reportId) + '/open', {}).catch(() => {});             // a view is counted, and the report goes under Recent
    idx = B.index(r.dataset || { measures: [], tables: [], hierarchies: {} });
    tokens = B.tokens();
    theme = r.theme || { palette: (r.report.theme || {}).palette || 'default' };
    families = cat.families || {};
    palette = B.theme.palette(theme, tokens);
    B.theme.apply(q('[data-report]'), theme);
    if (!(r.mayEdit)) { q('[data-design]').hidden = true; }
    bar();
    const parts = window.location.pathname.split('/bi/r/' + B.id2path(reportId))[1];
    const wanted = parts ? decodeURIComponent(parts.replace(/^\//, '')) : '';
    const first = rep.report.pages.find((p) => !p.drillthrough && !p.tooltip) || rep.report.pages[0];
    const carry = readCarry();
    // a tooltip page is asked under the choices of the page it is drawn over: that page's slicers and the report-wide ones, not another page's
    const tipState = (spec) => { const st = stateFor(spec), here = pageOf(pageId), own = {}; Object.keys(st.slicers || {}).forEach((k) => { const sl = rep.report.pages.map((p) => p.visuals.find((x) => x.id === k && x.type === 'slicer')).find(Boolean); if (here.visuals.some((x) => x.id === k) || (sl && (sl.format || {}).scope === 'report')) { own[k] = st.slicers[k]; } }); return Object.assign(st, { slicers: own }); };
    tips = B.tooltips ? B.tooltips({ reportId, page: pageOf, stateFor: tipState, drill: (pg, field, value) => go(pg, state.carry.concat([{ field, values: [value] }])), apply: (name) => applyBookmark(name) }) : null;
    if (tips) { tips.star(q('[data-bookmarks]'), rep.report.bookmarks || []); }
    const boardPages = () => rep.report.pages.filter((p) => p.layout === 'board' && !p.drillthrough && !p.tooltip).map((p) => p.id);
    board = boardPages().length && B.reportBoard ? B.reportBoard({ canvas, rep, tokens, time: () => state.time, pages: boardPages, current: () => pageId, go: (id) => go(id, []), liveRounds: () => liveIds().length > 0,
      watchPaused: () => !!(watch && watch.paused()), togglePause: () => { if (watch) { if (watch.paused()) { watch.resume(); } else { watch.pause(); } if (indicator) { indicator.draw(); } } } }) : null;
    await (board ? board.init() : Promise.resolve());
    if (board) { board.bindKiosk(); }
    linked = B.linkedHost ? B.linkedHost({ ask: linkedAnswer, owns: (id) => !!owned[id], select: linkedSelect, announce: (t) => { live.textContent = t; }, names: (id) => owned[id] }) : null;
    canvas.setAttribute('data-linked', linked ? 'on' : 'off');
    await go(wanted && pageOf(wanted) ? wanted : first.id, carry, false);
    window.history.replaceState({ page: pageId, carry }, '', window.location.pathname + window.location.search);
    startLive();
    paramBar(r);
    // what the export and subscribe controls (drishti_rupaka-export.js) need: the report, the page being shown, the state of the screen and the visuals that hold data
    B.reportView = { id: reportId, title: r.title, page: () => pageId, state: () => stateFor({ id: '' }), visuals: () => pageOf(pageId).visuals.filter((v) => ['static', 'entity', 'slicer', 'board'].indexOf(VGROUP[v.type]) < 0) };          // export state: the resolved slicers (stateFor)
    document.dispatchEvent(new CustomEvent('drishti:report-ready'));
    q('[data-ready]').setAttribute('data-ready', 'yes');
  }).catch((e) => { say(e.message, true); });
})();
