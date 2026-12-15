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

import com.ash.drishtiplatform.rachana.analytic.Lowering;
import com.ash.drishtiplatform.rachana.model.Panel;
import com.ash.drishtiplatform.rachana.model.Sutra;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.TreeSet;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/**
 * Canvas parity row 29 (S8, F-list refusals): a visual that uses a word the Sutra painter does not carry yet (a word of {@link PanelWords#UNCARRIED}, the frozen list F) (1) opens in
 * the canvas and saves with its {@code format} keys untouched, (2) is still drawn by the published page (the old painter, named in the answer), and (3) has its words listed in
 * the Rupaka release notes.
 */
@Tag("kernel")
class RefusedWordsParityTest {

    private static final String OLD = "rachana: 2\nreport: f\nmodel: m@1\npages:\n  - id: p\n    visuals:\n"
            + "      - { id: b, type: column, at: { x: 0, y: 0, w: 12, h: 4 }, wells: { axis: [trade.DESK], values: [MTM] }, format: { valueAxis: { min: 0 }, legend: { position: top }, labelDensity: 5 } }\n";

    private static final Map<String, Object> ANSWER = Map.of("columns", List.of(Map.of("name", "trade.DESK", "type", "string"), Map.of("name", "MTM", "type", "decimal")),
            "rows", List.of(List.of("FX", 1.5)), "meta", Map.of());

    @Test
    void theItemOpensAndSavesWithItsFormatKeysUntouched() {
        Map<String, Object> opened = StudioOpen.open(OLD);
        String text = (String) opened.get("text");
        Sutra s = SutraAsk.compiler().parser().parse(text, "sutra.yaml", "host");
        Panel panel = Lowering.flatten(s.panels()).get(0);
        Report.Visual v = StudioPreview.visualOf(panel);
        assertThat(v.format()).as("the format keys the painter has no word for are carried as written").containsKeys("valueAxis", "legend", "labelDensity");
        assertThat(StudioOpen.open(text).get("text")).as("a Sutra opens as the same bytes: a save writes what was opened").isSameAs(text);
    }

    @SuppressWarnings("unchecked")
    @Test
    void thePublishedPageDrawsTheLooksByTheSutraPainter() {
        Report.Visual v = new Report.Visual("b", "column", "B", null, Map.of("axis", List.of("trade.DESK"), "values", List.of("MTM")), List.of(), null, null, null, null,
                Map.of("valueAxis", Map.of("min", 0), "legend", "top", "labelDensity", 5), null, null, null, true, Map.of(), null);
        SutraViews.Painted p = SutraViews.panel(v, ANSWER, List.of(), null);
        assertThat(p).as("the chart panel has the words now").isNotNull();
        Map<String, Object> data = (Map<String, Object>) ((Map<String, Object>) ((List<?>) p.view().get("panels")).get(0)).get("data");
        assertThat(data).containsEntry("legend", "top").containsEntry("labelDensity", 5).containsKey("valueAxis");
        assertThat(((Number) ((Map<?, ?>) data.get("valueAxis")).get("min")).longValue()).isZero();
        assertThat(SutraViews.paintedBy(v, p)).isEqualTo("sutra");
        assertThat(SutraViews.oldBecause(v, ANSWER)).isEmpty();
    }

    @Test
    void everyWordOfTheFListIsInTheReleaseNotes() throws IOException {
        String changelog = Files.readString(Path.of("../../../../CHANGELOG.md"));
        int at = changelog.indexOf("**The F list:");
        assertThat(at).as("the release notes carry the F list paragraph").isGreaterThanOrEqualTo(0);
        String paragraph = changelog.substring(at, changelog.indexOf('\n', at));
        TreeSet<String> words = new TreeSet<>();
        PanelWords.UNCARRIED.values().forEach(words::addAll);
        for (String w : words) {
            assertThat(paragraph).as("the word " + w).contains("`" + w + "`");
        }
    }
}
