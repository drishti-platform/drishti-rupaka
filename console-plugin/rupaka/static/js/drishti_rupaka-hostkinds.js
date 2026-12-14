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
/* The painters of the module's host kinds (META-INF/drishti/host-kinds.yaml), registered with Drishti Elements' views library (registerKind) so that the report page's Sutra painter
   draws a python, Vega-Lite, entity-view, tile or image visual as one host panel of its ViewModel (the server's view: SutraViews.hostView). A host kind's painter draws what the kind is
   from the visual, the context and the answer the page already holds (V.hostOf[visual id], set by drishti_rupaka-sutra.js while the view is painted): the Python run's result, the
   Vega-Lite rows, the selected key of an entity view, the tile's own asked visual. Nothing is asked or computed here; each draws with the function the page has always used for it. */
(function () {
  'use strict';
  const B = window.Drishti.bi;
  const V = (B.visuals = B.visuals || {});
  let registered = null;

  /** A host kind's painter over one draw function: `draw(body, spec, ctx, answer, entry)` answers a handle with dispose() or nothing. A redraw (update) draws again from the page's newest entry. */
  function painter(name, draw) {
    return {
      paint(body, panel) {
        const id = String(panel.id);
        let handle = null, held = null;
        const run = () => {
          const now = V.hostOf && V.hostOf[id];
          if (now && (now.draw || name !== 'rupaka.tile')) { held = now; }           // a tile draws another visual inside itself, which may take the same id: the tile keeps its own entry
          const entry = held;
          if (handle && handle.dispose) { handle.dispose(); }
          handle = null;
          if (!entry) {
            body.textContent = 'The page has nothing to draw "' + id + '" (' + name + ') from.';
            return;
          }
          handle = draw(body, entry.spec, entry.ctx, entry.res, entry) || null;
        };
        run();
        return { update() { run(); }, dispose() { if (handle && handle.dispose) { handle.dispose(); } handle = null; } };
      }
    };
  }

  const KINDS = {
    'rupaka.python': (body, spec, ctx, res) => (B.python ? B.python.draw(body, spec, ctx, res) : (body.textContent = 'The Python visual script did not load.', null)),
    'rupaka.vega-lite': (body, spec, ctx, res) => V.vegaLiteVisual(body, spec, ctx, res),
    'rupaka.entity-view': (body, spec, ctx) => V.entityView(body, spec, ctx),
    'rupaka.decomposition': (body, spec, ctx) => V.decomposition(body, spec, ctx),
    'rupaka.image': (body, spec, ctx) => V.staticVisual(body, spec, ctx),
    'rupaka.tile': (body, spec, ctx, res, entry) => (typeof entry.draw === 'function' ? entry.draw(body) : (body.textContent = 'The board draws this tile.', null))
  };

  /** Registers the host kinds with the views library `E` (once). */
  V.registerHostKinds = function (E) {
    if (registered === E || !E || typeof E.registerKind !== 'function') { return; }
    Object.keys(KINDS).forEach((name) => E.registerKind(name, painter(name, KINDS[name])));
    registered = E;
  };
}());
