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

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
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
        StringBuilder all = new StringBuilder();
        for (Path root : roots) {
            for (Path file : reports(root)) {
                String rel = root.getFileName() + "/" + root.relativize(file).toString().replace('\\', '/');
                FoldCompare.Outcome o = FoldCompare.compare(Files.readString(file, StandardCharsets.UTF_8), file, catalogue);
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
        assertThat(table).as("the golden table of the side-by-side proof (record again with -Drupaka.migrator.record=true)").isEqualTo(Files.readString(GOLDEN, StandardCharsets.UTF_8));
    }
}
