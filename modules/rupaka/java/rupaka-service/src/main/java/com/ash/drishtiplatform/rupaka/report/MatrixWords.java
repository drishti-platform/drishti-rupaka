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

import java.text.Collator;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * The words of the {@code pivot} panel a matrix visual is (Rachana SPEC 2.15.10): the row wells are {@code by}, the column well {@code across}, each value {@code values}, and
 * {@code agg: none}: every figure of the answer is the engine's own, so every subtotal and total is a row of the answer's {@code totals} ({@code totalsFrom: $.totals}) and the
 * binder adds nothing up. Naming and arranging only: the rows are put in the order the old page showed them (the row fields in collation order, the columns by their text), a missing
 * group key is {@code –}, and the format words are carried under their own names. Stateless.
 */
final class MatrixWords {

    /** The key a missing group value is shown as, as the old page did. */
    static final String NONE = "–";

    private MatrixWords() {}

    /** The totals of the answer as rows of the panel's {@code totals} entry: a row holds the fields of the group it totals (the others left out) and the figures. */
    static List<Map<String, Object>> totals(List<?> levels, Map<String, String> field) {
        List<Map<String, Object>> out = new ArrayList<>();
        for (Object l : levels) {
            if (!(l instanceof Map<?, ?> lm) || !(lm.get("by") instanceof List<?> by) || !(lm.get("columns") instanceof List<?> cols) || !(lm.get("rows") instanceof List<?> rows)) {
                continue;
            }
            List<?> masked = lm.get("masked") instanceof List<?> m ? m : List.of();
            for (Object r : rows) {
                if (!(r instanceof List<?> row)) {
                    continue;
                }
                Map<String, Object> o = new LinkedHashMap<>();
                for (int i = 0; i < cols.size() && i < row.size(); i++) {
                    String name = String.valueOf(cols.get(i));
                    String f = field.get(name);
                    if (f == null || masked.contains(name)) {
                        continue;
                    }
                    o.put(f, by.contains(name) && row.get(i) == null ? NONE : row.get(i));
                }
                out.add(o);
            }
        }
        return out;
    }

    /**
     * The rows of the answer as objects, group values filled and in the old page's order (the row fields in collation order, the columns by code unit). The old page drew every
     * column the answer had, in that order; the pivot takes its columns from the cells it is given, in the order they first come. So the first row group gets a cell (null
     * figures) for every column: the columns then come in the old order whatever the other groups hold.
     */
    static List<Map<String, Object>> rows(List<Map<String, Object>> objects, List<String> by, String across, List<String> measures) {
        List<Map<String, Object>> out = new ArrayList<>();
        for (Map<String, Object> o : objects) {
            Map<String, Object> c = new LinkedHashMap<>(o);
            for (String f : by) {
                if (c.get(f) == null) {
                    c.put(f, NONE);
                }
            }
            if (across != null && c.get(across) == null) {
                c.put(across, NONE);
            }
            out.add(c);
        }
        Collator collator = Collator.getInstance(Locale.ROOT);
        out.sort((a, b) -> {
            for (String f : by) {
                int c = collator.compare(String.valueOf(a.get(f)), String.valueOf(b.get(f)));
                if (c != 0) {
                    return c;
                }
            }
            return across == null ? 0 : String.valueOf(a.get(across)).compareTo(String.valueOf(b.get(across)));
        });
        if (across == null || out.isEmpty()) {
            return out;
        }
        java.util.TreeSet<String> columns = new java.util.TreeSet<>();
        for (Map<String, Object> r : out) {
            columns.add(String.valueOf(r.get(across)));
        }
        Map<String, Object> first = out.get(0);
        java.util.Set<String> has = new java.util.HashSet<>();
        int end = 0;
        while (end < out.size() && sameGroup(out.get(end), first, by)) {
            has.add(String.valueOf(out.get(end).get(across)));
            end++;
        }
        if (has.size() == columns.size()) {
            return out;
        }
        List<Map<String, Object>> first1 = new ArrayList<>(out.subList(0, end));
        for (String col : columns) {
            if (!has.contains(col)) {
                Map<String, Object> empty = new LinkedHashMap<>();
                for (String f : by) {
                    empty.put(f, first.get(f));
                }
                empty.put(across, col);
                measures.forEach(m -> empty.put(m, null));
                first1.add(empty);
            }
        }
        first1.sort((a, b) -> String.valueOf(a.get(across)).compareTo(String.valueOf(b.get(across))));
        List<Map<String, Object>> all = new ArrayList<>(first1);
        all.addAll(out.subList(end, out.size()));
        return all;
    }

    private static boolean sameGroup(Map<String, Object> a, Map<String, Object> b, List<String> by) {
        for (String f : by) {
            if (!String.valueOf(a.get(f)).equals(String.valueOf(b.get(f)))) {
                return false;
            }
        }
        return true;
    }

    /** The panel words of the matrix, or null when it names no row field or no value. */
    static Map<String, Object> panel(PanelWords.Source v, Map<String, String> field, Map<String, String> formats) {
        Map<String, List<String>> w = v.wells();
        Map<String, Object> f = v.format();
        List<String> by = w.getOrDefault("rows", List.of()).stream().filter(field::containsKey).map(field::get).toList();
        List<String> across = w.getOrDefault("columns", List.of()).stream().limit(1).filter(field::containsKey).map(field::get).toList();
        List<String> measures = w.getOrDefault("values", List.of()).stream().filter(field::containsKey).toList();
        if (by.isEmpty() || measures.isEmpty()) {
            return null;
        }
        boolean subtotals = Boolean.TRUE.equals(f.get("subtotals"));
        Map<String, Object> p = new LinkedHashMap<>();
        p.put("kind", "pivot");
        p.put("by", by);
        p.put("across", across);
        p.put("agg", "none");
        List<Object> values = new ArrayList<>();
        for (String m : measures) {
            Map<String, Object> one = new LinkedHashMap<>();
            one.put("field", field.get(m));
            one.put("label", m.substring(m.lastIndexOf('.') + 1));
            if (formats.containsKey(m)) {
                one.put("fmt", formats.get(m));
            }
            values.add(one);
        }
        p.put("values", values);
        p.put("totals", subtotals);
        if (subtotals) {
            p.put("totalsFrom", "$.totals");
        }
        p.put("rowSubtotals", subtotals && !Boolean.FALSE.equals(f.get("rowSubtotals")));
        if (subtotals && !Boolean.FALSE.equals(f.get("rowSubtotals")) && Boolean.FALSE.equals(f.get("stepped"))) {
            p.put("subtotalsAt", "bottom");                     // the old tabular layout: a group's figures on a line under its rows (Rachana 1.7 pivot.subtotalsAt)
        }
        p.put("columnSubtotals", subtotals && !Boolean.FALSE.equals(f.get("columnSubtotals")));
        p.put("stepped", !Boolean.FALSE.equals(f.get("stepped")));
        if ("rows".equals(f.get("valuesOn"))) {
            p.put("valuesOn", "rows");
        }
        p.put("expand", f.get("expandTo") instanceof Number n ? (Object) Math.max(1, n.intValue()) : "all");
        return p;
    }

    /** The format keys of a matrix the pivot panel cannot carry (shrink-only; see {@link PanelWords#UNCARRIED}): none; {@link #heatOfSeveral} is the one shape left. */
    static final java.util.Set<String> UNCARRIED = java.util.Set.of();

    /** Whether the matrix has a colour scale (a gradient rule) and several figures: the pivot's {@code heat} is for one figure ({@code RCH-2023} with several). */
    static boolean heatOfSeveral(PanelWords.Source v) {
        return v.wells().getOrDefault("values", List.of()).size() > 1 && v.format().get("rules") instanceof List<?> rules
                && rules.stream().anyMatch(r -> r instanceof Map<?, ?> m && "gradient".equals(String.valueOf(m.get("type"))));
    }
}
