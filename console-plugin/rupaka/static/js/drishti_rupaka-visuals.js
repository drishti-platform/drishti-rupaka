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
/* Rupaka phase 3 (ARCHITECTURE.md §28 › Rūpaka: the original design and every phase as built, section 8): what is left of the page's own chart and card code after the Sutra painter
   (drishti_rupaka-sutra.js) took over: the report's table of an answer, the conditional-colour and number-format helpers the table, the format pane and the frame read, and the
   data-as-of line. Charts, cards and every other visual are drawn from the server's view by the Sutra painter. */
(function () {
  'use strict';
  const B = window.Drishti.bi;
  const V = (B.visuals = B.visuals || {});
  const R = () => window.Drishti.elements && window.Drishti.elements.chart_report;   // drishti-chart's report part (the page loads it beside the bundle)

  /** Reads a result into helpers: the index of a column by name, the rows, whether a column is masked (drishti-chart's reportTable). */
  V.table = (res) => R().reportTable(res);

  /** The colour a conditional format gives a value of a measure, or null. */
  V.conditional = function (spec, measure, value) {
    const list = (spec.format && spec.format.conditional) || [];
    for (let i = 0; i < list.length; i++) {
      const c = list[i];
      if (c.measure !== measure || typeof value !== 'number') { continue; }
      const v = Number(c.value);
      const hit = { lt: value < v, le: value <= v, gt: value > v, ge: value >= v, eq: value === v, ne: value !== v }[c.op];
      if (hit) { return c.colour || null; }
    }
    return null;
  };

  V.formatOf = (ctx, name) => (ctx.formats && ctx.formats[name]) || (ctx.index.measures[name] && ctx.index.measures[name].format) || (ctx.index.columns[name] && ctx.index.columns[name].format) || null;
  V.numFmt = (spec, ctx, name) => (spec.format && spec.format.numberFormat) || V.formatOf(ctx, name);

  /**
   * The data-as-of line of an answer (2.6.7 patch): each table reads its latest date on or before the asked one, so a fact and a dimension
   * may stand at different dates. One date: "Data as of D", with "(asked A: no later data)" when the asked date A is later. Several:
   * "Data as of: trades D1, prices D2 (asked A)". meta: the answer's meta ({dataAsOf: {asked, tables}, dates}); asked: the page's date,
   * used when the answer does not say it. Empty when nothing dated was read.
   */
  V.asOfLine = function (meta, asked) {
    const m = meta || {};
    const da = m.dataAsOf || {};
    const tables = da.tables || {};
    const ask = da.asked || asked || '';
    const days = Array.from(new Set(Object.values(tables))).sort();
    if (days.length > 1) {
      const each = Object.keys(tables).sort().map((t) => t + ' ' + tables[t]).join(', ');
      return 'Data as of: ' + each + (ask ? ' (asked ' + ask + ')' : '');
    }
    const ds = m.dates || [];
    const day = days[0] || ds[ds.length - 1];
    if (!day) { return ''; }
    return 'Data as of ' + day + (ask && ask > day ? ' (asked ' + ask + ': no later data)' : '');
  };
})();
