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
/* The designer's Add data (i10b u1; docs/guides/DATA_GUIDE.md "Declared tables"): a drop or click on the Fields pane's Add data opens the console's ONE Add data drawer
   (drishti_adddata.js: root and file, types, name, result), and the table it makes appears in the Fields pane at once (as an added dataset, dataset:personal:<name>).
   Under it, "My data" lists the person's declared tables, each with a button that adds it to the pane. The server's endpoints are the only ones called. */
(function () {
  'use strict';
  const B = window.drishtiBi;
  const D = B && B.design;
  if (!D) { return; }
  const W = window, h = B.h;
  D.modules.push(function () {
    const btn = D.q('[data-add-data]'), list = D.q('[data-mydata]'), head = D.q('[data-mydata-h]');
    if (!btn || !list) { return; }
    const admin = btn.getAttribute('data-admin') === 'yes';
    const refOf = (t) => 'dataset:' + (t.scope === 'shared' ? '' : 'personal:') + t.name;
    const url = (p) => (typeof W.drishti_url === 'function' ? W.drishti_url(p) : p);
    let tables = [];

    const inPane = (t) => D.extraEntries().some((e) => e.ref === refOf(t) || e.id === refOf(t));
    function draw() {
      B.clear(list);
      list.hidden = head.hidden = !tables.length;
      tables.forEach((t) => {
        const added = inPane(t);
        const b = h('button', { type: 'button', class: 'btn-pill btn-ghost bi-small', 'data-add-table': t.name, 'aria-label': (added ? t.name + ' is in the Fields pane' : 'Add ' + t.name + ' to the Fields pane') }, added ? 'In the pane' : 'Add');
        b.disabled = added;
        b.addEventListener('click', () => use(t));
        list.appendChild(h('li', {}, h('span', { class: 'bi-badge', text: t.scope === 'shared' ? 'shared' : 'personal' }), h('span', { text: ' ' + t.name }), ' ', b));
      });
    }
    function load() {
      return W.fetch(url('/data/mine/api/tables'), { credentials: 'same-origin', headers: { Accept: 'application/json' } })
        .then((r) => (r.ok ? r.json() : { tables: [] })).then((r) => { tables = r.tables || []; draw(); }).catch(() => { tables = []; draw(); });
    }
    function use(t) {
      return D.addDataset(refOf(t)).then(draw);
    }
    function open(fileName) {
      if (!(W.Drishti && W.Drishti.addData)) { D.say('The Add data drawer did not load.', true); return; }
      W.Drishti.addData.open({ admin, fileName: fileName || '', onDone: (entry) => { load().then(() => use(entry)); } });
    }
    btn.addEventListener('click', () => open(''));
    const hasFile = (e) => e.dataTransfer && Array.prototype.indexOf.call(e.dataTransfer.types || [], 'Files') >= 0;
    const pane = btn.closest('.bi-pane-fields') || btn;
    pane.addEventListener('dragover', (e) => { if (hasFile(e)) { e.preventDefault(); btn.classList.add('over'); } });
    pane.addEventListener('dragleave', () => btn.classList.remove('over'));
    pane.addEventListener('drop', (e) => {
      btn.classList.remove('over');
      const f = e.dataTransfer && e.dataTransfer.files && e.dataTransfer.files[0];
      if (f) { e.preventDefault(); e.stopPropagation(); open(f.name); }                  // handled here, once: no page-wide drop handler opens it again
    });
    D.on && D.on('model', (what) => { if (what === 'datasets') { draw(); } });
    load();
  });
})();
