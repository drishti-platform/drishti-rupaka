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
/* The report page's Sutra painter (i10b painter fold). The server decides who paints a visual: its answer carries `paintedBy` (`sutra`, or `old:<TYPE>` from the one
   shrink-only list OldPainter), and this page obeys. `sutra`: the answer carries `view`, the ViewModel Rachana's ViewBuilder bound over the same rows (SutraViews: one panel, its datasets), and
   Drishti Elements' views painter draws it; a click on a mark or a brush is handed back to the page as the report's selection (onMark, onBrush). `old:<TYPE>`: the
   page's own painter, as before. Anything else (no `paintedBy`, `sutra` with no `view`, the views library not loaded) is an error said in words on the visual, never
   a quiet fall-back to the old painter.
   Linked: the page hands the views painter its linked painter (drishti_rupaka-linked.js, ctx.linked); a chart panel the server wrote `interact` into then gives and takes brushes through it, so the
   painter's own click on such a mark is not also the report's selection (the brush owns it).
   Host visuals (i11a): a python, Vega-Lite, entity-view, tile or image visual is a panel of one of the module's host kinds, drawn by the painter drishti_rupaka-hostkinds.js registers
   with Elements (registerKind); the page hands each its visual, context and answer through V.hostOf[visual id] while the view is painted. A visual that asks no question (image, button, entity
   view, tile, python) has its `view` and `paintedBy` in the report's answer (pages[].visuals[]), as a text has; a button is a markdown panel with one action whose host effects, goto-page and
   apply-bookmark, the page runs through options.host.run (ctx.navigate). */
(function () {
  'use strict';
  const B = window.Drishti.bi;
  const V = (B.visuals = B.visuals || {});
  const views = () => window.Drishti && window.Drishti.elements && window.Drishti.elements.views_core;
  V.hostOf = V.hostOf || {};            // visual id -> { spec, ctx, res, draw }: what a host kind's painter draws from (set while the visual's view is painted)

  /**
   * The host effects of a visual's action (the three the report page owns): goto-page { page } and apply-bookmark { name } as the page's own navigation, and rupaka.select { field, value }
   * (a row of a table), the report's selection by that row's first column, as a mark of the visual is.
   */
  function hostRun(ctx, spec, names) {
    return (e) => {
      const action = String((e && e.action) || ''), w = (e && e.with) || {};
      if (action === 'rupaka.select' && ctx.onMark && w.field && w.value !== undefined && w.value !== null) { ctx.onMark({ visual: spec.id, field: names[w.field] || w.field, value: w.value, label: String(w.value) }); return; }
      if (!ctx.navigate) { return; }
      if (/goto-page$/.test(action) && w.page) { ctx.navigate({ navigate: String(w.page) }); }
      if (/apply-bookmark$/.test(action) && (w.name || w.bookmark)) { ctx.navigate({ bookmark: String(w.name || w.bookmark) }); }
    };
  }

  /** The error of a visual that cannot be painted, in words, in the visual's own frame. */
  function said(host, spec, words) {
    B.clear(host).appendChild(B.h('div', { class: 'bi-error bi-sutra-error', role: 'alert', 'data-sutra': spec.id, text: words }));
    return { dispose() {}, resize() {} };
  }

  /** Whether the answer says the Sutra painter draws the visual. */
  V.sutraDrawn = (res) => !!(res && res.paintedBy === 'sutra');

  /**
   * The value a click on a map's place filters by: the raw location value the server sent for the country the painter reports (A3b follow-up). A region code (ISO 3166-2) is its own value;
   * a country with no raw value (only regional rows) has none, so the click selects nothing (it only zooms). Any other panel: the value as given.
   */
  function pick(places, value) {
    if (!places) { return value; }
    if (Object.prototype.hasOwnProperty.call(places, value)) { return places[value]; }
    return /^[A-Za-z]{2}-[A-Za-z0-9]{1,3}$/.test(String(value)) ? value : undefined;
  }

  /**
   * A live chart (A3b follow-up): a plain line chart whose history the page keeps. Each answer is one row (the server holds no history); the page appends it with the time of arrival
   * (HH:MM:SS), keeps the latest format.window points (5 to 1000, default 120: a host setting of the report file, never a Sutra key) in ctx.rolling and gives the rows to the
   * panel's dataset before the paint. The same answer drawn again adds no second point.
   */
  function roll(res, spec, ctx) {
    const view = res.view, panel = view && view.panels && view.panels[0], d = panel && panel.data, ds = d && view.datasets && view.datasets[d.dataset];
    if (!ds || !Array.isArray(ds.values) || !Array.isArray(ds.fields)) { return; }
    const at = ds.fields.findIndex((f) => (f && f.name) === d.x);
    const store = ctx.rolling || (ctx.rolling = {}), key = ctx.rollingKey || spec.id;
    const buf = store[key] = store[key] || { rows: [], seen: null };
    const limit = Math.max(5, Math.min(1000, Number((spec.format || {}).window) || 120));
    if (buf.seen !== res && ds.values[0] && at >= 0) {
      buf.seen = res;
      buf.rows.push(ds.values[0].map((v, i) => (i === at ? new Date().toTimeString().slice(0, 8) : v)));
      while (buf.rows.length > limit) { buf.rows.shift(); }
    }
    ds.values = buf.rows.map((r) => r.slice());
  }

  /**
   * Paints the answer's view panel into the host; returns {dispose, resize} like every renderer of the page.
   * @param {HTMLElement} host the frame's body
   * @param {Object} spec the visual
   * @param {Object} ctx the page's context (onMark, onBrush, selected, update)
   * @param {Object} res the answer, with `view`
   */
  V.sutra = function (host, spec, ctx, res) {
    const E = views();
    if (!res.view) { return said(host, spec, 'The server says the Sutra painter draws "' + spec.id + '" but sent no view of it.'); }
    if (!E || typeof E.paint !== 'function') { return said(host, spec, 'The views library did not load, so "' + spec.id + '" cannot be drawn (the server asked the Sutra painter).'); }
    const panels = (res.view && res.view.panels) || [];
    if (spec.type === 'live-chart') { roll(res, spec, ctx); }
    panels.forEach((p) => { if (p) { p.title = ''; } });
    if (typeof V.registerHostKinds === 'function') { V.registerHostKinds(E); }                       // the module's host kinds (drishti_rupaka-hostkinds.js), once
    const hostEntry = { spec, ctx, res: res.hostRes || res, draw: res.hostDraw || null };
    const hostIds = panels.filter((p) => p && p.id != null && p.kind === 'host').map((p) => String(p.id));         // a host kind's painter finds the page's side by its panel's id (a tile shows another visual: the ids differ)
    hostIds.forEach((id) => { V.hostOf[id] = hostEntry; });
    const fill = (into) => { Object.keys(into).forEach((k) => { delete into[k]; }); Object.keys(res.viewFields || {}).forEach((c) => { into[res.viewFields[c]] = c; }); return into; };      // the field of the view's rows -> the answer's column name (viewFields: column -> field)
    const was = host.__sutra;
    if (ctx.update && was && was.box.parentNode === host) {                  // a live redraw: the painted view takes the new answer in place (a chart is updated, not torn down, so a click that began on a mark still lands on it)
      fill(was.names);
      was.cell.places = res.viewPlaces || null;
      was.handle.update(res.view);
      return was.api;
    }
    B.clear(host);
    const box = B.h('div', { class: 'bi-sutra', 'data-sutra': spec.id });
    host.appendChild(box);
    const cell = { places: res.viewPlaces || null };          // a world map that filters: the server's ISO alpha-3 to raw location value, of the answer drawn last
    const names = fill({});                // the visual's own head already carries the title: a second one inside the card pushed a metric's figure out of its box (the blank card)
    const linked = ctx.linked && panels.some((p) => p && p.interact) ? ctx.linked : null;       // a panel with `interact`: the linked brush owns its marks
    if (ctx.owned) { ctx.owned(spec.id, names, !!linked); }
    const handle = E.paint(box, res.view, { complete: true, header: 'none', controls: false, shadow: false, validate: 'off', density: 'compact', linked: linked || undefined, host: { run: hostRun(ctx, spec, names) } });
    const brushed = () => !!linked && !!box.querySelector('.dl-brush') && !panels.some((p) => p && p.kind === 'map');          // the linked brush owns the marks once it has laid its overlay on the chart; a chart it cannot overlay (a canvas the brush part does not know) keeps the page's own mark and brush handlers
    handle.on('point', (ev) => { const d = ev && ev.detail ? ev.detail : ev; if (!brushed() && ctx.onMark && d && d.panel === String(spec.id)) { const v = pick(cell.places, d.value); if (v !== undefined) { ctx.onMark({ visual: spec.id, field: names[d.field] || d.field, value: v, label: d.label }); } } });
    handle.on('select', (ev) => { const d = ev && ev.detail ? ev.detail : ev; if (!brushed() && ctx.onBrush && d && d.panel === String(spec.id)) { ctx.onBrush({ visual: spec.id, field: names[d.field] || d.field, values: d.values, range: d.range === true }); } });
    const api = { dispose() { host.__sutra = null; hostIds.forEach((id) => { if (V.hostOf[id] === hostEntry) { delete V.hostOf[id]; } }); if (ctx.owned) { ctx.owned(spec.id, null, false); } if (ctx.quiet) { ctx.quiet(() => handle.dispose()); } else { handle.dispose(); } }, resize() { if (typeof handle.resize === 'function') { handle.resize(); } } };       // the page's resize (a phone turned, a frame re-laid) reaches the painted view; the views painter observes its own root and its charts their elements
    host.__sutra = { box, handle, names, cell, api };
    return api;
  };

  const draw = V.draw;
  V.draw = function (host, spec, ctx, res) {
    if (!res && spec.viewError) { return said(host, spec, 'The view of "' + spec.id + '" could not be made: ' + spec.viewError); }
    if (!res && spec.paintedBy === 'sutra' && spec.view) { return V.sutra(host, spec, ctx, { view: spec.view, viewFields: {}, paintedBy: 'sutra' }); }          // a visual that asks no question (a text, an image, a button, a tile, an entity view): the report's answer carried its view
    const by = res ? res.paintedBy : spec.paintedBy;                          // a visual with no answer is named by the report's answer (a static visual still old-painted: old:DECOMPOSITION)
    if (by === 'sutra') { return V.sutra(host, spec, ctx, res); }
    if (typeof by === 'string' && by.indexOf('old:') === 0) { return draw(host, spec, ctx, res); }
    return said(host, spec, 'The answer for "' + spec.id + '" does not say who paints it (paintedBy: ' + String(by) + ').');
  };

  /** A visual of a host kind that has its own question (a python visual's run, a tile's asked visual): the page hands the answer it holds, the kind's painter draws from it. */
  V.drawHost = function (host, spec, ctx, answer, draw) {
    if (spec.viewError) { return said(host, spec, 'The view of "' + spec.id + '" could not be made: ' + spec.viewError); }
    if (spec.paintedBy !== 'sutra' || !spec.view) { return said(host, spec, 'The report does not say that the Sutra painter draws "' + spec.id + '" (paintedBy: ' + String(spec.paintedBy) + ').'); }
    return V.sutra(host, spec, ctx, { view: spec.view, viewFields: {}, paintedBy: 'sutra', hostRes: answer, hostDraw: draw || null });
  };
}());
