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
import com.ash.drishtiplatform.framework.server.bi.mq.LoadedDataset;
import com.ash.drishtiplatform.framework.server.bi.mq.ModelView;
import com.ash.drishtiplatform.framework.server.bi.mq.MqHarness;
import com.ash.drishtiplatform.framework.server.bi.mq.MqParser;
import com.ash.drishtiplatform.framework.server.bi.mq.QueryCaller;
import com.ash.drishtiplatform.framework.server.bi.mq.QueryResult;
import com.ash.drishtiplatform.framework.server.bi.mq.SampleLake;
import com.ash.drishtiplatform.rupaka.report.BiReportProperties;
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
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.TreeMap;
import java.util.function.BiConsumer;

/**
 * The second half of the side-by-side proof: both queries of each data panel are run on the engine, as each of seven readers, over the in-memory sample
 * lake the module's parity test uses ({@link SampleLake}, DuckDB, row rules and masks per reader), and the resulting tables are compared. The old query
 * is what {@link VisualQueries} builds; the new one is the lowered query ({@code Lowering.queries}) as the host would ask it ({@link FoldCompare#hostQuery}),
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
    private int runs;

    private FoldExecute(BiConsumer<String, String[]> diff, Report report, Report.Page page) {
        this.diff = diff;
        this.report = report;
        this.page = page;
    }

    /** What the execution did: the queries asked on each side (counted once per reader). */
    record Done(int asked, String note) {}

    /**
     * Runs every data panel of the report on both paths and reports each difference to {@code diff} (code, then at and text).
     *
     * @param queries the lowered queries of the migrated Sutra by panel id
     * @param panelOf the new panel id of an old visual
     */
    static Done run(Report report, Dataset ds, FoldDatasets.Texts texts, Map<String, Map<String, Object>> queries, java.util.function.BiFunction<String, String, String> panelOf, BiConsumer<String, String[]> diff,
            Path scratch) throws Exception {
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
                        FoldExecute x = new FoldExecute(diff, report, p);
                        x.panel(service, loaded, h, mq, view, flat, key, v, q, person, null, null, "");
                        asked += x.runs;
                        if (choice != null) {
                            FoldExecute y = new FoldExecute(diff, report, p);
                            y.panel(service, loaded, h, mq, view, flat, key, v, q, person, choice.substring(0, choice.indexOf('\u0001')), choice.substring(choice.indexOf('\u0001') + 1), " | slicer");
                            asked += y.runs;
                        }
                    }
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
            Map.Entry<String, MqHarness.Reader> person, String slicerId, String slicerValue, String how) {
        String at = "pages[" + page.id() + "].visuals[" + v.id() + "] as " + person.getKey() + how + (slicerValue == null ? "" : " = " + slicerValue);
        QueryCaller who = h.caller(ds, person.getValue());
        BiReportProperties props = BiReportProperties.defaults();
        Result o = ask(() -> {
            ModelQuery built = VisualQueries.build(report, page, v, stateOf(slicerId, slicerValue), ds, props, (field, n, by, desc, context, from, to) -> {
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
        Map<String, Object> mqMap = FoldCompare.hostQuery(q, ds);
        if (slicerId != null) {
            Report.Visual sv = page.visual(slicerId);
            String field = sv.well("field").get(0);
            List<Object> where = new ArrayList<>((List<Object>) mqMap.get("where"));
            Map<String, Object> w = new LinkedHashMap<>();
            w.put("field", field);
            w.put("op", "in");
            w.put("values", List.of(slicerValue));
            where.add(w);
            mqMap.put("where", where);
        }
        Result n = ask(() -> {
            JsonNode node = JSON.valueToTree(mqMap);
            Map<String, Object> body = mq.ask(h.bind(view, person.getValue(), key), MqParser.parse(node), false).body();
            return (List<List<Object>>) body.get("rows");
        });
        runs += 2;
        compare(at, o, n, !((List<?>) mqMap.get("sort")).isEmpty() && explicitOrder(v, mqMap));
    }

    private static ReportState stateOf(String slicerId, String value) {
        if (slicerId == null) {
            return ReportState.NONE;
        }
        return new ReportState(new TreeMap<>(Map.of(slicerId, JsonNodeFactory.instance.arrayNode().add(value))), List.of(), List.of(), List.of(), null, null, null, null, null);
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
            if (old.refused() == null || neu.refused() == null || !old.refused().equals(neu.refused())) {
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
