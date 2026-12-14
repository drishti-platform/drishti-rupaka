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
/* Tooltip pages, drill-through and bookmarks of a report, drawn by Drishti Elements (E5-3; Rachana 1.6 keys `tooltip`, `drill-to`, `drill-target`, `bookmarks`, effect
   `apply-bookmark`; no new key). A tap or Enter on a mark of a visual that names a tooltip page opens ONE card (Elements' markCard): a bottom sheet on a phone, a card
   anchored to the mark on a wide screen. Its panels are the tooltip page's visuals, each asked of the server under the page's state with the mark's value carried as a
   filter (the same `carry` a drill-through uses) and answered as the ViewModel of the Sutra painter, as the person looking; this file formats and adds nothing up. The card's
   buttons: Drill through (when the visual has a drill-through page; the host effect analytic.goto-page, the page opened carrying the mark's field) and Close. There is no
   Filter page button: choosing the mark already filters the page (the panel's `interacts`). The bookmarks are ONE star menu (Elements' starMenu) in the report's header; an
   applied bookmark is the host effect analytic.apply-bookmark. Hovering alone opens nothing. */
(function () {
  'use strict';
  const B = window.Drishti.bi;
  const views = () => window.Drishti && window.Drishti.elements && window.Drishti.elements.views_core;   // drishti-views-core's own global (docs/api/drishti-views-core.md), as drishti_rupaka-sutra.js reads it; the page loads the libraries one by one, never the views bundle

  /**
   * @param o { reportId, page(id) (the report's page), stateFor(spec) (the state a visual is asked under), drill(pageId, field, value) (opens the drill-through page),
   *            apply(name) (applies a bookmark), yaml() (draft YAML in the designer, else null) }
   */
  B.tooltips = function (o) {
    let host = null, box = null;
    const cache = new Map();
    let lastPoint = null;
    document.addEventListener('pointerdown', (e) => { lastPoint = { x: e.clientX, y: e.clientY, at: Date.now() }; }, true);

    /** The one view handle that hosts the card and the star (no panels of its own): made when first needed. */
    function handle() {
      if (host) { return host; }
      const E = views();
      if (!E || typeof E.paint !== 'function') { return null; }
      box = B.h('div', { class: 'bi-tip-host', 'data-tip-host': '' });
      document.body.appendChild(box);
      host = E.paint(box, { contract: '1.7', panels: [] }, { complete: true, header: 'none', controls: false, shadow: false, validate: 'off',
        host: { run: (e) => { const w = e.with || {}; if (e.action === 'analytic.goto-page' && o.drill) { o.drill(w.page, w.field, w.value); } else if (e.action === 'analytic.apply-bookmark' && o.apply) { o.apply(w.name); } } } });
      return host;
    }

    /** The panels of the tooltip page for one mark: each visual asked of the server, its ViewModel panel as the answer carries it. */
    function ask(src, mark, tip) {
      const yaml = o.yaml ? o.yaml() : null;
      return Promise.all(tip.visuals.filter((v) => ['text', 'image', 'button'].indexOf(v.type) < 0).map((v) => {
        const st = Object.assign({}, o.stateFor(src));
        st.selections = [];
        st.carry = (st.carry || []).concat([{ field: mark.field, values: [mark.value] }]);
        delete st.rows;
        delete st.drill;
        const ck = src.id + '|' + String(mark.value) + '|' + v.id + '|' + JSON.stringify(st);
        const asked = cache.get(ck) || B.enqueue(() => B.api('POST', '/reports/' + B.id2path(o.reportId) + '/query', Object.assign({ page: tip.id, visual: v.id, state: st }, yaml ? { yaml } : {})));
        cache.set(ck, asked);
        return asked.then((res) => {
          const p = res && res.paintedBy === 'sutra' && res.view && Array.isArray(res.view.panels) ? res.view.panels[0] : null;
          if (!p) { throw new Error('The tooltip page "' + tip.id + '" has a visual "' + v.id + '" the Sutra painter does not draw.'); }
          return Object.assign({}, p, { id: 'tip-' + tip.id + '-' + v.id });
        }, (e) => { cache.delete(ck); throw e; });
      })).then((panels) => ({ panels }));
    }

    return {
      /** A mark was chosen (a tap, or Enter): the visual's tooltip page opens as a card, anchored to where the mark was tapped. */
      open(spec, mark, anchor) {
        const tip = spec.tooltip ? o.page(spec.tooltip) : null, hd = handle();
        if (!tip || !tip.tooltip || !hd) { return Promise.resolve(null); }
        const at = anchor || (lastPoint && Date.now() - lastPoint.at < 800 ? { x: lastPoint.x, y: lastPoint.y, width: 0, height: 0 } : document.activeElement);
        const dt = spec.drillthrough || null;
        return hd.markCard({ id: tip.id, title: tip.title, mark: { field: mark.field, value: mark.value, label: B.label(mark.field) + ': ' + (mark.label == null ? String(mark.value) : mark.label) }, anchor: at,
          drill: dt && dt.page ? { page: dt.page, field: dt.field || mark.field } : null, ask: () => ask(spec, mark, tip) });
      },
      /** The report's star: one button, one menu of its bookmarks (applied by the host effect). */
      star(button, list, current) {
        const hd = handle();
        if (!hd) { return false; }
        button.addEventListener('click', () => hd.starMenu(button, { list: list.map((x) => ({ name: x.name })), current: current ? current() : null }));
        return true;
      },
      close() { if (host && host.openCard) { host.openCard.close('close'); } }
    };
  };
})();
