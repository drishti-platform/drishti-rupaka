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
import com.ash.drishtiplatform.framework.server.bi.layer.ModelDef;
import com.ash.drishtiplatform.framework.server.bi.mq.MqBound;
import com.ash.drishtiplatform.framework.server.bi.mq.MqParser;
import com.ash.drishtiplatform.framework.server.bi.mq.QueryResult;
import com.ash.drishtiplatform.rachana.analytic.Analytic;
import com.ash.drishtiplatform.rachana.el.BusinessCalendar;
import com.ash.drishtiplatform.rachana.model.Effects;
import com.ash.drishtiplatform.rachana.model.HostKind;
import com.ash.drishtiplatform.rachana.model.Panel;
import com.ash.drishtiplatform.rachana.model.Sutra;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import java.util.function.Supplier;

/**
 * The one production host function for a lowered Sutra query (Rachana SPEC 2.14.7). The data plan's {@code queries} hold, for each panel with wells, a query
 * template ({@code mq}, {@code slots}, {@code steps}, {@code classify}, {@code order}); this class is the code that fills it and asks the model layer:
 * <ol>
 * <li>the {@code classify}'d columns of a table are split by the model's kind (a measure goes to the measures, the rest to the fields);</li>
 * <li>a filter on a measure moves to {@code having};</li>
 * <li>the slots are filled from {@link Slots}: a control ({@code ctl.<id>}) and a mark chosen on another panel ({@code select.<panel>}, mode {@code filter}) become
 *     filters, a drill-through argument ({@code arg.<field>}) a filter, the drill-down path ({@code drill.<panel>}) the query's {@code drill.path}, a field
 *     parameter ({@code @param.<id>}) the field it names ({@link #params} works it out, as the report path does); a slot the query does not hold is never applied (a control of another page is not a slot of this one);</li>
 * <li>a query that writes no {@code sort} is ordered: a date axis ascending; else, when {@code order} is {@code rank} (or the query has no {@code order}, a Sutra
 *     below level 1.7), the first measure descending; else none. The host reads the {@code order} word, never the panel's kind;</li>
 * <li>a query that writes no {@code limit} gets the default of the panel's kind (the same properties by the same groups as {@link VisualQueries});</li>
 * <li>the {@code top} filters are the model query's own (the model layer answers them first, inside every other filter, {@code having} included);</li>
 * <li>the time: the as-of rule (a date or a relative name, {@code time-rules}) and the dates are worked out by {@link AsOfRule#day}, the one resolver the report path
 *     uses ({@link AsOfRule#apply}), at the dates the reader asked ({@link Time#from}, else the Sutra's own) or the current business date; the query then asks the
 *     window of that one day.</li>
 * </ol>
 * It runs nothing itself: {@link #query} is the pure step, {@link #ask} hands the result to {@link MqService} as the bound reader and returns the answer with its
 * {@link Marks}.
 */
public final class LoweredHost {

    private static final ObjectMapper JSON = new ObjectMapper();

    private LoweredHost() {}

    /**
     * A mark chosen on another panel: the field it is by and the chosen values; {@code highlight} is the reader's own choice to highlight the mark instead of filtering to
     * it (null: the link's mode decides, as a link that writes its mode for the pair always does); {@code range} says the values are the two ends of a range.
     */
    public record Selection(String field, List<Object> values, Boolean highlight, boolean range) {

        public Selection(String field, List<Object> values) {
            this(field, values, null, false);
        }

        /** The mode of the link's slot for this mark: the reader's highlight choice turns a filtering link into a highlighting one. */
        String modeOf(String slotMode) {
            return Boolean.TRUE.equals(highlight) && "filter".equals(slotMode) ? "highlight" : slotMode;
        }

        String op() {
            return range ? "between" : "in";
        }
    }

    /**
     * What the person and the page supply at run time, by slot: the values of each control (by control id; {@code between} takes two), the marks chosen on other panels
     * (by panel id), the drill-down path, the drill-through arguments (by field), the field each field parameter names (by control id; {@link #params} works it out) and
     * the conditions a run carries (Check's tests). A slot not in the query is ignored.
     */
    public record Slots(Map<String, List<Object>> controls, Map<String, Selection> selections, List<String> drill, Map<String, List<Object>> args, Map<String, String> params,
            List<ReportState.Carry> carry) {

        public static final Slots NONE = new Slots(Map.of(), Map.of(), List.of(), Map.of(), Map.of());

        /** No condition carried. */
        public Slots(Map<String, List<Object>> controls, Map<String, Selection> selections, List<String> drill, Map<String, List<Object>> args, Map<String, String> params) {
            this(controls, selections, drill, args, params, List.of());
        }

        /** The same slots with the conditions a run carries. */
        public Slots carrying(List<ReportState.Carry> conditions) {
            return new Slots(controls, selections, drill, args, params, conditions);
        }
    }

    /**
     * The Sutra's field-parameter controls: control id to the name of the model's parameter its choice sets ({@code field-parameter:} of the control, Rachana SPEC 2.14.5). A well
     * names such a control as {@code { param: <control id> }}.
     */
    public static Map<String, String> parameterControls(Sutra sutra) {
        Map<String, String> out = new LinkedHashMap<>();
        if (sutra.extension(Analytic.CONTROLS) instanceof Map<?, ?> controls) {
            controls.forEach((id, c) -> {
                if (c instanceof Map<?, ?> m && m.get("field-parameter") != null) {
                    out.put(String.valueOf(id), String.valueOf(m.get("field-parameter")));
                }
            });
        }
        return out;
    }

    /**
     * The field each field-parameter control names for a reader's values, by control id, worked out as the report path does ({@link FieldParams#choice}: the reader's value
     * when it is one of the parameter's choices, else the parameter's default, else its first choice). The one resolver of a field parameter.
     *
     * @param controls {@link #parameterControls}
     * @param model the model's parameters
     * @param values the reader's parameter values by parameter name (empty: the defaults)
     * @throws com.ash.drishtiplatform.api.error.DrishtiException {@code DRS-9037} for a value that is not a choice, or a parameter the model does not have
     */
    public static Map<String, String> params(Map<String, String> controls, Map<String, ModelDef.Parameter> model, Map<String, Object> values) {
        Map<String, String> out = new LinkedHashMap<>();
        controls.forEach((id, name) -> out.put(id, FieldParams.choice(FieldParams.PREFIX + name, model, values)));
        return out;
    }

    /**
     * What the host knows of time: the current business date, the business calendar, the newest date every table of the query holds on or before a date (null
     * when the sources cannot say), and the dates the reader asked (null: the Sutra's own, else the current business date).
     */
    public record Time(Supplier<LocalDate> current, BusinessCalendar calendar, Function<LocalDate, LocalDate> aligned, String from, String to) {

        /** No clock: a plan that holds no time rule and no date is asked as it is; one that holds a rule is refused in words. */
        public static final Time NONE = new Time(null, null, null, null, null);

        /** The same clock, the dates the reader asked. */
        public Time asking(String from, String to) {
            return new Time(current, calendar, aligned, from, to);
        }
    }

    /** What a reader of the answer must know beside the rows. */
    public record Marks(List<String> masked, List<String> warnings, List<String> noAccess, String dataAsOf, boolean cached, boolean cut, List<String> notes) {}

    /**
     * The answer: the model layer's body, its rows, the rows of a {@code highlight} mark (empty when none), and the marks; also the engine's result (what a caller shapes
     * into its own answer), the result of the highlighted query (null when none) and the model query that was asked.
     */
    public record Answered(Map<String, Object> body, List<List<Object>> rows, List<List<Object>> highlighted, Marks marks, QueryResult result, QueryResult marked,
            Map<String, Object> mq) {}

    /**
     * Fills a lowered query and asks the model layer as the bound reader.
     *
     * @param lowered one entry of the data plan's {@code queries}
     * @param ds the flat dataset of the model (the kinds of the names)
     * @param panel the panel the query lowers (its kind gives the default limit)
     */
    @SuppressWarnings("unchecked")
    public static Answered ask(MqService service, MqBound bound, Dataset ds, Map<String, Object> lowered, Panel panel, Slots slots, BiReportProperties props) {
        return ask(service, bound, ds, lowered, panel, slots, props, Time.NONE);
    }

    /** As above, with the host's time ({@link Time}). */
    @SuppressWarnings("unchecked")
    public static Answered ask(MqService service, MqBound bound, Dataset ds, Map<String, Object> lowered, Panel panel, Slots slots, BiReportProperties props, Time time) {
        return ask(service, bound, ds, lowered, panel, slots, props, time, java.util.function.UnaryOperator.identity());
    }

    /**
     * As above; {@code finish} sees the filled model query before it is asked (and before a highlight copy is made of it): what the reader's own what-if values add
     * ({@code params}) is the caller's, not the Sutra's.
     */
    @SuppressWarnings("unchecked")
    public static Answered ask(MqService service, MqBound bound, Dataset ds, Map<String, Object> lowered, Panel panel, Slots slots, BiReportProperties props, Time time,
            java.util.function.UnaryOperator<Map<String, Object>> finish) {
        List<String> notes = new ArrayList<>();
        Map<String, Object> mq = finish.apply(query(lowered, ds, panel, slots, props, time, notes));
        MqService.Answer a = service.ask(bound, MqParser.parse(JSON.valueToTree(mq)), false);
        List<List<Object>> rows = (List<List<Object>>) a.body().get("rows");
        List<List<Object>> highlighted = List.of();
        QueryResult marked = null;
        Map<String, Object> meta = (Map<String, Object>) a.body().get("meta");
        for (Object o : (List<Object>) lowered.get("slots")) {
            Map<String, Object> s = (Map<String, Object>) o;
            if ("selection".equals(s.get("kind")) && slots.selections().get(String.valueOf(s.get("from"))) instanceof Selection sel && !sel.values().isEmpty()
                    && "highlight".equals(sel.modeOf(String.valueOf(s.get("mode"))))) {
                Map<String, Object> markedQuery = JSON.convertValue(mq, Map.class);
                List<Object> where = new ArrayList<>((List<Object>) markedQuery.get("where"));
                where.add(filter(sel.field(), sel.op(), sel.values()));
                markedQuery.put("where", where);
                MqService.Answer m = service.ask(bound, MqParser.parse(JSON.valueToTree(markedQuery)), false);
                highlighted = (List<List<Object>>) m.body().get("rows");
                marked = m.result();
            }
        }
        Object limit = mq.get("limit");
        boolean cut = limit instanceof Number n && rows.size() >= n.intValue();
        return new Answered(a.body(), rows, highlighted, new Marks(list(meta.get("masked")), list(meta.get("warnings")), list(meta.get("noAccess")),
                meta.get("dataAsOf") == null ? null : String.valueOf(meta.get("dataAsOf")), Boolean.TRUE.equals(meta.get("cached")), cut, notes),
                a.result(), marked, mq);
    }

    private static List<String> list(Object o) {
        List<String> out = new ArrayList<>();
        if (o instanceof List<?> l) {
            l.forEach(x -> out.add(String.valueOf(x)));
        }
        return out;
    }

    /** The model query (as the map {@link MqParser} reads) the host asks for a lowered query, with no clock ({@link Time#NONE}). The lowered query is not changed. */
    public static Map<String, Object> query(Map<String, Object> lowered, Dataset ds, Panel panel, Slots slots, BiReportProperties props) {
        return query(lowered, ds, panel, slots, props, Time.NONE, new ArrayList<>());
    }

    /** The model query the host asks for a lowered query at the host's time. The lowered query is not changed. */
    public static Map<String, Object> query(Map<String, Object> lowered, Dataset ds, Panel panel, Slots slots, BiReportProperties props, Time time) {
        return query(lowered, ds, panel, slots, props, time, new ArrayList<>());
    }

    @SuppressWarnings("unchecked")
    private static Map<String, Object> query(Map<String, Object> lowered, Dataset ds, Panel panel, Slots slots, BiReportProperties props, Time time, List<String> notes) {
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
                    throw new IllegalArgumentException("the field parameter " + s.get("control") + " is not filled (LoweredHost.params works out the reader's choice, or the default)");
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
        List<Object> asked = new ArrayList<>((List<Object>) mq.get("where"));
        slots.carry().forEach(c -> asked.add(filter(c.field(), c.op(), c.values())));               // a run's own conditions (Check's tests) are filters of the query as it stands
        for (Object o : asked) {                                                                     // a filter on a measure is the having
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
        time(lowered, mq, time);
        return mq;
    }

    /**
     * The time of the query. The rule is the Sutra's {@code as-of} (a relative name in {@code time-rules}, a date as the query's own {@code time.as-of}), the dates the
     * reader asked, else the Sutra's {@code dates} (the query's {@code time.window}, or {@code time-rules.dates} when a literal as-of holds the query's time). The rule
     * is worked out by {@link AsOfRule#day}; a day it gives is the query's window of that day, as on the report path. With no rule the dates are asked as they stand.
     */
    @SuppressWarnings("unchecked")
    private static void time(Map<String, Object> lowered, Map<String, Object> mq, Time time) {
        Map<String, Object> rules = lowered.get("time-rules") instanceof Map<?, ?> r ? (Map<String, Object>) r : Map.of();
        Map<String, Object> written = mq.get("time") instanceof Map<?, ?> t ? (Map<String, Object>) t : Map.of();
        Map<String, Object> window = rules.get("dates") instanceof Map<?, ?> d ? (Map<String, Object>) d : written.get("window") instanceof Map<?, ?> w ? (Map<String, Object>) w : Map.of();
        String rule = rules.get("as-of") != null ? String.valueOf(rules.get("as-of")) : written.get("as-of") != null ? String.valueOf(written.get("as-of")) : null;
        String from = time.from() != null ? time.from() : window.get("from") == null ? null : String.valueOf(window.get("from"));
        String to = time.to() != null ? time.to() : window.get("to") == null ? null : String.valueOf(window.get("to"));
        if (PER_TABLE_RULE.equals(rule)) {
            rule = null;                                                                             // the default: each table's latest date, no rule to work out
        }
        if (rule != null && !AsOfRule.valid(rule)) {
            throw new IllegalArgumentException("the as-of rule '" + rule + "' is per-table, aligned, a date yyyy-mm-dd or a relative name (last-business-day, previous-month, last-5-business-days, this-quarter, ...)");
        }
        if (rule == null && from == null && to == null) {
            return;                                                                                  // nothing was said about time: the query reads the latest date
        }
        if (rule != null && time.current() == null) {
            throw new IllegalArgumentException("the query's as-of rule '" + rule + "' needs the host's business date and calendar (LoweredHost.Time)");
        }
        for (String d : new String[] {from, to}) {
            if (d != null && !ISO_DATE.matcher(d).matches()) {
                throw new IllegalArgumentException("'" + d + "' is not a date yyyy-mm-dd: a dates window is of dates, a relative name belongs to as-of");
            }
        }
        LocalDate day = AsOfRule.day(rule, from, to, time.current(), time.calendar(), time.aligned());
        Map<String, Object> out = new LinkedHashMap<>();
        if (day != null) {
            out.put("window", Map.of("from", day.toString(), "to", day.toString()));
        } else if (from != null && to != null) {
            out.put("window", Map.of("from", from, "to", to));
        } else if (from != null || to != null) {
            throw new IllegalArgumentException("a dates window needs both ends (from and to), got " + (from != null ? "from " + from : "to " + to));
        } else {
            return;                                                                                  // a rule that means the latest date of each table
        }
        mq.put("time", out);
    }

    private static final String PER_TABLE_RULE = AsOfRule.PER_TABLE;
    private static final java.util.regex.Pattern ISO_DATE = java.util.regex.Pattern.compile("\\d{4}-\\d{2}-\\d{2}");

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
                if (sel != null && !sel.values().isEmpty() && "filter".equals(sel.modeOf(String.valueOf(slot.get("mode"))))) {
                    where.add(filter(sel.field(), sel.op(), sel.values()));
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
