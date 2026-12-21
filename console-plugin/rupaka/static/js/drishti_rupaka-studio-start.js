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
/* Starts Rachana Studio's canvas on the page /bi/studio/<item> (the page carries no inline script: the console's policy allows only its own files). The item is the page's data-item, the
   address base its data-base; the host is this module's StudioHost (drishti_rupaka-studio-host.js). */
(function (g) {
  'use strict';
  var el = g.document.getElementById('studio');
  if (!el) { return; }
  if (typeof g.drishti_url !== 'function') { g.drishti_url = function (p) { return (el.getAttribute('data-base') || '') + p; }; }
  var say = function (e) { el.textContent = 'The canvas could not start: ' + ((e && e.message) || e); };
  if (!g.Drishti || !g.Drishti.rachanaStudio || !g.Drishti.rupakaStudioHost) { say('the Studio bundle or the host did not load'); return; }
  var H = g.Drishti.rupakaStudioHost, host = H.make({ item: el.getAttribute('data-item') });
  g.Drishti.rachanaStudio.startStudio(el, host).then(function () {
    var E = g.Drishti.elements, toast = E && E.kernel && E.kernel.toast;          // a fragment that needs a later language level raises the report's, and says so
    H.followLevels(g.__studio, host, function (text) { if (toast) { toast({ text: text }); } });
  }).catch(say);
})(window);
