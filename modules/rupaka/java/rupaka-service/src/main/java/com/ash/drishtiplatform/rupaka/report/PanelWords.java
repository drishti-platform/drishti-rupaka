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
 * The words of the ordinary panel a visual is, over the rows the host answered: which answer column is the {@code label}, the {@code value}, the {@code x}, the {@code y}
 * of the panel kind (Rachana SPEC 2.14.7: the lowered panel reads {@code rows: $.<entry>}). Naming only: no figure is computed, no number formatted and no colour chosen
 * here; a column's {@code fmt} is the name of a format of {@code formats.yaml} (the dataset's), and Rachana's Binder writes the cell text, the tone and the series. A
 * field's name in the rows is the column's name made an identifier ({@code trade.DESK} is {@code trade_DESK}); {@link Mapped#fields} says which is which.
 */
final class PanelWords {

    private PanelWords() {}

    /**
     * The format keys (and wells) of a visual that {@link PanelWords} cannot carry into a panel yet, by visual type (P5 step 0; shrink-only, and the pre-drill check
     * {@code tools/check_old_builder_retired.py} refuses unless this is empty). A visual that USES one is painted by the old painter ({@code old:<TYPE>}), so nothing is lost
     * quietly. A name with a dot ({@code conditional.colour}) is a use of a carried key the panel cannot hold; {@code well:<name>} is a well the old draw reads.
     */
    static final Map<String, Set<String>> UNCARRIED = Map.of(
            "table", Set.of("dataBars", "totals", "rules", "conditional.colour"),
            "multirow-card", Set.of("rules", "conditional.colour"),
            "card", Set.of("rules", "conditional.colour"),
            "kpi", Set.of("rules", "conditional.colour", "goodWhen", "well:target", "well:axis"),
            "sunburst", Set.of("well:colour"),
            "icicle", Set.of("well:colour"),
            "matrix", MatrixWords.UNCARRIED);

    /** The analytic-format keys each panel type reads (a key of {@code spec/1/analytic-format} is carried here, listed in {@link #UNCARRIED}, or in {@link #LOOK_ONLY}). */
    static final Map<String, Set<String>> CARRIED = Map.ofEntries(
            Map.entry("table", Set.of("numberFormat", "conditional")), Map.entry("multirow-card", Set.of("numberFormat", "conditional")), Map.entry("card", Set.of("numberFormat", "conditional")),
            Map.entry("kpi", Set.of("numberFormat", "conditional", "goodWhen")), Map.entry("waterfall", Set.of("numberFormat")), Map.entry("treemap", Set.of("numberFormat")),
            Map.entry("scatter", Set.of("numberFormat")), Map.entry("bubble", Set.of("numberFormat")), Map.entry("sunburst", Set.of("numberFormat")), Map.entry("icicle", Set.of("numberFormat")),
            Map.entry("matrix", Set.of("numberFormat", "subtotals", "rowSubtotals", "columnSubtotals", "stepped", "expandTo", "valuesOn")));

    /** Looks the Elements painter owns (theme, frame, legend, labels); named so that a new analytic-format key cannot slip past the guard unseen. */
    static final Set<String> LOOK_ONLY = Set.of("rowBanding", "wrap", "fontSize", "calloutSize", "showLabel", "labels", "labelStyle", "legend", "colour", "seriesColours",
            "axisTitles", "bins", "mode", "level", "drill");

    /** The uncarried keys the visual uses, in words (empty: the panel carries the visual whole). {@code rows} is the number of rows of the answer. */
    static List<String> uncarriedUsed(Report.Visual v, int rows) {
        Set<String> listed = UNCARRIED.get(v.type());
        List<String> used = new ArrayList<>();
        if (listed == null) {
            return used;
        }
        Map<String, Object> f = v.format() == null ? Map.of() : v.format();
        Map<String, List<String>> w = v.wells() == null ? Map.of() : v.wells();
        for (String key : listed.stream().sorted().toList()) {
            boolean in = switch (key) {
                case "dataBars", "rules", "conditional" -> f.get(key) instanceof List<?> l && !l.isEmpty();
                case "totals" -> Boolean.TRUE.equals(f.get(key));
                case "goodWhen" -> "lower".equals(f.get(key));
                case "conditional.colour" -> f.get("conditional") instanceof List<?> rs && rs.stream().anyMatch(r -> r instanceof Map<?, ?> m && m.get("colour") != null
                        && !hasToneWord(String.valueOf(m.get("colour"))));
                case "well:axis" -> !w.getOrDefault("axis", List.of()).isEmpty() && rows >= 2;             // the old kpi's sparkline
                case "well:target", "well:colour" -> !w.getOrDefault(key.substring(5), List.of()).isEmpty();   // the old kpi's target figure; the sunburst colour
                default -> false;
            };
            if (in) {
                used.add(key);
            }
        }
        return used;
    }

    /** Whether a rule's colour has a tone word (red is bad, green ok, amber warn). */
    static boolean hasToneWord(String hex) {
        return Words.toneWord(hex) != null;
    }

    /** The panel's words (kind and options, no id or title), the rows as objects by field name, and the field names by column name. */
    record Mapped(Map<String, Object> panel, List<Map<String, Object>> rows, Map<String, String> fields, Map<String, Object> extra) {

        Mapped(Map<String, Object> panel, List<Map<String, Object>> rows, Map<String, String> fields) {
            this(panel, rows, fields, Map.of());
        }
    }

    /** The ordinary panel of a visual type, or null when its words are not known (the type is then not painted from a ViewModel). */
    static Mapped of(Report.Visual v, List<?> cols, List<?> rows, List<?> levels, Map<String, String> formats) {
        return of(v, cols, rows, levels, List.of(), formats);
    }

    /** As above, with the answer's {@code totals} (the engine's subtotals and totals of a matrix). */
    static Mapped of(Report.Visual v, List<?> cols, List<?> rows, List<?> levels, List<?> totalsLevels, Map<String, String> formats) {
        Map<String, String> field = new LinkedHashMap<>();       // column name -> field name
        List<String> names = new ArrayList<>();
        for (Object c : cols) {
            String n = c instanceof Map<?, ?> m ? String.valueOf(m.get("name")) : String.valueOf(c);
            String f = n.replaceAll("[^A-Za-z0-9_]", "_");
            if (f.isEmpty() || Character.isDigit(f.charAt(0))) {
                f = "c_" + f;
            }
            String base = f;
            for (int i = 2; field.containsValue(f); i++) {
                f = base + "_" + i;
            }
            field.put(n, f);
            names.add(n);
        }
        List<Map<String, Object>> objects = new ArrayList<>();
        for (Object r : rows) {
            Map<String, Object> o = new LinkedHashMap<>();
            if (r instanceof List<?> row) {
                for (int i = 0; i < names.size() && i < row.size(); i++) {
                    o.put(field.get(names.get(i)), row.get(i));
                }
            }
            objects.add(o);
        }
        Map<String, List<String>> w = v.wells() == null ? Map.of() : v.wells();
        if ("sunburst".equals(v.type()) || "icicle".equals(v.type())) {
            return partition(v, names, field, rows, levels, formats, w);
        }
        if ("matrix".equals(v.type())) {
            Map<String, Object> panel = MatrixWords.panel(v, field, formats);
            if (panel == null) {
                return null;
            }
            @SuppressWarnings("unchecked")
            List<String> by = (List<String>) panel.get("by"), across = (List<String>) panel.get("across");
            return new Mapped(panel, MatrixWords.rows(objects, by, across.isEmpty() ? null : across.get(0)), field, Map.of("totals", MatrixWords.totals(totalsLevels, field)));
        }
        Words words = new Words(field, formats, v, w);
        Map<String, Object> p = switch (v.type()) {
            case "table", "multirow-card" -> words.table(names);
            case "card" -> words.metric(false);
            case "kpi" -> words.metric(true);
            case "waterfall" -> words.waterfall();
            case "treemap" -> words.treemap();
            case "scatter", "bubble" -> words.scatter();
            default -> null;
        };
        return p == null ? null : new Mapped(p, objects, field);
    }

    /**
     * A sunburst or an icicle: the tree panel over one row per node. The rows of {@code levels} (the answer of each prefix of the axis, shortest first) are the inner nodes, the
     * answer's own rows the leaves: every figure is the server's, a node is named by the path of its values.
     */
    private static Mapped partition(Report.Visual v, List<String> names, Map<String, String> field, List<?> rows, List<?> levels, Map<String, String> formats,
            Map<String, List<String>> w) {
        List<String> axis = w.getOrDefault("axis", List.of());
        List<String> values = w.getOrDefault("values", List.of());
        List<String> colour = w.getOrDefault("colour", List.of());
        if (axis.isEmpty() || values.isEmpty()) {
            return null;
        }
        Map<String, Map<String, Object>> nodes = new LinkedHashMap<>();
        Map<String, Object> root = new LinkedHashMap<>();
        root.put("id", "root");
        root.put("parent", null);
        root.put("label", v.title() == null || v.title().isBlank() ? values.get(0) : v.title());
        nodes.put("root", root);
        List<List<?>> sets = new ArrayList<>();
        List<List<String>> columns = new ArrayList<>();
        if (levels != null) {
            for (Object l : levels) {
                if (l instanceof Map<?, ?> lm && lm.get("rows") instanceof List<?> lr && lm.get("columns") instanceof List<?> lc) {
                    sets.add(lr);
                    columns.add(lc.stream().map(c -> c instanceof Map<?, ?> m ? String.valueOf(m.get("name")) : String.valueOf(c)).toList());
                }
            }
        }
        sets.add(rows);
        columns.add(names);
        for (int d = 0; d < sets.size(); d++) {
            int depth = d == sets.size() - 1 ? axis.size() : d + 1;
            List<String> at = columns.get(d);
            for (Object r : sets.get(d)) {
                if (!(r instanceof List<?> row)) {
                    continue;
                }
                String parent = "root";
                for (int k = 0; k < depth && k < axis.size(); k++) {
                    int i = at.indexOf(axis.get(k));
                    String name = i < 0 || i >= row.size() ? "" : String.valueOf(row.get(i));
                    String id = parent + "|" + name;
                    Map<String, Object> n = nodes.computeIfAbsent(id, key -> new LinkedHashMap<>());
                    n.putIfAbsent("id", id);
                    n.putIfAbsent("parent", parent);
                    n.putIfAbsent("label", name);
                    parent = id;
                }
                Map<String, Object> n = nodes.get(parent);
                int vi = at.indexOf(values.get(0));
                if (vi >= 0 && vi < row.size() && depth == axis.size()) {
                    n.put("size", row.get(vi));
                }
                int ci = colour.isEmpty() ? -1 : at.indexOf(colour.get(0));
                if (ci >= 0 && ci < row.size()) {
                    n.put("colour", row.get(ci));
                }
            }
        }
        Map<String, Object> p = new LinkedHashMap<>();
        p.put("kind", "tree");
        p.put("node", "id");
        p.put("parent", "parent");
        p.put("label", "label");
        p.put("mode", v.type());
        p.put("open", -1);
        if (formats.containsKey(values.get(0))) {
            p.put("fmt", formats.get(values.get(0)));
        }
        Map<String, String> fields = new LinkedHashMap<>();
        fields.put(axis.get(0), "label");
        return new Mapped(p, new ArrayList<>(nodes.values()), fields);
    }

    private record Words(Map<String, String> field, Map<String, String> formats, Report.Visual v, Map<String, List<String>> wells) {

        private String first(String well) {
            List<String> l = wells.get(well);
            return l == null || l.isEmpty() || !field.containsKey(l.get(0)) ? null : l.get(0);
        }

        private static String label(String name) {
            String n = name.substring(name.lastIndexOf('.') + 1).replace('_', ' ').trim();
            return n.isEmpty() ? name : n;
        }

        private void put(Map<String, Object> p, String word, String column) {
            if (column != null) {
                p.put(word, field.get(column));
            }
        }

        private void fmt(Map<String, Object> p, String key, String column) {
            if (column != null && formats.containsKey(column)) {
                p.put(key, formats.get(column));
            }
        }

        /** The tone of a column's cells: the report's conditional rules on that measure, by the word of the colour (a red rule is {@code bad}); a template over the row. */
        private String tone(String column) {
            if (!(v.format() != null && v.format().get("conditional") instanceof List<?> rules)) {
                return null;
            }
            StringBuilder t = new StringBuilder();
            int open = 0;
            for (Object r : rules) {
                if (!(r instanceof Map<?, ?> m) || !column.equals(m.get("measure")) || !(m.get("value") instanceof Number n)) {
                    continue;
                }
                String op = switch (String.valueOf(m.get("op"))) {
                    case "lt" -> "<";
                    case "le" -> "<=";
                    case "gt" -> ">";
                    case "ge" -> ">=";
                    case "eq" -> "==";
                    case "ne" -> "!=";
                    default -> null;
                };
                String word = toneWord(String.valueOf(m.get("colour")));
                if (op != null && word != null) {
                    t.append("@.").append(field.get(column)).append(' ').append(op).append(' ').append(n).append(" ? '").append(word).append("' : ");
                    open++;
                }
            }
            return open == 0 ? null : "${" + t + "''}";
        }

        /** The tone word of a rule's colour: red is bad, green is ok, amber warn; another colour has no word (P5 key {@code toneRules}). */
        private static String toneWord(String hex) {
            if (hex == null || !hex.matches("#[0-9a-fA-F]{6}")) {
                return null;
            }
            int r = Integer.parseInt(hex.substring(1, 3), 16), g = Integer.parseInt(hex.substring(3, 5), 16), b = Integer.parseInt(hex.substring(5, 7), 16);
            if (r > g + 40 && r > b + 40 && g < 160) {
                return "bad";
            }
            if (g > r + 20 && g > b + 20) {
                return "ok";
            }
            return r > 180 && g > 120 && b < 100 ? "warn" : null;
        }

        Map<String, Object> table(List<String> names) {
            List<Object> columns = new ArrayList<>();
            for (String n : names) {
                Map<String, Object> c = new LinkedHashMap<>();
                c.put("label", label(n));
                c.put("bind", "@." + field.get(n));
                fmt(c, "fmt", n);
                String tone = tone(n);
                if (tone != null) {
                    c.put("tone", tone);
                }
                columns.add(c);
            }
            Map<String, Object> p = new LinkedHashMap<>();
            p.put("kind", "table");
            p.put("columns", columns);
            return p;
        }

        Map<String, Object> metric(boolean last) {
            String m = first("values");
            if (m == null) {
                return null;
            }
            Map<String, Object> p = new LinkedHashMap<>();
            String at = last ? "$.rows[-1]." : "$.rows[0].";
            p.put("kind", "metric");
            p.put("value", at + field.get(m));
            p.put("label", label(m));
            fmt(p, "fmt", m);
            String tone = tone(m);
            if (tone != null) {
                p.put("tone", tone);
            }
            String target = first("target");
            if (last && target != null && !"lower".equals(v.format() == null ? null : v.format().get("goodWhen"))) {
                p.put("delta", "(" + at + field.get(m) + " - " + at + field.get(target) + ") / abs(" + at + field.get(target) + ")");
                p.put("deltaFmt", "pct0");
                p.put("deltaTone", "sign");
                p.put("caption", "vs target");
            }
            return p;
        }

        Map<String, Object> waterfall() {
            String value = first("values");
            String label = first("axis");
            if (value == null || label == null) {
                return null;
            }
            Map<String, Object> p = new LinkedHashMap<>();
            p.put("kind", "waterfall");
            put(p, "label", label);
            put(p, "value", value);
            fmt(p, "fmt", value);
            return p;
        }

        Map<String, Object> treemap() {
            List<String> axis = wells.getOrDefault("axis", List.of());
            String value = first("values");
            if (axis.isEmpty() || value == null || !field.containsKey(axis.get(axis.size() - 1))) {
                return null;
            }
            Map<String, Object> p = new LinkedHashMap<>();
            p.put("kind", "treemap");
            put(p, "label", axis.get(axis.size() - 1));
            if (axis.size() > 1 && field.containsKey(axis.get(0))) {
                put(p, "group", axis.get(0));
            }
            put(p, "value", value);
            fmt(p, "fmt", value);
            return p;
        }

        Map<String, Object> scatter() {
            String x = first("x");
            String y = first("y");
            if (x == null || y == null) {
                return null;
            }
            Map<String, Object> p = new LinkedHashMap<>();
            p.put("kind", "scatter");
            put(p, "x", x);
            put(p, "y", y);
            put(p, "size", first("size"));
            put(p, "group", first("legend"));
            put(p, "label", first("details"));
            fmt(p, "fmt", y);
            fmt(p, "xFmt", x);
            p.put("xLabel", label(x));
            p.put("yLabel", label(y));
            return p;
        }
    }
}
