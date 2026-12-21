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
/* The StudioHost (port 1) of Rūpaka for Rachana Studio's canvas (Drishti.rachanaStudio.startStudio(root, host)). It holds no logic of the data: the server computes. It speaks
   - the item API for open and save: GET /bi/api/items/{id} (the body and its etag), PUT /bi/api/items/{id} with `baseEtag` (the version token: a stale one is the server's own
     refusal in words) and POST /bi/api/workspaces/{ws}/items for a NEW item;
   - GET /bi/api/studio/libraries (the fragment libraries offered to the person: the catalogue), /studio/visuals and /studio/format-schemas (the Properties' picker and Format pane);
   - POST /bi/api/studio/open (an item's body for the canvas: a Sutra as the same bytes, an old report converted by the report migrator in block style: a LOAD, never a write),
     /studio/check (the server's compiler on the posted text) and /studio/preview (the posted draft text, never stored, answered as the published path answers: a ViewModel with its marks);
   - GET /bi/model-api/fields?ref= for the Fields pane (the model as the person sees it: masked fields marked, personal tables marked);
   - Drishti.addData (the console's one Add data drawer) for addData().
   A converted report is written only when the person saves, as a NEW item in the same workspace; the old item is never converted in place. Save is bytes in = bytes out. */
(function (g) {
  'use strict';
  g.Drishti = g.Drishti || {};
  var PORT = 1;
  function url(p) { return typeof g.drishti_url === 'function' ? g.drishti_url(p) : p; }
  /** The model a Sutra text names (`model: trades` or `model: trading-risk@1`), or ''. */
  function modelOf(text) { var m = /^model:[ \t]*(\S+)[ \t]*(?:#.*)?$/m.exec(text || ''); return m ? m[1].replace(/^["']|["']$/g, '') : ''; }
  function call(method, path, body, signal) {
    var opt = { method: method, headers: { Accept: 'application/json' }, credentials: 'same-origin', signal: signal };
    if (body !== undefined) { opt.headers['Content-Type'] = 'application/json'; opt.body = JSON.stringify(body); }
    return fetch(url(path), opt).then(function (r) {
      return r.json().catch(function () { return {}; }).then(function (d) {
        if (!r.ok) { var e = new Error((d.code ? d.code + ' ' : '') + (d.detail || d.message || r.statusText)); e.status = r.status; e.code = d.code; throw e; }
        return d;
      });
    });
  }
  /** SHA-256 of the UTF-8 text, lower-case hex (the passage route's textDigest). */
  function sha256(text) {
    return g.crypto.subtle.digest('SHA-256', new TextEncoder().encode(text)).then(function (b) {
      return Array.prototype.map.call(new Uint8Array(b), function (x) { return ('0' + x.toString(16)).slice(-2); }).join('');
    });
  }
  var api = function (m, p, b, s) { return call(m, '/bi/api' + p, b, s); };
  var itemPath = function (id) { return '/items/' + String(id).split('/').map(encodeURIComponent).join('/'); };

  /** The tables of the Fields pane from the console's fields answer: tables with their columns (masked marked, role, and what the model says of each: display name, description, folder, hidden,
      key), the model's measures as one table (with their folder, description and hidden), the hierarchies and the perspectives (`{name, title, fields?, measures?}`: the lists when the answer has them). */
  function offerOf(f) {
    function props(c) {
      var o = {};
      if (c.display) { o.label = String(c.display); }
      if (c.description) { o.description = String(c.description); }
      if (c.folder) { o.folder = String(c.folder); }
      if (c.hidden) { o.hidden = true; }
      if (c.key) { o.key = true; }
      return o;
    }
    var tables = (f.tables || []).map(function (t) {
      return { name: t.name, label: t.title || t.display || t.name, personal: !!t.personal, declared: true, columns: (t.columns || []).map(function (c) {
        return Object.assign({ name: c.name, type: c.type || 'string', masked: !!c.masked, role: c.role || (c.measure ? 'measure' : 'dimension') }, props(c));
      }) };
    });
    if ((f.measures || []).length) { tables.push({ name: 'Measures', label: 'Measures', declared: true, columns: f.measures.map(function (m) { return Object.assign({ name: m.name, type: 'decimal', masked: false, role: 'measure' }, props(m)); }) }); }
    var hs = f.hierarchies, hierarchies = Array.isArray(hs) ? hs.map(function (x) { return { name: x.name || x.id, levels: (x.levels || []).map(function (l) { return l.field || l; }) }; })
      : hs && typeof hs === 'object' ? Object.keys(hs).map(function (n) { return { name: n, levels: hs[n] }; }) : [];
    var ps = f.perspectives, perspectives = ps && typeof ps === 'object' ? Object.keys(ps).map(function (n) {
      var p = ps[n] || {}, o = { name: n, title: p.title || n };
      if (Array.isArray(p.fields) && Array.isArray(p.measures)) { o.fields = p.fields; o.measures = p.measures; }
      return o;
    }) : [];
    return { tables: tables, hierarchies: hierarchies, perspectives: perspectives };
  }
  /** A perspective whose lists the answer left out: the server says them (`fields?ref=&perspective=`), one call each; one that cannot be read narrows nothing (it has no lists). */
  function withLists(o, ref) {
    return Promise.all((o.perspectives || []).map(function (p) {
      if (p.fields && p.measures) { return null; }
      return call('GET', '/bi/model-api/fields?ref=' + encodeURIComponent(ref) + '&perspective=' + encodeURIComponent(p.name)).then(function (one) {
        p.fields = [].concat.apply([], (one.tables || []).map(function (t) { return (t.columns || []).map(function (c) { return t.name + '.' + c.name; }); }));
        p.measures = (one.measures || []).map(function (m) { return m.name; });
      }, function () { return null; });
    })).then(function () { return o; });
  }

  /** The host for one item: `make({item: <id of the report item>})`. */
  function make(o) {
    var st = { libs: null, id: o.item, workspace: null, title: '', description: '', text: '', latest: '', migrated: false, origin: null };
    var host = {
      kind: 'rupaka', port: PORT, previewDelay: 600,
      libraries: function () { return api('GET', '/studio/libraries').then(function (l) { st.libs = l; return l; }); },                   // the fragment libraries the person is offered (manifest, fragments, base goldens): the canvas's catalogue
      list: function () { return Promise.resolve({ documents: [{ path: st.id, label: st.title || st.id }] }); },
      open: function (path) {
        return api('GET', itemPath(path)).then(function (it) {
          return api('POST', '/studio/open', { body: it.body || '' }).then(function (c) {
            st.id = it.id; st.workspace = it.workspace; st.title = it.title || ''; st.description = it.description || '';
            st.text = st.latest = c.text; st.migrated = !!c.migrated; st.origin = it;
            return { path: it.id, label: it.title || '', text: c.text, version: it.etag, migrated: !!c.migrated, readOnly: !(it.can && it.can.edit) && !c.migrated, notes: c.notes || [], reviewRequired: it.workspaceReviewRequired !== false, proposed: it.status === 'proposed' };
          });
        });
      },
      offer: function () {
        var ref = modelOf(st.latest || st.text);
        if (!ref) { return Promise.resolve({ tables: [], words: 'No fields on offer: the text names no model yet (model: <name>@<major>).' }); }
        return call('GET', '/bi/model-api/fields?ref=' + encodeURIComponent(ref)).then(offerOf).then(function (o) { return withLists(o, ref); }).then(function (o) {
          if (ref.indexOf('dataset:') === 0 || ref.indexOf('table:') === 0) { return o; }                              // an implicit model has no page of its own to move a measure to
          return call('GET', '/bi/model-api/datasets').then(function (d) {                // the model's page (the old designer's Move to the model): the Build page of the model item
            var name = ref.split('@')[0], it = (d.models || []).filter(function (x) { return x.kind === 'model' && x.name === name; })[0];
            if (it) { o.modelHref = url('/build/tables?kind=model&item=' + encodeURIComponent(it.id).replace(/%3A/g, ':')); }
            return o;
          }, function () { return o; });
        }).catch(function (e) {
          return { tables: [], words: 'No fields on offer: the model ' + ref + ' could not be read (' + String((e && e.message) || e).split('\n')[0] + ').' };
        });
      },
      suggest: function (fields) { return api('POST', '/studio/suggest', { fields: fields }); },
      visuals: function () { return api('GET', '/studio/visuals'); },                       // the picker's visuals and the wells each takes (the migrator's one table)
      formatSchemas: function () { return api('GET', '/studio/format-schemas'); },             // the Format pane is generated from these (the visual families, resolved)
      check: function (text) { st.latest = text; return api('POST', '/studio/check', { sutra: text }); },
      preview: function (text, ctx, opts) { st.latest = text; return api('POST', '/studio/preview', { sutra: text }, opts && opts.signal); },
      save: function (path, text, opts) {
        var copy = !!(opts && opts.copy), mine = copy && st.origin && (st.origin.shipped || !(st.origin.can && st.origin.can.edit));     // Save a copy of a shipped or read-only item: a NEW item in the person's own workspace
        if (st.migrated || copy) {                                                      // an old report is never rewritten: the Sutra is a NEW item beside it
          return api('POST', '/workspaces/' + encodeURIComponent(mine ? 'me' : st.workspace) + '/items', { kind: 'report', title: st.title, description: st.description, body: text,
            message: 'Saved from the canvas (' + (copy ? 'a copy of ' : 'converted from ') + st.id + ')' }).then(function (n) {
            st.id = n.id; st.migrated = false; st.text = text; st.workspace = n.workspace || st.workspace; st.origin = n;
            return { saved: n.id, path: n.id, label: n.title, version: n.etag, bytes: text.length };
          });
        }
        return api('PUT', itemPath(path), { body: text, baseEtag: opts && opts.version, message: 'Saved from the canvas' }).then(function (n) { st.text = text; return { saved: n.id, version: n.etag, bytes: text.length }; });
      },
      /* The document's tests: the item API's one endpoint, with the draft text (the Sutra's own tests: run as the person, or as the role asked); answers {total, passed, failed, errors, results[]}. */
      tests: function (text, ctx, opts) {
        var path = ctx && ctx.path; if (!path) { return Promise.resolve({ total: 0, passed: 0, failed: 0, errors: 0, results: [] }); }
        return api('POST', itemPath(path) + '/tests', opts && opts.role ? { yaml: text, role: opts.role } : { yaml: text });
      },
      /* Four eyes (the old designer's flow): the item API's /propose with the person's note for the reviewer, or /publish where the workspace needs no review (open says reviewRequired). The text was saved first. */
      propose: function (path, text, note) {
        return api('GET', itemPath(path)).then(function (it) {
          var review = it.workspaceReviewRequired !== false;
          return api('POST', itemPath(path) + (review ? '/propose' : '/publish'), review ? { note: note || '' } : {}).then(function () { return { proposed: review ? true : false, published: !review }; });
        });
      },
      /* + New (the canvas's menu): a report is a NEW item on the model the open one reads (the start page asks for another), opened as a tab; the other kinds have a page of their own, named here. */
      create: function (kind, opts) {
        var pages = { board: ['A board is a report whose pages are walls of tiles: start it from the designer start.', '/bi/designer'], theme: ['A theme is designed on its own page.', '/bi/design/theme/new'],
          table: ['A table is made on the Build page.', '/build/tables?new=table'], model: ['A model is made on the Models page.', '/bi/models'] };
        if (pages[kind]) { return Promise.resolve({ words: pages[kind][0], href: url(pages[kind][1]) }); }
        if (kind !== 'report') { return Promise.resolve({ words: 'The canvas does not make a ' + kind + '.' }); }
        var ref = modelOf(st.latest || st.text), S = g.Drishti.rupakaStudioStart;
        if (!ref || !S) { return Promise.resolve({ words: 'A new report starts on a model: the start page asks which one.', href: url('/bi/studio') }); }
        var title = (opts && opts.title) || ('Report ' + new Date().toISOString().slice(0, 16).replace('T', ' '));
        var ws = st.origin && !st.origin.shipped && st.origin.can && st.origin.can.edit && st.workspace ? st.workspace : 'me';
        return api('POST', '/workspaces/' + encodeURIComponent(ws) + '/items', { kind: 'report', title: title, description: '', body: S.starter(title, ref) }).then(function (n) { return { path: n.id, label: n.title }; });
      },
      addData: function () {
        return new Promise(function (resolve) {
          var D = g.Drishti, added = [];
          if (!D.addData) { resolve({ added: [] }); return; }
          D.addData.open({ onDone: function (e) { if (e && e.name) { added.push(e.name); } }, onUse: function (e) { if (e && e.name && added.indexOf(e.name) < 0) { added.push(e.name); } } });
          var poll = setInterval(function () { if (!D.addData.element()) { clearInterval(poll); resolve({ added: added }); } }, 300);
        });
      },
      /* The strict passage pipeline (no model): op = read | compose | answer | describe; args = {passage, text?, textDigest?, name?, take?, takeIds?, answers?, confirm?, panel?}. The text and the
         model default to the draft the host holds. A person without rupaka:passage is told so in words (state "denied"), never a failed pane. */
      passage: function (op, args) {
        var a = args || {}, body = { op: op, text: a.text !== undefined ? a.text : (st.latest || st.text || '') }, ref = modelOf(body.text);
        Object.keys(a).forEach(function (k) { if (k !== 'text') { body[k] = a[k]; } });
        if (ref && !body.models) { body.models = [ref]; }
        return sha256(body.text).then(function (d) {
          if (!body.textDigest) { body.textDigest = d; }                               // the digest of the text as held: the server refuses a text that moved on
          return api('POST', '/studio/passage', body);
        }).catch(function (e) {
          if (e && e.status === 403) { return { state: 'denied', words: 'Describing a page in words needs the permission rupaka:passage; ask an administrator.' }; }
          throw e;
        });
      }
    };
    host.levels = function () { return st.libs; };
    return host;
  }

  // ---- the language level a fragment needs (one place: every insert of the canvas goes through the writer's insertFragment) ----------------------------------------------------
  var LEVEL = /^rachana:[ \t]*["']?(\d+)(?:\.(\d+))?["']?/m;
  function levelOf(text) { var m = LEVEL.exec(text || ''); return m ? [Number(m[1]), Number(m[2] || 0)] : null; }
  function above(a, b) { return a[0] > b[0] || (a[0] === b[0] && a[1] > b[1]); }
  function words(l) { return l[0] + '.' + l[1]; }
  /** The level a fragment is written at: the `rachana:` line of its file in the library the server sent (null when not found). */
  function fragmentLevel(libs, frag) {
    var lib = ((libs && libs.libraries) || []).filter(function (x) { return x.name === frag.library; })[0], files = (lib && lib.files) || {};
    var key = Object.keys(files).filter(function (k) { return new RegExp('(^|/)fragments/' + frag.name + '\\.v' + frag.major + '\\.fragment\\.yaml$').test(k); })[0];
    return key ? levelOf(files[key]) : null;
  }
  /**
   * A report's text with its language level raised to what a fragment needs: {text, from, to} when it rose, {text} when it already reads the fragment, {error} when the fragment needs a level
   * above `most` (what the server's Rachana reads). Never lowered; only the number of the `rachana:` line changes (its quotes, comment and line ending stay).
   */
  function raise(text, need, most) {
    var have = levelOf(text);
    if (!need || !have || !above(need, have)) { return { text: text }; }
    if (most && above(need, most)) { return { error: 'this fragment needs Rachana ' + words(need) + '; this server reads up to ' + words(most) + ': it was not inserted' }; }
    var m = LEVEL.exec(text), at = m.index + m[0].search(/\d/), number = m[1] + (m[2] !== undefined ? '.' + m[2] : '');
    return { text: text.slice(0, at) + words(need) + text.slice(at + number.length), from: words(have), to: words(need) };
  }
  /**
   * The canvas raises a report's level when a fragment needs more, in the same command as the insert (one undo puts both back), and says so. Called once the canvas has started
   * (`studio` is what startStudio publishes: its writer); `say` shows the words.
   */
  function followLevels(studio, host, say) {
    var writer = studio && studio.writer;
    if (!writer || typeof writer.insertFragment !== 'function' || writer.insertFragment.levels) { return; }
    var insert = writer.insertFragment;
    var wrapped = function (frag, values, tables, at) {
      var libs = host.levels(), most = libs && libs.level ? levelOf('rachana: ' + libs.level) : null, need = fragmentLevel(libs, frag), told = null;
      var change = writer.change;
      writer.change = function (label, producer, args, opts) {
        return change.call(writer, label, function (t, a) {
          var r = raise(t, need, most);
          if (r.error) { return { error: r.error }; }
          if (r.from) { told = r; }
          return producer(r.text, a);
        }, args, opts);
      };
      var out;
      try { out = insert.call(writer, frag, values, tables, at); } finally { delete writer.change; }
      if (told && out && !out.error) { say('The report now reads at language level ' + told.to + ' (it was ' + told.from + '): ' + frag.name + ' needs it.'); }
      return out;
    };
    wrapped.levels = true;
    writer.insertFragment = wrapped;
  }
  g.Drishti.rupakaStudioHost = { make: make, api: api, call: call, PORT: PORT, modelOf: modelOf, offerOf: offerOf, raise: raise, levelOf: levelOf, fragmentLevel: fragmentLevel, followLevels: followLevels };
})(typeof window !== 'undefined' ? window : globalThis);
