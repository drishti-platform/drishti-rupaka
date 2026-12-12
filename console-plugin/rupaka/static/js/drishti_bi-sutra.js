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
   BRIDGE: the chart types the ViewModel has no kind for travel as the host kind `rupaka.report` (META-INF/drishti/host-kinds.yaml), registered below over the public
   report part (the page's own chart code); it is Rūpaka's, not a published Elements kind, its list shrinks with OldPainter and it is deleted with the old painter. */
(function () {
  'use strict';
  const B = window.drishtiBi;
  const V = (B.visuals = B.visuals || {});
  const views = () => window.Drishti && window.Drishti.elements && window.Drishti.elements.views_core;
  const pages = {};                           // visual id -> the page's context of the visual being painted (the bridge draws with the page's formats and palette)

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
    B.clear(host);
    const box = B.h('div', { class: 'bi-sutra', 'data-sutra': spec.id });
    host.appendChild(box);
    pages[String(spec.id)] = ctx;
    const names = {};                           // the field of the view's rows -> the answer's column name (viewFields: column -> field)
    Object.keys(res.viewFields || {}).forEach((c) => { names[res.viewFields[c]] = c; });
    const handle = E.paint(box, res.view, { complete: true, header: 'none', controls: false, shadow: false, validate: 'off', density: 'compact' });
    handle.on('point', (d) => { if (ctx.onMark && d && d.panel === String(spec.id)) { ctx.onMark({ visual: spec.id, field: names[d.field] || d.field, value: d.value, label: d.label }); } });
    handle.on('select', (d) => { if (ctx.onBrush && d && d.panel === String(spec.id)) { ctx.onBrush({ visual: spec.id, field: names[d.field] || d.field, values: d.values, range: d.range === true }); } });
    return { dispose() { delete pages[String(spec.id)]; handle.dispose(); }, resize() {} };
  };

  /** The bridge kind rupaka.report: the report's own chart code over the answer the panel holds, with the page's context. */
  function bridge(body, panel) {
    const o = (panel.options || (panel.data && panel.data.options) || {}), spec = o.visual || {}, ctx = pages[String(spec.id)];
    if (!ctx || !o.answer) { return said(body, spec, 'The report visual "' + spec.id + '" has no page to draw on.'); }
    const drawn = V.drawChartOrCard(body, spec, ctx, o.answer);
    return { update() {}, dispose() { if (drawn && drawn.dispose) { drawn.dispose(); } } };
  }
  const E0 = views();
  if (E0 && typeof E0.registerKind === 'function') { E0.registerKind('rupaka.report', { paint: bridge }); }

  const draw = V.draw;
  const NO_ANSWER = ['text', 'image', 'button'];       // OldPainter types the page draws from the visual itself: the server asks no question for them, so there is no answer to name a painter
  V.draw = function (host, spec, ctx, res) {
    const by = res && res.paintedBy;
    if (by == null && NO_ANSWER.indexOf(spec.type) >= 0) { return draw(host, spec, ctx, res); }
    if (by === 'sutra') { return V.sutra(host, spec, ctx, res); }
    if (typeof by === 'string' && by.indexOf('old:') === 0) { return draw(host, spec, ctx, res); }
    return said(host, spec, 'The answer for "' + spec.id + '" does not say who paints it (paintedBy: ' + String(by) + ').');
  };
}());
