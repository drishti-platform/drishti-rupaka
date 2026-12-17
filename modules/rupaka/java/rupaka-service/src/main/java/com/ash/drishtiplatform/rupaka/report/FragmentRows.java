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

import com.ash.drishtiplatform.rachana.Rachana;
import com.ash.drishtiplatform.rachana.api.Node;
import com.ash.drishtiplatform.rachana.bind.Binder;
import com.ash.drishtiplatform.rachana.bind.Entity;
import com.ash.drishtiplatform.rachana.bind.EntityRef;
import com.ash.drishtiplatform.rachana.bind.TableProvider;
import com.ash.drishtiplatform.rachana.bind.ViewBuilder;
import com.ash.drishtiplatform.rachana.control.BusinessDays;
import com.ash.drishtiplatform.rachana.el.BusinessCalendar;
import com.ash.drishtiplatform.rachana.el.ElCompiler;
import com.ash.drishtiplatform.rachana.el.EvalContext;
import com.ash.drishtiplatform.rachana.model.Panel;
import com.ash.drishtiplatform.rachana.model.Sutra;
import com.ash.drishtiplatform.rachana.table.DataPlan;
import com.ash.drishtiplatform.rachana.table.DataRecord;
import com.ash.drishtiplatform.rachana.table.TableSchema;
import com.ash.drishtiplatform.rachana.view.ViewJson;
import com.ash.drishtiplatform.rachana.view.ViewModel;
import java.time.Duration;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;

/**
 * The rows of the panels a fragment brings to the canvas Page: a panel that reads a {@code table} entry of the Sutra's {@code data:} ({@code rows: $.sales}) has no wells, so the model layer never
 * asked for it. The host reads each such entry once, as the person (the plan says which columns and which condition; the person's own row rules and masks apply in the {@link Reader}), the Sutra's
 * own {@link DataRecord} puts the rows under their entry names, and {@link ViewBuilder} paints the panel as the report page paints a Sutra: this is the {@code SutraViews} pattern for a panel with
 * several readers, not a second path. A table the person is not offered, or a column the model does not have, is the panel's words, never an empty panel.
 */
final class FragmentRows {

    private FragmentRows() {}

    /** What the host can read of the model as the person. */
    interface Reader {
        /** The tables the person is offered, with their columns. */
        Map<String, TableSchema> schemas();

        /**
         * One table's rows: the {@code columns} (all of them when null), those meeting {@code filter} (the plan's filter tree; a reader that cannot push it down returns more rows, and the Sutra's own record applies
         * {@code where} again), at most {@code limit}.
         */
        Read read(String table, List<String> columns, Map<String, Object> filter, int limit);
    }

    /** The rows read, how many there are in all (null: not known), and the columns the person sees masked. */
    record Read(DataRecord.Rows rows, Integer total, List<String> masked) {}

    /** The painted panels by id (a panel that cannot be drawn is an {@code undrawn} one with its words) and one mark per entry read. */
    record Result(Map<String, Map<String, Object>> panels, List<Map<String, Object>> marks) {}

    private static final BusinessDays DAYS = BusinessDays.of(LocalDate.of(2000, 1, 3), BusinessCalendar.of("WEEKENDS"));

    /**
     * @param s the compiled Sutra
     * @param wanted the panels to draw (those the model layer left without wells)
     * @param cap the most rows read of a table
     */
    @SuppressWarnings("unchecked")
    static Result panels(Sutra s, List<Panel> wanted, Reader reader, int cap) {
        Map<String, Map<String, Object>> out = new LinkedHashMap<>();
        List<Map<String, Object>> marks = new ArrayList<>();
        Rachana rachana = SutraAsk.compiler();
        ElCompiler el = rachana.compiler();
        EvalContext ctx = EvalContext.of(null, rachana.formats());
        Map<String, Object> plan = DataPlan.plan(s, reader.schemas(), el, ctx, s.level());
        Map<String, List<String>> problemsOf = new LinkedHashMap<>();
        for (Object o : (List<?>) plan.getOrDefault("problems", List.of())) {
            if (o instanceof Map<?, ?> p) {
                java.util.regex.Matcher m = Pattern.compile("\\(data '([^']+)'\\)").matcher(String.valueOf(p.get("message")));
                String entry = p.get("entry") != null ? String.valueOf(p.get("entry")) : m.find() ? m.group(1) : null;
                if (entry != null) {
                    problemsOf.computeIfAbsent(entry, k -> new ArrayList<>()).add(words((Map<String, Object>) p));
                }
            }
        }
        Map<String, Map<String, Object>> entries = new LinkedHashMap<>();
        for (Object t : (List<?>) plan.getOrDefault("tables", List.of())) {
            Map<String, Object> e = (Map<String, Object>) t;
            entries.put(String.valueOf(e.get("entry")), e);
        }
        Map<String, DataRecord.Rows> read = new LinkedHashMap<>();
        Map<String, String> refused = new LinkedHashMap<>();
        Set<String> readers = new LinkedHashSet<>();
        for (Panel p : wanted) {
            for (Map<String, Object> e : entries.values()) {
                if (reads(p, String.valueOf(e.get("entry")))) {
                    readers.add(String.valueOf(e.get("entry")));
                }
            }
        }
        for (String name : readers) {                                                                  // one read per entry, whoever reads it
            Map<String, Object> e = entries.get(name);
            if (problemsOf.containsKey(name)) {
                refused.put(name, String.join("; ", problemsOf.get(name)));
                continue;
            }
            Map<String, Object> query = e.get("query") instanceof Map<?, ?> q ? (Map<String, Object>) q : Map.of();
            String table = String.valueOf(e.get("name"));
            try {
                Read r = reader.read(table, query.get("columns") instanceof List<?> c ? c.stream().map(String::valueOf).toList() : null,
                        query.get("filter") instanceof Map<?, ?> f ? (Map<String, Object>) f : null, cap);
                read.put(name, r.rows());
                Map<String, Object> mark = new LinkedHashMap<>();
                mark.put("panel", String.valueOf(e.get("readers") instanceof List<?> l && !l.isEmpty() ? l.get(0) : name));
                mark.put("rows", r.rows().rows().size());
                if (r.masked() != null && !r.masked().isEmpty()) {
                    mark.put("masked", r.masked());
                }
                if (r.total() != null && r.total() > r.rows().rows().size()) {
                    mark.put("cut", Map.of("rows", r.rows().rows().size(), "total", r.total()));        // "first N of M": never cut silently
                }
                marks.add(mark);
            } catch (RuntimeException ex) {
                refused.put(name, String.valueOf(ex.getMessage()).lines().findFirst().orElse(ex.getClass().getSimpleName()));
            }
        }
        Map<String, Object> drawn = new LinkedHashMap<>();
        if (!readers.isEmpty() && refused.size() < readers.size()) {
            try {
                Node record = DataRecord.record(s, null, read, el, ctx);
                ViewBuilder builder = new ViewBuilder(rachana.compiler(), rachana.formats(), new Binder(rachana.compiler(), rachana.formats()), TableProvider.NONE, DAYS, Duration.ofSeconds(2));
                ViewModel built = builder.build(ViewBuilder.Request.of(new Entity(EntityRef.of("record", s.name()), record), s));
                for (Object p : (List<?>) ((Map<String, Object>) ViewJson.tree(built)).get("panels")) {
                    if (p instanceof Map<?, ?> m) {
                        drawn.put(String.valueOf(m.get("id")), m);
                    }
                }
            } catch (RuntimeException ex) {
                String why = String.valueOf(ex.getMessage()).lines().findFirst().orElse(ex.getClass().getSimpleName());
                readers.forEach(n -> refused.putIfAbsent(n, why));
            }
        }
        for (Panel p : wanted) {
            List<String> mine = readers.stream().filter(n -> reads(p, n)).toList();
            if (mine.isEmpty()) {
                continue;
            }
            String why = mine.stream().map(refused::get).filter(java.util.Objects::nonNull).findFirst().orElse(null);
            Object view = drawn.get(p.id());
            if (why != null || !(view instanceof Map<?, ?> m)) {
                out.put(p.id(), StudioPreview.undrawn(p, why != null ? why : "the panel could not be drawn from the rows read"));
            } else {
                Map<String, Object> copy = new LinkedHashMap<>();
                m.forEach((k, v) -> copy.put(String.valueOf(k), v));
                out.put(p.id(), copy);
            }
        }
        return new Result(out, marks);
    }

    private static final Map<String, String> OPS = Map.of("==", "eq", "!=", "ne", ">", "gt", ">=", "ge", "<", "lt", "<=", "le");

    /**
     * The plan's filter tree as the model's filters ({@code field}, {@code op}, {@code values}) when it is a condition or an {@code &&} of conditions of a column and a literal; null when it holds anything else
     * (it is then not pushed: the Sutra's own record applies {@code where} to the rows read).
     */
    @SuppressWarnings("unchecked")
    static List<Object> pushed(Map<String, Object> tree, String table) {
        if (tree == null) {
            return null;
        }
        if ("&&".equals(tree.get("op")) && tree.get("args") instanceof List<?> args) {
            List<Object> all = new ArrayList<>();
            for (Object a : args) {
                List<Object> one = a instanceof Map<?, ?> m ? pushed((Map<String, Object>) m, table) : null;
                if (one == null) {
                    return null;
                }
                all.addAll(one);
            }
            return all;
        }
        if (OPS.containsKey(String.valueOf(tree.get("op"))) && tree.get("args") instanceof List<?> a && a.size() == 2 && a.get(0) instanceof Map<?, ?> c && c.get("col") instanceof String col
                && a.get(1) instanceof Map<?, ?> l && l.containsKey("lit") && !col.contains(".")) {
            Map<String, Object> f = new LinkedHashMap<>();
            f.put("field", table + "." + col);
            f.put("op", OPS.get(String.valueOf(tree.get("op"))));
            f.put("values", List.of(String.valueOf(l.get("lit"))));
            return List.of(f);
        }
        return null;
    }

    /** Whether the panel reads the entry anywhere: its title, a column's bind or any option mentions {@code $.<entry>}. */
    static boolean reads(Panel p, String entry) {
        Pattern at = Pattern.compile("\\$\\." + Pattern.quote(entry) + "(?![A-Za-z0-9_])");
        return (p.title() != null && at.matcher(p.title()).find()) || p.columns().stream().anyMatch(c -> c.bind() != null && at.matcher(c.bind()).find()) || mentions(p.options(), at);
    }

    private static boolean mentions(Object o, Pattern at) {
        if (o instanceof String t) {
            return at.matcher(t).find();
        }
        if (o instanceof Map<?, ?> m) {
            return m.values().stream().anyMatch(v -> mentions(v, at));
        }
        return o instanceof List<?> l && l.stream().anyMatch(v -> mentions(v, at));
    }

    /** A plan problem in the person's words: a table outside their offer is said so. */
    private static String words(Map<String, Object> problem) {
        String message = String.valueOf(problem.get("message"));
        if ("RCH-2070".equals(problem.get("code"))) {
            int a = message.indexOf('\''), b = message.indexOf('\'', a + 1);
            return "the table " + (a >= 0 && b > a ? message.substring(a + 1, b) : "") + " is not one you may read in this model";
        }
        return message;
    }
}
