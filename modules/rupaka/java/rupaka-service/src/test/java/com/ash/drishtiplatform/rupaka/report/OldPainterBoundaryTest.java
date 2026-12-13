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

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.HashSet;
import java.util.Set;
import java.util.stream.Collectors;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/**
 * The boundary of the painter fold holds still. The visual types the report page still draws with its old painter are the enum {@link OldPainter} (the answer says
 * {@code paintedBy: old:<TYPE>}); the list below is today's and only shrinks. Every visual type of the catalogue is drawn by exactly one painter, and the page has no quiet
 * fall-back to the old painter. The pre-drill check {@code tools/check_old_builder_retired.py} is the same facts with the list empty.
 */
@Tag("kernel")
class OldPainterBoundaryTest {

    /** Today's types: shrink-only. */
    private static final Set<String> TODAY = Set.of("MATRIX", "SLICER", "LIVE_CHART", "DECOMPOSITION", "BOX",
            "BAR", "COLUMN", "LINE", "AREA", "COMBO", "PIE", "DONUT", "FUNNEL", "CALENDAR", "HEATMAP", "MAP");

    @Test
    void theListOfTypesOnlyShrinks() {
        Set<String> now = Arrays.stream(OldPainter.values()).map(Enum::name).collect(Collectors.toSet());
        assertThat(TODAY).as("a type that is no more is removed from this list too; a new one is never added").containsAll(now);
    }

    @Test
    void theSutraPainterDrawsThePanelKindsAndNothingElse() {
        Set<String> drawn = new HashSet<>(SutraViews.REPORT_KINDS);
        drawn.remove("text");                                  // a text is drawn from the report's answer, not from a visual's answer: the one static visual the painter draws
        drawn.removeAll(SutraViews.EXPLORER_KINDS);            // a Perspective visual is a grid panel with the explorer's pivot (PanelWords.explorer)
        drawn.removeAll(SutraViews.HOST_KINDS);                // a python, Vega-Lite, entity-view, tile or image visual is a host panel of the module's host kinds; a button a markdown panel with one action
        assertThat(drawn).as("there is no bridge: a type is a panel kind, an explorer, a host panel or old-painted").isEqualTo(SutraViews.PANEL_KINDS);
        assertThat(SutraViews.VISUAL_ALONE).as("the host visuals that ask no question are host visuals").isSubsetOf(SutraViews.HOST_KINDS);
        assertThat(OldPainter.types()).as("the map has no panel word yet and is old-painted whole").contains("map");
    }

    @Test
    void everyVisualTypeIsPaintedByExactlyOnePainter() {
        Set<String> sutra = SutraViews.REPORT_KINDS;
        Set<String> old = OldPainter.types();
        Set<String> both = new HashSet<>(sutra);
        both.retainAll(old);
        assertThat(both).as("a type drawn by both painters is one the panel cannot carry whole: exactly the types of PanelWords.UNCARRIED (old-painted per visual)")
                .isEqualTo(PanelWords.UNCARRIED.keySet());
        assertThat(PanelWords.UNCARRIED.keySet()).isSubsetOf(SutraViews.PANEL_KINDS);
        Set<String> all = new HashSet<>(VisualCatalogue.names());
        all.removeAll(sutra);
        all.removeAll(old);
        assertThat(all).as("a catalogue type that no painter is named for (add it to SutraViews.REPORT_KINDS, never to OldPainter)").isEmpty();
    }

    @Test
    void theAnswerNamesThePainterAndAnUnlistedTypeIsAnErrorInWords() {
        Report.Visual table = new Report.Visual("t", "slicer", "T", null, java.util.Map.of(), java.util.List.of(), null, null, null, null, java.util.Map.of(), null, null, null, true, null,
                null, null, null, null);
        assertThat(SutraViews.paintedBy(table, null)).isEqualTo("old:SLICER");
        assertThat(SutraViews.paintedBy(table, new SutraViews.Painted(java.util.Map.of(), java.util.Map.of()))).isEqualTo("sutra");
        Report.Visual odd = new Report.Visual("o", "no-such-type", "O", null, java.util.Map.of(), java.util.List.of(), null, null, null, null, java.util.Map.of(), null, null, null, true,
                null, null, null, null, null);
        org.junit.jupiter.api.Assertions.assertThrows(IllegalStateException.class, () -> SutraViews.paintedBy(odd, null));
    }

    @Test
    void thePageHasNoQuietFallBackToTheOldPainter() throws IOException {
        String js = Files.readString(Path.of("../../../../console-plugin/rupaka/static/js/drishti_bi-sutra.js"));
        assertThat(js).as("the old painter is drawn only when the answer says old:").contains("indexOf('old:') === 0");
        assertThat(js).as("a missing views library or an answer without paintedBy is said in words").contains("did not load").contains("does not say who paints it");
        assertThat(js).as("one wrap of V.draw").containsOnlyOnce("V.draw = function");
        assertThat(js).as("a visual that asks no question is named by the report's answer, not by a list of types in the page").doesNotContain("NO_ANSWER");
        String service = Files.readString(Path.of("src/main/java/com/ash/drishtiplatform/rupaka/report/BiReportService.java"));
        assertThat(service).as("both ways of answering name the painter").containsSubsequence("out.put(\"paintedBy\"", "out.put(\"paintedBy\"");
    }
}
