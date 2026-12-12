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
package com.ash.drishtiplatform.rupaka.passage;

import com.ash.drishtiplatform.rachana.brief.Brief;
import com.ash.drishtiplatform.rachana.brief.Canon;
import com.ash.drishtiplatform.rachana.brief.offer.OfferVocabulary;
import com.ash.drishtiplatform.rachana.brief.read.StrictReader;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * The engine that reads a passage with the strict reader and says, in words, what it cannot do yet: compose and Describe. It holds the interface until the binder,
 * guard and composer of the pipeline are in the Rachana release this module pins; the swap is one class. Pure: the same request gives the same bytes.
 */
public final class StrictReadEngine implements PassageEngine {

    @Override
    public Map<String, Object> read(Request r) {
        String digest = Canon.sha256(r.text());
        if (r.textDigest() != null && !r.textDigest().equalsIgnoreCase(digest)) {
            return stale(digest);
        }
        Brief b = StrictReader.read(r.passage(), OfferVocabulary.of(r.offer()));
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("state", b.questions().isEmpty() ? "ready" : "questions");
        m.put("plan", outline(b));
        m.put("questions", b.questions().stream().map(Brief.Question::toMap).toList());
        m.put("findings", b.findings().stream().map(Brief.Finding::toMap).toList());
        m.put("brief", b.digest());
        m.put("textDigest", digest);
        return m;
    }

    @Override
    public Map<String, Object> compose(Request r) {
        Map<String, Object> m = read(r);
        if ("refused".equals(m.get("state"))) {
            return m;
        }
        m.put("state", "unavailable");
        m.put("words", "The passage is read; composing it into the page is not available in this build yet.");
        return m;
    }

    @Override
    public Map<String, Object> describe(Request r, String panelId) {
        return Map.of("state", "none", "words", "Describing a panel in words is not available in this build yet.");
    }

    private static Map<String, Object> stale(String digest) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("state", "refused");
        m.put("code", "RMK-808");
        m.put("message", "The text changed since the passage was read (it is not the text you asked about): read again from the text as it is now.");
        m.put("textDigest", digest);
        return m;
    }

    /** The brief as a readable outline: pages, sections and the panels each section will have. */
    private static List<Object> outline(Brief b) {
        List<Object> pages = new ArrayList<>();
        for (Brief.Page p : b.pages()) {
            Map<String, Object> pm = new LinkedHashMap<>();
            pm.put("id", p.id());
            pm.put("title", p.title());
            List<Object> secs = new ArrayList<>();
            for (Brief.Section s : p.sections()) {
                Map<String, Object> sm = new LinkedHashMap<>();
                sm.put("id", s.id());
                sm.put("title", s.title());
                sm.put("panels", s.intents().stream().map(i -> {
                    Map<String, Object> panel = new LinkedHashMap<>();             // a slot still open is null, never a word
                    panel.put("id", i.id());
                    panel.put("kind", i.want() == null ? null : i.want().type());
                    panel.put("visual", i.want() == null ? null : i.want().visual());
                    return panel;
                }).toList());
                secs.add(sm);
            }
            pm.put("sections", secs);
            pages.add(pm);
        }
        return pages;
    }
}
