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
import static org.junit.jupiter.api.Assertions.assertThrows;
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
    void aLiveChartIsAPlainLineChartOverTheFirstAnswerRow() {
        Report.Visual v = visual("live-chart", Map.of("values", List.of("MTM", "PNL")), Map.of("window", 60, "smooth", true));
        SutraViews.Painted p = SutraViews.panel(v, answer(List.of("MTM", "PNL"), List.of(List.of(5.0, 2.0), List.of(9.0, 9.0))), List.of(), null);
        assertEquals("sutra", SutraViews.paintedBy(v, p));
        Map<String, Object> panel = panel(p);
        assertEquals("chart", panel.get("kind"));
        Map<String, Object> data = (Map<String, Object>) panel.get("data");
        assertEquals("line", data.get("type"));
        assertEquals("t", data.get("x"));
        assertEquals(Boolean.TRUE, data.get("smooth"));
        for (String never : List.of("last", "bucketMs", "agg", "window")) {
            assertFalse(data.containsKey(never), never);
        }
        Map<String, Object> ds = ((Map<String, Map<String, Object>>) p.view().get("datasets")).get(data.get("dataset"));
        assertEquals(1, ((List<?>) ds.get("values")).size(), "one row: the page keeps the history");
        assertNull(SutraViews.panel(visual("live-chart", Map.of("values", List.of()), Map.of()), answer(List.of("MTM"), List.of(List.of(1.0))), List.of(), null));
    }

    @SuppressWarnings("unchecked")
    @Test
    void aTableCarriesTheServersCellTextOfRachanasFormats() {
        Report.Visual v = visual("table", Map.of("columns", List.of("trade.DESK", "MTM")), Map.of("conditional", List.of(Map.of("measure", "MTM", "op", "lt", "value", 0, "colour", "#b3261e"))));
        com.ash.drishtiplatform.framework.server.model.dataset.Dataset.Measure m = new com.ash.drishtiplatform.framework.server.model.dataset.Dataset.Measure("MTM", "sum(x)", "signed0", null, null, List.of(), List.of());
        SutraViews.Painted p = SutraViews.panel(v, DESKS, List.of(), new com.ash.drishtiplatform.framework.server.model.dataset.Dataset("d", 1, "d", null, false, "duckdb", Map.of(), List.of(), Map.of("MTM", m),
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
    }

    @Test
    @SuppressWarnings("unchecked")
    void aWaterfallEndsInTheTotalBarTheOldPainterDrew() {
        SutraViews.Painted p = SutraViews.panel(visual("waterfall", Map.of("axis", List.of("trade.DESK"), "values", List.of("MTM")), Map.of()), DESKS, List.of(), null);
        List<Map<String, Object>> steps = (List<Map<String, Object>>) data(p).get("steps");
        Map<String, Object> last = steps.get(steps.size() - 1);
        assertEquals(Boolean.TRUE, last.get("total"));
        assertEquals("Total", last.get("label"));
    }

    @SuppressWarnings("unchecked")
    private static Map<String, Object> data(SutraViews.Painted p) {
        return (Map<String, Object>) panel(p).get("data");
    }

    @SuppressWarnings("unchecked")
    private static List<List<Map<String, Object>>> cells(SutraViews.Painted p) {
        return ((List<Map<String, Object>>) data(p).get("rows")).stream().map(r -> (List<Map<String, Object>>) r.get("cells")).toList();
    }

    @Test
    void theGaugeAndTheHistogramAreDrawnFromThePanelsOfTheirOwnKind() {
        Map<String, Object> pts = answer(List.of("a", "b"), List.of(List.of(40, 100)));
        Report.Visual gauge = visual("gauge", Map.of("values", List.of("a"), "target", List.of("b")), Map.of("min", 10));
        SutraViews.Painted g = SutraViews.panel(gauge, pts, List.of(), null);
        assertEquals("sutra", SutraViews.paintedBy(gauge, g));
        assertEquals("gauge", panel(g).get("kind"));
        Map<String, Object> d = data(g);
        assertEquals(125.0, ((Number) d.get("max")).doubleValue(), 1e-9, "1.25 x the target, as the old dial");
        assertEquals(10.0, ((Number) d.get("min")).doubleValue(), 1e-9, "format.min");
        assertEquals("40", d.get("text"), "the value in the measure's format, not its share of the maximum");
        assertEquals("link", d.get("tone"), "one colour, as the old dial: the painter's own thresholds stay off");
        Map<String, Object> loneValue = answer(List.of("a"), List.of(List.of(2)));
        assertEquals(2.5, ((Number) data(SutraViews.panel(visual("gauge", Map.of("values", List.of("a")), Map.of()), loneValue, List.of(), null)).get("max")).doubleValue(), 1e-9, "1.25 x the value");
        assertEquals(1.0, ((Number) data(SutraViews.panel(visual("gauge", Map.of("values", List.of("a")), Map.of()), answer(List.of("a"), List.of(List.of(0.2))), List.of(), null)).get("max")).doubleValue(), 1e-9, "at least 1");
        assertEquals(60.0, ((Number) data(SutraViews.panel(visual("gauge", Map.of("values", List.of("a")), Map.of("max", 60)), loneValue, List.of(), null)).get("max")).doubleValue(), 1e-9, "format.max");
        Map<String, Object> bins = Map.of("columns", List.of(Map.of("name", "bin", "type", "string"), Map.of("name", "count", "type", "integer"), Map.of("name", "from", "type", "decimal"),
                Map.of("name", "to", "type", "decimal")), "rows", List.of(List.of("0 to 10", 3, 0.0, 10.0), List.of("10 to 20", 7, 10.0, 20.0)), "meta", Map.of());
        Report.Visual histogram = visual("histogram", Map.of("values", List.of("MTM")), Map.of());
        SutraViews.Painted h = SutraViews.panel(histogram, bins, List.of(), null);
        assertEquals("sutra", SutraViews.paintedBy(histogram, h));
        assertEquals("histogram", panel(h).get("kind"));
        assertEquals(2, ((List<?>) data(h).get("bins")).size());
        assertNull(panel(h).get("interact"),
                "a histogram has no drag brush: a range on the binned aggregate measure is refused by the server (the old page's behaviour)");
        Report.Visual ofField = visual("histogram", Map.of("values", List.of("trade.MTM")), Map.of());
        SutraViews.Painted f = SutraViews.panel(ofField, bins, List.of(), null);
        assertEquals(Map.of("as", "filter", "brush", "x", "by", List.of("trade_MTM")), panel(f).get("interact"), "a histogram of a numeric field: a drag over the bins is a from/to range of that field");
        assertEquals("trade_MTM", f.fields().get("trade.MTM"), "the page translates the view's field back to the report's");
    }

    @Test
    void aTableCarriesTheDataBarsTheHeatTheIconsTheRulesAndTheEnginesTotalsInTheWordsOfThePanel() {
        Map<String, List<String>> wells = Map.of("columns", List.of("trade.DESK", "MTM"));
        Map<String, Object> rules = Map.of("dataBars", List.of("MTM"), "totals", true, "rules", List.of(
                Map.of("type", "gradient", "apply", "MTM", "min", "#ffffff", "max", "#ff0000"),
                Map.of("type", "icons", "apply", "MTM", "icons", "arrows", "thresholds", List.of(0, 1000)),
                Map.of("type", "rule", "apply", "MTM", "op", "lt", "value", 0, "colour", "#b3261e"),
                Map.of("type", "rule", "apply", "MTM", "op", "ge", "value", 1000000, "background", "#2e7d32")));
        Map<String, Object> withTotals = new java.util.LinkedHashMap<>(DESKS);
        withTotals.put("totals", List.of(Map.of("by", List.of(), "columns", List.of("MTM"), "masked", List.of(), "rows", List.of(List.of(1204503.4)))));
        com.ash.drishtiplatform.framework.server.model.dataset.Dataset.Measure m = new com.ash.drishtiplatform.framework.server.model.dataset.Dataset.Measure("MTM", "sum(x)", "signed0", null, null, List.of(), List.of());
        com.ash.drishtiplatform.framework.server.model.dataset.Dataset ds = new com.ash.drishtiplatform.framework.server.model.dataset.Dataset("d", 1, "d", null, false, "duckdb", Map.of(), List.of(), Map.of("MTM", m),
                Map.of(), null, List.of(), null, null, null, List.of(), null);
        Report.Visual v = visual("table", wells, rules);
        SutraViews.Painted p = SutraViews.panel(v, withTotals, List.of(), ds);
        assertEquals("sutra", SutraViews.paintedBy(v, p));
        List<List<Map<String, Object>>> rows = cells(p);
        Map<String, Object> fx = rows.get(0).get(1);
        Map<String, Object> rates = rows.get(1).get(1);
        assertEquals("ok", fx.get("tone"), "a green background is the tone ok");
        assertEquals("bad", rates.get("tone"), "a red text is the tone bad");
        assertTrue(((Number) fx.get("bar")).doubleValue() > 0.99 && ((Number) rates.get("bar")).doubleValue() < 0.01, "the data bar: the share of the largest figure");
        assertTrue(((Number) fx.get("level")).doubleValue() > 0.99 && ((Number) rates.get("level")).doubleValue() < 0.01, "the colour scale: where the figure lies between the smallest and the largest");
        assertEquals("arrow-up", fx.get("icon"));
        assertEquals("arrow-down", rates.get("icon"));
        Map<String, Object> total = (Map<String, Object>) data(p).get("total");
        assertEquals("+1,204,503", ((List<Map<String, Object>>) total.get("cells")).get(1).get("text"), "the engine's own figure in the column's format, not the sum of the rows shown");
        Map<String, Object> noTotals = DESKS;
        assertNull(data(SutraViews.panel(v, noTotals, List.of(), ds)).get("total"), "no row from the engine, no total row");
    }

    @Test
    void aRuleColourIsTheNearestToneAndAnUnknownOneIsNone() {
        assertEquals("bad", SutraViews.toneOf("#b3261e"));
        assertEquals("ok", SutraViews.toneOf("#2e7d32"));
        assertEquals("warn", SutraViews.toneOf("#f2c14e"));
        assertNull(SutraViews.toneOf("red"), "not a hex colour");
    }

    @Test
    void aKpiHasTheLineOfTheOldPageWithTheTargetsTextAndTheSparkline() {
        Map<String, Object> rows = answer(List.of("trade.DESK", "MTM", "TGT"), List.of(List.of("a", 90, 100), List.of("b", 112.3, 100)));
        Map<String, List<String>> wells = Map.of("values", List.of("MTM"), "target", List.of("TGT"), "axis", List.of("trade.DESK"));
        Map<String, Object> d = data(SutraViews.panel(visual("kpi", wells, Map.of()), rows, List.of(), null));
        Map<String, Object> delta = (Map<String, Object>) d.get("delta");
        assertEquals("12.3%", delta.get("text"), "the percent off the target to one decimal");
        assertEquals("ok", delta.get("tone"), "higher is good");
        assertEquals("vs target 100", d.get("caption"));
        assertEquals(2, ((List<?>) d.get("spark")).size());
        Map<String, Object> lower = (Map<String, Object>) data(SutraViews.panel(visual("kpi", wells, Map.of("goodWhen", "lower")), rows, List.of(), null)).get("delta");
        assertEquals("bad", lower.get("tone"), "lower is good: above the target is bad");
        Map<String, Object> zero = answer(List.of("MTM", "TGT"), List.of(List.of(5, 0)));
        assertNull(data(SutraViews.panel(visual("kpi", Map.of("values", List.of("MTM"), "target", List.of("TGT")), Map.of()), zero, List.of(), null)).get("delta"), "no line for a target of 0");
    }

    @SuppressWarnings("unchecked")
    @Test
    void theSunburstColourWellIsTheToneOfEachNode() {
        Map<String, Object> hot = answer(List.of("trade.DESK", "MTM", "USED"), List.of(List.of("FX", 10, 0.5), List.of("Rates", 20, 0.95), List.of("Credit", 5, 1.2)));
        Map<String, List<String>> wells = Map.of("axis", List.of("trade.DESK"), "values", List.of("MTM"), "colour", List.of("USED"));
        Report.Visual v = visual("sunburst", wells, Map.of());
        SutraViews.Painted p = SutraViews.panel(v, hot, List.of(), null);
        assertEquals("sutra", SutraViews.paintedBy(v, p));
        assertEquals("tone", data(p).get("toneBy"), "the tree names the field that holds each node's tone word");
        String view = String.valueOf(p.view());
        assertTrue(view.contains("ok") && view.contains("warn") && view.contains("bad"), "within, near and over as ok, warn and bad: " + view);
    }

    /** Rachana 1.8.0 (b2540f19: {@code Rachana.at(level)} reads the format names at the level a Sutra declares) makes the parser workaround of 0.9.0 unneeded: a level 1.7 name (amount, pct, share) compiles without it. */
    @Test
    void aLevel17FormatNameCompilesWithNoParserWorkaround() throws Exception {
        String source = java.nio.file.Files.readString(java.nio.file.Path.of("src/main/java/com/ash/drishtiplatform/rupaka/report/SutraViews.java"));
        assertTrue(!source.contains(".parser().formats("), "the static workaround over the parser's format names is gone");
        Map<String, Object> typed = Map.of("columns", List.of(Map.of("name", "n", "type", "decimal")), "rows", List.of(List.of(0.25)), "meta", Map.of());
        for (String name : List.of("amount", "pct", "share")) {
            SutraViews.Painted p = SutraViews.panel(visual("table", Map.of("columns", List.of("n")), Map.of("format", name)), typed, List.of(), null);
            assertNotNull(p, name);
        }
    }

    @SuppressWarnings("unchecked")
    @Test
    void aFigureWithNoNamedFormatIsGroupedAsTheOldPagePrintedIt() {
        Map<String, Object> typed = Map.of("columns", List.of(Map.of("name", "n", "type", "decimal"), Map.of("name", "x", "type", "decimal")), "rows", List.of(List.of(300000.0, 1.5), List.of(2000.0, 2.25)), "meta", Map.of());
        Map<String, Object> data = (Map<String, Object>) panel(SutraViews.panel(visual("table", Map.of("columns", List.of("n", "x")), Map.of()), typed, List.of(), null)).get("data");
        List<Map<String, Object>> rows = (List<Map<String, Object>>) data.get("rows");
        List<Map<String, Object>> first = (List<Map<String, Object>>) rows.get(0).get("cells");
        assertEquals("300,000", first.get(0).get("text"));       // every figure whole: no decimals
        assertEquals("1.5", first.get(1).get("text"));           // up to two decimals, and none that is not there: the old page's plain number (format amount)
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
    void theChartVisualsAreChartPanelsOverTheAnswersRows() {
        Map<String, Object> pts = answer(List.of("trade.DESK", "MTM", "VAR"), List.of(List.of("FX", 5, 1), List.of("Rates", 7, 2), List.of("Credit", 9, 3)));
        for (String type : List.of("bar", "column", "line", "area", "pie", "donut", "funnel", "heatmap")) {
            Report.Visual v = visual(type, Map.of("axis", List.of("trade.DESK"), "values", List.of("MTM")), Map.of());
            SutraViews.Painted p = SutraViews.panel(v, pts, List.of(), null);
            assertEquals("sutra", SutraViews.paintedBy(v, p), type);
            Map<String, Object> d = data(p);
            assertEquals("column".equals(type) ? "bar" : type, d.get("type"), type);
            assertEquals("bar".equals(type), Boolean.TRUE.equals(d.get("horizontal")), type);
        }
        Report.Visual combo = visual("combo", Map.of("axis", List.of("trade.DESK"), "values", List.of("MTM"), "secondary", List.of("VAR")), Map.of("stacked", true));
        Map<String, Object> c = data(SutraViews.panel(combo, pts, List.of(), null));
        assertEquals("combo", c.get("type"));
        assertEquals(List.of("VAR"), ((List<Map<String, Object>>) c.get("secondary")).stream().map(m -> m.get("field")).toList());
        assertNull(c.get("stack"), "a combo is not stacked");
        assertEquals("percent", data(SutraViews.panel(visual("column", Map.of("axis", List.of("trade.DESK"), "values", List.of("MTM")), Map.of("percent", true)), pts, List.of(), null)).get("stack"));
    }

    @Test
    void aDrilledHierarchyChartIsDrawnOverTheLevelItWasDrilledTo() {
        Report.Visual v = new Report.Visual("v1", "bar", "P&L", null, Map.of("axis", List.of("trade.DESK"), "values", List.of("MTM")), List.of(), null, null, "Desk and book", null, Map.of(), null, null, null, true, null, null, null, null, null);
        Map<String, Object> drilled = answer(List.of("trade.BOOK", "MTM"), List.of(List.of("spot", 5), List.of("fwd", 7)));
        SutraViews.Painted p = SutraViews.panel(v, drilled, List.of(), null);
        assertEquals("sutra", SutraViews.paintedBy(v, p), "a bar drilled to the next level is painted, never left without a panel");
        assertEquals("bar", data(p).get("type"));
    }

    @SuppressWarnings("unchecked")
    @Test
    void aChartThePageLinksCarriesInteractAndTheOthersDoNot() {
        Map<String, Object> pts = answer(List.of("trade.DESK", "MTM"), List.of(List.of("FX", 5), List.of("Rates", 7)));
        Map<String, Object> bar = panel(SutraViews.panel(visual("column", Map.of("axis", List.of("trade.DESK"), "values", List.of("MTM")), Map.of()), pts, List.of(), null));
        assertEquals(Map.of("as", "filter", "brush", "pick", "by", List.of("trade_DESK")), bar.get("interact"));
        Map<String, Object> line = panel(SutraViews.panel(visual("line", Map.of("axis", List.of("trade.DESK"), "values", List.of("MTM")), Map.of()), pts, List.of(), null));
        assertEquals("x", ((Map<String, Object>) line.get("interact")).get("brush"));
        Map<String, Object> pairs = answer(List.of("trade.MTM", "trade.VAR"), List.of(List.of(1, 5), List.of(2, 7)));
        Map<String, Object> sc = panel(SutraViews.panel(visual("scatter", Map.of("x", List.of("trade.MTM"), "y", List.of("trade.VAR")), Map.of()), pairs, List.of(), null));
        assertEquals("x", ((Map<String, Object>) sc.get("interact")).get("brush"), "a scatter is dragged by its x, as the old page did");
        assertNull(panel(SutraViews.panel(visual("card", Map.of("values", List.of("MTM")), Map.of()), pts, List.of(), null)).get("interact"));
    }

    @Test
    void aChartWithAShapeThePanelCannotCarryHasNoPanel() {
        Map<String, Object> pts = answer(List.of("trade.DESK", "MTM"), List.of(List.of("FX", 5)));
        for (Map<String, Object> format : List.of(Map.<String, Object>of("labelDensity", 5), Map.<String, Object>of("seriesColours", Map.of("MTM", "#123456")), Map.<String, Object>of("legend", "top"))) {
            Report.Visual v = visual("line", Map.of("axis", List.of("trade.DESK"), "values", List.of("MTM")), format);
            assertNotNull(SutraViews.panel(v, pts, List.of(), null), format.toString());       // the looks are words of the panel now (Rachana 1.8, SPEC 2.16.7)
        }
        Report.Visual twoAxes = visual("column", Map.of("axis", List.of("trade.DESK", "trade.BOOK"), "values", List.of("MTM")), Map.of());
        assertNull(SutraViews.panel(twoAxes, answer(List.of("trade.DESK", "trade.BOOK", "MTM"), List.of(List.of("FX", "a", 5))), List.of(), null));
        assertThrows(IllegalStateException.class, () -> SutraViews.paintedBy(twoAxes, null), "a chart type is no more on the old painter: an error in words, never a quiet fall-back");
        assertEquals("old:SLICER", SutraViews.paintedBy(visual("slicer", Map.of(), Map.of()), null));
        assertNull(SutraViews.panel(visual("combo", Map.of("axis", List.of("trade.DESK"), "values", List.of("MTM")), Map.of()), pts, List.of(), null), "a combo without a secondary figure has no panel");
    }

    @SuppressWarnings("unchecked")
    @Test
    void theHighlightedPartAndTheSelectionAreWrittenIntoTheRowsTheChartAsksFor() {
        Map<String, Object> pts = new java.util.LinkedHashMap<>(answer(List.of("trade.DESK", "MTM"), List.of(List.of("FX", 5), List.of("Rates", 7))));
        pts.put("highlight", answer(List.of("trade.DESK", "MTM"), List.of(List.of("Rates", 2))));
        Report.Visual v = visual("column", Map.of("axis", List.of("trade.DESK"), "values", List.of("MTM")), Map.of());
        SutraViews.Painted p = SutraViews.panel(v, null, Map.of(), pts, List.of("FX"), null);
        Map<String, Object> d = data(p);
        assertEquals("highlight", d.get("highlight"));
        assertEquals("selected", d.get("selected"));
        List<List<Object>> values = (List<List<Object>>) ((Map<String, Object>) ((Map<String, Object>) p.view().get("datasets")).values().iterator().next()).get("values");
        assertEquals(List.of(List.of("FX", 5, 0, true), List.of("Rates", 7, 2, false)).toString().replaceAll("\\s", ""), values.toString().replaceAll("\\s", ""));
    }

    @SuppressWarnings("unchecked")
    @Test
    void theMarksSelectedOnABarDimTheOthersWhateverRouteAnswersIt() {
        ReportState state = new ReportState(Map.of(), List.of(new ReportState.Selection("v1", "trade.CURRENCY", List.of("EUR"), false), new ReportState.Selection("v2", "trade.CURRENCY", List.of("USD"), false)),
                List.of(), List.of(), null, null, null, null, null);
        assertEquals(List.of("EUR"), BiReportService.selectedOf(state, "v1"), "the selection of this visual's own marks, not another visual's");
        assertEquals(List.of(), BiReportService.selectedOf(ReportState.NONE, "v1"));
        Report.Visual v = visual("bar", Map.of("axis", List.of("trade.CURRENCY"), "values", List.of("MTM")), Map.of());
        Map<String, Object> ccy = answer(List.of("trade.CURRENCY", "MTM"), List.of(List.of("EUR", 5), List.of("USD", 7)));
        SutraViews.Painted p = SutraViews.panel(v, ccy, BiReportService.selectedOf(state, "v1"), null);
        assertEquals("selected", data(p).get("selected"));
        List<List<Object>> values = (List<List<Object>>) ((Map<String, Object>) ((Map<String, Object>) p.view().get("datasets")).values().iterator().next()).get("values");
        assertEquals(List.of(List.of("EUR", 5, true), List.of("USD", 7, false)).toString().replaceAll("\\s", ""), values.toString().replaceAll("\\s", ""));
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
    void aMatrixHeaderNamesItsFieldsByTheirLabelNotTheColumnsFieldName() {
        Report.Visual v = visual("matrix", Map.of("rows", List.of("trade.BOOK"), "columns", List.of("trade.CCY"), "values", List.of("MTM")), Map.of());
        SutraViews.Painted p = SutraViews.panel(v, MATRIX, List.of(), null);
        assertNotNull(p);
        assertEquals("CCY", p.fields().get("trade.CCY"));
        assertEquals("BOOK", p.fields().get("trade.BOOK"));
        Map<String, Object> data = (Map<String, Object>) panel(p).get("data");
        assertEquals("CCY", data.get("across"));
    }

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

    @SuppressWarnings("unchecked")
    @Test
    void aMatrixCarriesTheFiguresOwnBarsTonesAndIconsAndALoneColourScale() {
        Map<String, List<String>> wells = Map.of("rows", List.of("trade.BOOK"), "columns", List.of("trade.CCY"), "values", List.of("MTM"));
        Map<String, Object> format = Map.of("dataBars", List.of("MTM"), "conditional", List.of(Map.of("measure", "MTM", "op", "lt", "value", 0, "colour", "#b3261e")), "rules", List.of(
                Map.of("type", "gradient", "apply", "MTM", "min", "#ffffff", "max", "#ff0000"), Map.of("type", "icons", "apply", "MTM", "icons", "arrows", "thresholds", List.of(0, 10))));
        Report.Visual v = visual("matrix", wells, format);
        SutraViews.Painted p = SutraViews.panel(v, MATRIX, List.of(), null);
        assertNotNull(p);
        String text = String.valueOf(p.view());
        assertTrue(text.contains("bar") && text.contains("level") && text.contains("icon"), "the cells of a figure carry its bar, its level and its icon: " + text);
        Report.Visual several = visual("matrix", Map.of("rows", List.of("trade.BOOK"), "columns", List.of("trade.CCY"), "values", List.of("MTM", "DV01")),
                Map.of("rules", List.of(Map.of("type", "gradient", "apply", "MTM", "min", "#ffffff", "max", "#ff0000"))));
        SutraViews.Painted both = SutraViews.panel(several, MATRIX, List.of(), null);
        assertNotNull(both);
        List<?> figures = (List<?>) data(both).get("measures");
        assertEquals(2, figures.size());
        assertTrue(String.valueOf(both.view()).contains("level"), "the scaled figure carries its level: " + both.view());
    }

    @Test
    void aSteppedMatrixKeepsAGroupsFiguresOnItsOwnLine() {
        Report.Visual v = visual("matrix", Map.of("rows", List.of("trade.BOOK"), "columns", List.of("trade.CCY"), "values", List.of("MTM", "DV01")), Map.of("subtotals", true, "stepped", true));
        Map<String, Object> d = data(SutraViews.panel(v, MATRIX, List.of(), null));
        assertFalse(d.containsKey("subtotalsAt"), "stepped: the figures stay on the group's own line, as the old page did");
        assertEquals(Boolean.TRUE, d.get("stepped"));
    }

    @Test
    void aCardsToneRuleReadsTheFigureOfTheFirstRow() {
        Map<String, Object> card = data(SutraViews.panel(visual("card", Map.of("values", List.of("MTM")),
                Map.of("conditional", List.of(Map.of("measure", "MTM", "op", "gt", "value", 0, "colour", "#2e7d32")))), DESKS, List.of(), null));
        String tone = String.valueOf(card);
        assertTrue(tone.contains("tone=ok") && tone.contains("path=$.rows[0].MTM"), "the rule is scoped to the first row's figure: " + tone);
    }

    @SuppressWarnings("unchecked")
    @Test
    void aTabularMatrixPutsAGroupsFiguresUnderItsRows() {
        Report.Visual v = visual("matrix", Map.of("rows", List.of("trade.BOOK"), "columns", List.of("trade.CCY"), "values", List.of("MTM", "DV01")), Map.of("subtotals", true, "stepped", false));
        assertEquals("bottom", String.valueOf(data(SutraViews.panel(v, MATRIX, List.of(), null)).get("subtotalsAt")));
    }

    @SuppressWarnings("unchecked")
    @Test
    void aCardTakesItsIconRuleAsTheIconBesideTheFigureAndItsToneRule() {
        Report.Visual v = visual("card", Map.of("values", List.of("MTM")), Map.of("conditional", List.of(Map.of("measure", "MTM", "op", "gt", "value", 1000, "colour", "#2e7d32")),
                "rules", List.of(Map.of("type", "icons", "apply", "MTM", "icons", "arrows", "thresholds", List.of(0, 1000)))));
        Map<String, Object> value = (Map<String, Object>) data(SutraViews.panel(v, DESKS, List.of(), null)).get("value");
        assertEquals("arrow-up", value.get("icon"));
        assertEquals("ok", value.get("tone"));
    }

    @SuppressWarnings("unchecked")
    @Test
    void aMatrixKeepsTheOldColumnOrderWhateverGroupComesFirst() {
        Map<String, Object> sparse = Map.of(
                "columns", List.of(Map.of("name", "trade.BOOK", "type", "string"), Map.of("name", "trade.CCY", "type", "string"), Map.of("name", "MTM", "type", "decimal")),
                "rows", List.of(List.of("A", "USD", 1), List.of("B", "EUR", 2), List.of("B", "USD", 3), java.util.Arrays.asList("C", "GBP", 4)),
                "meta", Map.of(), "totals", List.of());
        Report.Visual v = visual("matrix", Map.of("rows", List.of("trade.BOOK"), "columns", List.of("trade.CCY"), "values", List.of("MTM")), Map.of());
        Map<String, Object> data = (Map<String, Object>) panel(SutraViews.panel(v, sparse, List.of(), null)).get("data");
        assertEquals(List.of("EUR", "GBP", "USD"), data.get("columns"), "the old page's order: the columns by their text, not by which row comes first");
        List<Map<String, Object>> rows = (List<Map<String, Object>>) data.get("rows");
        assertEquals(List.of("A", "B", "C"), rows.stream().map(r -> r.get("label")).toList());
        List<Map<String, Object>> cells = (List<Map<String, Object>>) rows.get(0).get("cells");
        assertEquals(List.of("", "", "1"), cells.stream().map(c -> String.valueOf(c.getOrDefault("text", ""))).toList(), "A has no EUR and no GBP: empty cells");
    }

    @SuppressWarnings("unchecked")
    @Test
    void aNullColumnValueOfATotalsLevelIsTheSameGroupAsInTheRows() {
        Map<String, Object> answer = Map.of(
                "columns", List.of(Map.of("name", "trade.BOOK", "type", "string"), Map.of("name", "trade.CCY", "type", "string"), Map.of("name", "MTM", "type", "decimal")),
                "rows", List.of(java.util.Arrays.asList("A", "USD", 1), java.util.Arrays.asList("A", null, 5)),
                "meta", Map.of(),
                "totals", List.of(Map.of("by", List.of("trade.CCY"), "columns", List.of("trade.CCY", "MTM"), "rows", List.of(List.of("USD", 1), java.util.Arrays.asList(null, 5))),
                        Map.of("by", List.of(), "columns", List.of("MTM"), "rows", List.of(List.of(6)))));
        Report.Visual v = visual("matrix", Map.of("rows", List.of("trade.BOOK"), "columns", List.of("trade.CCY"), "values", List.of("MTM")), Map.of("subtotals", true));
        Map<String, Object> data = (Map<String, Object>) panel(SutraViews.panel(v, answer, List.of(), null)).get("data");
        assertEquals(List.of("USD", "–"), data.get("columns"));
        List<Map<String, Object>> foot = (List<Map<String, Object>>) data.get("totals");
        assertEquals(List.of("1", "5", "6"), foot.stream().map(c -> String.valueOf(c.get("text"))).toList(), "the null column's total sits under its own column");
    }

    @SuppressWarnings("unchecked")
    @Test
    void aTextVisualIsAMarkdownPanelWrittenIntoThePageAnswerNotAsked() {
        Report.Visual text = new Report.Visual("note", "text", "About", null, Map.of(), List.of(), null, null, null, null, Map.of(), "Figures are **illustrative**.", null, null, true, null, null, null, null, null);
        Map<String, Object> view = SutraViews.textView(text).view();
        List<Map<String, Object>> panels = (List<Map<String, Object>>) view.get("panels");
        assertEquals(1, panels.size());
        assertEquals("markdown", panels.get(0).get("kind"));
        assertEquals("Figures are **illustrative**.", ((Map<String, Object>) panels.get(0).get("data")).get("text"));
        assertTrue(SutraViews.REPORT_KINDS.contains("text"), "the Sutra painter draws a text; it is no longer on the old painter's list");
        assertTrue(OldPainter.of("text").isEmpty());
    }

    // ---- i11a painter-f: the Perspective visuals are the explorer, the host visuals are host panels ---------------------------------------------------------------------

    private static final Map<String, Object> TRADES = answer(List.of("DESK", "CCY", "MTM"), List.of(List.of("FX", "USD", 10), List.of("FX", "EUR", 20), List.of("Rates", "USD", -5)));

    @SuppressWarnings("unchecked")
    @Test
    void aPerspectiveGridIsAGridWithTheExplorersPivotOverEveryColumnOfTheAnswer() {
        Report.Visual v = visual("perspective-grid", Map.of("columns", List.of("trade.DESK", "trade.CCY", "trade.MTM")), Map.of());
        SutraViews.Painted p = SutraViews.panel(v, TRADES, List.of(), null);
        assertNotNull(p);
        assertEquals("sutra", SutraViews.paintedBy(v, p));
        assertEquals("grid", panel(p).get("kind"));
        Map<String, Object> d = data(p);
        assertEquals(List.of("DESK", "CCY", "MTM"), ((List<Map<String, Object>>) d.get("columns")).stream().map(c -> c.get("field")).toList(), "every column of the answer");
        assertNotNull(d.get("pivot"), "the explorer: the grid offers the reader's regrouping");
        assertTrue(OldPainter.of("perspective-grid").isEmpty());
    }

    @SuppressWarnings("unchecked")
    @Test
    void aPerspectivePivotAndChartNameTheirRowsColumnsValuesAndTheChartTheExplorerOpensWith() {
        Report.Visual pivot = visual("perspective-pivot", Map.of("rows", List.of("trade.DESK"), "columns", List.of("CCY"), "values", List.of("trade.MTM")), Map.of());
        Map<String, Object> pv = (Map<String, Object>) data(SutraViews.panel(pivot, TRADES, List.of(), null)).get("pivot");
        assertEquals(List.of("DESK"), pv.get("rows"), "a well entry names the answer's column after its table");
        assertEquals(List.of("CCY"), pv.get("columns"));
        assertEquals("MTM", ((List<Map<String, Object>>) pv.get("values")).get(0).get("field"));
        Report.Visual chart = visual("perspective-chart", Map.of("rows", List.of("DESK"), "values", List.of("MTM")), Map.of("plugin", "Y Line"));
        Map<String, Object> cp = (Map<String, Object>) data(SutraViews.panel(chart, TRADES, List.of(), null)).get("pivot");
        assertEquals("line", cp.get("chart"));
        Report.Visual heat = visual("perspective-chart", Map.of("rows", List.of("DESK")), Map.of("plugin", "Heatmap"));
        assertEquals("heatmap", ((Map<String, Object>) data(SutraViews.panel(heat, TRADES, List.of(), null)).get("pivot")).get("chart"));
    }

    @SuppressWarnings("unchecked")
    @Test
    void theHostVisualsAreHostPanelsOfTheModulesHostKindsAndAButtonIsAMarkdownWithOneAction() {
        Report.Visual image = new Report.Visual("logo", "image", "Logo", null, Map.of(), List.of(), null, null, null, null, Map.of(), null, "/static/img/x.png", "The logo", true, null, null, null, null, null);
        SutraViews.Painted pi = SutraViews.hostView(image);
        assertEquals("host", panel(pi).get("kind"));
        assertEquals("rupaka.image", data(pi).get("kind"));
        assertEquals("/static/img/x.png", ((Map<String, Object>) data(pi).get("options")).get("src"));
        Report.Visual tile = new Report.Visual("t1", "tile", "MTM", null, Map.of(), List.of(), null, null, null, null, Map.of(), null, null, null, true, null, null, null,
                new Report.TileRef("desk", "main", "mtm"), Map.of("warn", 1));
        Map<String, Object> opts = (Map<String, Object>) data(SutraViews.hostView(tile)).get("options");
        assertEquals("desk", opts.get("report"));
        assertEquals("mtm", opts.get("visual"));
        for (String type : List.of("python", "entity-view")) {
            assertEquals("rupaka." + type, data(SutraViews.hostView(visual(type, Map.of(), Map.of()))).get("kind"));
        }
        Report.Visual button = new Report.Visual("go", "button", "", null, Map.of(), List.of(), null, null, null, null, Map.of(), "Open the desk", null, null, true, Map.of("navigate", "desk"), null, null, null, null);
        SutraViews.Painted pb = SutraViews.hostView(button);
        assertEquals("markdown", panel(pb).get("kind"));
        assertEquals("Open the desk", data(pb).get("text"));
        assertTrue(String.valueOf(panel(pb)).contains("rupaka.goto-page") && String.valueOf(panel(pb)).contains("desk"), "the action the page runs: " + panel(pb));
        for (String type : List.of("python", "vega-lite", "entity-view", "tile", "image", "button")) {
            assertTrue(OldPainter.of(type).isEmpty(), type + " left the old painter");
        }
        assertEquals("sutra", SutraViews.paintedBy(visual("python", Map.of(), Map.of()), null), "a host visual that asks no question names the Sutra painter");
    }

    // ---- i11a painter-keys: a figure's own format (K8) and the decomposition tree as a host panel ------------------------------------------------------------------------

    @SuppressWarnings("unchecked")
    @Test
    void aChartWhoseFiguresDifferInFormatWritesEachFiguresOwnFormat() {
        com.ash.drishtiplatform.framework.server.model.dataset.Dataset.Measure mtm = new com.ash.drishtiplatform.framework.server.model.dataset.Dataset.Measure("MTM", "sum(x)", "signed0", null, null, List.of(), List.of());
        com.ash.drishtiplatform.framework.server.model.dataset.Dataset.Measure pct = new com.ash.drishtiplatform.framework.server.model.dataset.Dataset.Measure("MARGIN", "avg(m)", "pct2", null, null, List.of(), List.of());
        com.ash.drishtiplatform.framework.server.model.dataset.Dataset ds = new com.ash.drishtiplatform.framework.server.model.dataset.Dataset("d", 1, "d", null, false, "duckdb", Map.of(), List.of(),
                Map.of("MTM", mtm, "MARGIN", pct), Map.of(), null, List.of(), null, null, null, List.of(), null);
        Map<String, Object> two = answer(List.of("trade.DESK", "MTM", "MARGIN"), List.of(List.of("FX", 10, 0.25), List.of("Rates", 20, 0.5)));
        Report.Visual v = visual("column", Map.of("axis", List.of("trade.DESK"), "values", List.of("MTM", "MARGIN")), Map.of());
        SutraViews.Painted p = SutraViews.panel(v, two, List.of(), ds);
        assertNotNull(p, "the panel carries a figure's own format (language 1.8)");
        List<Map<String, Object>> y = (List<Map<String, Object>>) data(p).get("y");
        assertEquals("signed0", y.get(0).get("fmt"));
        assertEquals("pct2", y.get(1).get("fmt"), "the second figure's own format, not the panel's");
        Report.Visual combo = visual("combo", Map.of("axis", List.of("trade.DESK"), "values", List.of("MTM"), "secondary", List.of("MARGIN")), Map.of());
        Map<String, Object> cd = data(SutraViews.panel(combo, two, List.of(), ds));
        assertEquals("combo", cd.get("type"), "a combo of two formats is a panel (Rachana 1.9, K8b)");
        assertEquals("pct2", ((List<Map<String, Object>>) cd.get("secondary")).get(0).get("fmt"), "the secondary figure's own format");
        assertTrue(ChartWords.ownFormats(cd));
        assertFalse(SutraViews.figuresDifferInFormat(PanelWords.Source.of(combo), two, ds));
        assertFalse(SutraViews.figuresDifferInFormat(PanelWords.Source.of(v), two, ds));
    }

    @Test
    void aTextOfSizeHeadingIsAHeading() {
        Report.Visual text = new Report.Visual("t", "text", null, null, Map.of(), List.of(), null, null, null, null, Map.of("size", "heading"), "A text visual", null, null, true, null, null);
        assertEquals("### A text visual", data(SutraViews.textView(text)).get("text"));
    }

    @SuppressWarnings("unchecked")
    @Test
    void aComboOfAmountAndSignedFiguresIsAPanel() {
        com.ash.drishtiplatform.framework.server.model.dataset.Dataset.Measure n = new com.ash.drishtiplatform.framework.server.model.dataset.Dataset.Measure("Notional", "sum(x)", "amount0", null, null, List.of(), List.of());
        com.ash.drishtiplatform.framework.server.model.dataset.Dataset.Measure m = new com.ash.drishtiplatform.framework.server.model.dataset.Dataset.Measure("MTM", "sum(m)", "signed0", null, null, List.of(), List.of());
        com.ash.drishtiplatform.framework.server.model.dataset.Dataset ds = new com.ash.drishtiplatform.framework.server.model.dataset.Dataset("d", 1, "d", null, false, "duckdb", Map.of(), List.of(),
                Map.of("Notional", n, "MTM", m), Map.of(), null, List.of(), null, null, null, List.of(), null);
        Map<String, Object> two = answer(List.of("trade.DESK", "Notional", "MTM"), List.of(List.of("FX", 10, 5), List.of("Rates", 20, -5)));
        Report.Visual combo = visual("combo", Map.of("axis", List.of("trade.DESK"), "values", List.of("Notional"), "secondary", List.of("MTM")), Map.of());
        assertNotNull(SutraViews.panel(combo, two, List.of(), ds));
    }

    @SuppressWarnings("unchecked")
    @Test
    void aDecompositionTreeIsAHostPanelOfItsKind() {
        Report.Visual tree = new Report.Visual("d1", "decomposition", "Where it comes from", null, Map.of(), List.of(), null, null, null, null,
                Map.of("source", "trades", "measure", "MTM", "splits", List.of("DESK", "CCY")), null, null, null, true, null, null, null, null, null);
        SutraViews.Painted p = SutraViews.hostView(tree);
        assertEquals("host", panel(p).get("kind"));
        assertEquals("rupaka.decomposition", data(p).get("kind"));
        Map<String, Object> o = (Map<String, Object>) data(p).get("options");
        assertEquals("trades", o.get("pivot-source"));
        assertEquals("MTM", o.get("measure"));
        assertEquals("[\"DESK\",\"CCY\"]", o.get("splits"));
        assertEquals("sutra", SutraViews.paintedBy(tree, null), "a decomposition asks no question: the report's answer carries its view");
        assertTrue(OldPainter.of("decomposition").isEmpty());
    }

    @SuppressWarnings("unchecked")
    @Test
    void aMapIsAMapPanelWhoseShadeTheHostFillsFromTheAnswersRows() {
        Map<String, Object> places = answer(List.of("trade.COUNTRY", "MTM"), List.of(List.of("Australia", 10), List.of("au-nsw", 5), List.of("DE", 3), List.of("Atlantis", 1), List.of("Narnia", 2)));
        Report.Visual v = visual("map", Map.of("location", List.of("trade.COUNTRY"), "values", List.of("MTM")), Map.of());
        SutraViews.Painted p = SutraViews.panel(v, places, List.of(), null);
        assertNotNull(p);
        assertEquals("map", panel(p).get("kind"));
        assertEquals("sutra", SutraViews.paintedBy(v, p));
        Map<String, Object> d = data(p);
        assertEquals(Boolean.TRUE, d.get("drill"), "the old page drilled unless the format said drill: false");
        Map<String, Object> shade = (Map<String, Object>) d.get("shade");
        List<Map<String, Object>> items = (List<Map<String, Object>>) shade.get("items");
        assertEquals(List.of("AUS", "DEU", "AU-NSW"), items.stream().map(i -> i.get("code")).toList(), "the countries, then the regions of a map that drills (drawn only when it is zoomed to their country)");
        assertEquals(15.0, ((Number) items.get(0).get("value")).doubleValue());
        assertEquals("15", items.get(0).get("text"));
        assertEquals(5.0, ((Number) items.get(2).get("value")).doubleValue(), "a region's own sum, added up by the server");
        assertEquals(Map.of("as", "filter", "by", List.of("trade_COUNTRY")), panel(p).get("interact"), "a click on a place filters by the location (the painter's point event)");
        assertEquals(Map.of("AUS", "Australia", "DEU", "DE"), p.places(), "the raw value of the first non-regional row of each country; Australia's regional row (au-nsw) is not it");
        assertNull(data(SutraViews.panel(visual("map", Map.of("location", List.of("trade.COUNTRY"), "values", List.of("MTM")), Map.of("drill", false)), places, List.of(), null)).get("drill"));
        assertEquals(List.of("AUS", "DEU"), ((List<Map<String, Object>>) ((Map<String, Object>) data(SutraViews.panel(visual("map", Map.of("location", List.of("trade.COUNTRY"), "values", List.of("MTM")), Map.of("drill", false)), places, List.of(), null)).get("shade")).get("items")).stream().map(i -> i.get("code")).toList(), "no drill, no region items");
        assertTrue(String.valueOf(shade.get("note")).contains("2 places are not on the map: Atlantis, Narnia"), String.valueOf(shade.get("note")));
        Map<String, Object> opened = data(SutraViews.panel(visual("map", Map.of("location", List.of("trade.COUNTRY"), "values", List.of("MTM")), Map.of("level", "Australia")), places, List.of(), null));
        assertEquals("region", opened.get("mode"));
        assertEquals("AUS", opened.get("region"));
        assertEquals(List.of("AU-NSW"), ((List<Map<String, Object>>) ((Map<String, Object>) opened.get("shade")).get("items")).stream().map(i -> i.get("code")).toList());
    }

    @SuppressWarnings("unchecked")
    @Test
    void aMapOfLatitudesAndLongitudesIsItsPoints() {
        Map<String, Object> pts = answer(List.of("s.NAME", "s.LAT", "s.LON", "MTM"), List.of(List.of("Depot", 51.5, -0.1, -7), List.of("Gap", "x", 2, 1)));
        Report.Visual v = visual("map", Map.of("latitude", List.of("s.LAT"), "longitude", List.of("s.LON"), "details", List.of("s.NAME"), "values", List.of("MTM")), Map.of());
        List<Map<String, Object>> points = (List<Map<String, Object>>) data(SutraViews.panel(v, pts, List.of(), null)).get("points");
        assertEquals(1, points.size());
        assertEquals("Depot", points.get(0).get("label"));
        assertEquals(7.0, ((Number) points.get(0).get("value")).doubleValue());
    }

    @SuppressWarnings("unchecked")
    @Test
    void aBoxIsABoxChartOverTheServersFiveFigures() {
        Map<String, Object> boxes = answer(List.of("trade.DESK", "min", "q1", "median", "q3", "max", "count", "outliers"), List.of(List.of("FX", 1, 2, 3, 4, 5, 12, "-9, 40")));
        Report.Visual v = visual("box", Map.of("axis", List.of("trade.DESK"), "values", List.of("MTM")), Map.of());
        SutraViews.Painted p = SutraViews.panel(v, boxes, List.of(), null);
        assertNotNull(p);
        assertEquals("chart", panel(p).get("kind"));
        Map<String, Object> d = data(p);
        assertEquals("box", d.get("type"));
        assertEquals("outliers", d.get("outliers"));
        assertEquals("count", d.get("count"));
        assertEquals("sutra", SutraViews.paintedBy(v, p));
    }
}
