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
(function (g) { g.Drishti = g.Drishti || {}; })(typeof window !== 'undefined' ? window : globalThis); /* one namespace for everything the console puts on window (tools/dev/asset_prefix.py) */
/* The report page's Sutra painter (i10b painter fold): a visual whose answer carries `view` (the ViewModel panel the server built from the same answer, SutraViews) is
   drawn by Drishti Elements' views painter, not by this page's own chart code. The panel is a host panel of kind `report` holding the server's answer unchanged, so every
   figure is the server's and nothing is added here; a click on a mark or a brush is handed back to the page as the report's selection (onMark, onBrush), exactly as the
   old painter did. A visual with no `view`, or a page where the views painter did not load, is drawn as before. The old painter files stay until the builder is retired. */
(function () {
  'use strict';
  const B = window.drishtiBi;
  const V = (B.visuals = B.visuals || {});
  const views = () => window.Drishti && window.Drishti.elements && window.Drishti.elements.views;

  /** Whether a visual's answer is drawn by the Sutra painter on this page. */
  V.sutraDrawn = (res) => !!(res && res.view && views() && typeof views().paint === 'function');

  /**
   * Paints the answer's view panel into the host; returns {dispose, resize} like every renderer of the page.
   * @param {HTMLElement} host the frame's body
   * @param {Object} spec the visual
   * @param {Object} ctx the page's context (onMark, onBrush, selected, update)
   * @param {Object} res the answer, with `view`
   */
  V.sutra = function (host, spec, ctx, res) {
    B.clear(host);
    const box = B.h('div', { class: 'bi-sutra', 'data-sutra': spec.id });
    host.appendChild(box);
    const vm = { panels: [res.view] };
    const handle = views().paint(box, vm, { complete: true, header: 'none', controls: false, shadow: false, validate: 'off', density: 'compact' });
    handle.on('point', (d) => { if (ctx.onMark && d && d.panel === String(spec.id)) { ctx.onMark({ visual: spec.id, field: d.field, value: d.value, label: d.label }); } });
    handle.on('select', (d) => { if (ctx.onBrush && d && d.panel === String(spec.id)) { ctx.onBrush({ visual: spec.id, field: d.field, values: d.values, range: d.range === true }); } });
    return { dispose() { handle.dispose(); }, resize() {} };
  };

  const draw = V.draw;
  V.draw = function (host, spec, ctx, res) { return V.sutraDrawn(res) ? V.sutra(host, spec, ctx, res) : draw(host, spec, ctx, res); };
}());
