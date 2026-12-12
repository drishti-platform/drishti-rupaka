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
package com.ash.drishtiplatform.rupaka.report;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

/** A visual served as the Elements painter's host panel: the answer unchanged, the marks the first axis's values, nothing for a kind the painter does not draw yet. */
class SutraViewsTest {

    private static Report.Visual visual(String type) {
        return new Report.Visual("v1", type, "P&L", null, Map.of("axis", List.of("desk"), "values", List.of("pnl")), List.of(), null, null, null, null, Map.of(), null, null, null,
                true, null, null, null, null, null);
    }

    private static final Map<String, Object> ANSWER = Map.of("columns", List.of(Map.of("name", "desk"), Map.of("name", "pnl")),
            "rows", List.of(List.of("FX", 10), List.of("Rates", -4), List.of("FX", 3)), "meta", Map.of());

    @SuppressWarnings("unchecked")
    @Test
    void aChartIsAHostPanelHoldingTheAnswerAndTheDistinctAxisValuesAsMarks() {
        Map<String, Object> p = SutraViews.panel(visual("combo"), ANSWER, List.of("FX"));
        assertEquals("host", p.get("kind"));
        Map<String, Object> data = (Map<String, Object>) p.get("data");
        assertEquals("report", data.get("kind"));
        Map<String, Object> o = (Map<String, Object>) data.get("options");
        assertEquals(ANSWER.get("rows"), ((Map<String, Object>) o.get("answer")).get("rows"));
        assertEquals(List.of(Map.of("value", "FX"), Map.of("value", "Rates")), o.get("marks"));
        assertEquals(Map.of("visual", "v1", "values", List.of("FX")), o.get("selected"));
    }

    @Test
    void aKindThePainterDoesNotDrawYetHasNoView() {
        assertNull(SutraViews.panel(visual("table"), ANSWER, List.of()));
        assertNull(SutraViews.panel(visual("column"), Map.of("columns", List.of()), List.of()));
    }
}
