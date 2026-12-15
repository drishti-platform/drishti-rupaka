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

    /** The five figures of a box, in the order a box chart's {@code y} reads them (Rachana {@code ChartKeys.BOX_FIGURES}); {@link Distributions#box} names its columns by them. */
    static final List<String> BOX_FIGURES = List.of("min", "q1", "median", "q3", "max");

    private ChartWords() {}

    /**
     * The box chart's words (Rachana 1.8, SPEC 2.16.3): the server's own summary, one row per box ({@link Distributions#box}: the five figures, {@code count}, {@code outliers}). {@code y} is the
     * five figures, {@code outliers} the field of the values beyond the whiskers (written as a list of numbers into the rows here: the answer carries them as text) and {@code count} the
     * number of values a box stands for. Null when the answer is not a box summary.
     */
    static Map<String, Object> box(PanelWords.Source v, Map<String, String> field, List<String> names, List<Map<String, Object>> objects, Map<String, String> formats, String measureFmt) {
        if (!field.keySet().containsAll(BOX_FIGURES) || !field.containsKey("count") || !field.containsKey("outliers") || names.isEmpty()) {
            return null;
        }
        String x = field.get(names.get(0));
        Map<String, Object> p = new LinkedHashMap<>();
        p.put("kind", "chart");
        p.put("type", "box");
        p.put("x", x);
        p.put("y", BOX_FIGURES.stream().map(field::get).toList());
        p.put("outliers", field.get("outliers"));
        p.put("count", field.get("count"));
        if (measureFmt != null) {
            p.put("fmt", measureFmt);
        }
        if (v.format().get("axisTitles") instanceof Map<?, ?> t) {
            if (t.get("x") instanceof String s && !s.isBlank()) {
                p.put("xLabel", s);
            }
            if (t.get("y") instanceof String s && !s.isBlank()) {
                p.put("yLabel", s);
            }
        }
        for (Map<String, Object> row : objects) {
            Object o = row.get(field.get("outliers"));
            List<Double> list = new ArrayList<>();
            if (o instanceof String text) {
                for (String part : text.split(",")) {
                    if (!part.isBlank()) {
                        try {
                            list.add(Double.parseDouble(part.trim()));
                        } catch (NumberFormatException e) {
                            // a label the server wrote that is not a number is not drawn
                        }
                    }
                }
            }
            row.put(field.get("outliers"), list);
        }
        return p;
    }

    /** The most points a live chart keeps, and the fewest ({@code format.window}); the page's rolling store trims to it, the server holds no history. */
    static final int LIVE_FIGURES = 4;

    /**
     * The live chart as a plain line chart (A3b follow-up, Rachana SPEC 3.3): {@code { kind: chart, type: line, x: t, y: [the figures], smooth? }} over ONE row, the first row of the
     * answer, whose time {@code t} the page writes (the hour of arrival) when it appends the row to its own rolling store and gives the stored rows to the panel before the paint. No
     * {@code last}, {@code bucket}, {@code agg} or {@code window} is written: {@code window} counts points of the report page's own store, never rows of a live table. Null when the
     * visual names no figure the answer holds, or more than {@link #LIVE_FIGURES}.
     */
    static PanelWords.Mapped live(PanelWords.Source v, Map<String, String> field, List<Map<String, Object>> objects, Map<String, String> formats) {
        List<String> values = v.wells().getOrDefault("values", List.of());
        if (values.isEmpty() || values.size() > LIVE_FIGURES || !all(field, values)) {
            return null;
        }
        String x = "t";
        for (int i = 2; field.containsValue(x); i++) {
            x = "t_" + i;
        }
        String fmt = formats.get(values.get(0));
        Map<String, Object> p = new LinkedHashMap<>();
        p.put("kind", "chart");
        p.put("type", "line");
        p.put("x", x);
        p.put("y", values.stream().map(f -> figure(field, formats, f, fmt)).toList());
        if (fmt != null) {
            p.put("fmt", fmt);
        }
        if (Boolean.TRUE.equals(v.format().get("smooth"))) {
            p.put("smooth", true);
        }
        Map<String, Object> row = new LinkedHashMap<>();
        row.put(x, "");
        for (String f : values) {
            Object n = objects.isEmpty() ? null : objects.get(0).get(field.get(f));
            row.put(field.get(f), n instanceof Number ? n : null);
        }
        return new PanelWords.Mapped(p, new ArrayList<>(List.of(row)), field, Map.of());
    }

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
        if (!looks(p, type, format, values, legend, split, axis, names, field, objects, rows)) {
            return null;                                     // a rule the panel's one tone field cannot say: the old painter
        }
        keyed(p, "highlight", HIGHLIGHT.contains(type) && !extras.highlightRows().isEmpty(), field, names, objects, rows, extras, axis.get(0), legend, values.get(0));
        keyed(p, "selected", SELECTED.contains(type) && !extras.selected().isEmpty(), field, names, objects, rows, extras, axis.get(0), legend, values.get(0));
        return p;
    }

    private static final Set<String> AXES = Set.of("bar", "column", "line", "area", "combo");
    private static final Set<String> LEGENDS = Set.of("bar", "column", "line", "area", "combo", "pie", "donut", "heatmap");
    /** The format words that are a chart's looks at Rachana 1.8 (SPEC 2.16.7), as the panel writes them. */
    private static final List<String> LOOKS = List.of("labelDensity", "labelPosition", "valueAxis", "categoryAxis", "labelStyle", "legend", "tones");

    /**
     * The looks of the visual's format as the panel's words (Rachana 1.8, SPEC 2.16.7): labelDensity, labelPosition, valueAxis, categoryAxis, labelStyle, legend; a colour is a tone,
     * never a hex ({@link PanelWords#toneOf}: {@code colour} of the one figure, {@code seriesColours} by name; a status tone comes only from rules); {@code multiples} with a split is
     * {@code split: { field, columns, max, sharedAxis }}; the conditional colour and the rules of a bar or a column, of one figure and no legend, are the tone of each row ({@code toneBy}).
     * {@code period} has no key: the query buckets a date axis. False when a rule cannot be said as one tone per row.
     */
    @SuppressWarnings("unchecked")
    private static boolean looks(Map<String, Object> p, String type, Map<String, Object> format, List<String> values, List<String> legend, List<String> split, List<String> axis,
            List<String> names, Map<String, String> field, List<Map<String, Object>> objects, List<?> rows) {
        if (AXES.contains(type)) {
            if (format.get("labelDensity") instanceof Number n && n.intValue() >= 1 && n.intValue() <= 100) {
                p.put("labelDensity", n.intValue());
            }
            if (format.get("labelPosition") instanceof String s && !s.isBlank()) {
                p.put("labelPosition", s);
            }
            for (String k : List.of("valueAxis", "categoryAxis")) {
                if (format.get(k) instanceof Map<?, ?> m && !m.isEmpty()) {
                    p.put(k, new LinkedHashMap<>((Map<String, Object>) m));
                }
            }
        }
        if (Set.of("pie", "donut", "funnel").contains(type) && format.get("labelStyle") instanceof String s && !s.isBlank()) {
            p.put("labelStyle", s);
        }
        if (LEGENDS.contains(type) && format.get("legend") instanceof String s && !s.isBlank()) {
            p.put("legend", s);
        }
        Map<String, Object> tones = new LinkedHashMap<>();
        boolean one = values.size() == 1 && legend.isEmpty() && !Set.of("pie", "donut", "funnel").contains(type);
        if (one && format.get("colour") instanceof String c && PanelWords.toneOf(c) != null) {
            tones.put(values.get(0), PanelWords.toneOf(c));            // the colour of the one figure: the figure's tone
        }
        if (format.get("seriesColours") instanceof Map<?, ?> sc) {
            sc.forEach((k, v) -> {
                String tone = PanelWords.toneOf(String.valueOf(v));
                if (tone != null) {
                    tones.put(String.valueOf(k), tone);
                }
            });
        }
        if (!tones.isEmpty()) {
            p.put("tones", tones);
        }
        if (format.get("multiples") instanceof Map<?, ?> m && !m.isEmpty() && !split.isEmpty() && p.get("split") instanceof String f) {
            Map<String, Object> mapping = new LinkedHashMap<>();
            mapping.put("field", f);
            for (String k : List.of("columns", "max", "sharedAxis")) {
                if (m.get(k) != null) {
                    mapping.put(k, m.get(k));
                }
            }
            p.put("split", mapping);
        }
        if (Set.of("bar", "column").contains(type)) {
            return tones(p, format, values, legend, axis, names, field, objects, rows);
        }
        return true;
    }

    /** Writes the tone of each row of a bar or column from the report's rules and short-form conditional colour ({@code toneBy: tone}); false when they cannot be said that way. */
    private static boolean tones(Map<String, Object> p, Map<String, Object> format, List<String> values, List<String> legend, List<String> axis, List<String> names,
            Map<String, String> field, List<Map<String, Object>> objects, List<?> rows) {
        List<Map<?, ?>> ordered = new ArrayList<>();                 // the old page: a later rule over an earlier one, rules over the short form (first hit wins here)
        if (format.get("rules") instanceof List<?> l) {
            for (int i = l.size() - 1; i >= 0; i--) {
                if (l.get(i) instanceof Map<?, ?> r) {
                    ordered.add(r);
                }
            }
        }
        List<Map<?, ?>> shortForm = new ArrayList<>();
        if (format.get("conditional") instanceof List<?> l) {
            l.forEach(r -> { if (r instanceof Map<?, ?> m) { shortForm.add(m); } });
        }
        if (ordered.isEmpty() && shortForm.isEmpty()) {
            return true;
        }
        if (values.size() != 1 || !legend.isEmpty()) {
            return false;                                           // one tone field marks a row: not several figures' own rules, nor a series per value
        }
        String figure = values.get(0), cat = axis.get(0);
        List<String[]> picks = new ArrayList<>();                    // {kind, column, op, value, to, word}
        for (Map<?, ?> r : ordered) {
            String type = String.valueOf(r.get("type")), apply = String.valueOf(r.get("apply"));
            if (!apply.equals(figure) && !apply.equals(cat)) {
                continue;
            }
            if ("rule".equals(type)) {
                String word = r.get("background") != null && PanelWords.toneOf(String.valueOf(r.get("background"))) != null ? PanelWords.toneOf(String.valueOf(r.get("background")))
                        : r.get("colour") != null ? PanelWords.toneOf(String.valueOf(r.get("colour"))) : "bad";
                String on = r.get("on") != null && field.containsKey(String.valueOf(r.get("on"))) ? String.valueOf(r.get("on")) : apply;
                if (word == null || !(r.get("value") instanceof Number)) {
                    return false;
                }
                picks.add(new String[] {"rule", on, String.valueOf(r.get("op")), String.valueOf(r.get("value")), r.get("to") == null ? null : String.valueOf(r.get("to")), word});
            } else if ("values".equals(type) && r.get("colours") instanceof Map<?, ?> cs) {
                cs.forEach((k, v) -> {
                    String word = PanelWords.toneOf(String.valueOf(v));
                    if (word != null) {
                        picks.add(new String[] {"value", apply, "eq", String.valueOf(k), null, word});
                    }
                });
            } else {
                return false;                                        // icons and others: the old painter
            }
        }
        for (Map<?, ?> r : shortForm) {
            String word = PanelWords.toneOf(String.valueOf(r.get("colour")));
            if (figure.equals(r.get("measure")) && word != null && r.get("value") instanceof Number) {
                picks.add(new String[] {"rule", figure, String.valueOf(r.get("op")), String.valueOf(r.get("value")), null, word});
            }
        }
        if (picks.isEmpty()) {
            return true;
        }
        String name = "tone";
        while (field.containsValue(name)) {
            name = name + "_";
        }
        for (int i = 0; i < objects.size() && i < rows.size(); i++) {
            String hit = null;
            for (String[] pick : picks) {
                int at = names.indexOf(pick[1]);
                Object cell = rows.get(i) instanceof List<?> row && at >= 0 && at < row.size() ? row.get(at) : null;
                if (matches(pick[0], pick[2], cell, pick[3], pick[4])) {
                    hit = pick[5];
                    break;
                }
            }
            objects.get(i).put(name, hit);
        }
        p.put("toneBy", name);
        return true;
    }

    private static boolean matches(String kind, String op, Object cell, String value, String to) {
        if ("value".equals(kind)) {
            return String.valueOf(cell).equals(value);
        }
        if (!(cell instanceof Number n)) {
            return false;
        }
        double x = n.doubleValue(), a = Double.parseDouble(value);
        return switch (op) {
            case "lt" -> x < a;
            case "le" -> x <= a;
            case "gt" -> x > a;
            case "ge" -> x >= a;
            case "eq" -> x == a;
            case "ne" -> x != a;
            case "between" -> to != null && x >= a && x <= Double.parseDouble(to);
            default -> false;
        };
    }

    /** Whether a chart panel writes a look of Rachana 1.8 (SPEC 2.16.7) or a mapping {@code split}: its document is then a level 1.8 one. */
    static boolean looks18(Map<String, Object> panel) {
        return LOOKS.stream().anyMatch(panel::containsKey) || panel.get("split") instanceof Map<?, ?> || "box".equals(panel.get("type")) && panel.containsKey("outliers")
                || "map".equals(panel.get("kind")) && panel.containsKey("drill");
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
