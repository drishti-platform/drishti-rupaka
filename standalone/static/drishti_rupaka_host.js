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
/* The page of the standalone Rupaka host (on-Drishti mode). It asks THIS host, never Drishti: the host holds the token. Every figure on a page is a row the server answered
   (POST /api/dashboards/<name>/ask); the Drishti Elements painter draws them (the grid for a table, the chart painter for a bar, line, area or pie). Text from the server is
   only ever set with textContent. */
(function () {
  'use strict';
  const E = () => (window.Drishti && window.Drishti.elements) || {};
  const h = (tag, cls, text) => { const n = document.createElement(tag); if (cls) { n.className = cls; } if (text !== undefined) { n.textContent = text; } return n; };
  const api = (method, path, body) => fetch(path, { method, headers: body ? { 'Content-Type': 'application/json' } : {}, body: body ? JSON.stringify(body) : undefined })
    .then((r) => r.json().then((d) => (r.ok ? d : Promise.reject(new Error(d.error || ('HTTP ' + r.status))))));

  function status() {
    const el = document.getElementById('rh-status');
    return api('GET', '/api/status').then((s) => { el.textContent = s.message; el.dataset.ok = String(s.ok); return s; }, (e) => { el.textContent = e.message; el.dataset.ok = 'false'; return null; });
  }

  function home() {
    status();
    api('GET', '/api/dashboards').then((d) => {
      const list = document.getElementById('rh-list');
      d.dashboards.forEach((x) => {
        const a = h('a', 'rh-card'); a.href = '/d/' + encodeURIComponent(x.name);
        a.append(h('strong', '', x.title), h('span', '', x.model + ' · ' + x.panels + ' panels'));
        list.append(a);
      });
      if (!d.dashboards.length) { list.append(h('p', '', 'No Sutra in the dashboards folder yet.')); }
    });
    api('GET', '/api/catalogue').then((c) => {
      const t = h('table', 'rh-table'); const hd = h('tr'); ['Kind', 'Item', 'Title'].forEach((x) => hd.append(h('th', '', x))); t.append(hd);
      c.items.forEach((i) => { const r = h('tr'); r.append(h('td', '', i.kind), h('td', '', i.id), h('td', '', i.title)); t.append(r); });
      document.getElementById('rh-catalogue').append(t);
    }, (e) => document.getElementById('rh-catalogue').append(h('p', 'rh-note', e.message)));
  }

  const fmt = (v) => (typeof v === 'number' ? (Number.isInteger(v) ? v.toLocaleString('en-US') : v.toLocaleString('en-US', { maximumFractionDigits: 2 })) : v === null || v === undefined ? '' : String(v));

  function table(host, ans) {
    const cols = ans.columns.map((c, i) => ({ id: 'c' + i, field: 'c' + i, header: c.name, width: 150, type: c.type === 'decimal' || c.type === 'integer' || c.type === 'long' ? 'number' : 'text' }));
    const rows = ans.rows.map((r) => Object.fromEntries(r.map((v, i) => ['c' + i, v])));
    host.dataset.rows = String(rows.length);
    const G = E().grid;
    if (G && G.Grid) { host.classList.add('rh-grid'); new G.Grid(host, { columns: cols, rows, layout: 'panel', density: 'compact', chrome: false, getRowId: (r, i) => String(i) }); return; }
    const t = h('table', 'rh-table'); const hd = h('tr'); ans.columns.forEach((c) => hd.append(h('th', '', c.name))); t.append(hd);
    ans.rows.slice(0, 500).forEach((r) => { const tr = h('tr'); r.forEach((v) => tr.append(h('td', '', fmt(v)))); t.append(tr); }); host.append(t);
  }

  function chart(host, p, ans) {
    const C = E().chart_report;
    const type = p.type === 'donut' ? 'pie' : p.type;
    if (!C || !C.drawOption || !['bar', 'line', 'area', 'pie', 'donut'].includes(p.type) || ans.columns.length < 2) { return table(host, ans); }
    const cats = ans.rows.map((r) => fmt(r[0]));
    const series = ans.columns.slice(1).map((c, i) => ({ name: c.name, type: type === 'area' ? 'line' : type, ...(p.type === 'area' ? { areaStyle: {} } : {}), data: ans.rows.map((r) => r[i + 1]) }));
    let option;
    if (type === 'pie') { option = { tooltip: { trigger: 'item' }, series: [{ type: 'pie', radius: p.type === 'donut' ? ['45%', '70%'] : '70%', data: ans.rows.map((r) => ({ name: fmt(r[0]), value: r[1] })) }] }; }
    else if (p.horizontal) { option = { tooltip: { trigger: 'axis' }, grid: { left: 140, right: 20, top: 20, bottom: 30 }, yAxis: { type: 'category', data: cats, inverse: true }, xAxis: { type: 'value' }, series }; }
    else { option = { tooltip: { trigger: 'axis' }, legend: series.length > 1 ? {} : undefined, xAxis: { type: 'category', data: cats }, yAxis: { type: 'value' }, series }; }
    host.classList.add('rh-chart'); host.dataset.rows = String(ans.rows.length);
    C.drawOption(host, option, { cls: 'rh-echart', label: p.alt || p.title || p.id, attrs: {} });
  }

  function paint(card, p, ans) {
    const body = h('div', 'rh-body'); card.append(body);
    if (p.kind === 'markdown') { String(p.text || '').split(/\n{2,}/).forEach((t) => body.append(h('p', '', t))); return; }
    if (!ans) { body.append(h('p', 'rh-note', 'The server gave no answer for this panel.')); return; }
    if (ans.error) { body.append(h('p', 'rh-note', ans.error)); return; }
    const m = ans.marks || {};
    if (p.kind === 'metric') { const v = ans.rows.length ? ans.rows[0][ans.rows[0].length - 1] : null; body.append(h('div', 'rh-metric', fmt(v))); }
    else if (p.kind === 'chart') { chart(body, p, ans); }
    else { if (p.kind !== 'table') { body.append(h('p', 'rh-note', 'Shown as a table here (' + p.kind + ' is drawn by the full Rupaka designer).')); } const g = h('div', 'rh-tablehost'); body.append(g); table(g, ans); }
    const notes = [].concat(m.cut ? ['Cut at the row limit: the server shows part of the answer.'] : [], (m.masked || []).length ? ['Masked: ' + m.masked.join(', ')] : [], m.warnings || [], m.notes || []);
    notes.forEach((n) => body.append(h('p', 'rh-mark', n)));
  }

  /* The controls of the Sutra, drawn with the Drishti Elements inputs (a multi-select, a select, a date picker). Their choices are never applied here: they go to the server as the
     slots of the Sutra (`controls` by control id, `date`), the server asks every panel again as the reader, and the panels are drawn again from its answers. */
  const pick = (names, cls) => { for (const n of names) { const L = E()[n]; if (L && L[cls]) { return L[cls]; } } return null; };

  function drawControls(box, lay, state, onChange) {
    const builders = {};
    const relist = (except) => { Object.keys(builders).forEach((id) => { if (id !== except) { builders[id](); } }); };   // another control's choice changes this list (the server's rule)
    lay.controls.forEach((c) => {
      const wrap = h('div', 'rh-control'); wrap.dataset.control = c.id; wrap.append(h('label', 'rh-control-label', c.label));
      const host = h('div', 'rh-control-host'); wrap.append(host); box.append(wrap);
      const kind = c.kind || 'dropdown';
      if (kind.indexOf('date') >= 0) {
        const D = pick(['inputs_dates', 'inputs'], 'DatePicker');
        const changed = (v) => { state.date = v || null; relist(null); onChange(); };
        if (D) { const w = new D(host, { value: state.date || undefined, label: c.label }); w.on('change', (e) => changed(e && e.value)); }
        else { const i = document.createElement('input'); i.type = 'date'; i.setAttribute('aria-label', c.label); i.addEventListener('change', () => changed(i.value)); host.append(i); }
        return;
      }
      const multi = kind.indexOf('multi') >= 0 || kind === 'slicer' || kind === 'list';
      const set = (vals) => { if (vals.length) { state.controls[c.id] = vals; } else { delete state.controls[c.id]; } relist(c.id); onChange(); };
      builders[c.id] = () => {
        host.replaceChildren();
        (c.options ? Promise.resolve({ values: c.options }) : api('POST', '/api/dashboards/' + encodeURIComponent(lay.name) + '/values/' + encodeURIComponent(c.id), { controls: state.controls, date: state.date })).then((d) => {
          host.replaceChildren();
          const options = d.values.map((v) => ({ value: v, label: String(v) }));
          const kept = (state.controls[c.id] || []).filter((v) => d.values.indexOf(v) >= 0);
          if (kept.length !== (state.controls[c.id] || []).length) { if (kept.length) { state.controls[c.id] = kept; } else { delete state.controls[c.id]; } onChange(); }
          if (multi) {
            const M = pick(['inputs_core', 'inputs'], 'MultiSelect');
            if (M) { const w = new M(host, { options, value: kept, label: c.label, placeholder: 'All' }); w.on('change', () => set(w.getValue())); return; }
            const sel = document.createElement('select'); sel.multiple = true; sel.setAttribute('aria-label', c.label);
            options.forEach((o) => sel.append(new Option(o.label, o.value, false, kept.indexOf(o.value) >= 0))); sel.addEventListener('change', () => set(Array.from(sel.selectedOptions).map((x) => x.value))); host.append(sel); return;
          }
          const S = pick(['inputs_core', 'inputs'], 'Select');
          if (S) { const w = new S(host, { options, value: kept.length ? kept[0] : undefined, label: c.label, placeholder: 'All' }); w.on('change', (e) => set(e && e.value !== undefined && e.value !== null && e.value !== '' ? [e.value] : [])); return; }
          const sel = document.createElement('select'); sel.setAttribute('aria-label', c.label); sel.append(new Option('All', ''));
          options.forEach((o) => sel.append(new Option(o.label, o.value, false, kept.indexOf(o.value) >= 0))); sel.addEventListener('change', () => set(sel.value === '' ? [] : [sel.value])); host.append(sel);
        }, (e) => { host.replaceChildren(h('p', 'rh-note', e.message)); });
      };
      builders[c.id]();
    });
  }

  function dashboard(name) {
    status();
    const state = { controls: {}, date: null }; let seq = 0;
    const board = document.getElementById('rh-board');
    api('GET', '/api/dashboards/' + encodeURIComponent(name)).then((lay) => {
      lay.name = name;
      document.getElementById('rh-title').textContent = lay.title;
      const cards = {};
      lay.pages.forEach((pg) => {
        const sec = h('section', 'rh-page'); if (pg.title) { sec.append(h('h2', '', pg.title)); }
        const grid = h('div', 'rh-grid12'); sec.append(grid); board.append(sec);
        pg.panels.forEach((p) => {
          if (!p.kind) { return; }
          const card = h('article', 'rh-panel'); card.dataset.panel = p.id; card.dataset.kind = p.kind;
          const at = p.at || {}; card.style.gridColumn = at.w ? `span ${Math.min(12, at.w)}` : 'span 12';
          card.append(h('h3', '', p.title || p.id)); grid.append(card); cards[p.id] = { card, p };          // in the page before it is drawn: a chart measures its box
        });
      });
      const refresh = () => {
        const mine = ++seq; document.body.dataset.ready = 'loading';
        return api('POST', '/api/dashboards/' + encodeURIComponent(name) + '/ask', { controls: state.controls, date: state.date }).then((ans) => {
          if (mine !== seq) { return; }                                                                  // a newer choice was made: its answer draws
          const byId = {}; (ans.panels || []).forEach((a) => { byId[a.id] = a; });
          Object.keys(cards).forEach((id) => {
            const { card, p } = cards[id]; Array.from(card.querySelectorAll('.rh-body')).forEach((x) => x.remove());
            try { paint(card, p, byId[id]); } catch (e) { card.append(h('p', 'rh-note', 'This panel could not be drawn: ' + e.message)); }
          });
          document.body.dataset.ready = 'true';
        }, (e) => { board.prepend(h('p', 'rh-note', e.message)); document.body.dataset.ready = 'error'; });
      };
      if (lay.controls.length) { drawControls(document.getElementById('rh-controls'), lay, state, refresh); }
      window.RupakaHost.state = state; window.RupakaHost.refresh = refresh;
      return refresh();
    }, (e) => { board.append(h('p', 'rh-note', e.message)); document.body.dataset.ready = 'error'; });
  }

  window.RupakaHost = { home, dashboard };
  document.addEventListener('DOMContentLoaded', () => { const d = document.body.dataset; if (d.page === 'home') { home(); } else if (d.page === 'dashboard') { dashboard(d.name); } });
})();
