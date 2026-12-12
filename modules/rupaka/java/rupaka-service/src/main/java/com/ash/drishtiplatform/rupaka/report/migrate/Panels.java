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

import static com.ash.drishtiplatform.rupaka.report.migrate.ReportMigrator.list;
import static com.ash.drishtiplatform.rupaka.report.migrate.ReportMigrator.map;
import static com.ash.drishtiplatform.rupaka.report.migrate.ReportMigrator.put;
import static com.ash.drishtiplatform.rupaka.report.migrate.ReportMigrator.str;

import com.ash.drishtiplatform.rupaka.report.FieldParams;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * One report visual to one panel of the Sutra (C3 section 2.3): its kind from {@link Kinds}, its wells, filters, sort, limit, drill-through,
 * tooltip, format and place as the profile's panel keys, its text, image or button as the Core panel that carries it, and a host kind
 * ({@code rupaka.<type>}) with the report's keys as written. Stateless; the id maps and the notes are the migrator's.
 */
final class Panels {

    private static final Set<String> VISUAL = Set.of("id", "type", "title", "at", "wells", "filters", "sort", "limit", "hierarchy", "drillthrough", "format", "text",
            "src", "alt", "interacts", "action", "dataset", "tooltip", "from", "alert");
    private static final List<String> WELLS = List.of("axis", "legend", "split", "rows", "columns", "details", "location", "latitude", "longitude", "key", "values",
            "secondary", "target", "x", "y", "size", "colour");

    private static final String SPARK = "spark";

    private Panels() {}

    static Map<String, Object> build(ReportMigrator m, Map<String, Object> v, String page, String at) {
        String type = str(v.get("type"));
        v.keySet().stream().filter(k -> !VISUAL.contains(k)).forEach(k -> m.addNote("MIG-001", at + "." + k, "the key '" + k + "' is not part of the report grammar and is dropped"));
        Kinds k = Kinds.of(type);
        boolean host = k == null;
        Map<String, Object> p = new LinkedHashMap<>();
        p.put("id", m.panelOf(page, str(v.get("id"))));
        p.put("kind", host ? "rupaka." + type : k.kind());
        if (!host) {
            if (k.type() != null) {
                p.put("type", k.type());
            }
            p.putAll(k.extra());
            if (k.note() != null) {
                m.addNote("MIG-004", at + ".type", "the visual '" + str(v.get("id")) + "' (" + type + "): " + k.note());
            }
        }
        boolean button = "button".equals(type);
        put(p, "title", button ? "" : str(v.get("title")));
        Map<String, Object> grid = map(v.get("at"));
        Map<String, Object> place = new LinkedHashMap<>();
        for (String c : List.of("x", "y", "w", "h")) {
            place.put(c, grid.get(c) instanceof Number n ? n.intValue() : 0);
        }
        p.put("at", place);
        Map<String, Object> wells = wells(m, v, type, host ? null : k, at);
        if (wells.get(SPARK) != null) {
            p.put(SPARK, wells.remove(SPARK));                                   // a kpi's axis is the metric key spark
        }
        if (!wells.isEmpty()) {
            p.put("wells", wells);
        }
        List<Object> filters = m.filtersOf(v.get("filters"), at + ".filters");
        if (!filters.isEmpty()) {
            p.put("filters", filters);
        }
        sortAndLimit(m, v, p, !wells.isEmpty(), at);
        put(p, "hierarchy", str(v.get("hierarchy")));
        if (v.get("drillthrough") instanceof Map<?, ?> d) {
            Map<String, Object> to = new LinkedHashMap<>();
            to.put("page", m.pageId(str(d.get("page"))));
            put(to, "field", str(d.get("field")));
            p.put("drill-to", to);
        }
        if (Boolean.FALSE.equals(v.get("interacts"))) {
            p.put("interact", "none");          // GL1: the 1.6 key interacts: false is interact: none (SPEC 2.15.5)
        }
        String tip = str(v.get("tooltip"));
        if (!tip.isBlank()) {
            p.put("tooltip", m.pageId(tip));
        }
        String ds = str(v.get("dataset"));
        if (!ds.isBlank()) {
            p.put("model", "table:" + m.tableName(ds));
        }
        put(p, "alt", str(v.get("alt")));
        if (v.get("format") instanceof Map<?, ?> f && !f.isEmpty()) {
            p.put("format", f);
            if (Set.of("table", "multirow-card", "card", "kpi").contains(type)) {
                colours(m, type, f, at + ".format");
            }
        }
        switch (type) {
            case "text" -> put(p, "text", str(v.get("text")));
            case "button" -> button(m, v, p, page, at);
            case "tile" -> tile(m, v, p, at);
            default -> { }
        }
        if ("image".equals(type)) {
            if (str(v.get("src")).isBlank()) {
                m.addRefusal("MIG-106", at + ".src", "the host kind rupaka.image needs the option 'src' (text): a path under /static/ or a data:image/ address");
            }
            put(p, "src", str(v.get("src")));
            m.addNote("MIG-004", at + ".type", "the visual '" + str(v.get("id")) + "' (image) is the host kind rupaka.image: a Sutra's image panel takes a handle the host resolves, never an address");
        }
        if (!host && !Set.of("text", "button").contains(type)) {
            leftovers(m, v, at, "text", "src", "action", "from", "alert");
        } else if (!host) {
            leftovers(m, v, at, type.equals("text") ? "" : "text", "src", type.equals("button") ? "" : "action", "from", "alert");
        } else if (!"tile".equals(type)) {
            leftovers(m, v, at, "image".equals(type) ? "" : "src", "from", "alert");
        }
        return p;
    }

    /**
     * A rule's colour is a tone in a Sutra (owner-approved 2026-12-12: the ViewModel carries no hex colour): every hex colour of the conditional formatting is shown as the nearest tone
     * word of the theme ({@code ToneWords.nearest}), and each is a note that names the colour written, so the change is never silent. A gradient is the colour scale
     * ({@code heat}) of a table column and of a matrix with one figure; a card has none. An icon rule is the icon of its level (a table column's, a matrix figure's, a card's {@code valueIcon}),
     * and a tone for the glyphs that look alike (traffic, flags).
     */
    private static void colours(ReportMigrator m, String type, Map<?, ?> f, String at) {
        if (f.get("conditional") instanceof List<?> rules) {
            for (int i = 0; i < rules.size(); i++) {
                if (rules.get(i) instanceof Map<?, ?> r && r.get("colour") != null) {
                    tone(m, at + ".conditional[" + i + "].colour", String.valueOf(r.get("colour")));
                }
            }
        }
        if (!(f.get("rules") instanceof List<?> rules)) {
            return;
        }
        for (int i = 0; i < rules.size(); i++) {
            if (!(rules.get(i) instanceof Map<?, ?> r)) {
                continue;
            }
            String where = at + ".rules[" + i + "]";
            switch (str(r.get("type"))) {
                case "rule" -> {
                    for (String k : List.of("colour", "background")) {
                        if (r.get(k) != null) {
                            tone(m, where + "." + k, str(r.get(k)));
                        }
                    }
                }
                case "values" -> {
                    if (r.get("colours") instanceof Map<?, ?> cs) {
                        cs.forEach((value, hex) -> tone(m, where + ".colours." + value, str(hex)));
                    }
                }
                case "gradient" -> m.addNote("MIG-003", where, "the colour scale (" + str(r.get("min")) + (r.get("mid") == null ? "" : ", " + str(r.get("mid"))) + ", " + str(r.get("max")) + ") "
                        + (Set.of("table", "matrix").contains(type) ? "is the theme's colour scale (heat): the server writes where each figure lies between the column's smallest and largest"
                        : "has no form on a '" + type + "' visual and is not drawn"));
                case "icons" -> m.addNote("MIG-003", where, "the icon rule (" + str(r.get("icons")) + ") is the icon of its level (" + ("card".equals(type) || "kpi".equals(type)
                        ? "beside the figure: the metric's valueIcon" : "in the cell") + "); the icon's colour is the theme's");
                default -> { }
            }
        }
    }

    /** The note of one hex colour of a rule: it is shown as the nearest tone word of the theme (or none, when the nearest tone is a grey the ViewModel has no word for). */
    private static void tone(ReportMigrator m, String at, String hex) {
        if (!hex.matches("#([0-9a-fA-F]{3}|[0-9a-fA-F]{6})")) {
            return;
        }
        String word = com.ash.drishtiplatform.rupaka.report.SutraViews.toneOf(hex);
        m.addNote("MIG-003", at, "the colour " + hex + " is shown as " + (word == null ? "no tone (its nearest tone of the theme is a grey the ViewModel has no word for)" : "the tone '" + word + "'")
                + " (the nearest tone of the theme: a rule's colour is a tone word in a Sutra)");
    }

    /** A key the target kind has nowhere to put is never dropped silently: it is a note. */
    private static void leftovers(ReportMigrator m, Map<String, Object> v, String at, String... keys) {
        for (String k : keys) {
            if (!k.isEmpty() && v.get(k) != null) {
                m.addNote("MIG-001", at + "." + k, "the key '" + k + "' means nothing on a '" + str(v.get("type")) + "' visual and is dropped (the report parser warns of it too)");
            }
        }
    }

    private static Map<String, Object> wells(ReportMigrator m, Map<String, Object> v, String type, Kinds k, String at) {
        Map<String, Object> in = map(v.get("wells"));
        Map<String, Object> out = new LinkedHashMap<>();
        if ("multirow-card".equals(type)) {                                  // axis then values: the table's columns
            List<Object> cols = new ArrayList<>(list(in.get("axis")));
            cols.addAll(list(in.get("values")));
            if (!cols.isEmpty()) {
                out.put("columns", params(m, cols, at + ".wells"));
            }
            return out;
        }
        for (String w : WELLS) {
            if (!in.containsKey(w)) {
                continue;
            }
            List<Object> entries = list(in.get(w));
            if (entries.isEmpty()) {
                continue;
            }
            if (k != null && "kpi".equals(type) && "axis".equals(w)) {
                String measure = entries.size() == 1 && list(in.get("values")).size() == 1 ? str(list(in.get("values")).get(0)) : "";
                if (measure.isBlank() || FieldParams.isParam(measure) || FieldParams.isParam(str(entries.get(0)))) {
                    m.addNote("MIG-001", at + ".wells.axis", "the kpi's axis (the series of its sparkline) is dropped: its sparkline is the metric key spark, written for one axis field and one literal measure");
                } else {
                    out.put(SPARK, "$.rows[*]." + com.ash.drishtiplatform.rupaka.report.SutraViews.fieldName(measure));       // the 1.7 metric key spark: the measure's series over the axis rows
                }
                continue;
            }
            if (k != null && !k.wells().contains(w)) {
                m.addRefusal("MIG-105", at + ".wells." + w, "the visual '" + type + "' is a " + k.kind() + " panel in a Sutra, which takes the wells " + k.wells() + ", not '" + w + "'");
            }
            out.put(w, params(m, entries, at + ".wells." + w));                     // a host kind's wells take { param } as a panel's do (SPEC 2.14.6)
        }
        in.keySet().stream().filter(w -> !WELLS.contains(w) && !"field".equals(w)).forEach(w -> m.addNote("MIG-001", at + ".wells." + w, "'" + w + "' is not a well and is dropped"));
        return out;
    }

    /**
     * Rachana 1.6's analytic profile (SPEC 2.14.5): a well entry {@code param.<name>} is {@code { param: <control id> }}, the control being a {@code field-parameter}
     * control of the model's parameter {@code <name>} ({@link ReportMigrator#paramControl}). The host resolves it as {@code FieldParams.choice} does (one way).
     */
    private static List<Object> params(ReportMigrator m, List<Object> entries, String at) {
        List<Object> out = new ArrayList<>();
        for (Object e : entries) {
            String item = str(e);
            if (FieldParams.isParam(item)) {
                Map<String, Object> ref = new LinkedHashMap<>();
                ref.put("param", m.paramControl(item.substring(FieldParams.PREFIX.length())));
                out.add(ref);
            } else {
                out.add(e);
            }
        }
        return out;
    }

    private static void sortAndLimit(ReportMigrator m, Map<String, Object> v, Map<String, Object> p, boolean wells, String at) {
        Object s = v.get("sort");
        if (s != null && wells) {
            Map<String, Object> sort = new LinkedHashMap<>();
            String by;
            boolean desc;
            if (s instanceof Map<?, ?> sm) {
                by = str(sm.get("by"));
                desc = Boolean.TRUE.equals(sm.get("desc"));
            } else {
                String[] bits = str(s).trim().split("\\s+(?=(asc|desc)$)", 2);
                by = bits[0];
                desc = bits.length > 1 && bits[1].equalsIgnoreCase("desc");
            }
            if (FieldParams.isParam(by)) {                                         // level 1.7: a sort's by may be { param: <control id> }, the form a well takes
                Map<String, Object> ref = new LinkedHashMap<>();
                ref.put("param", m.paramControl(by.substring(FieldParams.PREFIX.length())));
                sort.put("by", ref);
            } else {
                sort.put("by", by);
            }
            sort.put("desc", desc);
            p.put("sort", sort);
        } else if (s != null) {
            m.addNote("MIG-001", at + ".sort", "sort is dropped: the visual has no wells to order");
        }
        if (v.get("limit") != null && wells) {
            p.put("limit", v.get("limit"));
        } else if (v.get("limit") != null) {
            m.addNote("MIG-001", at + ".limit", "limit is dropped: the visual has no wells to limit");
        }
    }

    private static void button(ReportMigrator m, Map<String, Object> v, Map<String, Object> p, String page, String at) {
        Map<String, Object> action = map(v.get("action"));
        String title = str(v.get("title"));
        put(p, "text", title.isBlank() ? "Go" : title);
        Map<String, Object> effect = new LinkedHashMap<>();
        if (action.get("navigate") != null) {
            effect.put("goto-page", m.pageId(str(action.get("navigate"))));
        } else if (action.get("bookmark") != null) {
            effect.put("apply-bookmark", str(action.get("bookmark")));
        }
        Map<String, Object> a = new LinkedHashMap<>();
        a.put("id", "go");
        a.put("label", title.isBlank() ? "Go" : title);
        a.put("do", new ArrayList<>(List.of(effect)));
        p.put("actions", new ArrayList<>(List.of(a)));
        action.keySet().stream().filter(k -> !Set.of("navigate", "bookmark").contains(k)).forEach(k -> m.addNote("MIG-001", at + ".action." + k, "the action key '" + k + "' is dropped"));
    }

    /** A typed option of a host kind: text, and required when {@code required}; a miss is {@code MIG-106}. */
    private static void typed(ReportMigrator m, String at, Map<String, Object> from, String key, boolean required) {
        Object o = from.get(key);
        if (o == null) {
            if (required) {
                m.addRefusal("MIG-106", at + "." + key, "the host kind rupaka.tile needs the option '" + key + "' (text): write from: { report: <report>, visual: <visual id> }");
            }
        } else if (!(o instanceof String) || ((String) o).isBlank()) {
            m.addRefusal("MIG-106", at + "." + key, "the option '" + key + "' of the host kind rupaka.tile is text, not " + o);
        }
    }

    /** A tile: {@code from:} as the options {@code report}, {@code page}, {@code visual}; its {@code alert:} as canonical JSON text. */
    private static void tile(ReportMigrator m, Map<String, Object> v, Map<String, Object> p, String at) {
        Map<String, Object> from = map(v.get("from"));
        typed(m, at + ".from", from, "report", true);                       // owner decision 8: the options of a host kind that is typed are checked, in words
        typed(m, at + ".from", from, "visual", true);
        typed(m, at + ".from", from, "page", false);
        if (v.get("alert") != null && !(v.get("alert") instanceof Map<?, ?>)) {
            m.addRefusal("MIG-106", at + ".alert", "the option 'alert' of a tile is a mapping (on, warn, crit, hysteresis), not " + str(v.get("alert")));
        }
        put(p, "report", str(from.get("report")));
        put(p, "page", str(from.get("page")));
        put(p, "visual", str(from.get("visual")));
        Map<String, Object> alert = map(v.get("alert"));
        if (!alert.isEmpty()) {
            p.put("alert", Json.write(alert));
        }
        Map<String, Object> reorder = new LinkedHashMap<>();
        p.forEach((key, val) -> {
            if (!Set.of("report", "page", "visual", "alert").contains(key)) {
                reorder.put(key, val);
            }
        });
        for (String key : List.of("report", "page", "visual", "alert")) {
            if (p.containsKey(key)) {
                reorder.put(key, p.get(key));
            }
        }
        p.clear();
        p.putAll(reorder);
    }
}
