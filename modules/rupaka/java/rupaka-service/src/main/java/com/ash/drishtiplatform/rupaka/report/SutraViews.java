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
package com.ash.drishtiplatform.rupaka.report;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * One visual served as a Sutra panel, as the ViewModel panel the Elements painter draws (drishti-views). The chart kinds the ViewModel has no panel kind for, and
 * every chart that carries the report's format, travel as the host kind {@code report} (Elements {@code VIEWS.md}, "A report visual from the server's answer"): the
 * panel holds the server's answer unchanged, so every figure, bin and box value is the server's and the browser adds nothing. {@code marks} are the distinct values
 * of the visual's first axis (or details) column, in the answer's order, the marks a click can name. Stateless; a kind not listed gets no view (the page draws it as
 * before; see docs/i10b-painter-gap in the plans).
 */
public final class SutraViews {

    /** The visual types served as the host kind {@code report}. */
    public static final Set<String> REPORT_KINDS = Set.of("bar", "column", "line", "area", "combo", "pie", "donut", "funnel", "histogram", "box", "calendar", "heatmap",
            "scatter", "bubble", "waterfall", "treemap", "map", "gauge");

    private SutraViews() {}

    /**
     * The ViewModel panel of a visual, or null when the visual is not drawn by the painter yet.
     *
     * @param visual the visual as the report has it
     * @param answer the answer of the visual ({@code columns}, {@code rows}, {@code meta}, {@code highlight}), as the page gets it
     * @param selected the values selected on this visual, or empty
     */
    public static Map<String, Object> panel(Report.Visual visual, Map<String, Object> answer, List<String> selected) {
        if (visual == null || !REPORT_KINDS.contains(visual.type()) || !(answer.get("columns") instanceof List<?> cols) || !(answer.get("rows") instanceof List<?> rows)) {
            return null;
        }
        Map<String, Object> spec = new LinkedHashMap<>();
        spec.put("id", visual.id());
        spec.put("type", visual.type());
        spec.put("title", visual.title() == null ? "" : visual.title());
        spec.put("wells", visual.wells() == null ? Map.of() : visual.wells());
        spec.put("format", visual.format() == null ? Map.of() : visual.format());
        Map<String, Object> shown = new LinkedHashMap<>();
        shown.put("columns", cols);
        shown.put("rows", rows);
        shown.put("meta", answer.get("meta") == null ? Map.of() : answer.get("meta"));
        if (answer.get("highlight") != null) {
            shown.put("highlight", answer.get("highlight"));
        }
        Map<String, Object> options = new LinkedHashMap<>();
        options.put("visual", spec);
        options.put("answer", shown);
        options.put("marks", marks(visual, cols, rows));
        if (selected != null && !selected.isEmpty()) {
            options.put("selected", Map.of("visual", visual.id(), "values", selected));
        }
        Map<String, Object> data = new LinkedHashMap<>();
        data.put("kind", "report");
        data.put("options", options);
        data.put("alt", (visual.title() == null || visual.title().isBlank() ? visual.id() : visual.title()) + ", a " + visual.type() + " chart");
        Map<String, Object> panel = new LinkedHashMap<>();
        panel.put("id", visual.id());
        panel.put("kind", "host");
        panel.put("title", visual.title() == null ? "" : visual.title());
        panel.put("data", data);
        return panel;
    }

    private static List<Map<String, Object>> marks(Report.Visual v, List<?> cols, List<?> rows) {
        Map<String, List<String>> wells = v.wells() == null ? Map.of() : v.wells();
        List<String> by = wells.getOrDefault("axis", wells.getOrDefault("details", wells.getOrDefault("location", List.of())));
        List<Map<String, Object>> out = new ArrayList<>();
        if (by.isEmpty()) {
            return out;
        }
        int at = -1;
        for (int i = 0; i < cols.size(); i++) {
            if (cols.get(i) instanceof Map<?, ?> c && by.get(0).equals(c.get("name"))) {
                at = i;
            }
        }
        if (at < 0) {
            return out;
        }
        java.util.Set<Object> seen = new java.util.LinkedHashSet<>();
        for (Object r : rows) {
            if (r instanceof List<?> row && at < row.size() && row.get(at) != null && seen.add(row.get(at))) {
                out.add(Map.of("value", row.get(at)));
            }
        }
        return out;
    }
}
