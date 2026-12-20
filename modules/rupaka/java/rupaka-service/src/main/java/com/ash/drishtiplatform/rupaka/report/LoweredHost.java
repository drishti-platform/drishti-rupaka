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

import com.ash.drishtiplatform.api.error.DrishtiException;
import com.ash.drishtiplatform.framework.server.analytics.host.mq.MqService;
import com.ash.drishtiplatform.framework.server.model.dataset.Dataset;
import com.ash.drishtiplatform.framework.server.model.dataset.Resolver;
import com.ash.drishtiplatform.framework.server.model.layer.ModelDef;
import com.ash.drishtiplatform.framework.server.model.mq.MqBound;
import com.ash.drishtiplatform.framework.server.model.mq.MqParser;
import com.ash.drishtiplatform.framework.server.model.mq.QueryResult;
import com.ash.drishtiplatform.rachana.analytic.Analytic;
import com.ash.drishtiplatform.rachana.el.BusinessCalendar;
import com.ash.drishtiplatform.rachana.model.Effects;
import com.ash.drishtiplatform.rachana.model.HostKind;
import com.ash.drishtiplatform.rachana.model.Panel;
import com.ash.drishtiplatform.rachana.model.Sutra;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Collection;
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
     * the conditions a run carries (Check's tests). A slot not in the query is ignored. {@code as} is the field a control's choice is on in THIS panel's model when it is not
     * the control's own (a link of the report maps one model's field to another's, {@link SutraPlans#slots}); a control with no entry filters its own field.
     */
    public record Slots(Map<String, List<Object>> controls, Map<String, Selection> selections, List<String> drill, Map<String, List<Object>> args, Map<String, String> params,
            List<ReportState.Carry> carry, Map<String, String> as) {

        /** No field of a control is mapped. */
        public Slots(Map<String, List<Object>> controls, Map<String, Selection> selections, List<String> drill, Map<String, List<Object>> args, Map<String, String> params,
                List<ReportState.Carry> carry) {
            this(controls, selections, drill, args, params, carry, Map.of());
        }

        public static final Slots NONE = new Slots(Map.of(), Map.of(), List.of(), Map.of(), Map.of());

        /** No condition carried. */
        public Slots(Map<String, List<Object>> controls, Map<String, Selection> selections, List<String> drill, Map<String, List<Object>> args, Map<String, String> params) {
            this(controls, selections, drill, args, params, List.of());
        }

        /** The same slots with the conditions a run carries. */
        public Slots carrying(List<ReportState.Carry> conditions) {
            return new Slots(controls, selections, drill, args, params, conditions, as);
        }

        /** The same slots with the field each control's choice is on in the panel's model. */
        public Slots mapping(Map<String, String> fields) {
            return new Slots(controls, selections, drill, args, params, carry, fields);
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
            Map<String, Object> mq, Fit fit) {

        /** An answer with nothing fitted ({@link Fit#NONE}). */
        public Answered(Map<String, Object> body, List<List<Object>> rows, List<List<Object>> highlighted, Marks marks, QueryResult result, QueryResult marked,
                Map<String, Object> mq) {
            this(body, rows, highlighted, marks, result, marked, mq, Fit.NONE);
        }
    }

    /**
     * What the host did so that an answer is never cut silently (the report path's features, {@link Options#report}): the limit the visual was asked at, the period a time series
     * was bucketed by (the axis column keeps its name; null when it was not), the count of rows in all when the answer was cut ({@code total}, {@code totalMore} when there
     * are more than {@link #PROBE}), and, for a tree panel with a colour measure, the answer of each prefix of its fields ({@code levels}, one per prefix, shortest first).
     */
    public record Fit(Integer limit, String period, Integer total, boolean totalMore, List<QueryResult> levels) {

        public static final Fit NONE = new Fit(null, null, null, false, List.of());
    }

    /** The rows counted at most to say how many there are in all. */
    public static final int PROBE = 50_000;

    private static final List<String> PERIODS = List.of("week", "month", "quarter", "year");

    /**
     * What the caller asks of the host beside the slots: {@code explain} (the author's request for the plan, passed to {@link MqService#ask}); {@code limit} (the reader's
     * own, the "Show all" button: more than the panel's limit up to {@link VisualQueries#SHOW_ALL}, or fewer); {@code report} (the report path's features, {@link Fit}: the
     * period fit of a time series, the count of an answer that was cut, the levels of a tree).
     */
    public record Options(boolean explain, Integer limit, boolean report) {

        public static final Options NONE = new Options(false, null, false);
    }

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
        return ask(service, bound, ds, lowered, panel, slots, props, time, finish, Options.NONE);
    }

    /** As above, with what the caller asks beside the slots ({@link Options}). */
    @SuppressWarnings("unchecked")
    public static Answered ask(MqService service, MqBound bound, Dataset ds, Map<String, Object> lowered, Panel panel, Slots slots, BiReportProperties props, Time time,
            java.util.function.UnaryOperator<Map<String, Object>> finish, Options options) {
        List<String> notes = new ArrayList<>();
        Map<String, Object> mq = finish.apply(query(lowered, ds, panel, slots, props, time, notes));
        if (options.limit() != null) {
            readerLimit(mq, panel, options.limit());
        }
        if (panel != null && keyedGroup(panel)) {
            keyed(mq, ds, "perspective".equals(group(panel)));                                       // the table's own rows carry their key (Perspective updates by it, Python's rows are the table's)
        }
        Integer limit = mq.get("limit") instanceof Number n ? n.intValue() : null;
        boolean fitting = options.report() && (panel == null || fits(panel));                       // no panel: a control's list of values, cut with its count and never bucketed
        String axis = fitting && panel != null ? axisOf(ds, panel, mq) : null;
        String fixed = panel == null ? null : period(panel);
        String period = null;
        Map<String, Object> asked = mq;
        MqService.Answer a;
        if (axis != null && fixed != null && PERIODS.contains(fixed)) {                                             // a fixed period: always that period
            asked = bucketed(mq, axis, fixed, limit);
            a = service.ask(bound, parse(asked), options.explain());
            period = fixed;
        } else {
            a = service.ask(bound, parse(mq), options.explain());
        }
        Integer total = null;
        boolean totalMore = false;
        if (fitting && period == null && limit != null && a.result().rows() >= limit) {
            if (axis != null && !"day".equals(fixed)) {                                           // a time series is asked again by period, until the whole range fits
                for (String p : PERIODS) {
                    Map<String, Object> qb = bucketed(mq, axis, p, limit + 1);
                    MqService.Answer ab = service.ask(bound, parse(qb), options.explain());
                    if (ab.result().rows() <= limit) {
                        a = ab;
                        asked = qb;
                        period = p;
                        break;
                    }
                }
            }
            if (period == null) {                                                                  // any other answer says how many rows there are in all
                try {
                    Map<String, Object> all = JSON.convertValue(mq, Map.class);
                    all.put("limit", PROBE + 1);
                    int n = service.ask(bound, parse(all), false).result().rows();
                    total = Math.min(n, PROBE);
                    totalMore = n > PROBE;
                } catch (DrishtiException e) {
                    total = limit;                                                                 // too many to count here: "first 500 of more than 500"
                    totalMore = true;
                }
            }
        }
        QueryResult shown = period == null ? a.result() : renamed(a.result(), axis + "." + period + "_start", axis);
        List<List<Object>> rows = (List<List<Object>>) a.body().get("rows");
        List<List<Object>> highlighted = List.of();
        QueryResult marked = null;
        Map<String, Object> meta = (Map<String, Object>) a.body().get("meta");
        for (Object o : period != null ? List.<Object>of() : (List<Object>) lowered.get("slots")) {      // a series bucketed by period has no mark to highlight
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
        boolean cut = period == null && limit != null && rows.size() >= limit;
        List<QueryResult> levels = options.report() && panel != null ? levels(service, bound, ds, lowered, panel, mq) : List.of();
        return new Answered(a.body(), rows, highlighted, new Marks(list(meta.get("masked")), list(meta.get("warnings")), list(meta.get("noAccess")),
                meta.get("dataAsOf") == null ? null : String.valueOf(meta.get("dataAsOf")), Boolean.TRUE.equals(meta.get("cached")), cut, notes),
                shown, marked, asked, new Fit(limit, period, total, totalMore, levels));
    }

    // ---- the rows: behind a mark, read whole for a file, as an Arrow stream ----------------------------------------------------

    /**
     * What a caller wants of {@link #rows}. {@code table} true: the rows of the table behind the visual (every column of the first table it reads, no grouping), under the
     * query's filters and the drill-down path, and {@code mark} (null: all of them); {@code limit} is the reader's own (null: {@link BiReportProperties#showRows}). {@code table}
     * false: the visual's own query, as it stands ({@code limit} null) or read whole up to {@code limit} rows.
     */
    public record Want(boolean table, ReportState.Mark mark, Integer limit) {

        /** The visual's own query as it stands (the Arrow stream of a visual). */
        public static final Want AS_IS = new Want(false, null, null);

        /** The rows of the table behind the visual, of the mark when it names one. */
        public static Want behind(ReportState.Mark mark, Integer limit) {
            return new Want(true, mark, limit);
        }

        /** The visual's own query read whole, up to {@code limit} rows (a table or a matrix for a file). */
        public static Want whole(int limit) {
            return new Want(false, null, limit);
        }
    }

    /** The rows: the engine's result, the model query that was asked and, when the query's order was left out for a measure the reader may not see, the words that say so. */
    public record Rows(QueryResult result, Map<String, Object> mq, String unsorted) {}

    /**
     * The one way a lowered query is read as rows (the rows behind a mark, {@code queryRows}, the Arrow stream, the non-statement exports): the query filled exactly as
     * {@link #ask} fills it, then asked as the bound reader (their row rules, their masks). A query sorted by a measure masked for the reader is asked again without its order
     * and says so ({@link Rows#unsorted}): its order would tell the masked figures.
     */
    @SuppressWarnings("unchecked")
    public static Rows rows(MqService service, MqBound bound, Dataset ds, Map<String, Object> lowered, Panel panel, Slots slots, BiReportProperties props, Time time,
            java.util.function.UnaryOperator<Map<String, Object>> finish, Want want) {
        Map<String, Object> mq = finish.apply(query(lowered, ds, panel, slots, props, time, new ArrayList<>()));
        if (want.table()) {
            behind(mq, ds, props, want);
        } else {
            if (want.limit() != null) {
                mq.put("limit", want.limit());
            }
            if (panel != null && keyedGroup(panel)) {
                keyed(mq, ds, "perspective".equals(group(panel)));
            }
        }
        MqService.Answer a;
        String unsorted = null;
        try {
            a = service.ask(bound, parse(mq), false);
        } catch (com.ash.drishtiplatform.framework.server.model.mq.MqException e) {
            if (!(mq.get("sort") instanceof List<?> sort) || sort.isEmpty() || e.getMessage() == null || !e.getMessage().contains("cannot be sorted on")) {
                throw e;
            }
            mq.put("sort", new ArrayList<>());                                                       // QA2-18: drawn in the query's own order, never no rows at all
            a = service.ask(bound, parse(mq), false);
            unsorted = "Not sorted: " + e.getMessage().replaceFirst("^DRS-\\d+ ", "").replace(": it cannot be sorted on", "") + ", and its order would tell the masked figures.";
        }
        return new Rows(a.result(), mq, unsorted);
    }

    /**
     * A Perspective visual's rows are the table's own and carry the key Perspective updates them by: the table's {@code id} and, for a live table, {@code updateSeq} (what a
     * client asks "changed since" by), after the fields the visual names.
     */
    @SuppressWarnings("unchecked")
    private static void keyed(Map<String, Object> mq, Dataset ds, boolean withSeq) {
        List<String> fields = (List<String>) ((Map<String, Object>) mq.get("select")).get("fields");
        Resolver resolver = new Resolver(ds);
        String table = fields.stream().map(f -> VisualQueries.tableOf(resolver, f)).filter(t -> t != null).findFirst().orElse(null);
        if (table == null) {
            return;
        }
        if (!fields.contains(table + "." + Dataset.ID)) {
            fields.add(table + "." + Dataset.ID);
        }
        if (withSeq && ds.tables().get(table).isLive() && !fields.contains(table + "." + Dataset.SEQ)) {
            fields.add(table + "." + Dataset.SEQ);
        }
    }

    /**
     * The marks the server gives an answer (the names the linked and live UI reads from {@code marks}): {@code asOf} (the date the figures are as of, ISO: the date asked, else
     * the current business date), {@code count} (the rows in all: {@code total} when the answer was cut, else {@code rows}) and, when a source serving one of {@code kinds} is past
     * its {@code stale-after}, {@code staleSince} (epoch milliseconds: the oldest last update among them).
     */
    public static Map<String, Object> marks(Time time, Collection<String> kinds, Function<String, java.util.Optional<java.time.Instant>> staleSince, int rows, Integer total) {
        Map<String, Object> marks = new LinkedHashMap<>();
        String asOf = time.to() != null ? time.to() : time.current() == null ? null : String.valueOf(time.current().get());
        if (asOf != null) {
            marks.put("asOf", asOf);
        }
        marks.put("count", total != null ? total : rows);
        java.time.Instant oldest = null;
        for (String kind : kinds) {
            java.time.Instant since = kind == null ? null : staleSince.apply(kind).orElse(null);
            if (since != null && (oldest == null || since.isBefore(oldest))) {
                oldest = since;
            }
        }
        if (oldest != null) {
            marks.put("staleSince", oldest.toEpochMilli());
        }
        return marks;
    }

    /**
     * The model query as the host asks it of a Perspective or Python panel: with the table's row key after the fields ({@link #keyed}), so what is sized or shared for the visual
     * is what is asked. Any other panel's query is returned as it is.
     */
    public static com.ash.drishtiplatform.api.analytics.ModelQuery asAsked(com.ash.drishtiplatform.api.analytics.ModelQuery q, Dataset ds, Panel panel) {
        if (panel == null || !keyedGroup(panel)) {
            return q;
        }
        List<String> fields = new ArrayList<>(q.fields());
        Map<String, Object> mq = new LinkedHashMap<>();
        Map<String, Object> select = new LinkedHashMap<>();
        select.put("fields", fields);
        mq.put("select", select);
        keyed(mq, ds, "perspective".equals(group(panel)));
        return new com.ash.drishtiplatform.api.analytics.ModelQuery(fields, q.measures(), q.filters(), q.from(), q.to(), q.orderBy(), q.limit(), q.layer(), q.detail());
    }

    /** A Perspective or Python panel reads the table's own rows: they carry the table's row id (a Perspective panel of a live table also its change counter). */
    private static boolean keyedGroup(Panel panel) {
        String g = group(panel);
        return "perspective".equals(g) || "python".equals(g);
    }

    /**
     * Live {@code since}: a Perspective panel over a live table asks only the rows whose change counter ({@code updateSeq}) is greater than the one the client holds. Any other
     * panel, a table that is not live, or no {@code since}, leaves the query as it is.
     */
    @SuppressWarnings("unchecked")
    public static Map<String, Object> since(Map<String, Object> mq, Dataset ds, Panel panel, Long since) {
        return panel == null || !"perspective".equals(group(panel)) ? mq : sinceOf(mq, ds, since);
    }

    /** {@link #since} for a query already known to be a Perspective panel's. */
    @SuppressWarnings("unchecked")
    static Map<String, Object> sinceOf(Map<String, Object> mq, Dataset ds, Long since) {
        if (since == null) {
            return mq;
        }
        List<String> fields = (List<String>) ((Map<String, Object>) mq.get("select")).get("fields");
        Resolver resolver = new Resolver(ds);
        String table = fields.stream().map(f -> VisualQueries.tableOf(resolver, f)).filter(t -> t != null).findFirst().orElse(null);
        if (table == null || !ds.tables().get(table).isLive()) {
            return mq;
        }
        List<Object> where = new ArrayList<>((List<Object>) mq.get("where"));
        where.add(filter(table + "." + Dataset.SEQ, "gt", List.of(since)));
        mq.put("where", where);
        return mq;
    }

    /** The query as the rows of the table behind it: every column of its table, no measure, ordered by the row id, the drill-down path and the mark as filters. */
    @SuppressWarnings("unchecked")
    private static void behind(Map<String, Object> mq, Dataset ds, BiReportProperties props, Want want) {
        Map<String, Object> select = (Map<String, Object>) mq.get("select");
        List<String> fields = (List<String>) select.get("fields");
        List<String> cols = VisualQueries.rowColumns(ds, fields, (List<String>) select.get("measures"));
        List<Object> where = new ArrayList<>((List<Object>) mq.get("where"));
        if (mq.get("drill") instanceof Map<?, ?> d && !((List<?>) d.get("path")).isEmpty()) {          // the path narrows by the level each step went through
            List<String> levels = ds.hierarchies().get(String.valueOf(d.get("hierarchy")));
            int start = levels == null ? -1 : fields.stream().mapToInt(levels::indexOf).filter(i -> i >= 0).findFirst().orElse(-1);
            if (start < 0) {
                throw new IllegalArgumentException("the query groups by no level of '" + d.get("hierarchy") + "', so it has no hierarchy to drill down");
            }
            List<Object> path = (List<Object>) d.get("path");
            for (int i = 0; i < path.size() && start + i < levels.size(); i++) {
                where.add(filter(levels.get(start + i), "eq", List.of(path.get(i))));
            }
        }
        if (want.mark() != null && want.mark().field() != null && !want.mark().values().isEmpty()) {
            where.add(filter(want.mark().field(), "in", want.mark().values()));
        }
        select.put("fields", cols);
        select.put("measures", new ArrayList<>());
        mq.put("where", where);
        mq.put("having", new ArrayList<>());
        mq.remove("drill");
        mq.remove("totals");
        mq.put("shape", "rows");
        Map<String, Object> id = new LinkedHashMap<>();
        id.put("by", cols.get(0));
        id.put("desc", false);
        mq.put("sort", new ArrayList<>(List.of(id)));
        mq.put("limit", Math.min(props.showRows(), want.limit() != null ? want.limit() : props.showRows()));
    }

    private static com.ash.drishtiplatform.framework.server.model.mq.ModelQuery parse(Map<String, Object> mq) {
        return MqParser.parse(JSON.valueToTree(mq));
    }

    // ---- the report path's features: reader's limit, period fit, count, levels --------------------------------------------

    private static final Set<String> TREES = Set.of("tree");

    /** The reader's own limit ("Show all", or fewer): more than the panel's up to {@link VisualQueries#SHOW_ALL} (not a Perspective kind), else the smaller of the two. */
    private static void readerLimit(Map<String, Object> mq, Panel panel, int reader) {
        int want = mq.get("limit") instanceof Number n ? n.intValue() : reader;
        mq.put("limit", reader > want && (panel == null || !"perspective".equals(group(panel))) ? Math.min(reader, VisualQueries.SHOW_ALL) : Math.min(want, reader));
    }

    /** The catalogue group of a host kind; null for any other panel. */
    private static String group(Panel p) {
        if (!"host".equals(p.kind().id())) {
            return null;
        }
        VisualCatalogue.Type spec = VisualCatalogue.type(hostType(p));
        return spec == null ? "chart" : spec.group();
    }

    /** A panel whose cut answer the host fits: not a distribution (it is binned) and not a Perspective kind (it reads its rows as they are). */
    private static boolean fits(Panel p) {
        String kind = p.kind().id();
        String type = String.valueOf(p.options().get("type"));
        return !VisualCatalogue.DISTRIBUTIONS.contains(kind) && !("chart".equals(kind) && VisualCatalogue.DISTRIBUTIONS.contains(type)) && !"perspective".equals(group(p));
    }

    @SuppressWarnings("unchecked")
    private static Map<String, Object> wells(Panel p) {
        return p.options().get("wells") instanceof Map<?, ?> m ? (Map<String, Object>) m : Map.of();
    }

    /** The first field of a time series (a line, area, column or combo chart with an axis well) when it is a plain date or timestamp column; else null. */
    @SuppressWarnings("unchecked")
    private static String axisOf(Dataset ds, Panel p, Map<String, Object> mq) {
        String type = String.valueOf(p.options().get("type"));
        boolean series = "chart".equals(p.kind().id()) && (Set.of("line", "area", "combo").contains(type) || "bar".equals(type) && !Boolean.TRUE.equals(p.options().get("horizontal")));
        List<String> fields = (List<String>) ((Map<String, Object>) mq.get("select")).get("fields");
        if (!series || fields.isEmpty() || !(wells(p).get("axis") instanceof List<?> axis) || axis.isEmpty()) {
            return null;
        }
        try {
            Resolver r = new Resolver(ds);
            Resolver.ColRef ref = r.resolve(List.of(fields.get(0).split("\\.")), null);
            if (ref.part() != null || ref.column() == null) {
                return null;
            }
            Dataset.Column c = r.column(ref.table(), ref.column());
            return c != null && ("date".equals(c.type()) || "timestamp".equals(c.type())) ? fields.get(0) : null;
        } catch (RuntimeException e) {
            return null;
        }
    }

    /** The panel's fixed period ({@code format.period}: {@code auto} the default, {@code day} never bucketed, {@code week} to {@code year} always that period); null when it writes none. */
    private static String period(Panel p) {
        Object f = p.options().get("format");
        Object v = f instanceof Map<?, ?> m ? m.get("period") : null;
        return v == null ? null : String.valueOf(v).trim().toLowerCase(java.util.Locale.ROOT);
    }

    /** A drill-down asks a deeper level in the place of the one the visual groups by: a sort by the replaced level is a sort by the level that took its place. */
    @SuppressWarnings("unchecked")
    private static void sortByDrilledLevel(Map<String, Object> mq, Dataset ds, List<String> fields) {
        if (!(mq.get("drill") instanceof Map<?, ?> d) || !(d.get("path") instanceof List<?> path) || path.isEmpty()) {
            return;
        }
        List<String> levels = ds.hierarchies().getOrDefault(String.valueOf(d.get("hierarchy")), List.of());
        String replaced = fields.stream().filter(levels::contains).findFirst().orElse(null);
        int level = levels.indexOf(replaced) + path.size();
        if (replaced == null || level >= levels.size()) {
            return;                                                     // the model layer refuses such a drill in its own words
        }
        ((List<Map<String, Object>>) mq.get("sort")).stream().filter(s -> replaced.equals(s.get("by"))).forEach(s -> s.put("by", levels.get(level)));
    }

    /** The query with its date axis bucketed by a period ({@code <axis>.<period>_start}), in date order. */
    @SuppressWarnings("unchecked")
    static Map<String, Object> bucketed(Map<String, Object> mq, String axis, String period, Integer limit) {
        String b = axis + "." + period + "_start";
        Map<String, Object> out = JSON.convertValue(mq, Map.class);
        Map<String, Object> select = (Map<String, Object>) out.get("select");
        List<String> fields = new ArrayList<>((List<String>) select.get("fields"));
        fields.set(0, b);
        select.put("fields", fields);
        List<Object> sort = new ArrayList<>();
        for (Object o : (List<Object>) out.get("sort")) {
            Map<String, Object> s = (Map<String, Object>) o;
            if (axis.equals(s.get("by"))) {
                s.put("by", b);
            }
            sort.add(s);
        }
        if (sort.isEmpty()) {
            Map<String, Object> one = new LinkedHashMap<>();
            one.put("by", b);
            one.put("desc", false);
            sort.add(one);
        }
        out.put("sort", sort);
        out.put("limit", limit);
        return out;
    }

    /** The bucketed column under the axis's own name, so the visual (and a pushed live answer) finds it where it looks. */
    private static QueryResult renamed(QueryResult r, String from, String to) {
        List<com.ash.drishtiplatform.framework.server.data.ArrowIpcWriter.Column> cols = r.columns().stream()
                .map(c -> c.name().equals(from) ? new com.ash.drishtiplatform.framework.server.data.ArrowIpcWriter.Column(to, c.kind(), c.values()) : c).toList();
        return new QueryResult(cols, r.rows(), r.meta());
    }

    /**
     * A tree panel with a colour measure (sunburst, icicle): the filled query asked once per prefix of its fields, shortest first. Without them the browser has no figure for an
     * inner node of a measure that does not add up, or adds one (the server computes every number).
     */
    @SuppressWarnings("unchecked")
    private static List<QueryResult> levels(MqService service, MqBound bound, Dataset ds, Map<String, Object> lowered, Panel panel, Map<String, Object> mq) {
        if (!TREES.contains(panel.kind().id()) || !(wells(panel).get("colour") instanceof List<?> colour) || colour.isEmpty()) {
            return List.of();
        }
        List<String> fields = (List<String>) ((Map<String, Object>) mq.get("select")).get("fields");
        List<String> measures = (List<String>) ((Map<String, Object>) mq.get("select")).get("measures");
        List<QueryResult> out = new ArrayList<>();
        for (int i = 1; i < fields.size(); i++) {
            Map<String, Object> q = JSON.convertValue(mq, Map.class);
            List<String> prefix = new ArrayList<>(fields.subList(0, i));
            ((Map<String, Object>) q.get("select")).put("fields", prefix);
            List<Object> sort = new ArrayList<>();
            for (String o : order(ds, prefix, measures, (String) lowered.get("order"))) {
                Map<String, Object> one = new LinkedHashMap<>();
                one.put("by", o.substring(0, o.lastIndexOf(' ')));
                one.put("desc", o.endsWith(" desc"));
                sort.add(one);
            }
            q.put("sort", sort);
            out.add(service.ask(bound, parse(q), false).result());
        }
        return out;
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

    /**
     * A python visual hands the runner rows, never a computed measure: a Python measure of its values well is asked as the columns it groups by and reads
     * ({@code by}, then {@code inputs}; the table's own rows follow), and leaves the measures. Fields and measures are changed in place.
     */
    static void pythonMeasures(Dataset ds, List<String> fields, List<String> measures) {
        for (String m : new ArrayList<>(measures)) {
            Dataset.Measure pm = ds.measures().get(m);
            if (pm == null || pm.python() == null) {
                continue;
            }
            measures.remove(m);
            for (String f : pm.by()) {
                if (!fields.contains(f)) {
                    fields.add(f);
                }
            }
            for (String f : pm.inputs()) {
                if (!fields.contains(f)) {
                    fields.add(f);
                }
            }
        }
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
        if (mq.get("sort") instanceof List<?> sorts) {                                             // level 1.7: a sort's by may be { param }: the field or measure the choice names
            List<Object> named = new ArrayList<>();
            for (Object o : sorts) {
                if (o instanceof Map<?, ?> one && one.get("by") instanceof Map<?, ?> ref && ref.get("param") != null) {
                    String by = slots.params().get(String.valueOf(ref.get("param")));
                    if (by == null) {
                        throw new IllegalArgumentException("the field parameter " + ref.get("param") + " is not filled (LoweredHost.params works out the reader's choice, or the default)");
                    }
                    Map<String, Object> copy = new LinkedHashMap<>();
                    one.forEach((k, v) -> copy.put(String.valueOf(k), v));
                    copy.put("by", by);
                    named.add(copy);
                } else {
                    named.add(o);
                }
            }
            mq.put("sort", named);
        }
        if (!((List<?>) lowered.get("classify")).isEmpty()) {                                       // a table's columns, split by the model's kind
            List<String> f = new ArrayList<>();
            List<String> m = new ArrayList<>();
            fields.forEach(x -> (ds.measures().containsKey(x) ? m : f).add(x));
            m.addAll(measures);
            fields = f;
            measures = m;
        }
        if (panel != null && "python".equals(group(panel))) {
            pythonMeasures(ds, fields, measures);
        }
        if (panel != null && "perspective".equals(group(panel))) {                                  // a Perspective pivot's values well names columns of the table (it sums them in the browser): never measures of the model
            for (String m : new ArrayList<>(measures)) {
                if (!ds.measures().containsKey(m)) {
                    measures.remove(m);
                    if (!fields.contains(m)) {
                        fields.add(m);
                    }
                }
            }
        }
        if (panel != null && isHistogram(panel)) {                                                  // a histogram's values well may name a numeric field: its rows are binned, never aggregated (A4c)
            for (String m : new ArrayList<>(measures)) {
                if (!ds.measures().containsKey(m)) {
                    measures.remove(m);
                    if (!fields.contains(m)) {
                        fields.add(m);
                    }
                }
            }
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
        sortByDrilledLevel(mq, ds, fields);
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
                    String on = slots.as().getOrDefault(String.valueOf(slot.get("control")), String.valueOf(slot.get("field")));
                    if ("relative".equals(op) && v.size() == 2 && ISO_DATE.matcher(String.valueOf(v.get(0))).matches() && ISO_DATE.matcher(String.valueOf(v.get(1))).matches()) {
                        where.add(filter(on, "ge", List.of(v.get(0))));         // the report path has already worked the window out (ReportRelativeDates): the whole days from..to, never a relative filter with no window
                        where.add(filter(on, "lt", List.of(java.time.LocalDate.parse(String.valueOf(v.get(1))).plusDays(1).toString())));
                        return;
                    }
                    if ("between".equals(op) && v.size() == 2 && (v.get(0) == null || v.get(1) == null)) {
                        where.add(v.get(0) == null ? filter(on, "le", List.of(v.get(1))) : filter(on, "ge", List.of(v.get(0))));      // a range with one end open (the old slicer's from-only / to-only)
                        return;
                    }
                    where.add(filter(on, op, "eq".equals(op) || "contains".equals(op) ? List.of(v.get(0)) : v));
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

    private static boolean isHistogram(Panel p) {
        return "histogram".equals(p.kind().id()) || "chart".equals(p.kind().id()) && "histogram".equals(String.valueOf(p.options().get("type")));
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
