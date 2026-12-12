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

import com.ash.drishtiplatform.api.analytics.ModelQuery;
import com.ash.drishtiplatform.api.error.DrishtiException;
import com.ash.drishtiplatform.framework.server.analytics.host.mq.MqService;
import com.ash.drishtiplatform.framework.server.analytics.host.query.BiLiveProperties;
import com.ash.drishtiplatform.framework.server.analytics.host.query.DuckDbEngine;
import com.ash.drishtiplatform.framework.server.analytics.host.query.Layers;
import com.ash.drishtiplatform.framework.server.analytics.host.query.QueryProperties;
import com.ash.drishtiplatform.framework.server.analytics.host.query.QueryService;
import com.ash.drishtiplatform.framework.server.bi.dataset.Dataset;
import com.ash.drishtiplatform.framework.server.bi.dataset.ExpectedValue;
import com.ash.drishtiplatform.framework.server.bi.layer.ModelDef;
import com.ash.drishtiplatform.framework.server.bi.mq.LoadedDataset;
import com.ash.drishtiplatform.framework.server.bi.mq.ModelView;
import com.ash.drishtiplatform.framework.server.bi.mq.MqHarness;
import com.ash.drishtiplatform.framework.server.bi.mq.QueryCaller;
import com.ash.drishtiplatform.framework.server.bi.mq.QueryResult;
import com.ash.drishtiplatform.framework.server.bi.mq.SampleLake;
import com.ash.drishtiplatform.rachana.model.Panel;
import com.ash.drishtiplatform.rupaka.report.BiReportProperties;
import com.ash.drishtiplatform.rupaka.report.FieldParams;
import com.ash.drishtiplatform.rupaka.report.LoweredHost;
import com.ash.drishtiplatform.rupaka.report.Report;
import com.ash.drishtiplatform.rupaka.report.ReportState;
import com.ash.drishtiplatform.rupaka.report.VisualQueries;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.JsonNodeFactory;
import java.math.BigDecimal;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.function.BiConsumer;

/**
 * The second half of the side-by-side proof: both queries of each data panel are run on the engine, as each of seven readers, over the in-memory sample
 * lake the module's parity test uses ({@link SampleLake}, DuckDB, row rules and masks per reader), and the resulting tables are compared. The old query
 * is what {@link VisualQueries} builds; the new one is the lowered query ({@code Lowering.queries}) as the production host asks it ({@link LoweredHost#query}),
 * answered by {@link MqService} exactly as a model query is. A slicer choice on a page is run too: the old path with the choice in its state, the new one
 * with the control's slot filled ({@code in} on the control's field). The values are compared as the parity test compares them; the rows as a set, and as a
 * list when both sides wrote an order.
 */
final class FoldExecute {

    private static final ObjectMapper JSON = new ObjectMapper();
    private static final List<Map.Entry<String, MqHarness.Reader>> PERSONS = List.of(
            Map.entry("desk-head", new MqHarness.Reader("hana", true, "", List.of("desk-head"))),
            Map.entry("risk", MqHarness.RITA),
            Map.entry("analyst", MqHarness.ANN),
            Map.entry("admin", new MqHarness.Reader("ada", true, "", List.of("admin"))),
            Map.entry("no-raw-power", new MqHarness.Reader("nora", false, "", List.of("risk"))),
            Map.entry("unnamed-role", new MqHarness.Reader("ulla", true, "", List.of("intern"))));

    private final BiConsumer<String, String[]> diff;
    private final Report report;
    private final Report.Page page;
    private final Extras extras;
    private int runs;

    private FoldExecute(BiConsumer<String, String[]> diff, Report report, Report.Page page, Extras extras) {
        this.diff = diff;
        this.report = report;
        this.page = page;
        this.extras = extras;
    }

    /**
     * The ways of asking one visual as to the reader's parameters: none chosen (every parameter at its default), then, for each field parameter its wells name, each of its
     * other choices alone.
     */
    private static List<Variant> parameterVariants(Report.Visual v, Extras extras) {
        List<Variant> out = new ArrayList<>(List.of(Variant.PLAIN));
        java.util.Set<String> used = new TreeSet<>();
        v.wells().values().forEach(l -> l.stream().filter(FieldParams::isParam).forEach(i -> used.add(i.substring(FieldParams.PREFIX.length()))));
        for (String name : used) {
            ModelDef.Parameter p = extras.params().get(name);
            if (p == null) {
                continue;
            }
            String standard = FieldParams.choice(FieldParams.PREFIX + name, extras.params(), Map.of());
            for (String choice : p.fields()) {
                if (!choice.equals(standard)) {
                    out.add(new Variant(" | " + name + " = " + choice, null, null, null, Map.of(name, choice), List.of(), null));
                }
            }
        }
        return out;
    }

    /** What the execution did: the queries asked on each side (counted once per reader). */
    record Done(int asked, String note) {}

    /**
     * What a report asks beyond its slicers: the model's parameters, the field-parameter controls of the migrated Sutra (control id to the model's parameter name) and
     * the report's expected-value tests (Check).
     */
    record Extras(Map<String, ModelDef.Parameter> params, Map<String, String> paramControls, List<ExpectedValue> tests) {
        static final Extras NONE = new Extras(Map.of(), Map.of(), List.of());
    }

    /** One way of asking a panel: a slicer choice, the reader's parameter values, the conditions and the date a Check test carries. */
    private record Variant(String how, String slicerId, String slicerValue, String control, Map<String, Object> params, List<ReportState.Carry> carry, String date) {
        static final Variant PLAIN = new Variant("", null, null, null, Map.of(), List.of(), null);
    }

    /**
     * Runs every data panel of the report on both paths and reports each difference to {@code diff} (code, then at and text).
     *
     * @param queries the lowered queries of the migrated Sutra by panel id
     * @param panelOf the new panel id of an old visual
     */
    static Done run(Report report, Dataset ds, FoldDatasets.Texts texts, Map<String, Map<String, Object>> queries, java.util.function.BiFunction<String, String, String> panelOf, java.util.function.Function<String, Panel> panelById,
            java.util.function.BiFunction<String, String, String> controlOf, Extras extras, BiConsumer<String, String[]> diff, Path scratch) throws Exception {
        ModelView view;
        try {
            view = MqHarness.model(texts.model(), k -> Optional.empty(), texts.tables().toArray(String[]::new));
        } catch (RuntimeException e) {
            return new Done(0, "not run: the model does not load in the sample lake (" + e.getMessage() + ")");
        }
        Dataset flat = ds == null ? view.flat() : ds;
        if (flat.framed()) {
            return new Done(0, "not run: a framed dataset has no sample lake");
        }
        SampleLake lake = new SampleLake(List.of(flat));
        boolean live = flat.tables().values().stream().anyMatch(Dataset.Table::isLive);
        Files.createDirectories(scratch);
        int asked = 0;
        try (QueryService service = service(scratch, lake, live)) {
            String key = "fold:" + report.name();
            LoadedDataset loaded = new LoadedDataset(key, Layers.key(key), flat, "h|" + flat.measures().values().stream().map(m -> m.name() + "=" + m.expr()).toList());
            MqHarness h = new MqHarness(service, SampleLake.DAY2);
            MqService mq = new MqService(com.ash.drishtiplatform.framework.server.bi.mq.MqProperties.defaults());
            for (Report.Page p : report.pages()) {
                String choice = firstChoice(service, report, p, flat, loaded, h.caller(flat, new MqHarness.Reader("ada", true, "", List.of("admin"))));
                for (Report.Visual v : p.visuals()) {
                    String id = panelOf.apply(p.id(), v.id());
                    Map<String, Object> q = id == null ? null : queries.get(id);
                    if (q == null || "slicer".equals(v.type()) || Kinds.of(v.type()) == null) {
                        continue;
                    }
                    for (Map.Entry<String, MqHarness.Reader> person : PERSONS) {
                        for (Variant a : parameterVariants(v, extras)) {                        // the defaults, then each other choice of each field parameter the visual names
                            FoldExecute x = new FoldExecute(diff, report, p, extras);
                            x.panel(service, loaded, h, mq, view, flat, key, v, q, panelById.apply(id), person, a);
                            asked += x.runs;
                        }
                        if (choice != null) {
                            String sid = choice.substring(0, choice.indexOf('\u0001'));
                            FoldExecute y = new FoldExecute(diff, report, p, extras);
                            y.panel(service, loaded, h, mq, view, flat, key, v, q, panelById.apply(id), person,
                                    new Variant(" | slicer", sid, choice.substring(choice.indexOf('\u0001') + 1), controlOf.apply(p.id(), sid), Map.of(), List.of(), null));
                            asked += y.runs;
                        }
                    }
                }
            }
            for (ExpectedValue t : extras.tests()) {                                        // Check's visual tests: the visual's query with the test's own conditions and date
                if (t.visual() == null) {
                    continue;                                                               // a measure test asks the model, not a visual: the same on either path
                }
                Report.Page p = report.pages().stream().filter(x -> x.visual(t.visual()) != null).findFirst().orElse(null);
                Report.Visual v = p == null ? null : p.visual(t.visual());
                String id = v == null ? null : panelOf.apply(p.id(), v.id());
                Map<String, Object> q = id == null ? null : queries.get(id);
                if (q == null || Kinds.of(v.type()) == null) {
                    continue;
                }
                List<ReportState.Carry> carry = t.filters().stream().map(c -> new ReportState.Carry(c.field(), c.op(), c.values().stream().<Object>map(String::valueOf).toList())).toList();
                for (Map.Entry<String, MqHarness.Reader> person : PERSONS) {
                    FoldExecute x = new FoldExecute(diff, report, p, extras);
                    x.panel(service, loaded, h, mq, view, flat, key, v, q, panelById.apply(id), person, new Variant(" | test '" + t.label() + "'", null, null, null, Map.of(), carry, t.date()));
                    asked += x.runs;
                }
            }
        }
        return new Done(asked, "");
    }

    private static QueryService service(Path store, SampleLake lake, boolean live) {
        QueryProperties props = com.ash.drishtiplatform.framework.server.bi.engine.RecordKnobs.props(store.toString());
        if (live) {
            BiLiveProperties l = BiLiveProperties.defaults().fast(java.time.Duration.ofMillis(20), java.time.Duration.ofHours(1));
            return new QueryService(props, l, new DuckDbEngine(props), lake, Clock.fixed(java.time.Instant.parse("2026-10-09T10:00:00Z"), java.time.ZoneOffset.UTC));
        }
        BiLiveProperties l = new BiLiveProperties(false, null, null, null, null, null, null, null, null, null, null, null);
        return new QueryService(props, l, new DuckDbEngine(props), lake, Clock.systemUTC());
    }

    /** The first slicer of the page (a list or a dropdown) and its first value, as {@code id <SOH> value}; null when the page has none. */
    private static String firstChoice(QueryService service, Report report, Report.Page page, Dataset ds, LoadedDataset loaded, QueryCaller admin) {
        for (Report.Visual s : page.visuals()) {
            Object mode = s.format() == null ? null : s.format().get("mode");
            if (!"slicer".equals(s.type()) || mode != null && !List.of("list", "dropdown").contains(String.valueOf(mode))) {
                continue;
            }
            try {
                VisualQueries.Built b = VisualQueries.build(report, page, s, ReportState.NONE, ds, BiReportProperties.defaults(), (f, n, by, d, c, from, to) -> List.of());
                List<List<Object>> rows = norm(MqService.rows(service.query(loaded, b.query(), admin, false)));
                Object first = rows.stream().map(r -> r.isEmpty() ? null : r.get(0)).filter(x -> x instanceof String t && !t.isBlank()).sorted(Comparator.comparing(String::valueOf)).findFirst().orElse(null);
                if (first != null) {
                    return s.id() + "\u0001" + first;
                }
            } catch (RuntimeException e) {
                return null;
            }
        }
        return null;
    }

    @SuppressWarnings("unchecked")
    private void panel(QueryService service, LoadedDataset loaded, MqHarness h, MqService mq, ModelView view, Dataset ds, String key, Report.Visual v, Map<String, Object> q,
            Panel panelModel, Map.Entry<String, MqHarness.Reader> person, Variant a) {
        String at = "pages[" + page.id() + "].visuals[" + v.id() + "] as " + person.getKey() + a.how() + (a.slicerValue() == null ? "" : " = " + a.slicerValue());
        QueryCaller who = h.caller(ds, person.getValue());
        BiReportProperties props = BiReportProperties.defaults();
        ReportState state = stateOf(a);
        Result o = ask(() -> {
            Report.Visual drawn = FieldParams.resolve(v, extras.params(), state.params());       // the reader's field-parameter choices, as the report service resolves them
            ModelQuery built = VisualQueries.build(report, page, drawn, FoldTime.old(report, state), ds, props, (field, n, by, desc, context, from, to) -> {
                ModelQuery tq = new ModelQuery(List.of(field), List.of(by), context, from, to, List.of(new ModelQuery.Sort(by, desc)), Math.min(n, props.topCandidates()), "auto");
                QueryResult r = service.query(loaded, tq, who, false);
                List<Object> values = new ArrayList<>();
                for (int i = 0; i < r.rows(); i++) {
                    values.add(r.columns().get(0).values()[i]);
                }
                return values;
            }).query();
            return MqService.rows(service.query(loaded, built, who, false));
        });
        Map<String, List<Object>> controls = a.control() == null ? Map.of() : Map.of(a.control(), List.of(a.slicerValue()));
        LoweredHost.Time time = a.date() == null ? FoldTime.HOST : FoldTime.HOST.asking(a.date(), a.date());
        Result n;
        boolean explicit = false;
        try {
            LoweredHost.Slots slots = new LoweredHost.Slots(controls, Map.of(), List.of(), Map.of(), LoweredHost.params(extras.paramControls(), extras.params(), a.params())).carrying(a.carry());
            Map<String, Object> mqMap = LoweredHost.query(q, ds, panelModel, slots, props, time);        // for the order word below; the run asks the host function itself
            explicit = !((List<?>) mqMap.get("sort")).isEmpty() && explicitOrder(v, mqMap);
            n = ask(() -> LoweredHost.ask(mq, h.bind(view, person.getValue(), key), ds, q, panelModel, slots, props, time).rows());
        } catch (RuntimeException e) {
            n = new Result(null, e.getClass().getSimpleName(), String.valueOf(e.getMessage()).lines().findFirst().orElse(""));
        }
        runs += 2;
        compare(at, o, n, explicit);
    }

    private static ReportState stateOf(Variant a) {
        Map<String, JsonNode> slicers = new TreeMap<>();
        if (a.slicerId() != null) {
            slicers.put(a.slicerId(), JsonNodeFactory.instance.arrayNode().add(a.slicerValue()));
        }
        return new ReportState(slicers, List.of(), List.of(), a.carry(), a.date(), a.date(), null, null, null, a.params());
    }

    /** True when the old path also orders the answer (an order is compared as a list only then). */
    private static boolean explicitOrder(Report.Visual v, Map<String, Object> mq) {
        return v.sort() != null || !List.of("heatmap", "matrix", "table", "slicer", "histogram", "box", "map").contains(v.type());
    }

    /** One answer: its rows, or why there are none. */
    private record Result(List<List<Object>> rows, String refused, String detail) {}

    private interface Ask {
        List<List<Object>> run();
    }

    private static Result ask(Ask a) {
        try {
            return new Result(norm(a.run()), null, "");
        } catch (DrishtiException e) {
            return new Result(null, e.errorCode().code(), String.valueOf(e.getMessage()).lines().findFirst().orElse(""));
        } catch (RuntimeException e) {
            return new Result(null, e.getClass().getSimpleName(), String.valueOf(e.getMessage()).lines().findFirst().orElse(""));
        }
    }

    private void compare(String at, Result old, Result neu, boolean ordered) {
        String code = at.contains("| slicer") ? "F-EXEC-SLICER" : "F-EXEC";
        if (old.refused() != null || neu.refused() != null) {
            if (old.refused() != null && neu.refused() != null && !old.refused().equals(neu.refused())) {
                // both paths refuse the same query; only the code differs (the old path's generic refusal, the new path names the cause): documented, not a finding
                diff.accept("D-REFUSAL-CODE", new String[] {at, "both refuse; old " + old.refused() + ", new " + neu.refused() + " (" + neu.detail() + ")"});
            } else if (old.refused() == null || neu.refused() == null || !old.refused().equals(neu.refused())) {
                diff.accept(code + "-REFUSAL", new String[] {at, "old " + (old.refused() == null ? old.rows().size() + " rows" : "refused " + old.refused()) + ", new "
                        + (neu.refused() == null ? neu.rows().size() + " rows" : "refused " + neu.refused() + " (" + neu.detail() + ")")});
            }
            return;
        }
        if (!sorted(old.rows()).equals(sorted(neu.rows()))) {
            diff.accept(code + "-ROWS", new String[] {at, "the tables differ: old " + old.rows().size() + " rows " + head(sorted(old.rows())) + ", new " + neu.rows().size() + " rows " + head(sorted(neu.rows()))});
        } else if (ordered && !old.rows().equals(neu.rows())) {
            diff.accept(code + "-ORDER", new String[] {at, "the same rows in another order: old " + head(old.rows()) + ", new " + head(neu.rows())});
        }
    }

    private static String head(List<List<Object>> rows) {
        return rows.size() > 3 ? rows.subList(0, 3) + "..." : rows.toString();
    }

    private static List<List<Object>> sorted(List<List<Object>> rows) {
        List<List<Object>> out = new ArrayList<>(rows);
        out.sort(Comparator.comparing(String::valueOf));
        return out;
    }

    /** Values as the parity test compares them: decimals and numbers by value, dates and texts exact, null only null. */
    private static List<List<Object>> norm(List<List<Object>> rows) {
        List<List<Object>> out = new ArrayList<>();
        for (List<Object> r : rows) {
            List<Object> row = new ArrayList<>();
            for (Object x : r) {
                row.add(value(x));
            }
            out.add(row);
        }
        return out;
    }

    private static Object value(Object x) {
        return switch (x) {
            case null -> null;
            case BigDecimal d -> "dec:" + d.stripTrailingZeros().toPlainString();
            case Long l -> l;
            case Integer i -> (long) i;
            case Short s -> (long) s;
            case Double d -> d.isNaN() || d.isInfinite() ? "double:" + d : (Object) d;
            case Float f -> (double) f;
            case Boolean b -> b;
            case LocalDate d -> "date:" + d;
            default -> String.valueOf(x);
        };
    }
}
