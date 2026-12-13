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

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * The chart visuals (bar, column, line, area, combo, pie, donut, funnel, calendar, heatmap) as the ViewModel's {@code chart} panel (language 1.7, SPEC 2.15.8): naming only. The
 * wells say the fields ({@code axis} is {@code x}, {@code values} is {@code y}, {@code legend} is {@code by}, {@code split}, {@code secondary}); the answer's rows are the panel's
 * rows, already combined by the server, so no {@code agg} is written and nothing is added up in the browser. A part of the answer that a painter shows over the whole is written
 * into the rows as a field the panel names: the {@code highlight} (the part of the first figure the other visuals' marks select) and {@code selected} (this visual's own marks).
 * A visual whose words the panel cannot carry (several axis fields, formats of different figures, a legend on a pie) gets no panel: it is painted by the old painter
 * ({@code old:<TYPE>}), never drawn wrongly.
 */
final class ChartWords {

    /** The visual types drawn as a chart panel. */
    static final Set<String> TYPES = Set.of("bar", "column", "line", "area", "combo", "pie", "donut", "funnel", "calendar", "heatmap");

    private static final Set<String> HIGHLIGHT = Set.of("bar", "column", "line", "area", "combo");
    private static final Set<String> SELECTED = Set.of("bar", "column", "combo", "pie", "donut", "funnel");
    private static final Set<String> SMOOTH = Set.of("line", "area", "combo");
    private static final Set<String> STACKS = Set.of("bar", "column", "area");

    private ChartWords() {}

    /** What the answer holds besides its rows: the rows of the same query under the marks other visuals selected, and the values selected on this visual. */
    record Extras(List<?> highlightRows, List<String> selected) {
        static final Extras NONE = new Extras(List.of(), List.of());
    }

    /**
     * The chart panel's words, or null when the visual is not a chart this class carries. {@code objects} are the answer's rows as objects by field name: the {@code highlight} and
     * {@code selected} fields are written into them here.
     *
     * @param field column name to field name
     * @param names the answer's column names, in order
     * @param formats the format name of each column
     */
    static Map<String, Object> panel(PanelWords.Source v, Map<String, String> field, List<String> names, List<Map<String, Object>> objects, List<?> rows, Map<String, String> formats,
            Extras extras) {
        String type = v.type();
        Map<String, List<String>> w = v.wells();
        List<String> axis = w.getOrDefault("axis", List.of());
        List<String> values = w.getOrDefault("values", List.of());
        List<String> legend = w.getOrDefault("legend", List.of());
        List<String> split = w.getOrDefault("split", List.of());
        List<String> secondary = w.getOrDefault("secondary", List.of());
        boolean one = !Set.of("bar", "column", "line", "area", "combo").contains(type);          // pie, donut, funnel, calendar, heatmap: one figure
        if (axis.size() != 1 || values.isEmpty() || !field.containsKey(axis.get(0)) || !all(field, values) || !all(field, secondary) || !all(field, legend) || !all(field, split)
                || legend.size() > 1 || split.size() > 1 || (one && values.size() != 1) || ("combo".equals(type)) == secondary.isEmpty()
                || (!legend.isEmpty() && (values.size() > 1 || !Set.of("bar", "column", "line", "area", "combo", "heatmap").contains(type))) || (!split.isEmpty() && !HIGHLIGHT.contains(type))
                || (!secondary.isEmpty() && !"combo".equals(type))) {
            return null;
        }
        List<String> figures = new ArrayList<>(values);
        figures.addAll(secondary);
        String fmt = formats.get(figures.get(0));
        for (String f : figures) {
            if (!java.util.Objects.equals(fmt, formats.get(f)) && (formats.get(f) == null || fmt == null || (secondary.contains(f) && !SECONDARY_OWN_FMT))) {
                return null;                                 // a figure with no format name beside others, or (until K8b) a secondary figure of another format: the old painter
            }
        }
        Map<String, Object> p = new LinkedHashMap<>();
        p.put("kind", "chart");
        p.put("type", "column".equals(type) ? "bar" : type);
        p.put("x", field.get(axis.get(0)));
        p.put("y", values.stream().map(f -> figure(field, formats, f, fmt)).toList());       // K8 (Rachana 1.8): a figure of another format than the panel's is { field, fmt }
        if (!legend.isEmpty()) {
            p.put("by", field.get(legend.get(0)));
        }
        if (!split.isEmpty()) {
            p.put("split", field.get(split.get(0)));
        }
        if (!secondary.isEmpty()) {
            p.put("secondary", secondary.stream().map(f -> figure(field, formats, f, fmt)).toList());
        }
        if ("bar".equals(type)) {
            p.put("horizontal", true);
        }
        Map<String, Object> format = v.format();
        if (STACKS.contains(type) && Boolean.TRUE.equals(format.get("percent"))) {
            p.put("stack", "percent");
        } else if (STACKS.contains(type) && Boolean.TRUE.equals(format.get("stacked"))) {
            p.put("stack", "sum");
        }
        if (format.get("axisTitles") instanceof Map<?, ?> t) {
            if (t.get("x") instanceof String s && !s.isBlank()) {
                p.put("xLabel", s);
            }
            if (t.get("y") instanceof String s && !s.isBlank()) {
                p.put("yLabel", s);
            }
        }
        if (fmt != null) {
            p.put("fmt", fmt);
        }
        if (Boolean.TRUE.equals(format.get("labels"))) {
            p.put("labels", true);                           // each mark shows its figure (Rachana 1.7, K6); the painter owns where
        }
        if (Boolean.TRUE.equals(format.get("smooth")) && SMOOTH.contains(type)) {
            p.put("smooth", true);                           // the line series are curved (Rachana 1.7, K7)
        }
        keyed(p, "highlight", HIGHLIGHT.contains(type) && !extras.highlightRows().isEmpty(), field, names, objects, rows, extras, axis.get(0), legend, values.get(0));
        keyed(p, "selected", SELECTED.contains(type) && !extras.selected().isEmpty(), field, names, objects, rows, extras, axis.get(0), legend, values.get(0));
        return p;
    }

    /**
     * Whether a secondary figure may carry its own format ({@code secondary: [{ field, fmt }]}, Rachana 1.8 K8b). False until that form is in the pinned Rachana: a combo whose secondary
     * figure differs in format from the panel's stays old-painted ({@link SutraViews#figuresDifferInFormat}).
     */
    static final boolean SECONDARY_OWN_FMT = false;

    /** The figure as the panel writes it: its field, or {@code { field, fmt }} when its own format is not the panel's (Rachana 1.8, SPEC 2.16.1). */
    private static Object figure(Map<String, String> field, Map<String, String> formats, String column, String panelFmt) {
        String own = formats.get(column);
        if (own == null || own.equals(panelFmt)) {
            return field.get(column);
        }
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("field", field.get(column));
        m.put("fmt", own);
        return m;
    }

    /** Whether a chart panel writes a figure as {@code { field, fmt }}: its document is then a level 1.8 one. */
    static boolean ownFormats(Map<String, Object> panel) {
        return panel.get("y") instanceof List<?> y && y.stream().anyMatch(i -> i instanceof Map<?, ?>)
                || panel.get("secondary") instanceof List<?> s && s.stream().anyMatch(i -> i instanceof Map<?, ?>);
    }

    private static boolean all(Map<String, String> field, List<String> columns) {
        return columns.stream().allMatch(field::containsKey);
    }

    /** Writes the {@code highlight} or {@code selected} field into the rows and names it in the panel. */
    private static void keyed(Map<String, Object> p, String word, boolean on, Map<String, String> field, List<String> names, List<Map<String, Object>> objects, List<?> rows,
            Extras extras, String axis, List<String> legend, String first) {
        if (!on) {
            return;
        }
        String name = word;
        while (field.containsValue(name)) {
            name = name + "_";
        }
        int ai = names.indexOf(axis), li = legend.isEmpty() ? -1 : names.indexOf(legend.get(0)), fi = names.indexOf(first);
        if ("highlight".equals(word)) {
            Map<String, Object> part = new LinkedHashMap<>();                      // the key of a mark (axis, legend) -> the part of the first figure the selection holds
            for (Object r : extras.highlightRows()) {
                if (r instanceof List<?> row && ai < row.size() && fi < row.size()) {
                    part.put(key(row, ai, li), row.get(fi));
                }
            }
            for (int i = 0; i < objects.size() && i < rows.size(); i++) {
                Object v = rows.get(i) instanceof List<?> row && ai < row.size() ? part.get(key(row, ai, li)) : null;
                objects.get(i).put(name, v == null ? 0 : v);
            }
        } else {
            for (int i = 0; i < objects.size() && i < rows.size(); i++) {
                objects.get(i).put(name, rows.get(i) instanceof List<?> row && ai < row.size() && extras.selected().contains(String.valueOf(row.get(ai))));
            }
        }
        p.put(word, name);
    }

    private static String key(List<?> row, int axis, int legend) {
        return String.valueOf(row.get(axis)) + "\u0000" + (legend < 0 || legend >= row.size() ? "" : String.valueOf(row.get(legend)));
    }
}
