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
/* The canvas's start page (/bi/studio, C3 row 26): the person's report drafts (every workspace where they may add items, opened in the canvas) and a new report on a model
   (a title, a model or dataset, a workspace). The controls are Drishti Elements' (a NavList for the drafts, a Form for the new report); this file only asks the item API and the
   model API (the calls the old designer's start page made) and writes the first Sutra of a new report. Nothing here fits, joins or computes. */
(function (g) {
  'use strict';
  var H = g.Drishti && g.Drishti.rupakaStudioHost, W = ['contributor', 'member', 'admin'];
  /** A name for the Sutra: lower-case kebab, 2 to 64 characters, starting with a letter (`^[a-z][a-z0-9-]{1,63}$`). */
  function slug(title) {
    var s = String(title || '').toLowerCase().replace(/[^a-z0-9]+/g, '-').replace(/^-+|-+$/g, '');
    if (!/^[a-z]/.test(s) || s.length < 2) { s = 'report-' + s; }
    return s.replace(/-+$/, '').slice(0, 64).replace(/-+$/, '') || 'report';
  }
  /** The first Sutra of a new report on a model (a ref `name@major` or `dataset:<name>`): the analytic profile at level 1.8 (that of the library's fragments), no panel yet (compiled by the Rachana compiler in `test/start_starter.test.mjs`). */
  function starter(title, ref) {
    return 'rachana: 1.8\nsutra: ' + slug(title) + '\nversion: 1\nmodel: ' + JSON.stringify(ref) + '\npage:\n  title: ' + JSON.stringify(title) + '\npanels: []\n';
  }
  /** The models and datasets of GET /bi/model-api/datasets as choices {ref, label, group}: models first, then the person's datasets, then each pack's. */
  function choicesOf(d) {
    var out = [], add = function (group, ref, title) { out.push({ ref: ref, group: group, label: (title || ref) + ' (' + ref + ')' }); };
    (d.models || []).filter(function (m) { return m.kind !== 'compat'; }).forEach(function (m) { add('Models', m.query || (m.name + '@1'), m.title || m.name); });
    (d.items || []).forEach(function (x) { add('Your datasets', 'dataset:' + x.name, x.title || x.name); });
    (d.packs || []).filter(function (x) { return x.columns == null || x.columns > 0; }).forEach(function (x) { add('Pack ' + x.pack, 'dataset:' + x.name, x.title || x.name); });
    return out;
  }
  /** The workspaces the person may add to (not the shipped folder), personal first: [{id, name}] with `me` for the private one. */
  function writable(all) {
    return (all || []).filter(function (w) { return !w.shipped && W.indexOf(w.role) >= 0; }).sort(function (a, b) { return (b.personal ? 1 : 0) - (a.personal ? 1 : 0); })
      .map(function (w) { return { id: w.personal ? 'me' : w.id, name: w.name + (w.personal ? ' (private)' : '') }; });
  }
  /** The drafts: the report items of those workspaces, [{id, title, status, workspace}]. */
  function draftsOf(groups) {
    var out = [];
    groups.forEach(function (gr) { (gr.items || []).filter(function (i) { return i.kind === 'report'; }).forEach(function (i) { out.push({ id: i.id, title: i.title || i.id, status: i.status || '', workspace: gr.ws.name }); }); });
    return out;
  }
  var api = H && H.api;
  /** Draws the page into `el`. */
  function start(el) {
    var E = g.Drishti.elements, h = function (tag, p, kids) { return E.kernel.h(el.ownerDocument, tag, p, kids); }, base = function (p) { return typeof g.drishti_url === 'function' ? g.drishti_url(p) : p; };
    var say = h('p', { cls: 'rs-note', attrs: { role: 'status' }, data: { rs: 'start-status' } });
    var draftsHost = h('div', { data: { rs: 'start-drafts' } }), formHost = h('div', { data: { rs: 'start-new' } });
    el.append(h('header', { cls: 'rss-head' }, [h('h1', { text: 'Rachana Studio' }), h('p', { text: 'Open a draft, or start a new report on a model.' })]), say,
      h('main', { cls: 'rss-main' }, [h('section', { attrs: { 'aria-label': 'Your report drafts' } }, [h('h2', { text: 'Your report drafts' }), draftsHost]),
        h('section', { attrs: { 'aria-label': 'New report on a model' } }, [h('h2', { text: 'New report on a model' }), formHost])]));
    var open = function (id) { g.location.href = base('/bi/studio/' + String(id).split('/').map(encodeURIComponent).join('/')); };
    Promise.all([api('GET', '/workspaces'), H.call('GET', '/bi/model-api/datasets')]).then(function (r) {
      var wss = writable(r[0]), choices = choicesOf(r[1]);
      return Promise.all(wss.map(function (w) { return api('GET', '/workspaces/' + encodeURIComponent(w.id) + '/items').then(function (items) { return { ws: w, items: items }; }); })).then(function (groups) {
        var drafts = draftsOf(groups);
        if (!drafts.length) { draftsHost.append(h('p', { cls: 'rs-note', data: { rs: 'start-no-drafts' }, text: 'No report drafts yet: start a new report on a model.' })); }
        else {
          var nav = new E.inputs_core.NavList(draftsHost, { label: 'Report drafts', placeholder: 'Search drafts...', empty: 'No draft matches',
            items: drafts.map(function (d) { return { id: d.id, label: d.title, detail: d.status + ' - ' + d.workspace, group: d.workspace }; }) });
          nav.on('change', function (e) { if (e.value) { open(e.value); } });
        }
        if (!choices.length) { formHost.append(h('p', { cls: 'rs-note', data: { rs: 'start-no-models' }, text: 'There is no model or dataset you can read yet: add data first (the Datasets page).' })); return; }
        if (!wss.length) { formHost.append(h('p', { cls: 'rs-note', data: { rs: 'start-no-workspace' }, text: 'You may not add items to any workspace: ask an administrator for the bi-author power.' })); return; }
        var byLabel = {}; choices.forEach(function (c) { byLabel[c.label] = c.ref; });
        var byWs = {}; wss.forEach(function (w) { byWs[w.name] = w.id; });
        new E.inputs_forms.Form(formHost, { submitLabel: 'Start designing', resetButton: false, doneText: '',
          schema: { type: 'object', properties: { title: { type: 'string', title: 'Title', description: 'Left empty: Report with the date and time' }, model: { type: 'string', title: 'Model or dataset', enum: choices.map(function (c) { return c.label; }), widget: 'select' },
            workspace: { type: 'string', title: 'Workspace', enum: wss.map(function (w) { return w.name; }), widget: 'select' } }, required: ['model', 'workspace'] },
          value: { workspace: wss[0].name },
          onSubmit: function (v) {
            var title = String(v.title || '').trim() || ('Report ' + new Date().toISOString().slice(0, 16).replace('T', ' '));
            return api('POST', '/workspaces/' + encodeURIComponent(byWs[v.workspace]) + '/items', { kind: 'report', title: title, description: '', body: starter(title, byLabel[v.model]) }).then(function (it) { open(it.id); });
          } });
      });
    }).catch(function (e) { say.textContent = 'The start page could not load: ' + ((e && e.message) || e); });
  }
  g.Drishti.rupakaStudioStart = { slug: slug, starter: starter, choicesOf: choicesOf, writable: writable, draftsOf: draftsOf, start: start };
  var el = g.document && g.document.getElementById('studio-start');
  if (el && H) { start(el); }
})(typeof window !== 'undefined' ? window : globalThis);
