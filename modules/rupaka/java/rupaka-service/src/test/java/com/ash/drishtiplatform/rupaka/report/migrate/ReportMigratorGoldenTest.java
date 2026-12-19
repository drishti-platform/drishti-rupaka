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
import java.util.TreeSet;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/**
 * Migrates every report file of the repositories (read only) and holds three things: each result is deterministic, each migrated text
 * compiles with no problem under the {@code analytic} profile (Rachana's own compiler), and the table of results (report, result, codes) equals
 * the recorded golden file {@code rupaka/migrator/golden-results.tsv}. The repositories are the folders of {@code -Drupaka.migrator.corpus}
 * (separated by the path separator; default: the {@code drishti} and {@code drishti-banking} clones beside the other Drishti clones, and this module's board report fixtures); the test is
 * skipped where none is found. {@code -Drupaka.migrator.record=true} rewrites the golden file.
 */
@Tag("kernel")
class ReportMigratorGoldenTest {

    private static final Path GOLDEN = Path.of("src/test/resources/rupaka/migrator/golden-results.tsv");

    private static List<Path> roots() {
        String given = System.getProperty("rupaka.migrator.corpus");
        List<Path> roots = new ArrayList<>();
        if (given != null && !given.isBlank()) {
            for (String p : given.split(java.io.File.pathSeparator)) {
                roots.add(Path.of(p));
            }
        } else {
            throw new IllegalStateException("-Drupaka.migrator.corpus is not set. It names the folders of the report corpus, separated by '" + java.io.File.pathSeparator
                    + "' (your checkouts of the framework 'drishti' and of 'drishti-banking'); the tests never read the owner's stack checkout by default. The module's own board fixtures are always added.");
        }
        Path boards = Path.of("src/test/resources/rupaka/boards-2.3-reports").toAbsolutePath().normalize();      // the board report fixtures of this module, always part of the corpus
        if (!roots.contains(boards)) {
            roots.add(boards);
        }
        Path fixtures = Path.of("src/test/resources/rupaka/fold-fixtures").toAbsolutePath().normalize();      // the fold proof's own report with field parameters, a statement and tests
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

    @Test
    void everyReportOfTheRepositoriesMigratesDeterministicallyAndCompiles() throws Exception {
        List<Path> roots = roots();
        assumeTrue(!roots.isEmpty(), "no repository of reports found (set -Drupaka.migrator.corpus)");
        List<String> rows = new ArrayList<>();
        List<String> failures = new ArrayList<>();
        for (Path root : roots) {
            for (Path file : reports(root)) {
                String rel = root.getFileName() + "/" + root.relativize(file).toString().replace('\\', '/');
                String text = Files.readString(file, StandardCharsets.UTF_8);
                Migration m = ReportMigrator.migrate(text);
                Migration again = ReportMigrator.migrate(text);
                if (!java.util.Objects.equals(m.yaml(), again.yaml())) {
                    failures.add(rel + ": two runs differ");
                }
                if (m.ok()) {
                    Path dump = Path.of("target/migrated", rel.replace('/', '_') + ".sutra.yaml");
                    Files.createDirectories(dump.getParent());
                    Files.writeString(dump, m.yaml(), StandardCharsets.UTF_8);
                    List<String> problems = SutraProbe.problems(m.yaml());
                    if (!problems.isEmpty()) {
                        failures.add(rel + ": the migrated Sutra does not compile: " + problems);
                    }
                    if (!ReportMigrator.migrate(m.yaml()).yaml().equals(m.yaml())) {
                        failures.add(rel + ": a migrated Sutra is not returned unchanged");
                    }
                }
                TreeSet<String> codes = new TreeSet<>();
                m.notes().forEach(f -> codes.add(f.code()));
                m.refusals().forEach(f -> codes.add(f.code()));
                rows.add(rel + "\t" + m.result() + "\t" + String.join(",", codes) + "\t" + (m.ok() ? "" : m.refusals().get(0).message().replace('\t', ' ')));
            }
        }
        assertThat(failures).as("migrated texts that do not compile or differ").isEmpty();
        String table = rows.stream().collect(Collectors.joining("\n", "", "\n"));
        Files.createDirectories(Path.of("target"));
        Files.writeString(Path.of("target/migration-results.tsv"), table, StandardCharsets.UTF_8);
        if (Boolean.getBoolean("rupaka.migrator.record")) {
            Files.writeString(GOLDEN, table, StandardCharsets.UTF_8);
        }
        assertThat(table).as("the golden table of results (record again with -Drupaka.migrator.record=true)").isEqualTo(Files.readString(GOLDEN, StandardCharsets.UTF_8));
    }

    /**
     * A9b: every slicer of the corpus is a control of the migrated Sutra, one row per slicer in {@code rupaka/migrator/slicer-controls.tsv} (report, page, slicer, mode, scope,
     * sync group, then the control: id, kind, page, sync). The Rūpaka server test {@code SlicerReportsParityTest} reads this table: it asks each of these reports' slicers
     * on the old slicer path and on the page view and holds the answer rows equal. Recorded with {@code -Drupaka.migrator.record=true}.
     */
    @Test
    @SuppressWarnings("unchecked")
    void everySlicerOfTheCorpusIsAControlOfTheMigratedSutra() throws Exception {
        List<Path> roots = roots();
        assumeTrue(!roots.isEmpty(), "no repository of reports found (set -Drupaka.migrator.corpus)");
        com.fasterxml.jackson.databind.ObjectMapper yaml = new com.fasterxml.jackson.databind.ObjectMapper(new com.fasterxml.jackson.dataformat.yaml.YAMLFactory());
        List<String> rows = new ArrayList<>();
        rows.add("report\tpage\tslicer\tmode\tscope\tsyncGroup\tcontrol\tkind\tcontrolPage\tsync");
        for (Path root : roots) {
            for (Path file : reports(root)) {
                String rel = root.getFileName() + "/" + root.relativize(file).toString().replace('\\', '/');
                String text = Files.readString(file, StandardCharsets.UTF_8);
                java.util.Map<String, Object> doc = yaml.readValue(text, java.util.Map.class);
                if (doc == null || !(doc.get("pages") instanceof List<?> pages)) {
                    continue;
                }
                Migration m = ReportMigrator.migrate(text);
                java.util.Map<String, java.util.Map<String, Object>> controls = new java.util.LinkedHashMap<>();
                if (m.ok() && yaml.readValue(m.yaml(), java.util.Map.class).get("controls") instanceof List<?> l) {
                    l.forEach(c -> controls.put(String.valueOf(((java.util.Map<String, Object>) c).get("id")), (java.util.Map<String, Object>) c));
                }
                for (Object p : pages) {
                    java.util.Map<String, Object> page = (java.util.Map<String, Object>) p;
                    for (Object o : page.get("visuals") instanceof List<?> vs ? vs : List.of()) {
                        java.util.Map<String, Object> v = (java.util.Map<String, Object>) o;
                        if (!"slicer".equals(v.get("type"))) {
                            continue;
                        }
                        java.util.Map<String, Object> f = v.get("format") instanceof java.util.Map<?, ?> x ? (java.util.Map<String, Object>) x : java.util.Map.of();
                        String id = m.ids().controls().getOrDefault(String.valueOf(page.get("id")), java.util.Map.of()).get(String.valueOf(v.get("id")));
                        java.util.Map<String, Object> c = id == null ? java.util.Map.of() : controls.getOrDefault(id, java.util.Map.of());
                        rows.add(String.join("\t", rel, String.valueOf(page.get("id")), String.valueOf(v.get("id")), word(f.get("mode"), "list"), word(f.get("scope"), "page"),
                                word(f.get("syncGroup"), ""), word(id, "NONE"), word(c.get("kind"), "NONE"), word(c.get("page"), ""), word(c.get("sync"), "")));
                    }
                }
            }
        }
        String table = rows.stream().collect(Collectors.joining("\n", "", "\n"));
        Path golden = Path.of("src/test/resources/rupaka/migrator/slicer-controls.tsv");
        Files.createDirectories(Path.of("target"));
        Files.writeString(Path.of("target/slicer-controls.tsv"), table, StandardCharsets.UTF_8);
        if (Boolean.getBoolean("rupaka.migrator.record")) {
            Files.writeString(golden, table, StandardCharsets.UTF_8);
        }
        assertThat(rows).as("the corpus has slicers").hasSizeGreaterThan(1);
        assertThat(table).as("no slicer of the corpus is left without a control").doesNotContain("\tNONE");
        assertThat(table).as("the slicers of the corpus and their controls (record again with -Drupaka.migrator.record=true)").isEqualTo(Files.readString(golden, StandardCharsets.UTF_8));
    }

    private static String word(Object o, String none) {
        return o == null || String.valueOf(o).isBlank() ? none : String.valueOf(o);
    }

    @Test
    void aFormatValueTheSchemaRefusesIsCarriedAsWrittenAndReported() {
        String r = "rachana: 2\nreport: f\nmodel: m@1\npages:\n  - id: p\n    visuals:\n      - { id: t, type: table, at: { x: 0, y: 0, w: 12, h: 4 }, wells: { columns: [a.b] }, format: { numberFormat: \"#,##0.00\" } }\n";
        Migration m = ReportMigrator.migrate(r);
        assertThat(m.ok()).isTrue();
        assertThat(m.notes()).extracting(Migration.Finding::code).contains("MIG-008");
        assertThat(m.yaml()).contains("numberFormat: \"#,##0.00\"");
    }
}
