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

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;

import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

/**
 * The looks of the chart visuals as words of the chart panel (Rachana 1.8, SPEC 2.16.7; A4b): the report's format keys written as the panel's keys, a hex colour as its nearest tone,
 * the rules of a bar as the tone of each row, a small-multiples format as a mapping split; and a visual that writes none of them gives the panel it gave before.
 */
class ChartLooksWordsTest {

    private static Report.Visual visual(String type, Map<String, List<String>> wells, Map<String, Object> format) {
        return new Report.Visual("v1", type, "P&L", null, wells, List.of(), null, null, null, null, format, null, null, null, true, null, null, null, null, null);
    }

    private static Map<String, Object> answer(List<String> names, List<List<Object>> rows) {
        return Map.of("columns", names.stream().map(n -> (Object) Map.of("name", n, "type", "string")).toList(), "rows", rows, "meta", Map.of());
    }

    private static final Map<String, Object> DESKS = answer(List.of("trade.DESK", "MTM"), List.of(List.of("FX", 12), List.of("Rates", -4), List.of("Credit", 3)));
    private static final Map<String, List<String>> WELLS = Map.of("axis", List.of("trade.DESK"), "values", List.of("MTM"));

    @SuppressWarnings("unchecked")
    private static Map<String, Object> data(Report.Visual v, Map<String, Object> answer) {
        SutraViews.Painted p = SutraViews.panel(v, answer, List.of(), null);
        assertNotNull(p, v.type());
        return (Map<String, Object>) ((Map<String, Object>) ((List<?>) p.view().get("panels")).get(0)).get("data");
    }

    @Test
    void theLooksAreCarriedAsTheirWords() {
        Map<String, Object> d = data(visual("column", WELLS, Map.of("labelDensity", 25, "labelPosition", "inside", "valueAxis", Map.of("min", 0, "log", false), "categoryAxis", Map.of("rotate", 45), "legend", "top")), DESKS);
        assertEquals(25, d.get("labelDensity"));
        assertEquals("inside", d.get("labelPosition"));
        assertEquals(Map.of("min", 0, "log", false).toString().length(), d.get("valueAxis").toString().length());
        assertEquals(0L, ((Number) ((Map<?, ?>) d.get("valueAxis")).get("min")).longValue());
        assertEquals(45L, ((Number) ((Map<?, ?>) d.get("categoryAxis")).get("rotate")).longValue());
        assertEquals("top", d.get("legend"));
        assertEquals("pie", data(visual("pie", WELLS, Map.of("labelStyle", "name", "legend", "right")), DESKS).get("type"));
        assertEquals("name", data(visual("donut", WELLS, Map.of("labelStyle", "name")), DESKS).get("labelStyle"));
        assertNull(data(visual("pie", WELLS, Map.of("labelDensity", 5)), DESKS).get("labelDensity"), "a pie has no label density");
    }

    @Test
    void aColourIsItsNearestToneNeverAHexAndAGreyIsNone() {
        Map<String, Object> d = data(visual("column", WELLS, Map.of("colour", "#c62828")), DESKS);
        assertEquals(Map.of("MTM", PanelWords.toneOf("#c62828")), d.get("tones"));
        Map<String, Object> by = data(visual("pie", WELLS, Map.of("seriesColours", Map.of("FX", "#2e8b57", "Rates", "#c62828"))), DESKS);
        assertEquals(PanelWords.toneOf("#2e8b57"), ((Map<?, ?>) by.get("tones")).get("FX"));
        assertFalse(by.toString().contains("#"), "no hex reaches the view");
        assertNull(data(visual("column", WELLS, Map.of("colour", "#808080")), DESKS).get("tones"), "a grey draws no tone");
    }

    @Test
    void theRulesOfABarAreTheToneOfEachRow() {
        Map<String, Object> rule = Map.of("type", "rule", "apply", "MTM", "op", "lt", "value", 0, "colour", "#c62828");
        Map<String, Object> d = data(visual("column", WELLS, Map.of("rules", List.of(rule))), DESKS);
        String field = (String) d.get("toneBy");
        assertNotNull(field);
        SutraViews.Painted p = SutraViews.panel(visual("column", WELLS, Map.of("rules", List.of(rule))), DESKS, List.of(), null);
        @SuppressWarnings("unchecked")
        List<List<Object>> values = (List<List<Object>>) ((Map<String, Object>) ((Map<String, Object>) p.view().get("datasets")).values().iterator().next()).get("values");
        List<Object> tones = values.stream().map(r -> r.get(r.size() - 1)).toList();
        assertEquals(PanelWords.toneOf("#c62828"), tones.get(1), "the row below zero");
        assertNull(tones.get(0));
        Map<String, List<String>> two = Map.of("axis", List.of("trade.DESK"), "values", List.of("MTM", "VAR"));
        assertNull(SutraViews.panel(visual("column", two, Map.of("rules", List.of(rule))), answer(List.of("trade.DESK", "MTM", "VAR"), List.of(List.of("FX", 1, 2))), List.of(), null),
                "rules of one figure among several: no single tone field says them");
    }

    @Test
    void smallMultiplesAreASplitMapping() {
        Map<String, List<String>> wells = Map.of("axis", List.of("trade.DESK"), "values", List.of("MTM"), "split", List.of("trade.BOOK"));
        Map<String, Object> d = data(visual("column", wells, Map.of("multiples", Map.of("columns", 2, "max", 6, "sharedAxis", false))),
                answer(List.of("trade.DESK", "MTM", "trade.BOOK"), List.of(List.of("FX", 1, "a"), List.of("FX", 2, "b"))));
        assertEquals("trade_BOOK", d.get("split"));
        Map<?, ?> m = (Map<?, ?>) d.get("multiples");
        assertEquals(2L, ((Number) m.get("columns")).longValue());
        assertEquals(6L, ((Number) m.get("max")).longValue());
        assertEquals(false, m.get("sharedAxis"));
    }

    @Test
    void aVisualWithNoLooksIsThePanelItWas() {
        Map<String, Object> d = data(visual("column", WELLS, Map.of()), DESKS);
        for (String k : List.of("labelDensity", "labelPosition", "labelStyle", "valueAxis", "categoryAxis", "legend", "tones", "multiples", "toneBy")) {
            assertFalse(d.containsKey(k), k);
        }
    }
}
