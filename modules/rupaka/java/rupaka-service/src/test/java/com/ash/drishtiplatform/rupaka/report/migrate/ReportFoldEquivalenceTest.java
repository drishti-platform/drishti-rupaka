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
import static org.junit.jupiter.api.Assumptions.assumeTrue;

import com.ash.drishtiplatform.rachana.analytic.Lowering;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.SerializationFeature;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/**
 * The side-by-side proof of the fold (W8a step 2, queue item 6): every report file of the repositories is read by the old path and, migrated, by the
 * new path, and the two are compared at the level of what is asked of the server and what the reader gets ({@link FoldCompare}). The table
 * {@code bi/migrator/fold-equivalence.tsv} holds, per report, whether the two are equal, the documented differences (the owner's decisions) and the
 * findings, by code and count; it is the golden of this test (record again with {@code -Drupaka.migrator.record=true}). The full text of every
 * difference is written to {@code target/fold-differences.txt}. The corpus is that of {@link ReportMigratorGoldenTest}.
 *
 * <p>What it compares: per report the document keys, pages, panels (set, order, kind, title, place, carried options), controls and the plan of every data
 * panel (fields, measures, filters, top-N, order, limit, dates, and the controls, marks, drill-down and drill-through that reach it); then, for the
 * reports whose model loads in the sample lake ({@link FoldExecute}), the tables both queries return for six readers, with and without a slicer choice.
 * Documented differences ({@code D-}): {@code D-PHONE-SPAN} (decision 3), {@code D-PALETTE-DEFAULT}, {@code D-PALETTE-NAME}, {@code D-OKABE-ITO}
 * (decision 6), {@code D-RANGE-CONTROL} (decision 7), {@code D-HOSTED} (decision 9), {@code D-SNAP} (decision 4). Every other code is a finding.
 *
 * <p>What is proven of the three features of the tutorial reports that the others did not run (G4-5, on the fixture report {@code fold-fp-statement} over the model
 * {@code fold-fp}, 8 readers' worth of runs each):
 * <ul>
 *   <li><b>Field parameters</b>: the migrator writes a {@code field-parameter} control and wells {@code { param: <control id> }}; the host works out the field with
 *       {@link com.ash.drishtiplatform.rupaka.report.LoweredHost#params} (which is {@code FieldParams.choice}, the resolver of the old path); the tables of both paths are
 *       equal for the defaults and for each other choice of each parameter, as each of the six readers.</li>
 *   <li><b>Statement</b>: the statement block, the page layout and each band's {@code format} ({@code groupBy}, {@code pageBreak}) are carried and compared equal; the data of
 *       every band (cards, table, matrix) is run on both paths and compared. NOT proven: paper, pages and PDF/Excel output of a statement from the Sutra, because the
 *       statement runner ({@code StatementService}) reads the old report and a Sutra's statement page is painted by the host as before (decision 9); the groupBy's own
 *       resolution ({@code param.breakdown} in {@code format}) is the runner's, on the same literal.</li>
 *   <li><b>Report tests (Check)</b>: the Sutra's {@code tests} are read by Check's own parser ({@code ExpectedValue.parse}) to records equal to the old report's; each
 *       visual test is run on both paths with its own conditions and date, and the tables compared. NOT proven: the verdict of a test (pass/fail by tolerance), which
 *       is {@code ExpectedValueRunner.judge} on equal tables; a measure test asks the model, not a visual, so it is the same on either path and is compared by its
 *       definition only.</li>
 * </ul>
 *
 * <p>Findings that are gaps of the new path, not of the migrator (to be decided; the migrator cannot express the old behaviour in a Sutra):
 * <ul>
 *   <li>{@code F-QUERY-ORDER}: the old path orders by kind (a date axis in date order; the first measure descending for the ranked kinds; the engine's own
 *       order for a table, matrix, histogram, box, heatmap and map). SPEC 2.14.7 gives the host one rule for a query with no sort (a date axis in date order,
 *       else the first measure descending), so a table, matrix, histogram or map would come back ranked. The default limit by kind (500, 1000, 20000) is the
 *       host's too and is not compared.</li>
 *   <li>{@code F-SLOT-CONTROL-SCOPE}: a Sutra's control has no page; Lowering gives every panel a {@code ctl.<id>} slot for every control, so a page-scoped slicer
 *       of one page reaches the panels of the others (the migrator keeps the page only in the control's id).</li>
 *   <li>{@code F-SLOT-SELECTION}: Lowering makes every panel with {@code wells} a source of marks, an entity view's {@code key} well too; the old path lets only
 *       the data visuals select.</li>
 *   <li>{@code F-EXEC-ROWS}: a filter on a measure is the host's {@code having}; a top-N is ranked in the context of the {@code where} filters only, so a
 *       report filter such as {@code Trades > 0} no longer narrows the ranking (the old path ranked within it).</li>
 * </ul>
 */
@Tag("kernel")
class ReportFoldEquivalenceTest {

    /**
     * The features of the plans of the reports whose tables were not run (the old model form does not load in the sample lake) that no report whose tables were run
     * has, by feature, with what would cover it. The coverage check asks that this map is exactly what is uncovered: a new gap fails it, and so does a covered one.
     * It holds the two features of the dataset-bound fixtures until lanes B and C run them (see the entries). Otherwise it is empty: the features the tutorial reports hold that the others did not (field parameters, a statement page with its group-by and page break, report tests) are
     * run by {@code fold-fixtures/fold-fp-statement.report.yaml} on the model {@code fold-fp} (a model with field parameters that loads in the sample lake); see the
     * class comment for what is proven of each.
     */
    private static final Map<String, String> UNCOVERED = Map.of(
            "report:links", "fold-ds-two: its tables are not run by this proof until the dataset-bound reports are on the Sutra path (i10b lanes B and C); the old builder's answers are recorded in FoldDatasetFixturesTest",
            "visual:own-dataset", "fold-ds-two: as report:links");

    private static final Path GOLDEN = Path.of("src/test/resources/bi/migrator/fold-equivalence.tsv");

    private static List<Path> roots() {
        String given = System.getProperty("rupaka.migrator.corpus");
        List<Path> roots = new ArrayList<>();
        if (given != null && !given.isBlank()) {
            for (String p : given.split(java.io.File.pathSeparator)) {
                roots.add(Path.of(p));
            }
        } else {
            Path base = Path.of(System.getProperty("user.home"), "IdeaProjects", "drishti-platform");
            roots.add(base.resolve("drishti"));
            roots.add(base.resolve("drishti-banking"));
            roots.add(Path.of("src/test/resources/bi/boards-2.3-reports").toAbsolutePath().normalize());
        }
        Path fixtures = Path.of("src/test/resources/bi/fold-fixtures").toAbsolutePath().normalize();      // the proof's own model with field parameters and its report (G4-5)
        if (!roots.contains(fixtures)) {
            roots.add(fixtures);
        }
        return roots.stream().filter(Files::isDirectory).toList();
    }

    private static List<Path> reports(Path root) throws IOException {
        try (Stream<Path> s = Files.walk(root)) {
            return s.filter(Files::isRegularFile).filter(p -> p.getFileName().toString().endsWith(".report.yaml")).filter(p -> {
                String rel = root.relativize(p).toString().replace('\\', '/');
                return !rel.startsWith("data/") && !rel.contains("/target/") && !rel.startsWith(".") && !rel.contains("/node_modules/") && !rel.contains("/.venv/");
            }).sorted().toList();
        }
    }

    /** The note of a report, on one line and short (the full words are in the differences file). */
    private static String shorter(String note) {
        String one = note.replace('\t', ' ').replace('\n', ' ');
        return one.length() > 100 ? one.substring(0, 100) + "..." : one;
    }

    private static String counts(List<FoldCompare.Diff> diffs, boolean documented) {
        Map<String, Integer> n = new TreeMap<>();
        diffs.stream().filter(d -> d.documented() == documented).forEach(d -> n.merge(d.code(), 1, Integer::sum));
        return n.entrySet().stream().map(e -> e.getKey() + ":" + e.getValue()).collect(Collectors.joining(","));
    }

    @Test
    void everyReportAsksTheSameThingAndGivesTheSamePanelsOnTheOldPathAndTheMigratedOne() throws Exception {
        List<Path> roots = roots();
        assumeTrue(!roots.isEmpty(), "no repository of reports found (set -Drupaka.migrator.corpus)");
        FoldDatasets catalogue = new FoldDatasets(roots);
        List<String> rows = new ArrayList<>();
        Set<String> executed = new TreeSet<>();
        Map<String, Set<String>> unrun = new LinkedHashMap<>();
        StringBuilder all = new StringBuilder();
        for (Path root : roots) {
            for (Path file : reports(root)) {
                String rel = root.getFileName() + "/" + root.relativize(file).toString().replace('\\', '/');
                FoldCompare.Outcome o = FoldCompare.compare(Files.readString(file, StandardCharsets.UTF_8), file, catalogue);
                if (o.runs() > 0) {
                    executed.addAll(o.features());
                } else if (o.plans() > 0) {
                    unrun.put(rel, o.features());
                }
                boolean findings = o.diffs().stream().anyMatch(d -> !d.documented());
                String result = findings ? "findings" : o.diffs().isEmpty() ? "equal" : "documented";
                rows.add(String.join("\t", rel, result, counts(o.diffs(), true), counts(o.diffs(), false), String.valueOf(o.panels()), String.valueOf(o.plans()), String.valueOf(o.hosted()),
                        String.valueOf(o.controls()), String.valueOf(o.runs()), shorter(o.note())));
                all.append("== ").append(rel).append('\t').append(result).append('\n');
                o.diffs().forEach(d -> all.append("  ").append(d.code()).append(' ').append(d.at()).append(": ").append(d.text()).append('\n'));
            }
        }
        String table = "report\tresult\tdocumented\tfindings\tpanels\tplans\thosted\tcontrols\truns\tnote\n" + rows.stream().collect(Collectors.joining("\n", "", "\n"));
        Files.createDirectories(Path.of("target"));
        Files.writeString(Path.of("target/fold-equivalence.tsv"), table, StandardCharsets.UTF_8);
        Files.writeString(Path.of("target/fold-differences.txt"), all.toString(), StandardCharsets.UTF_8);
        if (Boolean.getBoolean("rupaka.migrator.record")) {
            Files.writeString(GOLDEN, table, StandardCharsets.UTF_8);
        }
        Map<String, String> uncovered = new TreeMap<>();
        unrun.forEach((report, features) -> features.stream().filter(x -> !executed.contains(x)).forEach(x -> uncovered.merge(x, report, (a, b) -> a + ", " + b)));
        Files.writeString(Path.of("target/fold-uncovered-features.txt"), uncovered.toString(), StandardCharsets.UTF_8);
        Files.writeString(Path.of("target/fold-features.txt"), "executed: " + executed + "\n" + unrun.entrySet().stream().map(e -> "not run " + e.getKey() + ": " + e.getValue()).collect(Collectors.joining("\n")) + "\n", StandardCharsets.UTF_8);
        assertThat(new TreeSet<>(uncovered.keySet())).as("the features of the reports not run that no report run exercised (each with a reason in UNCOVERED, else a report or fixture to cover it): " + uncovered)
                .isEqualTo(new TreeSet<>(UNCOVERED.keySet()));
        assertThat(table).as("the golden table of the side-by-side proof (record again with -Drupaka.migrator.record=true)").isEqualTo(Files.readString(GOLDEN, StandardCharsets.UTF_8));
    }

    /** The report named {@code counterparty-risk} found under a root's path ending in {@code tail}. */
    private static Path find(List<Path> roots, String tail) throws IOException {
        for (Path root : roots) {
            for (Path file : reports(root)) {
                if (file.toString().replace('\\', '/').endsWith(tail)) {
                    return file;
                }
            }
        }
        return null;
    }

    private static Map<String, String> lowered(Path file) throws IOException {
        var m = ReportMigrator.migrate(Files.readString(file, StandardCharsets.UTF_8));
        assertThat(m.ok()).as(file + " migrates: " + m.refusals()).isTrue();
        Map<String, String> out = new TreeMap<>();
        for (Map<String, Object> q : Lowering.queries(SutraProbe.parse(m.yaml()))) {
            try {
                out.put(String.valueOf(q.get("panel")), new ObjectMapper().configure(SerializationFeature.ORDER_MAP_ENTRIES_BY_KEYS, true).writeValueAsString(q));
            } catch (Exception e) {
                throw new IllegalStateException(e);
            }
        }
        return out;
    }

    /**
     * The twin: the framework's test copy of the counterparty-risk report (its model does not load in the sample lake, so its tables are not run) lowers to the same
     * queries as the Banking copy (whose tables are run, 288 runs). Equal queries mean the Banking runs prove both; a difference makes the kernel copy a stale
     * fixture, to be retired as the framework's pnl-vs-exposure sample was.
     */
    @Test
    void theKernelCopyOfTheCounterpartyReportLowersToTheSameQueriesAsTheBankingCopy() throws Exception {
        List<Path> roots = roots();
        Path kernel = find(roots, "kernel/drishti-server/src/test/resources/bi/samples/reports/counterparty-risk.report.yaml");
        Path banking = find(roots, "modules/banking/bi/reports/counterparty-risk.report.yaml");
        assumeTrue(kernel != null && banking != null, "both copies of the counterparty-risk report are needed (set -Drupaka.migrator.corpus)");
        Map<String, String> a = lowered(kernel);
        Map<String, String> b = lowered(banking);
        List<String> differences = new ArrayList<>();
        for (String panel : new TreeSet<>(java.util.stream.Stream.concat(a.keySet().stream(), b.keySet().stream()).toList())) {
            if (!java.util.Objects.equals(a.get(panel), b.get(panel))) {
                differences.add(panel + ": kernel " + a.get(panel) + " | banking " + b.get(panel));
            }
        }
        assertThat(differences).as("the kernel copy lowers to the queries of the Banking copy; else it is a stale fixture (retire it)").isEmpty();
        assertThat(a).as("the copies have queries").isNotEmpty();
    }
}
