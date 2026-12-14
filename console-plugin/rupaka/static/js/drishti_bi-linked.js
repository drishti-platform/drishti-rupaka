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
/* The report page's linked and live frame (i10b painter P5, the page host). One drishti-linked coordinator, page clock and linked painter serve every visual of the page the Sutra
   painter draws: each visual is a ViewModel panel the server wrote `interact` into, the views painter hands it to the linked painter (marks as pills, the badge while it is asked again,
   the brush of a chart), and the coordinator holds the page's brushes.
   One owner of the choice: the report's own state (state.selections) is what the server is asked under, so a brush a reader drags on a panel (a context of the coordinator) is turned into
   that state here (`fromBrush`), and a mark clicked or a selection cleared on the page is written into the coordinator (`mirror`); both are the same list, never two. A visual
   the old painter draws is not a panel of the coordinator: its selections stay the report's alone. The coordinator asks each listening panel through `answer`, which is the page's
   own question of the visual (deduplicated: a question already out under the same state is waited for, not asked twice) and answers the marks of the server's answer. The page clock follows
   the business date the reader chose, so the pills say "as of" and a panel that keeps no history says so. Nothing is added up here; the server's figures are the only figures. */
(function () {
  'use strict';
  const B = window.Drishti.bi;
  const lib = () => window.Drishti && window.Drishti.elements && window.Drishti.elements.linked;

  /** The marks of the server's answer, as the coordinator's marks read them: what the answer itself says (masked, cut, as-of date), never a guess from its rows. */
  function marksOf(res, asOf) {
    const m = (res && res.meta) || {}, out = { marks: {}, count: res && typeof res.rowCount === 'number' ? res.rowCount : undefined, historical: !!asOf && asOf !== 'live' };
    if (res && res.truncated) { out.marks.partial = true; out.marks.cut = 'only the first ' + res.rowCount + ' of ' + (res.totalMore ? 'more than ' : '') + (res.total || res.rowCount) + ' rows are shown'; }
    if (m.dataAsOf && m.dataAsOf.asOf) { out.marks.asOf = String(m.dataAsOf.asOf).slice(0, 10); }
    if (res && res.marks && typeof res.marks === 'object') { Object.assign(out.marks, res.marks); }         // the server's own (partial, thinned, staleSince ...) when it sends them
    if (res && res.stale) { out.stale = true; }
    return out;
  }

  /**
   * The page's linked frame, or null when drishti-linked is not on the page (the views then draw unlinked, as ever).
   * @param {{ask: function(string): ?Promise<Object>, owns: function(string): boolean, select: function(Array<Object>): void, announce: ?function(string): void, names: function(string): Object}} o
   *   ask(id): the page's question of a visual, answers the answer (res); owns(id): whether the visual is a panel of the coordinator; select(list): the selections the brushes now hold
   *   (replacing every selection of an owned visual); names(id): the answer's column name of each field of the visual's view (viewFields, inverted)
   */
  B.linkedHost = function (o) {
    const L = lib();
    if (!L) { return null; }
    const clock = new L.PageClock(), frame = new L.PageFrame();
    const co = new L.LinkCoordinator({ frame, clock, debounce: 30 });
    const mirrored = { on: false };
    const painter = L.linkedPainter({
      coordinator: co, strip: false, announce: o.announce || null, live: () => clock.set('live'),
      ask: (panel) => async () => { const res = await o.ask(String(panel.id)); return marksOf(res, clock.historical ? clock.value : null); }
    });

    /** the coordinator's contexts, as the report's selections: a pick of a field is its values, a range its two ends */
    function selectionsOf() {
      const out = [], ctx = co.contexts();
      Object.keys(ctx).forEach((id) => {
        const c = ctx[id], names = o.names(id) || {};
        if (c.kind === 'filter' && c.tree && c.tree.op === 'in' && typeof c.tree.field === 'string') { out.push({ visual: id, field: names[c.tree.field] || c.tree.field, values: c.tree.value.slice(), range: false }); }
        if (c.kind === 'range') { out.push({ visual: id, field: names[c.field] || c.field, values: [c.from, c.to], range: true, label: (c.from === null ? '' : c.from) + ' to ' + (c.to === null ? '' : c.to) }); }
      });
      return out;
    }
    const off = co.onChange((info) => { if (!mirrored.on) { o.select(selectionsOf(), info); } });

    return {
      coordinator: co, clock, painter,
      /** the report's selections (mirrored): every owned visual's selection is the coordinator's context of it, and an owned visual with none is cleared */
      mirror(selections) {
        mirrored.on = true;
        try {
          const want = {};
          (selections || []).forEach((s) => { if (o.owns(s.visual)) { want[s.visual] = s; } });
          Object.keys(co.contexts()).forEach((id) => { if (!want[id]) { co.clear(id, true); } });
          const fields = (id) => { const names = o.names(id) || {}, inv = {}; Object.keys(names).forEach((f) => { inv[names[f]] = f; }); return inv; };
          Object.keys(want).forEach((id) => {
            const s = want[id], f = fields(id)[s.field] || s.field;
            const ctx = s.range ? L.rangeContext(f, s.values[0], s.values[1]) : L.pickContext([f], s.values.map((v) => [v]));
            if (JSON.stringify(co.contexts()[id]) !== JSON.stringify(ctx)) { co.publish(id, ctx); }          // only a change: a redraw of the page's visuals writes nothing again
          });
        } finally { mirrored.on = false; }
      },
      /** the business date the reader chose (YYYY-MM-DD), or null for live: the page clock follows it */
      asOf(day) { clock.set(day ? { date: String(day).slice(0, 10) } : 'live'); },
      /** the marks of an answer the page drew (a live push, a first draw): drawn as pills though the coordinator did not ask */
      marks(id, res) { co._setMarks(id, marksOf(res, clock.historical ? clock.value : null)); },
      /** runs `fn` without hearing the coordinator (a panel leaving the page clears its brush: that is not the reader's choice) */
      quiet(fn) { const was = mirrored.on; mirrored.on = true; try { fn(); } finally { mirrored.on = was; } },
      dispose() { off(); painter.dispose(); }
    };
  };
})();
