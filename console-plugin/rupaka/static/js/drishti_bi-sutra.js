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
   Linked: the page hands the views painter its linked painter (drishti_bi-linked.js, ctx.linked); a chart panel the server wrote `interact` into then gives and takes brushes through it, so the
   painter's own click on such a mark is not also the report's selection (the brush owns it). */
(function () {
  'use strict';
  const B = window.drishtiBi;
  const V = (B.visuals = B.visuals || {});
  const views = () => window.Drishti && window.Drishti.elements && window.Drishti.elements.views_core;

  /** The error of a visual that cannot be painted, in words, in the visual's own frame. */
  function said(host, spec, words) {
    B.clear(host).appendChild(B.h('div', { class: 'bi-error bi-sutra-error', role: 'alert', 'data-sutra': spec.id, text: words }));
    return { dispose() {}, resize() {} };
  }

  /** Whether the answer says the Sutra painter draws the visual. */
  V.sutraDrawn = (res) => !!(res && res.paintedBy === 'sutra');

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
    panels.forEach((p) => { if (p) { p.title = ''; } });
    const fill = (into) => { Object.keys(into).forEach((k) => { delete into[k]; }); Object.keys(res.viewFields || {}).forEach((c) => { into[res.viewFields[c]] = c; }); return into; };      // the field of the view's rows -> the answer's column name (viewFields: column -> field)
    const was = host.__sutra;
    if (ctx.update && was && was.box.parentNode === host) {                  // a live redraw: the painted view takes the new answer in place (a chart is updated, not torn down, so a click that began on a mark still lands on it)
      fill(was.names);
      was.handle.update(res.view);
      return was.api;
    }
    B.clear(host);
    const box = B.h('div', { class: 'bi-sutra', 'data-sutra': spec.id });
    host.appendChild(box);
    const names = fill({});                // the visual's own head already carries the title: a second one inside the card pushed a metric's figure out of its box (the blank card)
    const linked = ctx.linked && panels.some((p) => p && p.interact) ? ctx.linked : null;       // a panel with `interact`: the linked brush owns its marks
    if (ctx.owned) { ctx.owned(spec.id, names, !!linked); }
    const handle = E.paint(box, res.view, { complete: true, header: 'none', controls: false, shadow: false, validate: 'off', density: 'compact', linked: linked || undefined });
    const brushed = () => !!linked && !!box.querySelector('.dl-brush');          // the linked brush owns the marks once it has laid its overlay on the chart; a chart it cannot overlay (a canvas the brush part does not know) keeps the page's own mark and brush handlers
    handle.on('point', (ev) => { const d = ev && ev.detail ? ev.detail : ev; if (!brushed() && ctx.onMark && d && d.panel === String(spec.id)) { ctx.onMark({ visual: spec.id, field: names[d.field] || d.field, value: d.value, label: d.label }); } });
    handle.on('select', (ev) => { const d = ev && ev.detail ? ev.detail : ev; if (!brushed() && ctx.onBrush && d && d.panel === String(spec.id)) { ctx.onBrush({ visual: spec.id, field: names[d.field] || d.field, values: d.values, range: d.range === true }); } });
    const api = { dispose() { host.__sutra = null; if (ctx.owned) { ctx.owned(spec.id, null, false); } if (ctx.quiet) { ctx.quiet(() => handle.dispose()); } else { handle.dispose(); } }, resize() {} };
    host.__sutra = { box, handle, names, api };
    return api;
  };

  const draw = V.draw;
  const NO_ANSWER = ['image', 'button'];       // OldPainter types the page draws from the visual itself: the server asks no question for them, so there is no answer to name a painter
  V.draw = function (host, spec, ctx, res) {
    if (!res && spec.paintedBy === 'sutra' && spec.view) { return V.sutra(host, spec, ctx, { view: spec.view, viewFields: {}, paintedBy: 'sutra' }); }          // a static visual (a text) asks no question: the report's answer carried its view
    const by = res && res.paintedBy;
    if (by == null && NO_ANSWER.indexOf(spec.type) >= 0) { return draw(host, spec, ctx, res); }
    if (by === 'sutra') { return V.sutra(host, spec, ctx, res); }
    if (typeof by === 'string' && by.indexOf('old:') === 0) { return draw(host, spec, ctx, res); }
    return said(host, spec, 'The answer for "' + spec.id + '" does not say who paints it (paintedBy: ' + String(by) + ').');
  };
}());
