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

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import com.ash.drishtiplatform.rachana.analytic.Lowering;
import java.util.function.UnaryOperator;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/**
 * The proof's own controls: the side-by-side comparison must see a migrated Sutra that was changed by hand. Each case changes one thing in the migrated
 * text of the module's Trades overview sample and expects the finding of that kind, so a comparison that says "equal" means something.
 */
@Tag("kernel")
class FoldCompareControlsTest {

    private static final Path SAMPLES = Path.of("src/test/resources/rupaka/samples");
    private static final Path REPORT = SAMPLES.resolve("reports/trades-overview.report.yaml");

    private static List<String> codes(UnaryOperator<String> mutate) throws Exception {
        FoldDatasets catalogue = new FoldDatasets(List.of(SAMPLES.toAbsolutePath()));
        return FoldCompare.compare(Files.readString(REPORT, StandardCharsets.UTF_8), REPORT.toAbsolutePath(), catalogue, mutate, false).diffs().stream().map(FoldCompare.Diff::code).distinct().toList();
    }

    private static UnaryOperator<String> replace(String from, String to) {
        return y -> {
            assertThat(y).as("the migrated text holds the part the control changes").contains(from);
            return y.replace(from, to);
        };
    }

    @Test
    void theUnchangedMigrationHasNoFindingOfTheKindsTheControlsChange() throws Exception {
        assertThat(codes(UnaryOperator.identity())).doesNotContain("F-QUERY-MEASURES", "F-QUERY-FIELDS", "F-QUERY-TOP", "F-PANELS", "F-CONTROL", "F-KIND", "F-QUERY-LIMIT", "F-QUERY-FILTERS");
    }

    @Test
    void aChangedMeasureAFieldATopNAPanelIdAControlScopeAKindAndALimitAreEachSeen() throws Exception {
        assertThat(codes(replace("          values:\n            - Trades\n", "          values:\n            - Notional\n"))).contains("F-QUERY-MEASURES");
        assertThat(codes(replace("            - trade.DESK\n          values:\n            - MTM", "            - trade.BOOK\n          values:\n            - MTM"))).contains("F-QUERY-FIELDS");
        assertThat(codes(replace("\"n\": 12", "\"n\": 11"))).contains("F-QUERY-TOP");
        assertThat(codes(replace("id: overview-rows", "id: overview-rowz"))).contains("F-PANELS");
        assertThat(codes(y -> {                                                     // a control of the report: no page (the page key is for a page-scoped control)
            assertThat(y).as("the migrated text holds the control's scope and page").containsPattern("scope: page\\n\\s+page: [a-z0-9-]+\\n");
            return y.replaceAll("scope: page\\n\\s+page: [a-z0-9-]+\\n", "scope: report\n");
        })).contains("F-CONTROL");
        assertThat(codes(replace("        horizontal: true\n", ""))).contains("F-KIND");
        assertThat(codes(replace("        hierarchy: Desk and book\n", "        hierarchy: Desk and book\n        limit: 7\n"))).contains("F-QUERY-LIMIT");
        assertThat(codes(replace("        hierarchy: Desk and book\n", "        hierarchy: Desk and book\n        filters:\n          - field: trade.DESK\n            op: eq\n            values:\n              - DESK-FX\n"))).contains("F-QUERY-FILTERS");
    }

    private static final Path FIXTURES = Path.of("src/test/resources/rupaka/fold-fixtures");
    private static final Path FP_REPORT = FIXTURES.resolve("fold-fp-statement.report.yaml");

    private static List<String> fpCodes(UnaryOperator<String> mutate) throws Exception {
        FoldDatasets catalogue = new FoldDatasets(List.of(FIXTURES.toAbsolutePath()));
        return FoldCompare.compare(Files.readString(FP_REPORT, StandardCharsets.UTF_8), FP_REPORT.toAbsolutePath(), catalogue, mutate, true).diffs().stream().map(FoldCompare.Diff::code).distinct().toList();
    }

    /** G4-5: a field parameter that names another parameter, a test that was changed and a statement block that was changed are each seen (the run is on the sample lake). */
    @Test
    void aFieldParameterOfAnotherChoiceAChangedTestAndAChangedStatementAreEachSeen() throws Exception {
        assertThat(fpCodes(UnaryOperator.identity())).as("the unchanged migration of the fold fixture is equal").isEmpty();
        assertThat(fpCodes(replace("    field-parameter: breakdown\n", "    field-parameter: metric\n"))).anyMatch(c -> c.startsWith("F-EXEC") || c.equals("F-NEW-QUERY"));
        assertThat(fpCodes(replace("    expect: 8\n", "    expect: 9\n"))).contains("F-TESTS");
        assertThat(fpCodes(replace("  paper: A4\n", "  paper: Letter\n"))).contains("F-STATEMENT");
        assertThat(fpCodes(replace("          groupBy: param.breakdown\n", "          groupBy: trade.DESK\n"))).contains("F-FORMAT");
    }

    /**
     * A host kind never gives a selection (the old painter drew Perspective through {@code V.dataTable(all=true)}, Vega-Lite and Python with no mark): a Perspective grid beside a bar on one
     * page only takes the bar's selection, in the old path and in the lowered queries, and the migrator writes no {@code interact} on it.
     */
    @Test
    @SuppressWarnings("unchecked")
    void aPerspectiveGridBesideABarOnlyTakesTheBarsSelection() throws Exception {
        String grid = "      - { id: pg, type: perspective-grid, title: Grid, at: { x: 0, y: 7, w: 12, h: 5 }, wells: { columns: [trade.DESK, trade.BOOK] } }\n";
        String text = Files.readString(REPORT, StandardCharsets.UTF_8);
        String marker = "        alt: Line chart of notional for each trade date\n";
        assertThat(text).contains(marker);
        text = text.replace(marker, marker + grid);
        var m = ReportMigrator.migrate(text);
        assertThat(m.ok()).as("migrates: " + m.refusals()).isTrue();
        assertThat(m.yaml()).as("a host kind carries no interact.by").doesNotContain("by:\n");
        Map<String, Map<String, Object>> queries = new java.util.TreeMap<>();
        for (Map<String, Object> q : Lowering.queries(SutraProbe.parse(m.yaml()))) {
            queries.put(String.valueOf(q.get("panel")), q);
        }
        assertThat(queries).containsKeys("overview-pg", "overview-by-desk");
        assertThat(selectionsOf(queries.get("overview-pg"))).as("the grid takes the bar's marks").contains("overview-by-desk");
        assertThat(selectionsOf(queries.get("overview-by-desk"))).as("the bar takes no marks from the grid").doesNotContain("overview-pg");
        FoldDatasets catalogue = new FoldDatasets(List.of(SAMPLES.toAbsolutePath()));
        var o = FoldCompare.compare(text, REPORT.toAbsolutePath(), catalogue, UnaryOperator.identity(), false);
        assertThat(o.diffs().stream().filter(d -> !d.code().startsWith("D-")).map(FoldCompare.Diff::code).toList()).as("both paths agree on the marks").isEmpty();
    }

    @SuppressWarnings("unchecked")
    private static List<String> selectionsOf(Map<String, Object> query) {
        return ((List<Map<String, Object>>) query.get("slots")).stream().filter(s -> "selection".equals(s.get("kind"))).map(s -> String.valueOf(s.get("from"))).toList();
    }
}
