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

import com.ash.drishtiplatform.rachana.format.ToneWords;
import com.ash.drishtiplatform.rachana.model.Panel;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * The words of the ordinary panel a visual is, over the rows the host answered: which answer column is the {@code label}, the {@code value}, the {@code x}, the {@code y}
 * of the panel kind (Rachana SPEC 2.14.7: the lowered panel reads {@code rows: $.<entry>}). It reads the MIGRATED Sutra panel ({@link Source#of(Report.Visual, Panel, Map)}: its wells
 * with a field parameter's choice in place, and its {@code format}, the report's words as the migrator carried them), never the report's own visual. Naming only: no figure is computed,
 * no number formatted and no colour chosen here; a column's {@code fmt} is the name of a format of {@code formats.yaml}, and Rachana's Binder writes the cell text, the tone, the bar,
 * the level and the icon. A rule's colour is the nearest tone word of the theme ({@link ToneWords#nearest}; owner-approved visible change, the migrator's note MIG-003 names the
 * original colour). A field's name in the rows is the column's name made an identifier ({@code trade.DESK} is {@code trade_DESK}); {@link Mapped#fields} says which is which.
 */
final class PanelWords {

    private PanelWords() {}

    /**
     * The format keys (and wells) of a visual that {@link PanelWords} cannot carry into a panel yet, by visual type (shrink-only; the pre-drill check
     * {@code tools/check_old_builder_retired.py} refuses unless this is empty). A visual that USES one is painted by the old painter ({@code old:<TYPE>}), so nothing is lost
     * quietly. {@code well:<name>} is a well the old draw reads. Nothing is left on the matrix: a colour scale over several figures is one scale per figure ({@code pivot.values[].heat}).
     */
    static final Map<String, Set<String>> UNCARRIED = Map.of();

    /** The Perspective visuals: each is a {@code grid} panel with the explorer's {@code pivot} (Rachana 1.7, Elements 4.0.0), {@link Words#explorer}. */
    static final Set<String> EXPLORER_TYPES = Set.of("perspective-grid", "perspective-pivot", "perspective-chart");

    /** The chart a Perspective plugin name opens the explorer with: the line plugins a line, the heatmap its heatmap, every other plugin (the bars, the default) a bar; the explorer draws bar, line and heatmap only. */
    private static String explorerChart(Object plugin) {
        String p = plugin == null ? "" : String.valueOf(plugin);
        return p.contains("Line") ? "line" : "Heatmap".equals(p) ? "heatmap" : "bar";
    }

    /** The analytic-format keys each panel type reads (a key of {@code spec/1/analytic-format} is carried here, listed in {@link #UNCARRIED}, or in {@link #LOOK_ONLY}). */
    static final Map<String, Set<String>> CARRIED = Map.ofEntries(
            Map.entry("table", Set.of("numberFormat", "conditional", "dataBars", "totals", "rules")), Map.entry("multirow-card", Set.of("numberFormat", "conditional", "rules")),
            Map.entry("card", Set.of("numberFormat", "conditional", "rules")), Map.entry("kpi", Set.of("numberFormat", "conditional", "rules", "goodWhen")),
            Map.entry("gauge", Set.of("numberFormat", "conditional", "rules", "min", "max")), Map.entry("histogram", Set.of("numberFormat")),
            Map.entry("waterfall", Set.of("numberFormat")), Map.entry("treemap", Set.of("numberFormat")), Map.entry("scatter", Set.of("numberFormat")),
            Map.entry("bubble", Set.of("numberFormat")), Map.entry("sunburst", Set.of("numberFormat", "colour")), Map.entry("icicle", Set.of("numberFormat", "colour")),
            Map.entry("bar", Set.of("numberFormat", "stacked", "percent", "axisTitles", "labels", "labelDensity", "labelPosition", "valueAxis", "categoryAxis", "legend", "colour", "seriesColours", "multiples", "period", "conditional", "rules")),
            Map.entry("column", Set.of("numberFormat", "stacked", "percent", "axisTitles", "labels", "labelDensity", "labelPosition", "valueAxis", "categoryAxis", "legend", "colour", "seriesColours", "multiples", "period", "conditional", "rules")),
            Map.entry("line", Set.of("numberFormat", "axisTitles", "labels", "smooth", "labelDensity", "labelPosition", "valueAxis", "categoryAxis", "legend", "colour", "seriesColours", "multiples", "period")),
            Map.entry("area", Set.of("numberFormat", "stacked", "percent", "axisTitles", "labels", "smooth", "labelDensity", "labelPosition", "valueAxis", "categoryAxis", "legend", "colour", "seriesColours", "multiples", "period")),
            Map.entry("combo", Set.of("numberFormat", "axisTitles", "labels", "smooth", "labelDensity", "labelPosition", "valueAxis", "categoryAxis", "legend", "colour", "seriesColours", "multiples", "period")),
            Map.entry("pie", Set.of("numberFormat", "labels", "labelStyle", "legend", "colour", "seriesColours")), Map.entry("donut", Set.of("numberFormat", "labels", "labelStyle", "legend", "colour", "seriesColours")),
            Map.entry("funnel", Set.of("numberFormat", "labels", "labelStyle", "colour", "seriesColours")), Map.entry("calendar", Set.of("numberFormat", "labels", "colour")),
            Map.entry("heatmap", Set.of("numberFormat", "labels", "legend", "colour")),
            Map.entry("map", Set.of("numberFormat", "level", "drill")), Map.entry("live-chart", Set.of("numberFormat", "window", "smooth")), Map.entry("box", Set.of("numberFormat", "axisTitles")),
            Map.entry("matrix", Set.of("numberFormat", "subtotals", "rowSubtotals", "columnSubtotals", "stepped", "expandTo", "valuesOn", "dataBars", "rules", "conditional")));

    /** Looks the Elements painter owns (theme, frame, legend, labels); named so that a new analytic-format key cannot slip past the guard unseen. */
    static final Set<String> LOOK_ONLY = Set.of("rowBanding", "wrap", "fontSize", "calloutSize", "showLabel", "labels", "colour", "labelStyle", "legend", "seriesColours",
            "axisTitles", "bins", "mode", "level", "drill");

    /**
     * What a panel is made from: the visual's type (the migrated panel's kind alone does not tell a card from a kpi), its id and title, its wells and its format. From the migrated
     * Sutra panel for every visual a report serves; from the report's visual only for a statement's band, which has no Sutra.
     */
    record Source(String type, String id, String title, Map<String, List<String>> wells, Map<String, Object> format, boolean spark) {

        /** The panel as the report's visual wrote it (a statement's band). */
        static Source of(Report.Visual v) {
            return new Source(v.type(), v.id(), v.title(), v.wells() == null ? Map.of() : v.wells(), v.format() == null ? Map.of() : v.format(), v.wells() != null && v.wells().get("axis") != null && !v.wells().get("axis").isEmpty());
        }

        /** The source with its one axis field named {@code axis}: a drilled hierarchy answers the next level's column in place of the axis the visual wrote. */
        Source withAxis(String axis) {
            Map<String, List<String>> w = new LinkedHashMap<>(wells);
            w.put("axis", List.of(axis));
            return new Source(type, id, title, w, format, spark);
        }

        /** The migrated Sutra panel of the visual; {@code params} is the field each field-parameter control names ({@code LoweredHost.params}, the one resolver). */
        @SuppressWarnings("unchecked")
        static Source of(Report.Visual v, Panel panel, Map<String, String> params) {
            if (panel == null) {
                return of(v);
            }
            Map<String, List<String>> wells = new LinkedHashMap<>();
            if (panel.options().get("wells") instanceof Map<?, ?> in) {
                for (Map.Entry<?, ?> e : in.entrySet()) {
                    List<String> names = new ArrayList<>();
                    if (e.getValue() instanceof List<?> l) {
                        for (Object item : l) {
                            String name = item instanceof Map<?, ?> m && m.get("param") != null ? params == null ? null : params.get(String.valueOf(m.get("param"))) : String.valueOf(item);
                            if (name != null) {
                                names.add(name);
                            }
                        }
                    }
                    wells.put(String.valueOf(e.getKey()), names);
                }
            }
            Map<String, Object> format = panel.options().get("format") instanceof Map<?, ?> f ? (Map<String, Object>) f : Map.of();
            return new Source(v.type(), v.id(), v.title(), wells, format, panel.options().get("spark") != null);          // the 1.7 metric key spark is the old kpi's axis well
        }
    }

    /** What the engine worked out over all the rows: the figure of each measure (by column name) of the grand total, or empty. */
    record Totals(Map<String, Object> row) {
        static final Totals NONE = new Totals(Map.of());
    }

    /** The uncarried keys the visual uses, in words (empty: the panel carries the visual whole). {@code rows} is the number of rows of the answer. */
    static List<String> uncarriedUsed(Source v, int rows) {
        Set<String> listed = UNCARRIED.get(v.type());
        List<String> used = new ArrayList<>();
        if (listed == null) {
            return used;
        }
        for (String key : listed.stream().sorted().toList()) {
            if (key.startsWith("well:") && !v.wells().getOrDefault(key.substring(5), List.of()).isEmpty()) {
                used.add(key);
            } else if (!key.startsWith("well:") && v.format().get(key) != null) {
                used.add(key);                                     // a format key the panel has no word for: the old painter draws the visual
            }
        }
        return used;
    }

    /** The tone word of a node's colour figure: the old sunburst's status, {@code bad} from {@code badAt} (default 1), {@code warn} from {@code warnAt} (default 0.9), else {@code ok}; none for a non-number. */
    private static String status(Object v, Map<String, Object> format) {
        if (!(v instanceof Number n)) {
            return null;
        }
        double warn = format.get("warnAt") instanceof Number w ? w.doubleValue() : 0.9, bad = format.get("badAt") instanceof Number b ? b.doubleValue() : 1;
        return n.doubleValue() >= bad ? "bad" : n.doubleValue() >= warn ? "warn" : "ok";
    }

    /** The tone word nearest to a hex colour (a rule's colour is a tone, never a colour: owner-approved 2026-12-12); null for a text that is not a hex colour. */
    static String toneOf(String hex) {
        if (hex == null || !hex.matches("#([0-9a-fA-F]{3}|[0-9a-fA-F]{6})")) {
            return null;
        }
        String tone = ToneWords.nearest(hex).tone();
        return "muted".equals(tone) ? null : tone;           // the ViewModel's tones (Tones.NAMES) have no muted: a grey rule draws no tone
    }

    /** The field names of the figures of a matrix panel's {@code values}. */
    private static List<String> measureFields(Map<String, Object> panel) {
        List<String> out = new ArrayList<>();
        for (Object o : (List<?>) panel.get("values")) {
            out.add(String.valueOf(((Map<?, ?>) o).get("field")));
        }
        return out;
    }

    /** The field name of a column name: its characters outside letters, digits and underscore are underscores, and it never starts with a digit (the first of the names a column goes by). */
    static String fieldName(String column) {
        String f = column.replaceAll("[^A-Za-z0-9_]", "_");
        return f.isEmpty() || Character.isDigit(f.charAt(0)) ? "c_" + f : f;
    }

    /** The panel's words (kind and options, no id or title), the rows as objects by field name, and the field names by column name. */
    record Mapped(Map<String, Object> panel, List<Map<String, Object>> rows, Map<String, String> fields, Map<String, Object> totals, List<Map<String, Object>> matrixTotals) {

        Mapped(Map<String, Object> panel, List<Map<String, Object>> rows, Map<String, String> fields, Map<String, Object> totals) {
            this(panel, rows, fields, totals, null);
        }
    }

    /**
     * The ordinary panel of a visual type, or null when its words are not known (the type is then not painted from a ViewModel).
     *
     * @param measures the names of the dataset's measures (a table's total row is those of its columns that are)
     * @param totals the engine's grand total ({@code table.totalFrom}), by column name
     * @param totalsLevels the answer's {@code totals}: the engine's subtotals and totals of a matrix, level by level
     */
    static Mapped of(Source v, List<?> cols, List<?> rows, List<?> levels, Map<String, String> formats, Set<String> measures, Totals totals) {
        return of(v, cols, rows, levels, formats, measures, totals, ChartWords.Extras.NONE, List.of());
    }

    /** As above; {@code extras} is what a chart's rows carry besides the answer's own: the highlighted part and this visual's selection. */
    static Mapped of(Source v, List<?> cols, List<?> rows, List<?> levels, Map<String, String> formats, Set<String> measures, Totals totals, ChartWords.Extras extras, List<?> totalsLevels) {
        Map<String, String> field = new LinkedHashMap<>();       // column name -> field name
        List<String> names = new ArrayList<>();
        for (Object c : cols) {
            String n = c instanceof Map<?, ?> m ? String.valueOf(m.get("name")) : String.valueOf(c);
            // a matrix names its row and column fields in its header: they go by the label a table column carries (the column name after its table, as Words.label gives it), not by the
            // field name of the whole column (trade_CURRENCY); the field names stay a unique key of the row, and the page reads them back through the field map
            boolean head = "matrix".equals(v.type()) && (v.wells().getOrDefault("rows", List.of()).contains(n) || v.wells().getOrDefault("columns", List.of()).contains(n));
            String f = fieldName(head && n.lastIndexOf('.') >= 0 && n.lastIndexOf('.') < n.length() - 1 ? n.substring(n.lastIndexOf('.') + 1) : n);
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
        Map<String, List<String>> w = v.wells();
        if ("sunburst".equals(v.type()) || "icicle".equals(v.type())) {
            return partition(v, names, field, rows, levels, formats, w);
        }
        if ("map".equals(v.type())) {
            Map<String, Object> map = MapWords.panel(v, field);
            return map == null ? null : new Mapped(map, objects, field, Map.of());
        }
        if ("live-chart".equals(v.type())) {
            return ChartWords.live(v, field, objects, formats);
        }
        if ("box".equals(v.type())) {
            Map<String, Object> box = ChartWords.box(v, field, names, objects, formats, formats.get("min"));
            return box == null ? null : new Mapped(box, objects, field, Map.of());
        }
        if (ChartWords.TYPES.contains(v.type())) {
            Map<String, Object> chart = ChartWords.panel(v, field, names, objects, rows, formats, extras);
            return chart == null ? null : new Mapped(chart, objects, field, Map.of());
        }
        if ("matrix".equals(v.type())) {
            Map<String, Object> panel = MatrixWords.panel(v, field, formats);
            if (panel == null) {
                return null;
            }
            @SuppressWarnings("unchecked")
            List<String> by = (List<String>) panel.get("by"), across = (List<String>) panel.get("across");
            new Words(field, formats, v, w, rows.size()).matrixFigures(panel, w.getOrDefault("values", List.of()).stream().filter(field::containsKey).toList());
            return new Mapped(panel, MatrixWords.rows(objects, by, across.isEmpty() ? null : across.get(0), measureFields(panel)), field, Map.of(), MatrixWords.totals(totalsLevels, field));
        }
        Words words = new Words(field, formats, v, w, rows.size());
        Map<String, Object> trow = new LinkedHashMap<>();                                    // the engine's grand total by column name
        totals.row().forEach((c, x) -> {
            if (field.containsKey(c)) {
                trow.put(field.get(c), x);
            }
        });
        Map<String, Object> p = switch (v.type()) {
            case "table", "multirow-card" -> words.table(names, measures, trow);
            case "card" -> words.metric(false);
            case "kpi" -> words.metric(true);
            case "gauge" -> words.gauge();
            case "perspective-grid", "perspective-pivot", "perspective-chart" -> words.explorer(names);
            case "histogram" -> words.histogram();
            case "waterfall" -> words.waterfall();
            case "treemap" -> words.treemap();
            case "scatter", "bubble" -> words.scatter();
            default -> null;
        };
        if (p == null) {
            return null;
        }
        return new Mapped(p, objects, field, p.containsKey("totalFrom") ? trow : Map.of());
    }

    /**
     * A sunburst or an icicle: the tree panel over one row per node. The rows of {@code levels} (the answer of each prefix of the axis, shortest first) are the inner nodes, the
     * answer's own rows the leaves: every figure is the server's, a node is named by the path of its values.
     */
    private static Mapped partition(Source v, List<String> names, Map<String, String> field, List<?> rows, List<?> levels, Map<String, String> formats,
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
                    n.put("tone", status(row.get(ci), v.format()));      // the old page's status of the figure: within (ok), near (warn), over (bad)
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
        if (!colour.isEmpty()) {
            p.put("toneBy", "tone");
        }
        if (formats.containsKey(values.get(0))) {
            p.put("fmt", formats.get(values.get(0)));
        }
        Map<String, String> fields = new LinkedHashMap<>();
        fields.put(axis.get(0), "label");
        return new Mapped(p, new ArrayList<>(nodes.values()), fields, Map.of());
    }

    private record Words(Map<String, String> field, Map<String, String> formats, Source v, Map<String, List<String>> wells, int rows) {

        private Map<String, Object> format() {
            return v.format();
        }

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

        private List<Map<?, ?>> rules(String key) {
            List<Map<?, ?>> out = new ArrayList<>();
            if (format().get(key) instanceof List<?> l) {
                l.stream().filter(r -> r instanceof Map<?, ?>).forEach(r -> out.add((Map<?, ?>) r));
            }
            return out;
        }

        private static String num(Object n) {
            return n instanceof Number x ? new BigDecimal(String.valueOf(x)).toPlainString() : null;
        }

        private static String quoted(String s) {
            return s.indexOf('\'') >= 0 || s.indexOf('\\') >= 0 ? null : "'" + s + "'";
        }

        /** The test of a rule's operator over an expression, or null when it has no form. */
        private static String test(String op, String at, Object value, Object to) {
            String a = num(value);
            if (a == null) {
                return null;
            }
            return switch (op) {
                case "lt" -> at + " < " + a;
                case "le" -> at + " <= " + a;
                case "gt" -> at + " > " + a;
                case "ge" -> at + " >= " + a;
                case "eq" -> at + " == " + a;
                case "ne" -> at + " != " + a;
                case "between" -> num(to) == null ? null : "(" + at + " >= " + a + " && " + at + " <= " + num(to) + ")";
                default -> null;
            };
        }

        /**
         * The tone of a column's cells: the report's rules on that column, as a template over the row ({@code ${<test> ? 'bad' : ... ''}}). The rule's colour is the tone word nearest to it
         * ({@link #toneOf}); a rule with no colour is bad, as the old page drew it. The old page let a later rule override an earlier one and the short form {@code conditional} win by
         * its first hit, so the rules come last-first, then the short form in order. A colour per value reads the figure as text. Null when the column has no tone rule.
         */
        private String tone(String column) {
            return tone(column, "@.");
        }

        /** {@link #tone(String)} over the figure at {@code s} ({@code @.} for a cell of a row, {@code $.rows[0].} for the figure of a metric). */
        private String tone(String column, String s) {
            String f = field.get(column);
            StringBuilder t = new StringBuilder();
            int open = 0;
            List<Map<?, ?>> list = rules("rules");
            for (int i = list.size() - 1; i >= 0; i--) {
                Map<?, ?> r = list.get(i);
                if (!column.equals(r.get("apply"))) {
                    continue;
                }
                String type = String.valueOf(r.get("type"));
                if ("rule".equals(type)) {
                    String on = r.get("on") != null && field.containsKey(String.valueOf(r.get("on"))) ? field.get(String.valueOf(r.get("on"))) : f;
                    String word = r.get("background") != null && toneOf(String.valueOf(r.get("background"))) != null ? toneOf(String.valueOf(r.get("background")))
                            : r.get("colour") != null ? toneOf(String.valueOf(r.get("colour"))) : "bad";
                    String cond = test(String.valueOf(r.get("op")), s + on, r.get("value"), r.get("to"));
                    if (cond != null && word != null) {
                        t.append(cond).append(" ? '").append(word).append("' : ");
                        open++;
                    }
                } else if ("values".equals(type) && r.get("colours") instanceof Map<?, ?> cs) {
                    for (Map.Entry<?, ?> e : cs.entrySet()) {
                        String word = toneOf(String.valueOf(e.getValue()));
                        String q = quoted(String.valueOf(e.getKey()));
                        if (word != null && q != null) {
                            t.append("string(").append(s).append(f).append(") == ").append(q).append(" ? '").append(word).append("' : ");
                            open++;
                        }
                    }
                } else if ("icons".equals(type)) {
                    String lead = iconTone(r, f, s);
                    if (lead != null) {
                        t.append(lead);
                        open++;
                    }
                }
            }
            for (Map<?, ?> r : rules("conditional")) {
                String word = toneOf(String.valueOf(r.get("colour")));
                String cond = column.equals(r.get("measure")) ? test(String.valueOf(r.get("op")), s + f, r.get("value"), null) : null;
                if (cond != null && word != null) {
                    t.append(cond).append(" ? '").append(word).append("' : ");
                    open++;
                }
            }
            return open == 0 ? null : "${" + t + "''}";
        }

        private static final Map<String, List<String>> ICON_SETS = Map.of("arrows", List.of("arrow-down", "arrow-right", "arrow-up"), "traffic", List.of("circle", "circle", "circle"),
                "signs", List.of("x-circle", "alert-circle", "check-circle"), "flags", List.of("flag", "flag", "flag"));

        /** The level of an icon rule: 0, 1 or 2 by its thresholds, as an expression over the figure {@code at}, or null when the rule has none. */
        private static String level(Map<?, ?> r, String at) {
            if (!(r.get("thresholds") instanceof List<?> t) || t.isEmpty() || num(t.get(0)) == null) {
                return null;
            }
            return t.size() > 1 && num(t.get(1)) != null ? "(" + at + " < " + num(t.get(0)) + " ? 0 : " + at + " < " + num(t.get(1)) + " ? 1 : 2)" : "(" + at + " < " + num(t.get(0)) + " ? 0 : 2)";
        }

        /** An icon rule's glyphs that look alike (traffic, flags) say their level by tone, as the old page coloured them; the others by the glyph alone. */
        private String iconTone(Map<?, ?> r, String f, String s) {
            String set = String.valueOf(r.get("icons"));
            String at = s + (r.get("on") != null && field.containsKey(String.valueOf(r.get("on"))) ? field.get(String.valueOf(r.get("on"))) : f);
            String lv = level(r, at);
            if (lv == null || !("traffic".equals(set) || "flags".equals(set))) {
                return null;
            }
            return lv + " == 0 ? '" + (Boolean.TRUE.equals(r.get("reverse")) ? "ok" : "bad") + "' : " + lv + " == 1 ? 'warn' : '" + (Boolean.TRUE.equals(r.get("reverse")) ? "bad" : "ok") + "' : ";
        }

        /** A column's icon: the name of an icon of {@code icons.yaml} by the rule's thresholds, as an expression over the row; null when the column has no icon rule. */
        private String icon(String column) {
            return icon(column, "@.");
        }

        /** {@link #icon(String)} over the figure at {@code s}. */
        private String icon(String column, String s) {
            String f = field.get(column);
            for (Map<?, ?> r : rules("rules")) {
                if (!column.equals(r.get("apply")) || !"icons".equals(String.valueOf(r.get("type")))) {
                    continue;
                }
                String at = s + (r.get("on") != null && field.containsKey(String.valueOf(r.get("on"))) ? field.get(String.valueOf(r.get("on"))) : f);
                String lv = level(r, at);
                if (lv == null) {
                    continue;
                }
                List<String> set = ICON_SETS.getOrDefault(String.valueOf(r.get("icons")), ICON_SETS.get("arrows"));
                boolean reverse = Boolean.TRUE.equals(r.get("reverse"));
                return lv + " == 0 ? '" + set.get(reverse ? 2 : 0) + "' : " + lv + " == 1 ? '" + set.get(1) + "' : '" + set.get(reverse ? 0 : 2) + "'";
            }
            return null;
        }

        /**
         * The figures of a matrix carry their own words (Rachana 1.7 {@code pivot.values[]}): {@code bar} for a column of {@code dataBars}, {@code heat} for a gradient rule (each figure
         * its own colour scale, also with several figures), {@code tone} and {@code icon} as templates and expressions over the cell's own row ({@code agg: none}).
         */
        @SuppressWarnings("unchecked")
        void matrixFigures(Map<String, Object> panel, List<String> measures) {
            List<Object> values = (List<Object>) panel.get("values");
            List<?> bars = format().get("dataBars") instanceof List<?> l ? l : List.of();
            for (int i = 0; i < values.size() && i < measures.size(); i++) {
                Map<String, Object> one = (Map<String, Object>) values.get(i);
                String m = measures.get(i);
                String tone = tone(m, "@.");
                if (tone != null) {
                    one.put("tone", tone);
                }
                String icon = icon(m, "@.");
                if (icon != null) {
                    one.put("icon", icon);
                }
                if (bars.contains(m)) {
                    one.put("bar", true);
                }
                if (heat(m)) {
                    one.put("heat", true);
                }
            }
        }

        private boolean heat(String column) {
            return rules("rules").stream().anyMatch(r -> column.equals(r.get("apply")) && "gradient".equals(String.valueOf(r.get("type"))));
        }

        Map<String, Object> table(List<String> names, Set<String> measures, Map<String, Object> totals) {
            boolean totalled = Boolean.TRUE.equals(format().get("totals")) && !totals.isEmpty();
            List<?> bars = format().get("dataBars") instanceof List<?> l ? l : List.of();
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
                if (bars.contains(n)) {
                    c.put("bar", true);
                }
                if (heat(n)) {
                    c.put("heat", true);
                }
                String icon = icon(n);
                if (icon != null) {
                    c.put("icon", icon);
                }
                if (totalled && measures.contains(n) && totals.containsKey(field.get(n))) {
                    c.put("total", true);
                }
                columns.add(c);
            }
            Map<String, Object> p = new LinkedHashMap<>();
            p.put("kind", "table");
            p.put("columns", columns);
            if (columns.stream().anyMatch(c -> Boolean.TRUE.equals(((Map<?, ?>) c).get("total")))) {
                p.put("totalFrom", "$.totals");
            }
            return p;
        }

        /** The answer column a well entry names: the entry as written, else the column of that name after its table (a Perspective answer names its columns as the table does, {@code DESK} for {@code trade.DESK}). */
        private String column(String entry) {
            if (field.containsKey(entry)) {
                return entry;
            }
            String bare = entry.substring(entry.lastIndexOf('.') + 1);
            return field.keySet().stream().filter(c -> c.substring(c.lastIndexOf('.') + 1).equals(bare)).findFirst().orElse(null);
        }

        private List<String> fieldsOf(String well, int most) {
            List<String> out = new ArrayList<>();
            for (String e : wells.getOrDefault(well, List.of())) {
                String c = column(e);
                if (c != null && !out.contains(field.get(c)) && out.size() < most) {
                    out.add(field.get(c));
                }
            }
            return out;
        }

        /**
         * A Perspective visual as the explorer: a {@code grid} panel of every column of the answer (the server's rows are the window the reader regroups; nothing is added up by the page) with the
         * key {@code pivot}: {@code true} for the grid; for a pivot or a chart the rows, columns and values its wells name (at most four row and four column levels, six values) and, for a chart,
         * the chart the explorer opens with ({@link #explorerChart} of {@code format.plugin}).
         */
        Map<String, Object> explorer(List<String> names) {
            List<Object> columns = new ArrayList<>();
            for (String n : names) {
                Map<String, Object> c = new LinkedHashMap<>();
                c.put("label", label(n));
                c.put("bind", "@." + field.get(n));
                fmt(c, "fmt", n);
                columns.add(c);
            }
            Map<String, Object> p = new LinkedHashMap<>();
            p.put("kind", "grid");
            p.put("columns", columns);
            if ("perspective-grid".equals(v.type())) {
                p.put("pivot", true);
                return p;
            }
            Map<String, Object> pivot = new LinkedHashMap<>();
            List<String> rowFields = fieldsOf("rows", 4), colFields = fieldsOf("columns", 4), valueFields = fieldsOf("values", 6);
            if (!rowFields.isEmpty()) {
                pivot.put("rows", rowFields);
            }
            if (!colFields.isEmpty()) {
                pivot.put("columns", colFields);
            }
            if (!valueFields.isEmpty()) {
                pivot.put("values", valueFields.stream().map(f -> (Object) new LinkedHashMap<>(Map.of("field", f))).toList());
            }
            if ("perspective-chart".equals(v.type())) {
                pivot.put("chart", explorerChart(format().get("plugin")));
            }
            p.put("pivot", pivot.isEmpty() ? (Object) Boolean.TRUE : pivot);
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
            String tone = tone(m, at);
            if (tone != null) {
                p.put("tone", tone);
            }
            String icon = icon(m, at);
            if (icon != null) {
                p.put("valueIcon", icon);                                            // the icon rule's level beside the figure (Rachana 1.7 metric.valueIcon); the header's icon stays `icon`
            }
            String target = first("target");
            if (last && target != null) {
                String v = at + field.get(m);
                String t = at + field.get(target);
                p.put("delta", t + " != 0 ? round((" + v + " - " + t + ") / abs(" + t + "), 3) : null");     // the old line: the percent off the target, to one decimal
                p.put("deltaFmt", "pct");
                p.put("goodWhen", "lower".equals(format().get("goodWhen")) ? "lower" : "higher");
                p.put("caption", "${" + t + " != 0 ? 'vs target ' + fmt(" + t + ", '" + formats.getOrDefault(m, "amount") + "') : ''}");
            }
            if (last && v.spark() && rows >= 2) {
                p.put("spark", "$.rows[*]." + field.get(m));                       // a visual of a statement's band keeps the axis well the migrator drops
            }
            return p;
        }

        /** The dial: the first row's figure printed in the measure's format, from {@code format.min} (default 0) to {@code format.max}, else 1.25 x the target, else 1.25 x the figure (at least 1). */
        Map<String, Object> gauge() {
            String m = first("values");
            if (m == null) {
                return null;
            }
            String value = "$.rows[0]." + field.get(m);
            String target = first("target");
            Map<String, Object> p = new LinkedHashMap<>();
            p.put("kind", "gauge");
            p.put("value", value);
            p.put("label", label(m));
            String max = num(format().get("max"));
            p.put("max", max != null ? max : target != null ? "$.rows[0]." + field.get(target) + " * 1.25" : "greatest(abs(" + value + ") * 1.25, 1)");
            if (num(format().get("min")) != null) {
                p.put("min", num(format().get("min")));
            }
            p.put("show", "value");
            fmt(p, "fmt", m);
            p.put("tone", "link");                                                   // the old dial was one colour: the painter's own 80 and 100 per cent tones stay off
            return p;
        }

        /** A histogram of the bins the server computed: each row one bin ({@code from}, {@code to}, {@code count}). */
        Map<String, Object> histogram() {
            if (!field.containsKey("from") || !field.containsKey("to") || !field.containsKey("count")) {
                return null;
            }
            Map<String, Object> p = new LinkedHashMap<>();
            p.put("kind", "histogram");
            p.put("from", field.get("from"));
            p.put("to", field.get("to"));
            p.put("count", field.get("count"));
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
            // the old painter always closed a waterfall with a bar named Total at the running sum
            p.put("sum", "Total");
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
