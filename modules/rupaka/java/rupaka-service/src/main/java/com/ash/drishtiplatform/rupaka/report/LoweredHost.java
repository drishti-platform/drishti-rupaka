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

import com.ash.drishtiplatform.framework.server.analytics.host.mq.MqService;
import com.ash.drishtiplatform.framework.server.bi.dataset.Dataset;
import com.ash.drishtiplatform.framework.server.bi.dataset.Resolver;
import com.ash.drishtiplatform.framework.server.bi.mq.MqBound;
import com.ash.drishtiplatform.framework.server.bi.mq.MqParser;
import com.ash.drishtiplatform.rachana.model.Effects;
import com.ash.drishtiplatform.rachana.model.HostKind;
import com.ash.drishtiplatform.rachana.model.Panel;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * The one production host function for a lowered Sutra query (Rachana SPEC 2.14.7). The data plan's {@code queries} hold, for each panel with wells, a query
 * template ({@code mq}, {@code slots}, {@code steps}, {@code classify}, {@code order}); this class is the code that fills it and asks the model layer:
 * <ol>
 * <li>the {@code classify}'d columns of a table are split by the model's kind (a measure goes to the measures, the rest to the fields);</li>
 * <li>a filter on a measure moves to {@code having};</li>
 * <li>the slots are filled from {@link Slots}: a control ({@code ctl.<id>}) and a mark chosen on another panel ({@code select.<panel>}, mode {@code filter}) become
 *     filters, a drill-through argument ({@code arg.<field>}) a filter, the drill-down path ({@code drill.<panel>}) the query's {@code drill.path}, a field
 *     parameter ({@code @param.<id>}) the field it names; a slot the query does not hold is never applied (a control of another page is not a slot of this one);</li>
 * <li>a query that writes no {@code sort} is ordered: a date axis ascending; else, when {@code order} is {@code rank} (or the query has no {@code order}, a Sutra
 *     below level 1.7), the first measure descending; else none. The host reads the {@code order} word, never the panel's kind;</li>
 * <li>a query that writes no {@code limit} gets the default of the panel's kind (the same properties by the same groups as {@link VisualQueries});</li>
 * <li>the {@code top} filters are the model query's own (the model layer answers them first, inside every other filter, {@code having} included).</li>
 * </ol>
 * It runs nothing itself: {@link #query} is the pure step, {@link #ask} hands the result to {@link MqService} as the bound reader and returns the answer with its
 * {@link Marks}.
 */
public final class LoweredHost {

    private static final ObjectMapper JSON = new ObjectMapper();

    private LoweredHost() {}

    /** A mark chosen on another panel: the field it is by and the chosen values. */
    public record Selection(String field, List<Object> values) {}

    /**
     * What the person and the page supply at run time, by slot: the values of each control (by control id; {@code between} takes two), the marks chosen on other panels
     * (by panel id), the drill-down path, the drill-through arguments (by field) and the field a field parameter names (by control id). A slot not in the query is ignored.
     */
    public record Slots(Map<String, List<Object>> controls, Map<String, Selection> selections, List<String> drill, Map<String, List<Object>> args, Map<String, String> params) {
        public static final Slots NONE = new Slots(Map.of(), Map.of(), List.of(), Map.of(), Map.of());
    }

    /** What a reader of the answer must know beside the rows. */
    public record Marks(List<String> masked, List<String> warnings, List<String> noAccess, String dataAsOf, boolean cached, boolean cut, List<String> notes) {}

    /** The answer: the model layer's body, its rows, the rows of a {@code highlight} mark (empty when none), and the marks. */
    public record Answered(Map<String, Object> body, List<List<Object>> rows, List<List<Object>> highlighted, Marks marks) {}

    /**
     * Fills a lowered query and asks the model layer as the bound reader.
     *
     * @param lowered one entry of the data plan's {@code queries}
     * @param ds the flat dataset of the model (the kinds of the names)
     * @param panel the panel the query lowers (its kind gives the default limit)
     */
    @SuppressWarnings("unchecked")
    public static Answered ask(MqService service, MqBound bound, Dataset ds, Map<String, Object> lowered, Panel panel, Slots slots, BiReportProperties props) {
        List<String> notes = new ArrayList<>();
        Map<String, Object> mq = query(lowered, ds, panel, slots, props, notes);
        MqService.Answer a = service.ask(bound, MqParser.parse(JSON.valueToTree(mq)), false);
        List<List<Object>> rows = (List<List<Object>>) a.body().get("rows");
        List<List<Object>> highlighted = List.of();
        Map<String, Object> meta = (Map<String, Object>) a.body().get("meta");
        for (Object o : (List<Object>) lowered.get("slots")) {
            Map<String, Object> s = (Map<String, Object>) o;
            if ("selection".equals(s.get("kind")) && "highlight".equals(s.get("mode")) && slots.selections().get(String.valueOf(s.get("from"))) instanceof Selection sel && !sel.values().isEmpty()) {
                Map<String, Object> marked = JSON.convertValue(mq, Map.class);
                List<Object> where = new ArrayList<>((List<Object>) marked.get("where"));
                where.add(filter(sel.field(), "in", sel.values()));
                marked.put("where", where);
                highlighted = (List<List<Object>>) service.ask(bound, MqParser.parse(JSON.valueToTree(marked)), false).body().get("rows");
            }
        }
        Object limit = mq.get("limit");
        boolean cut = limit instanceof Number n && rows.size() >= n.intValue();
        return new Answered(a.body(), rows, highlighted, new Marks(list(meta.get("masked")), list(meta.get("warnings")), list(meta.get("noAccess")),
                meta.get("dataAsOf") == null ? null : String.valueOf(meta.get("dataAsOf")), Boolean.TRUE.equals(meta.get("cached")), cut, notes));
    }

    private static List<String> list(Object o) {
        List<String> out = new ArrayList<>();
        if (o instanceof List<?> l) {
            l.forEach(x -> out.add(String.valueOf(x)));
        }
        return out;
    }

    /** The model query (as the map {@link MqParser} reads) the host asks for a lowered query. The lowered query is not changed. */
    public static Map<String, Object> query(Map<String, Object> lowered, Dataset ds, Panel panel, Slots slots, BiReportProperties props) {
        return query(lowered, ds, panel, slots, props, new ArrayList<>());
    }

    @SuppressWarnings("unchecked")
    private static Map<String, Object> query(Map<String, Object> lowered, Dataset ds, Panel panel, Slots slots, BiReportProperties props, List<String> notes) {
        Map<String, Object> mq = JSON.convertValue(lowered.get("mq"), Map.class);
        Map<String, Object> select = (Map<String, Object>) mq.get("select");
        List<String> fields = new ArrayList<>((List<String>) select.get("fields"));
        List<String> measures = new ArrayList<>((List<String>) select.get("measures"));
        List<Object> slotList = (List<Object>) lowered.get("slots");
        for (Object o : slotList) {                                                                  // field parameters name the field a well uses
            Map<String, Object> s = (Map<String, Object>) o;
            if ("field-parameter".equals(s.get("kind"))) {
                String named = slots.params().get(String.valueOf(s.get("control")));
                if (named == null) {
                    throw new IllegalArgumentException("the field parameter " + s.get("control") + " is not filled");
                }
                fields.replaceAll(x -> x.equals(s.get("slot")) ? named : x);
                measures.replaceAll(x -> x.equals(s.get("slot")) ? named : x);
            }
        }
        if (!((List<?>) lowered.get("classify")).isEmpty()) {                                       // a table's columns, split by the model's kind
            List<String> f = new ArrayList<>();
            List<String> m = new ArrayList<>();
            fields.forEach(x -> (ds.measures().containsKey(x) ? m : f).add(x));
            m.addAll(measures);
            fields = f;
            measures = m;
        }
        select.put("fields", fields);
        select.put("measures", measures);
        List<Object> where = new ArrayList<>();
        List<Object> having = new ArrayList<>((List<Object>) mq.get("having"));
        for (Object o : (List<Object>) mq.get("where")) {                                           // a filter on a measure is the having
            Map<String, Object> w = (Map<String, Object>) o;
            if (ds.measures().containsKey(String.valueOf(w.get("field"))) && !"top".equals(w.get("op"))) {
                Map<String, Object> h = new LinkedHashMap<>();
                h.put("measure", w.get("field"));
                h.put("op", w.get("op"));
                h.put("values", w.get("values"));
                having.add(h);
            } else {
                where.add(o);
            }
        }
        for (Object o : slotList) {
            fill((Map<String, Object>) o, slots, where, mq);
        }
        mq.put("where", where);
        mq.put("having", having);
        if (((List<?>) mq.get("sort")).isEmpty() && !fields.isEmpty()) {                            // a query with no field answers one row: no order to give
            List<Object> sort = new ArrayList<>();
            for (String o : order(ds, fields, measures, (String) lowered.get("order"))) {
                Map<String, Object> one = new LinkedHashMap<>();
                one.put("by", o.substring(0, o.lastIndexOf(' ')));
                one.put("desc", o.endsWith(" desc"));
                sort.add(one);
            }
            mq.put("sort", sort);
        }
        if (mq.get("limit") == null) {
            mq.put("limit", defaultLimit(panel, props));
        }
        if (lowered.get("time-rules") instanceof Map<?, ?> rules && !rules.isEmpty()) {
            notes.add("time-rules " + new java.util.TreeSet<>(rules.keySet().stream().map(String::valueOf).toList()) + " are not resolved here: the query asks the model's own time");
        }
        return mq;
    }

    @SuppressWarnings("unchecked")
    private static void fill(Map<String, Object> slot, Slots slots, List<Object> where, Map<String, Object> mq) {
        switch (String.valueOf(slot.get("kind"))) {
            case "control" -> {
                List<Object> v = slots.controls().get(String.valueOf(slot.get("control")));
                if (v != null && !v.isEmpty()) {
                    String op = String.valueOf(slot.get("op"));
                    where.add(filter(String.valueOf(slot.get("field")), op, "eq".equals(op) || "contains".equals(op) ? List.of(v.get(0)) : v));
                }
            }
            case "selection" -> {
                Selection sel = slots.selections().get(String.valueOf(slot.get("from")));
                if ("filter".equals(slot.get("mode")) && sel != null && !sel.values().isEmpty()) {
                    where.add(filter(sel.field(), "in", sel.values()));
                }
            }
            case "drill-through" -> {
                List<Object> v = slots.args().get(String.valueOf(slot.get("field")));
                if (v != null && !v.isEmpty()) {
                    where.add(filter(String.valueOf(slot.get("field")), "in", v));
                }
            }
            case "drill-down" -> {
                if (!slots.drill().isEmpty() && mq.get("drill") instanceof Map<?, ?> d) {
                    ((Map<String, Object>) d).put("path", new ArrayList<>(slots.drill()));
                }
            }
            case "field-parameter" -> { }                                                           // filled above
            default -> throw new IllegalArgumentException("unknown slot kind " + slot.get("kind") + " (" + slot.get("slot") + ")");
        }
    }

    private static Map<String, Object> filter(String field, String op, List<Object> values) {
        Map<String, Object> w = new LinkedHashMap<>();
        w.put("field", field);
        w.put("op", op);
        w.put("values", new ArrayList<>(values));
        return w;
    }

    /**
     * SPEC 2.14.7 at level 1.7: a date axis in date order, else, when the query's {@code order} word is {@code rank}, the first measure descending, else none. A query with no
     * {@code order} word (a Sutra below 1.7) keeps the 1.6 rule: the first measure descending. Never reads the panel's kind.
     */
    public static List<String> order(Dataset ds, List<String> fields, List<String> measures, String order) {
        if (!fields.isEmpty() && isDate(ds, fields.get(0))) {
            return List.of(fields.get(0) + " asc");
        }
        if ("none".equals(order)) {
            return List.of();
        }
        return measures.isEmpty() ? List.of() : List.of(measures.get(0) + " desc");
    }

    /**
     * The rows a query asks for when it writes no {@code limit}, by the kind of its panel (the same properties, by the same groups, as {@link VisualQueries}): a table, grid or pivot
     * the table rows; a histogram or box the distribution rows; a host kind the rows of its catalogue group; every other panel the chart rows.
     */
    public static int defaultLimit(Panel p, BiReportProperties props) {
        String kind = p.kind().id();
        if ("host".equals(kind)) {
            VisualCatalogue.Type spec = VisualCatalogue.type(hostType(p));
            return switch (spec == null ? "chart" : spec.group()) {
                case "table" -> props.tableRows();
                case "perspective" -> props.perspectiveRows();
                case "python" -> props.pythonRows();
                default -> props.chartRows();
            };
        }
        if (Set.of("table", "grid", "pivot").contains(kind)) {
            return props.tableRows();
        }
        String type = String.valueOf(p.options().get("type"));
        if (VisualCatalogue.DISTRIBUTIONS.contains(kind) || "chart".equals(kind) && VisualCatalogue.DISTRIBUTIONS.contains(type)) {
            return props.distributionRows();
        }
        return props.chartRows();
    }

    private static String hostType(Panel p) {
        String id = p.options().get(Effects.HOST_KIND) instanceof HostKind k ? k.kind() : "";
        return id.startsWith("rupaka.") ? id.substring("rupaka.".length()) : id;
    }

    private static boolean isDate(Dataset ds, String field) {
        try {
            Resolver.ColRef ref = new Resolver(ds).resolve(List.of(field.split("\\.")), null);
            if (ref.part() != null) {
                return true;
            }
            Dataset.Column c = new Resolver(ds).column(ref.table(), ref.column());
            return c != null && ("date".equals(c.type()) || "timestamp".equals(c.type()));
        } catch (IllegalArgumentException e) {
            return false;
        }
    }
}
