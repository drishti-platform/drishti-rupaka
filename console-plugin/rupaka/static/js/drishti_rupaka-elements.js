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
/* The one report visual of Drishti Elements that the page still hands its source to: the decomposition tree of drishti-tree (the sunburst, the icicle and the calendar are
   drawn by the Sutra painter). This file draws nothing itself. */
(function () {
  'use strict';
  const B = window.Drishti.bi;
  const V = (B.visuals = B.visuals || {});
  const E = () => window.Drishti.elements;

  const none = { dispose() {}, resize() {} };
  /** The decomposition tree: the visual's `format` names a pivot source; every figure is the pivot engine's, per node. */
  V.decomposition = function (host, spec, ctx) {
    const f = spec.format || {};
    if (!f.source || !f.measure || !(f.splits || []).length) {
      B.clear(host).appendChild(B.h('p', { class: 'bi-vis-empty', role: 'status', text: 'Choose a pivot source, a measure and the splits in Format.' }));
      return none;
    }
    B.clear(host);
    const box = B.h('div', { class: 'bi-decomp' });
    host.appendChild(box);
    const d = new (E().tree.Decomposition)(box, {
      title: spec.title || f.measure,
      splits: f.splits.map((s) => ({ field: s, label: B.label(s) })),
      load: (r) => B.api('POST', '/pivot/decompose', Object.assign({ source: f.source, measure: f.measure, options: f.options || {} }, r)),
    });
    return { dispose() { d.dispose(); }, resize() { d.resize(); } };
  };
}());
