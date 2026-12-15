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

import static org.assertj.core.api.Assertions.assertThat;

import com.ash.drishtiplatform.framework.server.model.dataset.Dataset;
import com.ash.drishtiplatform.rachana.analytic.Lowering;
import com.ash.drishtiplatform.rachana.model.Panel;
import com.ash.drishtiplatform.rachana.model.Sutra;
import com.ash.drishtiplatform.rupaka.report.migrate.ReportMigrator;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/**
 * A converted bar panel that the canvas answers "not drawn here yet" (Fable ruling 2026-12-12): which of the three causes it is. The shipped converted bar is the fold fixture's
 * {@code chart} (a column with field-parameter wells); the two others are the wells check and the formats check of {@code ChartWords}.
 */
@Tag("kernel")
class ConvertedBarCauseTest {

    private static final Map<String, Object> ANSWER = Map.of("columns", List.of(Map.of("name", "trade.DESK", "type", "string"), Map.of("name", "MTM", "type", "decimal"),
            Map.of("name", "NOTIONAL", "type", "decimal")), "rows", List.of(List.of("FX", 1.5, 10), List.of("Rates", -2.5, 20)), "meta", Map.of());

    private static Panel converted(String file, String id) throws IOException {
        String old = Files.readString(Path.of("src/test/resources/rupaka/fold-fixtures", file));
        var migrated = ReportMigrator.migrate(old);
        assertThat(migrated.ok()).as(String.valueOf(migrated.refusals())).isTrue();
        Sutra s = SutraAsk.compiler().parser().parse(migrated.yaml(), "sutra.yaml", "host");
        return Lowering.flatten(s.panels()).stream().filter(p -> p.id().equals(id)).findFirst()
                .orElseThrow(() -> new AssertionError("no panel " + id + " in " + Lowering.flatten(s.panels()).stream().map(Panel::id).toList()));
    }

    private static Dataset formats(String mtm, String notional) {
        return new Dataset("d", 1, "d", null, false, "duckdb", Map.of(), List.of(), Map.of("MTM", new Dataset.Measure("MTM", "sum(x)", mtm, null, null, List.of(), List.of()),
                "NOTIONAL", new Dataset.Measure("NOTIONAL", "sum(y)", notional, null, null, List.of(), List.of())), Map.of(), null, List.of(), null, null, null, List.of(), null);
    }

    private static Report.Visual bar(Map<String, List<String>> wells) {
        return new Report.Visual("b", "column", "B", null, wells, List.of(), null, null, null, null, Map.of(), null, null, null, true, Map.of(), null);
    }

    @Test
    void theConvertedBarOfTheShippedFixtureIsNotDrawnBecauseItsWellsAreFieldParametersAndThePanelWithTheFieldsIs() throws IOException {
        Panel chart = converted("fold-fp-statement.report.yaml", "overview-chart");
        Report.Visual visual = StudioPreview.visualOf(chart);
        assertThat(visual.wells().get("axis").get(0)).as("visualOf turns {param: ...} into its text").contains("param");
        assertThat(SutraViews.oldBecause(visual, ANSWER)).as("no word of the format is uncarried: not that cause").isEmpty();
        assertThat(SutraViews.panel(visual, ANSWER, List.of(), formats("signed0", "signed0"))).as("4-argument panel(): the wells do not name answer columns").isNull();
        Map<String, Object> out = StudioPreview.undrawn(chart, StudioPreview.notDrawnBecause(visual, chart, Map.of(), ANSWER, formats("signed0", "signed0")));
        assertThat(out.get("error").toString()).startsWith("not drawn here yet: the wells or the format shape");
        SutraViews.Painted p = SutraViews.panel(StudioPreview.visualOf(chart), chart, Map.of("breakdown", "trade.DESK", "metric", "MTM"), ANSWER, List.of(), formats("signed0", "signed0"));
        assertThat(p).as("with the parameters resolved the same panel is drawn").isNotNull();
    }

    @Test
    void severalAxisFieldsAreTheWellsCause() {
        Report.Visual v = bar(Map.of("axis", List.of("trade.DESK", "MTM"), "values", List.of("NOTIONAL")));
        assertThat(SutraViews.panel(v, ANSWER, List.of(), null)).isNull();
        assertThat(StudioPreview.notDrawnBecause(v, null, Map.of(), ANSWER, null)).startsWith("not drawn here yet: the wells or the format shape");
    }

    @Test
    void figuresOfDifferentFormatsEachCarryTheirOwnFormat() {
        Report.Visual v = bar(Map.of("axis", List.of("trade.DESK"), "values", List.of("MTM", "NOTIONAL")));
        assertThat(SutraViews.panel(v, ANSWER, List.of(), formats("signed0", "amount0"))).as("Rachana 1.8 (K8): each figure carries its own format").isNotNull();
        assertThat(SutraViews.panel(v, ANSWER, List.of(), formats("signed0", "signed0"))).as("the same wells with one format are drawn").isNotNull();
        assertThat(SutraViews.oldBecause(v, ANSWER)).isEmpty();
        assertThat(String.valueOf(StudioPreview.notDrawnBecause(v, null, Map.of(), ANSWER, formats("signed0", "amount0")))).doesNotContain("figures have different formats");
    }

    @Test
    void theCanvasDrawsTheParameterChartWithTheFieldTheControlNames() throws IOException {
        Panel chart = converted("fold-fp-statement.report.yaml", "overview-chart");
        Map<String, Object> frame = new java.util.LinkedHashMap<>();
        Map<String, Object> drawn = StudioPreview.drawn(chart, ANSWER, formats("signed0", "signed0"), Map.of("breakdown", "trade.DESK", "metric", "MTM"), frame);
        assertThat(drawn).as("a parameter well is resolved as the report page does").doesNotContainKey("error").containsEntry("kind", "chart");
    }

    @Test
    void aShapeThePanelCannotCarryIsSaidInTheReason() {
        Report.Visual v = new Report.Visual("b", "column", "B", null, Map.of("axis", List.of("trade.DESK"), "values", List.of("MTM")), List.of(), null, null, null, null,
                Map.of("legend", Map.of("position", "top"), "valueAxis", Map.of("min", 0)), null, null, null, true, Map.of(), null);
        assertThat(StudioPreview.notDrawnBecause(v, null, Map.of(), ANSWER, null)).isEqualTo("not drawn here yet: the wells or the format shape of this column are not carried by the panel; the report page still draws it");
    }
}
