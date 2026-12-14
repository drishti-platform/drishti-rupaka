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
package com.ash.drishtiplatform.rupaka.report;

import com.ash.drishtiplatform.framework.server.model.dataset.Dataset;
import com.ash.drishtiplatform.rachana.model.Panel;
import com.ash.drishtiplatform.rupaka.report.migrate.ReportMigrator;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * The pure parts of the canvas's Page for a draft Sutra ({@link SutraAsk#preview}): a Sutra panel as the visual the published path draws ({@link SutraViews#panel}, so a draft
 * and a published report are painted by the same words), the answer's marks per panel, and the key each painted panel carries ({@link #SOURCE_LINE}).
 */
final class StudioPreview {

    /**
     * The key every painted panel of a draft carries: the 1-based line, in the posted text, of the item that made it ({@code Panel.srcLine()}, which the compiler holds: the
     * item's own line, or the {@code use:} item's for a fragment's panel). It is not painted; the canvas selects the item by it (its {@code pathAt(line)}); absent when unknown.
     */
    static final String SOURCE_LINE = "srcLine";

    private StudioPreview() {}

    /** A panel of the Sutra as the visual the published path draws: its wells, title, format and type ({@code kind: chart} reads its {@code type}). Null when it has no wells. */
    static Report.Visual visualOf(Panel panel) {
        if (!(panel.options().get("wells") instanceof Map<?, ?> wells)) {
            return null;
        }
        Map<String, List<String>> w = new LinkedHashMap<>();
        wells.forEach((k, v) -> {
            List<String> names = new ArrayList<>();
            if (v instanceof List<?> l) {
                l.forEach(x -> names.add(String.valueOf(x)));
            } else if (v != null) {
                names.add(String.valueOf(v));
            }
            w.put(String.valueOf(k), names);
        });
        String type = visualType(panel);
        @SuppressWarnings("unchecked")
        Map<String, Object> format = panel.options().get("format") instanceof Map<?, ?> f ? (Map<String, Object>) f : Map.of();
        return new Report.Visual(panel.id(), type, panel.title() == null ? "" : panel.title(), null, w, List.of(), null, null, null, null, format, null, null, null, true, Map.of(), null);
    }

    /** The report visual types of the migrator's table that the canvas has no painter for: shrink-only ({@code StudioCanvasTest}); each is a panel with words, never a missing one. */
    static java.util.Set<String> undrawnTypes() {
        java.util.Set<String> t = new java.util.TreeSet<>(ReportMigrator.reportTypes());
        t.removeAll(SutraViews.REPORT_KINDS);
        return t;
    }

    /** The report visual type a panel kind stands for: the one table of the migrator ({@code Kinds}), read in reverse. */
    static String visualType(Panel panel) {
        return ReportMigrator.visualType(panel.kind().id(), panel.options());
    }

    /** One painted panel of an answered panel: the ViewModel panel {@link SutraViews#panel} builds, or a panel with an {@code error} in words when the type is not drawn here. */
    static Map<String, Object> drawn(Panel panel, Map<String, Object> answer, Dataset dataset, Map<String, String> params, Map<String, Object> frame) {
        Report.Visual visual = visualOf(panel);
        SutraViews.Painted painted = visual == null ? null : SutraViews.panel(visual, panel, params, answer, List.of(), dataset);      // as the report page: a {param} well is the field the control names
        if (painted == null || !(painted.view().get("panels") instanceof List<?> l) || l.isEmpty() || !(l.get(0) instanceof Map<?, ?> m)) {
            return undrawn(panel, visual == null ? "the canvas does not draw " + panel.kind().id() + " panels here yet" : notDrawnBecause(visual, panel, params, answer, dataset));
        }
        painted.view().forEach((k, v) -> {
            if (!"panels".equals(k)) {
                frame.putIfAbsent(k, v);                      // the page's own words (ref, title, strip, provenance ...) are those the painter built
            }
        });
        Map<String, Object> out = new LinkedHashMap<>();
        m.forEach((k, v) -> out.put(String.valueOf(k), v));
        return out;
    }

    /**
     * Why a panel with wells has no painted view, in words: the words of its format the panel cannot carry yet ({@link SutraViews#oldBecause}), as {@code not drawn here yet: uses labels,
     * legend; the report page still draws it}; when it uses none, the shape of its wells or of its figures' formats ({@link ChartWords}).
     */
    static String notDrawnBecause(Report.Visual visual, Panel panel, Map<String, String> params, Map<String, Object> answer, Dataset dataset) {
        PanelWords.Source source = PanelWords.Source.of(visual, panel, params);
        List<String> used = answer.get("rows") instanceof List<?> rows ? PanelWords.uncarriedUsed(source, rows.size()) : List.of();
        String reason = !used.isEmpty() ? "uses " + String.join(", ", used)
                : SutraViews.figuresDifferInFormat(source, answer, dataset) ? "its figures have different formats (a chart panel has one format for its figures)"
                : "the wells or the format shape of this " + visual.type() + " are not carried by the panel";
        return "not drawn here yet: " + reason + "; the report page still draws it";
    }

    /** A panel that is not drawn, in words: its id, kind and title, and why. */
    static Map<String, Object> undrawn(Panel panel, String why) {
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("id", panel.id());
        out.put("kind", panel.kind().id());
        out.put("title", panel.title() == null ? "" : panel.title());
        out.put("error", why);
        return out;
    }

    /** The marks of one panel's answer, as the painter's mark pills read them: masked, warnings, noAccess, dataAsOf, cut, notes. */
    static Map<String, Object> marks(String panel, Map<String, Object> answer) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("panel", panel);
        if (answer.get("marks") instanceof Map<?, ?> marks) {
            marks.forEach((k, v) -> m.put(String.valueOf(k), v));
        }
        return m;
    }

    /** The marks of a panel with what the question returned and how long it took: {@code rows} (the rows of the answer, when it has them) and {@code ms}; the canvas says them beside the other marks and warns over a second. */
    static Map<String, Object> timed(Map<String, Object> mark, Map<String, Object> answer, long ms) {
        mark.put("ms", ms);
        if (answer.get("rows") instanceof List<?> rows) {
            mark.put("rows", rows.size());
        }
        return mark;
    }
}
