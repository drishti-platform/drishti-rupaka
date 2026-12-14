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

import static org.assertj.core.api.Assertions.assertThat;

import com.ash.drishtiplatform.framework.identity.items.ItemStore;
import com.ash.drishtiplatform.framework.server.analytics.host.mq.MqService;
import com.ash.drishtiplatform.framework.server.analytics.host.query.Layers;
import com.ash.drishtiplatform.framework.server.analytics.host.query.QueryService;
import com.ash.drishtiplatform.framework.server.analytics.items.Tables;
import com.ash.drishtiplatform.framework.server.model.dataset.Dataset;
import com.ash.drishtiplatform.framework.server.model.layer.DatasetDef;
import com.ash.drishtiplatform.framework.server.model.layer.DatasetDefParser;
import com.ash.drishtiplatform.framework.server.model.layer.Flattener;
import com.ash.drishtiplatform.framework.server.model.layer.ImplicitModels;
import com.ash.drishtiplatform.framework.server.model.layer.ResolvedDataset;
import com.ash.drishtiplatform.framework.server.model.mq.LoadedDataset;
import com.ash.drishtiplatform.framework.server.model.mq.MqHarness;
import com.ash.drishtiplatform.framework.server.model.mq.SampleLake;
import com.ash.drishtiplatform.rupaka.report.BiReportProperties;
import com.ash.drishtiplatform.rupaka.report.DatasetSet;
import com.ash.drishtiplatform.rupaka.report.Report;
import com.ash.drishtiplatform.rupaka.report.ReportParser;
import com.ash.drishtiplatform.rupaka.report.ReportState;
import com.ash.drishtiplatform.rupaka.report.VisualQueries;
import com.fasterxml.jackson.databind.node.JsonNodeFactory;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.TreeMap;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/**
 * What the OLD builder answers for the dataset-bound reports (i10b, bi/fold-fixtures): a report with {@code dataset:} on one table, a report on two tables (a slicer and a
 * donut of the second, {@code links:}, a slicer choice and a click that cross the link) and a report on a promoted run ({@code model: "dataset:<name>"}). Each panel
 * of each report is asked as it is today ({@link VisualQueries} with a {@link DatasetSet}, the dataset the table's implicit model gives) for six readers, plain, with each
 * slicer's first choice and with a click on the first mark of each chart; the query and the table it returns are the expected values of the builds that put these
 * reports on the Sutra path (they must give the same tables). The promoted run's rows are a run store's, which the sample lake does not hold: its queries are recorded, its
 * tables are not. Golden: {@code rupaka/fold-fixtures/expected/dataset-bound.answers.tsv}; record again with {@code -Drupaka.fixtures.record=true}.
 */
@Tag("kernel")
class FoldDatasetFixturesTest {

    private static final Path DIR = Path.of("src/test/resources/rupaka/fold-fixtures");
    private static final Path GOLDEN = DIR.resolve("expected/dataset-bound.answers.tsv");
    private static final List<String> REPORTS = List.of("fold-ds-trade", "fold-ds-two", "fold-ds-run");

    /** A table by its declared name, as the implicit model's one-table dataset (what the old builder reads for {@code dataset:} and for a run promoted to one). */
    private static Map<String, Dataset> datasets() throws IOException {
        Map<String, Dataset> out = new LinkedHashMap<>();
        try (var s = Files.list(DIR)) {
            for (Path p : s.filter(x -> x.getFileName().toString().endsWith(".table.yaml")).sorted().toList()) {
                DatasetDefParser.Result r = Tables.tableDef(Files.readString(p, StandardCharsets.UTF_8));
                assertThat(r.ok()).as(p + " " + r.problems()).isTrue();
                DatasetDef d = r.dataset();
                ImplicitModels.Implicit im = ImplicitModels.of(ResolvedDataset.of(d), k -> Optional.empty());
                out.put(d.name(), Flattener.flatten(im.model(), im.datasets()).dataset());
            }
        }
        return out;
    }

    private static String refName(String ref) {
        return ref.startsWith("dataset:") ? ref.substring("dataset:".length()) : ref.startsWith("table:") ? ref.substring("table:".length()) : ref;
    }

    private static ItemStore.Item item(String name) {
        Instant t = Instant.EPOCH;
        return new ItemStore.Item("file:table:" + name, "w", "table", name, "", "o", List.of(), "", "published", 1, "", "", List.of(), List.of(), List.of(), "", t, t, t, "o", t, "o");
    }

    private static String one(List<List<Object>> rows) {
        List<String> r = new ArrayList<>();
        for (List<Object> row : rows) {
            r.add(row.stream().map(FoldDatasetFixturesTest::cell).toList().toString());
        }
        r.sort(Comparator.naturalOrder());
        return String.join(" ", r);
    }

    private static String cell(Object x) {
        if (x instanceof Number n) {
            return java.math.BigDecimal.valueOf(n.doubleValue()).stripTrailingZeros().toPlainString();
        }
        return String.valueOf(x);
    }

    /** The first value of the first column of {@code rows}, in text order: the first mark a reader would click. */
    private static Object firstMark(List<List<Object>> rows) {
        return rows.stream().map(r -> r.isEmpty() ? null : r.get(0)).filter(x -> x != null && !String.valueOf(x).isBlank()).min(Comparator.comparing(String::valueOf)).orElse(null);
    }

    private record Ask(String how, ReportState state) {}

    @Test
    void theOldBuilderAnswersTheDatasetBoundFixturesAsRecorded() throws Exception {
        Map<String, Dataset> flats = datasets();
        List<String> lines = new ArrayList<>();
        Path scratch = Path.of("target", "fold-fixtures-exec");
        Files.createDirectories(scratch);
        SampleLake lake = new SampleLake(flats.values());
        try (QueryService service = FoldExecute.service(scratch, lake, false)) {
            MqHarness h = new MqHarness(service, SampleLake.DAY2);
            BiReportProperties props = BiReportProperties.defaults();
            for (String name : REPORTS) {
                Report report = ReportParser.parse(Files.readString(DIR.resolve(name + ".report.yaml"), StandardCharsets.UTF_8)).report();
                assertThat(report).as(name).isNotNull();
                boolean run = report.model() != null;                                       // a promoted run: the run store holds the rows
                String reportRef = run ? report.model() : report.dataset();
                DatasetSet sets = new DatasetSet();
                Map<String, LoadedDataset> loaded = new TreeMap<>();
                for (String ref : run ? List.of(reportRef) : report.datasets()) {
                    String table = refName(ref);
                    Dataset flat = flats.get(table);
                    assertThat(flat).as(name + ": the table " + table).isNotNull();
                    sets.put(ref, new DatasetSet.Entry(item(table), flat));
                    String key = "fixture:" + name + ":" + table;
                    loaded.put(ref, new LoadedDataset(key, Layers.key(key), flat, "h|" + flat.measures().values().stream().map(m -> m.name() + "=" + m.expr()).toList()));
                }
                for (Report.Page page : report.pages()) {
                    List<Ask> asks = new ArrayList<>(List.of(new Ask("plain", ReportState.NONE)));
                    for (Report.Visual s : page.visuals()) {
                        String ref = run ? reportRef : report.datasetOf(s);
                        Report.Visual src = s;
                        if ("slicer".equals(s.type()) && !run) {
                            Object first = firstMark(answer(service, h, report, page, s, ReportState.NONE, sets, loaded.get(ref), props, MqHarness.RITA).rows());
                            Map<String, com.fasterxml.jackson.databind.JsonNode> slicers = new TreeMap<>();
                            slicers.put(s.id(), JsonNodeFactory.instance.arrayNode().add(String.valueOf(first)));
                            asks.add(new Ask("slicer " + s.id() + " = " + first, new ReportState(slicers, List.of(), List.of(), List.of(), null, null, null, null, null)));
                        } else if (!run && List.of("bar", "column", "donut").contains(s.type()) && !src.well("axis").isEmpty()) {
                            Object first = firstMark(answer(service, h, report, page, src, ReportState.NONE, sets, loaded.get(ref), props, MqHarness.RITA).rows());
                            asks.add(new Ask("click " + s.id() + " = " + first, new ReportState(Map.of(), List.of(new ReportState.Selection(s.id(), src.well("axis").get(0), List.of(String.valueOf(first)), false)),
                                    List.of(), List.of(), null, null, null, null, null)));
                        }
                    }
                    for (Report.Visual v : page.visuals()) {
                        if ("slicer".equals(v.type())) {
                            continue;
                        }
                        String ref = run ? reportRef : report.datasetOf(v);
                        for (Ask a : asks) {
                            Answered first = null;
                            for (Map.Entry<String, MqHarness.Reader> person : FoldExecute.PERSONS) {
                                Answered x = run ? asked(report, page, v, a.state(), sets, flats.get(refName(ref)), props) : answer(service, h, report, page, v, a.state(), sets, loaded.get(ref), props, person.getValue());
                                if (first == null) {
                                    lines.add(String.join("\t", name, page.id() + "." + v.id(), a.how(), "query", x.query()));
                                    first = x;
                                }
                                lines.add(String.join("\t", name, page.id() + "." + v.id(), a.how(), person.getKey(), run ? "not run: a run's rows are the run store's" : x.refused() != null ? "refused " + x.refused() : one(x.rows())));
                            }
                        }
                    }
                }
            }
        }
        String table = "fixture\tpanel\tvariant\treader\tanswer\n" + String.join("\n", lines) + "\n";
        Files.createDirectories(GOLDEN.getParent());
        Files.createDirectories(Path.of("target"));
        Files.writeString(Path.of("target/dataset-bound.answers.tsv"), table, StandardCharsets.UTF_8);
        if (Boolean.getBoolean("rupaka.fixtures.record")) {
            Files.writeString(GOLDEN, table, StandardCharsets.UTF_8);
        }
        assertThat(table).as("the old builder's answers (record again with -Drupaka.fixtures.record=true)").isEqualTo(Files.readString(GOLDEN, StandardCharsets.UTF_8));
        assertThat(lines.stream().filter(l -> l.contains("\trisk\t") && !l.contains("refused") && !l.contains("not run")).count()).as("the fixtures ask something").isPositive();
    }

    private record Answered(String query, List<List<Object>> rows, String refused) {}

    /** The old builder's query of a visual, without running it (the run's queries). */
    private static Answered asked(Report report, Report.Page page, Report.Visual v, ReportState state, DatasetSet sets, Dataset ds, BiReportProperties props) {
        VisualQueries.Built b = VisualQueries.build(report, page, v, FoldTime.old(report, state), ds, props, (f, n, by, d, c, from, to) -> List.of(), sets);
        return new Answered(b.query().toString(), List.of(), null);
    }

    private static Answered answer(QueryService service, MqHarness h, Report report, Report.Page page, Report.Visual v, ReportState state, DatasetSet sets, LoadedDataset loaded,
            BiReportProperties props, MqHarness.Reader person) {
        var who = h.caller(loaded.dataset(), person);
        try {
            VisualQueries.Built b = VisualQueries.build(report, page, v, FoldTime.old(report, state), loaded.dataset(), props, (field, n, by, desc, context, from, to) -> {
                var tq = new com.ash.drishtiplatform.api.analytics.ModelQuery(List.of(field), List.of(by), context, from, to, List.of(new com.ash.drishtiplatform.api.analytics.ModelQuery.Sort(by, desc)),
                        Math.min(n, props.topCandidates()), "auto");
                var r = service.query(loaded, tq, who, false);
                List<Object> values = new ArrayList<>();
                for (int i = 0; i < r.rows(); i++) {
                    values.add(r.columns().get(0).values()[i]);
                }
                return values;
            }, sets);
            return new Answered(b.query().toString(), MqService.rows(service.query(loaded, b.query(), who, false)), null);
        } catch (RuntimeException e) {
            return new Answered("", List.of(), e.getClass().getSimpleName() + ": " + String.valueOf(e.getMessage()).lines().findFirst().orElse(""));
        }
    }
}
