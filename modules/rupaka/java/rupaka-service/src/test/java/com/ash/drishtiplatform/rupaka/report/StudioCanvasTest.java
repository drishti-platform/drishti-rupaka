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
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.ash.drishtiplatform.api.error.DrishtiException;
import com.ash.drishtiplatform.rachana.analytic.Lowering;
import com.ash.drishtiplatform.rachana.model.Panel;
import com.ash.drishtiplatform.rachana.model.Sutra;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.regex.Pattern;
import java.util.stream.Stream;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/** The pure parts of the canvas's host: the source-line key, a Sutra panel as the published path's visual, the server's check, and the open of an item's body (a Sutra as it is, an old report converted in block style). */
@Tag("kernel")
class StudioCanvasTest {

    private static final String TEXT = "rachana: 1.7\nsutra: draft\nversion: 1\nmodel: trades\ninteract: filter\npages:\n  - id: one\n    panels:\n"
            + "      - { id: bar, kind: chart, type: bar, title: By desk, wells: { axis: [trade.DESK], values: [MTM] } }\n"
            + "      - id: tab\n        kind: table\n        wells:\n          columns: [trade.DESK, Trades]\n"
            + "  - id: two\n    panels:\n      - { id: other, kind: chart, type: line, wells: { axis: [trade.TRADE_DATE], values: [MTM] } }\n";

    private static Sutra compile(String text) {
        return SutraAsk.compiler().parser().parse(text, "sutra.yaml", "host");
    }

    @Test
    void marksCarryTheRowsAndTheTimeOfTheQuestion() {
        Map<String, Object> m = StudioPreview.timed(StudioPreview.marks("bars", Map.of("rows", List.of(1, 2, 3))), Map.of("rows", List.of(1, 2, 3)), 42L);
        assertThat(m).containsEntry("panel", "bars").containsEntry("rows", 3).containsEntry("ms", 42L);
        Map<String, Object> none = StudioPreview.timed(StudioPreview.marks("t", Map.of()), Map.of(), 5L);
        assertThat(none).containsEntry("ms", 5L).doesNotContainKey("rows");
    }

    @Test
    void theSourceLineOfAPanelIsTheCompilersLineOfTheItemThatMadeIt() {
        Sutra s = compile(TEXT);
        List<Integer> got = new ArrayList<>();
        for (Panel p : Lowering.flatten(s.panels())) {
            got.add(p.srcLine());
        }
        assertThat(got).as("bar on line 9, tab (a block item) on line 10, other on line 16: the compiler holds them, there is no second walk of the text").containsExactly(9, 10, 16);
    }

    @Test
    void aPanelWithWellsIsTheVisualThePublishedPathDraws() {
        Sutra s = compile(TEXT);
        Report.Visual bar = StudioPreview.visualOf(Lowering.flatten(s.panels()).get(0));
        assertThat(bar.type()).as("a bar chart that is not horizontal is the report's column").isEqualTo("column");
        assertThat(bar.title()).isEqualTo("By desk");
        assertThat(bar.wells()).containsEntry("axis", List.of("trade.DESK")).containsEntry("values", List.of("MTM"));
        assertThat(StudioPreview.visualOf(Lowering.flatten(s.panels()).get(1)).type()).isEqualTo("table");
        Sutra h = compile("rachana: 1.7\nsutra: kinds\nversion: 1\nmodel: trades\ninteract: filter\npages:\n  - id: one\n    panels:\n"
                + "      - { id: a, kind: chart, type: bar, horizontal: true, wells: { axis: [trade.DESK], values: [MTM] } }\n"
                + "      - { id: b, kind: metric, wells: { values: [MTM] } }\n");
        assertThat(Lowering.flatten(h.panels()).stream().map(StudioPreview::visualOf).map(Report.Visual::type)).containsExactly("bar", "card");
        Map<String, Object> undrawn = StudioPreview.undrawn(Lowering.flatten(s.panels()).get(0), "why");
        assertThat(undrawn).containsEntry("id", "bar").containsEntry("error", "why");
    }

    @Test
    void theServersCompilerChecksTheDraftAndSaysWhereInTheShapeOfTheBundle() {
        SutraAsk asker = new SutraAsk(null, null, null, BiReportProperties.defaults());
        assertThat(asker.check(TEXT)).containsEntry("problems", List.of());
        @SuppressWarnings("unchecked")
        List<Map<String, Object>> problems = (List<Map<String, Object>>) asker.check(TEXT.replace("kind: table", "kind: nonesuch")).get("problems");
        assertThat(problems).isNotEmpty();
        assertThat(problems.get(0)).containsKeys("code", "severity", "message", "range");
    }

    @Test
    void aSutraBodyOpensAsTheSameBytes() {
        Map<String, Object> o = StudioOpen.open(TEXT);
        assertThat(o.get("text")).isSameAs(TEXT);
        assertThat(o).containsEntry("migrated", false);
        assertThat(StudioOpen.isSutra("report: x\n")).isFalse();
    }

    private static final Pattern FLOW = Pattern.compile("^\\s*(-\\s+)?[\\w.\\-\"']+:\\s*[\\[{][^\\]}\\s]");

    @Test
    void anOldReportOpensConvertedInBlockStyleAndEveryMigratedReportOfTheModuleIsBlockStyle() throws IOException {
        Path boards = Path.of("src/test/resources/rupaka/boards-2.3-reports"), folds = Path.of("src/test/resources/rupaka/fold-fixtures");
        int migrated = 0;
        for (Path dir : List.of(boards, folds)) {
            try (Stream<Path> s = Files.list(dir)) {
                for (Path f : s.filter(p -> p.toString().endsWith(".report.yaml")).toList()) {
                    String old = Files.readString(f);
                    Map<String, Object> o;
                    try {
                        o = StudioOpen.open(old);
                    } catch (DrishtiException refused) {
                        assertThat(refused.getMessage()).as(f + ": a refusal is in words").contains("old designer");
                        continue;
                    }
                    migrated++;
                    assertThat(o).containsEntry("migrated", true);
                    String text = (String) o.get("text");
                    assertThat(StudioOpen.isSutra(text)).isTrue();
                    assertThat(text).as("the level of the library's fragments").containsPattern("(?m)^rachana: 1\\.8$");
                    assertThat(text.lines().filter(l -> FLOW.matcher(l).find()).toList()).as(f + ": the canvas refuses inline targets, so the migrator writes none").isEmpty();
                    assertThat(text).as("the old item is not touched: the same call twice gives the same bytes").isEqualTo(StudioOpen.open(old).get("text"));
                    assertThat(SutraAsk.compiler().parser().parse(text, "sutra.yaml", "host")).isNotNull();
                }
            }
        }
        assertThat(migrated).as("some reports of the module's fixtures convert").isPositive();
        assertThatThrownBy(() -> StudioOpen.open("report: x\nrachana: 9\npages: 3\n")).isInstanceOf(DrishtiException.class);
    }

    @Test
    void theUndrawnReportTypesOnlyShrink() {
        assertThat(java.util.Set.of("box", "gauge", "map", "matrix", "text", "button")).as("the report types the canvas has no painter for: shrink-only, remove an entry when it is drawn")
                .containsAll(StudioPreview.undrawnTypes());
    }

    @Test
    void aFragmentsPanelCarriesNoSourceLineAndABodyIsASutraByItsFirstLevelKey() {
        assertThat(StudioOpen.isSutra("report: x\ndescription: |\n  sutra: not a key\n")).isFalse();
        assertThat(StudioOpen.isSutra("rachana: 1.7\nsutra: a\n")).isTrue();
        assertThat(StudioOpen.isSutra("not: [valid")).isFalse();
        assertThat(ReportParser.parse("rachana: 1.7\nsutra: a\n").firstError()).contains("canvas").doesNotContain("unknown key");
    }
}
