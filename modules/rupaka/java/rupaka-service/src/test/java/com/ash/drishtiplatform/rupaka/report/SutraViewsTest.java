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
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

/** A visual served as the ViewModel Rachana's ViewBuilder binds over the rows of the answer (the server's Cell.text, no formatter here), or as the bridge's host panel. */
class SutraViewsTest {

    private static Report.Visual visual(String type, Map<String, List<String>> wells, Map<String, Object> format) {
        return new Report.Visual("v1", type, "P&L", null, wells, List.of(), null, null, null, null, format, null, null, null, true, null, null, null, null, null);
    }

    private static Map<String, Object> answer(List<String> names, List<List<Object>> rows) {
        return Map.of("columns", names.stream().map(n -> (Object) Map.of("name", n, "type", "string")).toList(), "rows", rows, "meta", Map.of());
    }

    private static final Map<String, Object> DESKS = answer(List.of("trade.DESK", "MTM"), List.of(List.of("FX", 1209000.4), List.of("Rates", -4500), List.of("Credit", 3)));

    @SuppressWarnings("unchecked")
    private static Map<String, Object> panel(SutraViews.Painted p) {
        return ((List<Map<String, Object>>) p.view().get("panels")).get(0);
    }

    @SuppressWarnings("unchecked")
    @Test
    void aTableCarriesTheServersCellTextOfRachanasFormats() {
        Report.Visual v = visual("table", Map.of("columns", List.of("trade.DESK", "MTM")), Map.of("conditional", List.of(Map.of("measure", "MTM", "op", "lt", "value", 0, "colour", "#b3261e"))));
        com.ash.drishtiplatform.framework.server.bi.dataset.Dataset.Measure m = new com.ash.drishtiplatform.framework.server.bi.dataset.Dataset.Measure("MTM", "sum(x)", "signed0", null, null, List.of(), List.of());
        SutraViews.Painted p = SutraViews.panel(v, DESKS, List.of(), new com.ash.drishtiplatform.framework.server.bi.dataset.Dataset("d", 1, "d", null, false, "duckdb", Map.of(), List.of(), Map.of("MTM", m),
                Map.of(), null, List.of(), null, null, null, List.of(), null));
        Map<String, Object> panel = panel(p);
        assertEquals("table", panel.get("kind"));
        Map<String, Object> data = (Map<String, Object>) panel.get("data");
        List<List<Map<String, Object>>> rows = ((List<Map<String, Object>>) data.get("rows")).stream().map(r -> (List<Map<String, Object>>) r.get("cells")).toList();
        assertEquals("+1,209,000", rows.get(0).get(1).get("text"));
        assertEquals("−4,500", rows.get(1).get(1).get("text").toString().replace('-', '−'));
        assertEquals("bad", rows.get(1).get(1).get("tone"));
        assertEquals("FX", rows.get(0).get(0).get("text"));
        assertEquals("trade_DESK", p.fields().get("trade.DESK"));
    }

    @SuppressWarnings("unchecked")
    @Test
    void aCardAndAKpiAreMetricsOfTheFirstAndTheLastRow() {
        Map<String, Object> card = panel(SutraViews.panel(visual("card", Map.of("values", List.of("MTM")), Map.of()), DESKS, List.of(), null));
        assertEquals("metric", card.get("kind"));
        assertEquals("1209000.4", ((Map<String, Object>) ((Map<String, Object>) card.get("data")).get("value")).get("text"));
        Map<String, Object> kpi = panel(SutraViews.panel(visual("kpi", Map.of("values", List.of("MTM")), Map.of()), DESKS, List.of(), null));
        assertEquals("3", ((Map<String, Object>) ((Map<String, Object>) kpi.get("data")).get("value")).get("text"));
    }

    @Test
    void theOtherKindsBindFromTheirWells() {
        Map<String, Object> deskPnl = DESKS;
        for (String type : List.of("waterfall", "treemap", "multirow-card")) {
            SutraViews.Painted p = SutraViews.panel(visual(type, Map.of("axis", List.of("trade.DESK"), "values", List.of("MTM")), Map.of()), deskPnl, List.of(), null);
            assertTrue(p != null && panel(p).get("data") != null, type);
        }
        Map<String, Object> pts = answer(List.of("a", "b", "c"), List.of(List.of(1, 2.5, "x"), List.of(2, 3.5, "y")));
        assertEquals("scatter", panel(SutraViews.panel(visual("scatter", Map.of("x", List.of("a"), "y", List.of("b"), "legend", List.of("c")), Map.of()), pts, List.of(), null)).get("kind"));
        Report.Visual gauge = visual("gauge", Map.of("values", List.of("a"), "target", List.of("b")), Map.of());
        assertNull(SutraViews.panel(gauge, pts, List.of(), null), "the gauge is the old painter's again: the ViewModel dial loses the value's format and the minimum");
        assertEquals("old:GAUGE", SutraViews.paintedBy(gauge, null));
    }

    @Test
    void aVisualThatUsesAKeyThePanelCannotCarryIsPaintedByTheOldPainterAndASimpleOneIsNot() {
        Map<String, List<String>> wells = Map.of("columns", List.of("trade.DESK", "MTM"));
        Report.Visual bars = visual("table", wells, Map.of("dataBars", List.of("MTM")));
        assertNull(SutraViews.panel(bars, DESKS, List.of(), null));
        assertEquals("old:TABLE", SutraViews.paintedBy(bars, null));
        assertEquals(List.of("dataBars"), SutraViews.oldBecause(bars, DESKS));
        Report.Visual plain = visual("table", wells, Map.of());
        SutraViews.Painted p = SutraViews.panel(plain, DESKS, List.of(), null);
        assertEquals("sutra", SutraViews.paintedBy(plain, p));
        assertTrue(SutraViews.oldBecause(plain, DESKS).isEmpty());
        for (Map.Entry<String, Map<String, Object>> e : Map.of("totals", Map.<String, Object>of("totals", true), "rules", Map.<String, Object>of("rules", List.of(Map.of("type", "rule"))),
                "orange", Map.<String, Object>of("conditional", List.of(Map.of("measure", "MTM", "op", "lt", "value", 0, "colour", "#3366cc")))).entrySet()) {
            assertNull(SutraViews.panel(visual("table", wells, e.getValue()), DESKS, List.of(), null), e.getKey());
        }
        Map<String, List<String>> kpi = Map.of("values", List.of("MTM"));
        assertNull(SutraViews.panel(visual("kpi", kpi, Map.of("goodWhen", "lower")), DESKS, List.of(), null), "a lower-is-good kpi has no delta in a panel");
        assertNull(SutraViews.panel(visual("kpi", Map.of("values", List.of("MTM"), "target", List.of("MTM")), Map.of()), DESKS, List.of(), null), "the target figure");
        assertNull(SutraViews.panel(visual("kpi", Map.of("values", List.of("MTM"), "axis", List.of("trade.DESK")), Map.of()), DESKS, List.of(), null), "the sparkline");
        assertNull(SutraViews.panel(visual("sunburst", Map.of("axis", List.of("trade.DESK"), "values", List.of("MTM"), "colour", List.of("MTM")), Map.of()), DESKS, List.of(), null), "the colour well");
        assertNotNull(SutraViews.panel(visual("kpi", kpi, Map.of("goodWhen", "higher")), DESKS, List.of(), null));
    }

    @SuppressWarnings("unchecked")
    @Test
    void aFigureWithNoNamedFormatIsGroupedAsTheOldPagePrintedIt() {
        Map<String, Object> typed = Map.of("columns", List.of(Map.of("name", "n", "type", "decimal"), Map.of("name", "x", "type", "decimal")), "rows", List.of(List.of(300000.0, 1.5), List.of(2000.0, 2.25)), "meta", Map.of());
        Map<String, Object> data = (Map<String, Object>) panel(SutraViews.panel(visual("table", Map.of("columns", List.of("n", "x")), Map.of()), typed, List.of(), null)).get("data");
        List<Map<String, Object>> rows = (List<Map<String, Object>>) data.get("rows");
        List<Map<String, Object>> first = (List<Map<String, Object>>) rows.get(0).get("cells");
        assertEquals("300,000", first.get(0).get("text"));       // every figure whole: no decimals
        assertEquals("1.50", first.get(1).get("text"));          // a figure with decimals: two
    }

    @SuppressWarnings("unchecked")
    @Test
    void aSunburstIsATreeOfTheLevelsRowsAndTheLeafRows() {
        Map<String, Object> leaves = answer(List.of("trade.DESK", "trade.BOOK", "MTM"), List.of(List.of("FX", "spot", 5), List.of("FX", "fwd", 7), List.of("Rates", "swap", 9)));
        Map<String, Object> withLevels = new java.util.LinkedHashMap<>(leaves);
        withLevels.put("levels", List.of(answer(List.of("trade.DESK", "MTM"), List.of(List.of("FX", 12), List.of("Rates", 9)))));
        SutraViews.Painted p = SutraViews.panel(visual("sunburst", Map.of("axis", List.of("trade.DESK", "trade.BOOK"), "values", List.of("MTM")), Map.of()), withLevels, List.of(), null);
        Map<String, Object> data = (Map<String, Object>) panel(p).get("data");
        assertEquals("sunburst", data.get("mode"));
        assertEquals(6, ((List<?>) ((Map<String, Object>) ((Map<String, Object>) p.view().get("datasets")).values().iterator().next()).get("values")).size());   // root, 2 desks, 3 books
    }

    @SuppressWarnings("unchecked")
    @Test
    void aChartTheViewModelHasNoPanelForTravelsAsTheBridgeHostPanel() {
        SutraViews.Painted p = SutraViews.panel(visual("combo", Map.of("axis", List.of("trade.DESK"), "values", List.of("MTM")), Map.of()), DESKS, List.of("FX"), null);
        Map<String, Object> data = (Map<String, Object>) panel(p).get("data");
        assertEquals("rupaka.report", data.get("kind"));
        Map<String, Object> o = (Map<String, Object>) data.get("options");
        assertEquals(DESKS.get("rows"), ((Map<String, Object>) o.get("answer")).get("rows"));
        assertEquals(List.of(Map.of("value", "FX"), Map.of("value", "Rates"), Map.of("value", "Credit")), o.get("marks"));
    }

    @Test
    void aKindThePainterDoesNotDrawYetHasNoView() {
        assertNull(SutraViews.panel(visual("matrix", Map.of(), Map.of()), DESKS, List.of(), null));     // a matrix with no row field or value has no panel
        assertNull(SutraViews.panel(visual("column", Map.of(), Map.of()), Map.of("columns", List.of()), List.of(), null));
    }

    private static final Map<String, Object> MATRIX = Map.of(
            "columns", List.of(Map.of("name", "trade.BOOK", "type", "string"), Map.of("name", "trade.CCY", "type", "string"), Map.of("name", "MTM", "type", "decimal"), Map.of("name", "DV01", "type", "decimal")),
            "rows", List.of(java.util.Arrays.asList("B", "USD", 1, 4), java.util.Arrays.asList("A", "USD", 10, 1), java.util.Arrays.asList("A", "EUR", 5, 2), java.util.Arrays.asList(null, "USD", 2, 5)),
            "meta", Map.of(),
            "totals", List.of(
                    Map.of("by", List.of("trade.BOOK"), "columns", List.of("trade.BOOK", "MTM", "DV01"), "rows", List.of(List.of("A", 15, 3), List.of("B", 1, 4))),
                    Map.of("by", List.of("trade.CCY"), "columns", List.of("trade.CCY", "MTM", "DV01"), "rows", List.of(List.of("USD", 13, 10), List.of("EUR", 5, 2))),
                    Map.of("by", List.of(), "columns", List.of("MTM", "DV01"), "rows", List.of(List.of(18, 12)))));

    @SuppressWarnings("unchecked")
    @Test
    void aMatrixIsAPivotOfTheEnginesOwnFiguresAndTotals() {
        Report.Visual v = visual("matrix", Map.of("rows", List.of("trade.BOOK"), "columns", List.of("trade.CCY"), "values", List.of("MTM", "DV01")), Map.of("subtotals", true, "valuesOn", "rows"));
        SutraViews.Painted p = SutraViews.panel(v, MATRIX, List.of(), null);
        assertNotNull(p);
        Map<String, Object> panel = panel(p);
        assertEquals("pivot", panel.get("kind"));
        Map<String, Object> data = (Map<String, Object>) panel.get("data");
        assertEquals(List.of("EUR", "USD"), ((List<?>) data.get("columns")).stream().map(String::valueOf).sorted().toList());
        assertEquals(List.of("MTM", "DV01"), data.get("measures"));
        assertEquals("rows", data.get("valuesOn"));
        List<Map<String, Object>> rows = (List<Map<String, Object>>) data.get("rows");
        assertEquals(List.of("–", "A", "B"), rows.stream().map(r -> r.get("label")).toList());      // a missing group is shown as the old page did, in its order
        List<Map<String, Object>> totalsOfA = (List<Map<String, Object>>) rows.get(1).get("rowTotals");
        assertEquals("15", totalsOfA.get(0).get("text"));                                               // the engine's total, never added up here
        List<Map<String, Object>> foot = (List<Map<String, Object>>) data.get("totals");
        assertEquals("18", foot.get(foot.size() - 2).get("text"));
    }

    @Test
    void aMatrixWithDataBarsStaysWithTheOldPainter() {
        Report.Visual v = visual("matrix", Map.of("rows", List.of("trade.BOOK"), "columns", List.of("trade.CCY"), "values", List.of("MTM")), Map.of("dataBars", List.of("MTM")));
        assertNull(SutraViews.panel(v, MATRIX, List.of(), null));
        assertEquals(List.of("dataBars"), SutraViews.oldBecause(v, MATRIX));
    }
}
