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
package com.ash.drishtiplatform.rupaka.report.migrate;

import java.util.List;
import java.util.Map;

/**
 * Where each report visual type goes in a Sutra of the analytic profile (C3 section 2.4): the panel kind, the chart type and the options that
 * say the rest. Host kinds ({@link ReportMigrator#HOST_TYPES}) and slicers are not here. Constants only.
 *
 * @param kind the Sutra panel kind
 * @param type a chart's {@code type}, or null
 * @param extra options written beside the kind, in order ({@code horizontal}, {@code mode})
 * @param note a MIG-004 note for a visual migrated as another kind, or null
 * @param wells the wells the kind takes (a well the report writes that is not here is refused, {@code MIG-105})
 */
record Kinds(String kind, String type, Map<String, Object> extra, String note, List<String> wells) {

    private static final List<String> CHART = List.of("axis", "legend", "split", "values", "details");
    private static final Map<String, Kinds> TABLE = Map.copyOf(build());   // the conformance check C12 reads the initialiser: the store follows the call that makes it unmodifiable

    private static Map<String, Kinds> build() {
        Map<String, Kinds> m = new java.util.LinkedHashMap<>();
        m.put("bar", new Kinds("chart", "bar", Map.of("horizontal", true), null, CHART));
        m.put("column", new Kinds("chart", "bar", Map.of(), null, CHART));
        m.put("line", new Kinds("chart", "line", Map.of(), null, CHART));
        m.put("area", new Kinds("chart", "area", Map.of(), null, CHART));
        m.put("combo", new Kinds("chart", "combo", Map.of(), null, List.of("axis", "legend", "split", "values", "secondary", "details")));
        m.put("pie", new Kinds("chart", "pie", Map.of(), null, CHART));
        m.put("donut", new Kinds("chart", "donut", Map.of(), null, CHART));
        m.put("funnel", new Kinds("chart", "funnel", Map.of(), null, CHART));
        m.put("histogram", new Kinds("chart", "histogram", Map.of(), null, CHART));
        m.put("box", new Kinds("chart", "box", Map.of(), null, CHART));
        m.put("calendar", new Kinds("chart", "calendar", Map.of(), null, CHART));
        m.put("heatmap", new Kinds("chart", "heatmap", Map.of(), null, CHART));
        m.put("scatter", new Kinds("scatter", null, Map.of(), null, List.of("details", "legend", "x", "y", "size")));
        m.put("bubble", new Kinds("scatter", null, Map.of(), null, List.of("details", "legend", "x", "y", "size")));
        m.put("map", new Kinds("map", null, Map.of(), null, List.of("location", "latitude", "longitude", "details", "values", "legend")));
        m.put("waterfall", new Kinds("waterfall", null, Map.of(), null, List.of("axis", "values")));
        m.put("sunburst", new Kinds("tree", null, Map.of("mode", "sunburst"), null, List.of("axis", "values", "colour")));
        m.put("icicle", new Kinds("tree", null, Map.of("mode", "icicle"), null, List.of("axis", "values", "colour")));
        m.put("treemap", new Kinds("treemap", null, Map.of(), null, List.of("axis", "legend", "values")));
        m.put("card", new Kinds("metric", null, Map.of(), null, List.of("values", "target")));
        m.put("kpi", new Kinds("metric", null, Map.of(), "a kpi is a metric panel (its value and target)", List.of("values", "target")));
        m.put("gauge", new Kinds("gauge", null, Map.of(), null, List.of("values", "target")));
        m.put("multirow-card", new Kinds("table", null, Map.of(), "a multi-row card is a table panel of its axis and values", List.of("axis", "values")));
        m.put("table", new Kinds("table", null, Map.of(), null, List.of("columns")));
        m.put("matrix", new Kinds("pivot", null, Map.of(), null, List.of("rows", "columns", "values")));
        m.put("text", new Kinds("markdown", null, Map.of(), null, List.of()));
        m.put("button", new Kinds("markdown", null, Map.of(), "a button is a markdown panel with one action (goto-page or apply-bookmark)", List.of()));
        return m;
    }

    /** The target of a report type, or null when it is not a panel kind of the profile (a host kind, a slicer or unknown). */
    static Kinds of(String type) {
        return TABLE.get(type);
    }

    static boolean known(String type) {
        return TABLE.containsKey(type) || ReportMigrator.HOST_TYPES.contains(type) || "slicer".equals(type);
    }
}
