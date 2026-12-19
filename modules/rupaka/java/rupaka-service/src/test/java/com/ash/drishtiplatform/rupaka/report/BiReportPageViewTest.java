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
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

/** A9b: one page of a report as ONE ViewModel ({@link PageViews}): every panel of the page, one dataset map, the slicers as the controls row, the state applied. */
class BiReportPageViewTest {

    private static final ObjectMapper JSON = new ObjectMapper();

    private static final String YAML = """
            report: r
            model: trading-risk
            pages:
              - id: overview
                title: Overview
                visuals:
                  - { id: ccy, type: slicer, title: Currency, at: { x: 0, y: 0, w: 3, h: 4 }, wells: { field: [trade.CCY] }, format: { syncGroup: money } }
                  - { id: when, type: slicer, at: { x: 3, y: 0, w: 3, h: 1 }, wells: { field: [trade.TRADE_DATE] }, format: { mode: relative-date, default: last-30-days } }
                  - { id: size, type: slicer, at: { x: 6, y: 0, w: 3, h: 1 }, wells: { field: [trade.QTY] }, format: { mode: range, scope: report } }
                  - { id: desks, type: bar, title: By desk, at: { x: 0, y: 4, w: 6, h: 4 }, wells: { axis: [trade.DESK], values: [MTM] } }
                  - { id: note, type: text, text: Read me, at: { x: 6, y: 4, w: 6, h: 2 } }
              - id: detail
                title: Detail
                visuals:
                  - { id: ccy2, type: slicer, at: { x: 0, y: 0, w: 3, h: 4 }, wells: { field: [trade.CCY] }, format: { syncGroup: money } }
                  - { id: rows, type: table, at: { x: 3, y: 0, w: 9, h: 6 }, wells: { columns: [trade.DESK, MTM] } }
            """;

    private static Report report() {
        ReportParser.Result r = ReportParser.parse(YAML);
        assertTrue(r.problems().stream().noneMatch(ReportParser.Problem::error), String.valueOf(r.problems()));
        return r.report();
    }

    private static Map<String, Object> answer(List<String> names, List<List<Object>> rows) {
        Map<String, Object> a = new LinkedHashMap<>();
        a.put("columns", names.stream().map(n -> (Object) Map.of("name", n, "type", "string")).toList());
        a.put("rows", rows);
        a.put("meta", Map.of());
        return a;
    }

    /** What the one answer builder answers for a visual that the painter draws: its rows plus the view {@link SutraViews} wrote. */
    private static Map<String, Object> drawn(Report.Visual v, Map<String, Object> answer) {
        Map<String, Object> out = new LinkedHashMap<>(answer);
        SutraViews.Painted p = SutraViews.panel(v, answer, List.of(), null);
        out.put("view", p.view());
        out.put("viewFields", p.fields());
        out.put("paintedBy", SutraViews.paintedBy(v, p));
        out.put("mq", Map.of("model", "trading-risk"));
        return out;
    }

    private static final java.util.function.Function<String, String> TYPES = f -> switch (f) {
        case "trade.QTY" -> "integer";
        case "trade.TRADE_DATE" -> "date";
        default -> "string";
    };

    private static PageViews.Ids ids(Report r) {
        return PageViews.ids(r, (page, slicer) -> page + "_" + slicer);       // what the migrated Sutra calls them
    }

    private static List<PageViews.Asked> asked(Report r, String failing) {
        Report.Page page = r.page("overview");
        List<PageViews.Asked> out = new ArrayList<>();
        for (Report.Visual v : page.visuals()) {
            switch (v.id()) {
                case "ccy" -> out.add(new PageViews.Asked(v, answer(List.of("trade.CCY"), List.of(List.of("EUR"), List.of("GBP"), List.of("USD"))), null));
                case "when" -> out.add(new PageViews.Asked(v, answer(List.of("trade.TRADE_DATE"), List.of()), null));
                case "size" -> out.add(new PageViews.Asked(v, answer(List.of("trade.QTY"), List.of(List.of(5L), List.of(100L), List.of(40L))), null));
                case "desks" -> out.add(failing != null && failing.equals(v.id()) ? new PageViews.Asked(v, null, "DRS-9035 the visual cannot be asked")
                        : new PageViews.Asked(v, drawn(v, answer(List.of("trade.DESK", "MTM"), List.of(List.of("FX", 12.5), List.of("Rates", -4.0)))), null));
                case "note" -> out.add(new PageViews.Asked(v, BiReportService.staticView(v), null));
                default -> throw new IllegalStateException(v.id());
            }
        }
        return out;
    }

    @SuppressWarnings("unchecked")
    private static List<Map<String, Object>> list(Object o) {
        return (List<Map<String, Object>>) o;
    }

    @SuppressWarnings("unchecked")
    private static Map<String, Object> map(Object o) {
        return (Map<String, Object>) o;
    }

    @Test
    void onePageIsOneViewModelWithEveryPanelTheirDatasetsAndTheSlicersAsItsControlsRow() throws Exception {
        Report r = report();
        Map<String, JsonNode> slicers = new LinkedHashMap<>();
        slicers.put("ccy", JSON.readTree("[\"USD\"]"));
        slicers.put("size", JSON.readTree("{\"from\": 10, \"to\": null}"));
        Map<String, Object> out = PageViews.page("r", r, r.page("overview"), asked(r, null), ids(r), slicers, TYPES);
        Map<String, Object> view = map(out.get("view"));
        assertEquals(List.of("desks", "note"), list(view.get("panels")).stream().map(p -> p.get("id")).toList(), "every visual of the page is a panel of the ONE view; a slicer is not");
        assertEquals("chart", list(view.get("panels")).get(0).get("kind"));
        assertEquals("markdown", list(view.get("panels")).get(1).get("kind"));
        assertTrue(map(view.get("datasets")).size() >= 1, "the bar's rows travel in the page's one dataset map");
        assertFalse(map(out.get("answers")).containsKey("ccy"), "a slicer's list is its control's options, not an answer of the page");
        assertFalse(map(map(out.get("answers")).get("desks")).containsKey("view"), "the view is the page's; the answer keeps the rest (model query, marks)");
        assertEquals(Map.of("model", "trading-risk"), map(map(out.get("answers")).get("desks")).get("mq"));
        assertTrue(map(out.get("errors")).isEmpty());

        List<Map<String, Object>> controls = list(view.get("controls"));
        assertEquals(List.of("overview_ccy", "overview_when", "overview_size"), controls.stream().map(c -> c.get("id")).toList(), "the Sutra's control ids");
        Map<String, Object> ccy = controls.get(0);
        assertEquals("multi-select", ccy.get("kind"));
        assertEquals("Currency", ccy.get("label"));
        assertEquals(List.of("EUR", "GBP", "USD"), list(ccy.get("options")).stream().map(o -> o.get("value")).toList());
        assertEquals(List.of("USD"), ccy.get("values"), "the choice the panels were asked under");
        assertEquals(List.of("desks", "note"), ccy.get("reads"));
        assertEquals("overview", ccy.get("page"), "a page-scoped slicer is a control of its page");
        Map<String, Object> when = controls.get(1);
        assertEquals("dropdown", when.get("kind"), "a relative-date slicer: a dropdown of the server's window names");
        assertEquals("last-30-days", when.get("value"), "no choice: the slicer's default");
        assertTrue(list(when.get("options")).stream().anyMatch(o -> "last-30-days".equals(o.get("value")) && "Last 30 days".equals(o.get("label"))));
        Map<String, Object> size = controls.get(2);
        assertEquals("number-range", size.get("kind"));
        assertEquals("10..", size.get("value"));
        assertEquals("5", size.get("min"));
        assertEquals("100", size.get("max"));
        assertNull(size.get("page"), "a report-scoped slicer reaches every page");

        Map<String, Object> layout = map(view.get("layout"));
        List<String> areas = (List<String>) layout.get("areas");
        assertEquals(8, areas.size(), "the rows the visuals span");
        assertEquals(". . . . . . . . . . . .", areas.get(0), "the slicers' places are not on the grid: they are the controls row");
        assertEquals("v0 v0 v0 v0 v0 v0 v1 v1 v1 v1 v1 v1", areas.get(4));
        assertEquals(Map.of("area", "v0"), map(layout.get("place")).get("desks"));
    }

    /** The page view's contract as a fixture (what the report page and the browser cases are written against): regenerated with {@code -Drupaka.pageview.fixture.write=true}, else compared. */
    @Test
    void theContractFixtureIsThePageViewOfTheSamplePage() throws Exception {
        Report r = report();
        Map<String, JsonNode> slicers = new LinkedHashMap<>();
        slicers.put("ccy", JSON.readTree("[\"USD\"]"));
        slicers.put("size", JSON.readTree("{\"from\": 10, \"to\": null}"));
        Map<String, Object> out = PageViews.page("r", r, r.page("overview"), asked(r, null), ids(r), slicers, TYPES);
        String text = JSON.writerWithDefaultPrettyPrinter().writeValueAsString(out) + "\n";
        java.nio.file.Path file = java.nio.file.Path.of("src/test/resources/page-view/overview.page-view.json");
        if (Boolean.getBoolean("rupaka.pageview.fixture.write")) {
            java.nio.file.Files.createDirectories(file.getParent());
            java.nio.file.Files.writeString(file, text);
        }
        assertEquals(JSON.readTree(java.nio.file.Files.readString(file)), JSON.readTree(text), "the page view's contract changed: regenerate the fixture and tell the page's builders");
    }

    /** A9b ruling 1: {@code panels: []} is the controls row only; a listed visual is the only one answered, and a control's reads name only the answered panels. */
    @Test
    void panelsAnswersOnlyTheListedVisualsAndReadsNameOnlyThem() throws Exception {
        Report r = report();
        Report.Page page = r.page("overview");
        assertNull(PageViews.panels(null, page), "no list: every visual is answered");
        assertNull(PageViews.panels(JSON.readTree("{\"a\":1}").get("panels"), page));
        java.util.Set<String> none = PageViews.panels(JSON.readTree("[]"), page);
        assertTrue(none.isEmpty());
        assertEquals(java.util.Set.of("desks"), PageViews.panels(JSON.readTree("[\"desks\"]"), page));
        assertThrows(com.ash.drishtiplatform.api.error.DrishtiException.class, () -> PageViews.panels(JSON.readTree("\"desks\""), page), "panels is a list");
        assertThrows(com.ash.drishtiplatform.api.error.DrishtiException.class, () -> PageViews.panels(JSON.readTree("[\"rows\"]"), page), "a visual of another page");
        assertThrows(com.ash.drishtiplatform.api.error.DrishtiException.class, () -> PageViews.panels(JSON.readTree("[1]"), page), "an id is text");

        List<PageViews.Asked> all = asked(r, null);
        List<PageViews.Asked> row = all.stream().filter(a -> PageViews.answered(a.visual(), none)).toList();
        assertEquals(List.of("ccy", "when", "size"), row.stream().map(a -> a.visual().id()).toList(), "the slicers are always answered: their lists are the controls' options");
        Map<String, Object> out = PageViews.page("r", r, page, row, ids(r), Map.of("ccy", JSON.readTree("[\"USD\"]")), TYPES);
        Map<String, Object> view = map(out.get("view"));
        assertTrue(list(view.get("panels")).isEmpty(), "panels: [] is the controls row only");
        assertTrue(map(out.get("answers")).isEmpty());
        assertNull(view.get("layout"), "no panel, no grid");
        List<Map<String, Object>> controls = list(view.get("controls"));
        assertEquals(List.of("overview_ccy", "overview_when", "overview_size"), controls.stream().map(c -> c.get("id")).toList());
        controls.forEach(c -> assertTrue(c.get("reads") == null || ((List<?>) c.get("reads")).isEmpty(), "a control reads only the panels answered: none"));
        assertEquals(List.of("USD"), controls.get(0).get("values"));
        assertEquals(List.of("EUR", "GBP", "USD"), list(controls.get(0).get("options")).stream().map(o -> o.get("value")).toList());
        assertEquals(Map.of("ccy", List.of("USD")), out.get("slicers"));

        java.util.Set<String> desks = PageViews.panels(JSON.readTree("[\"desks\"]"), page);
        Map<String, Object> one = PageViews.page("r", r, page, all.stream().filter(a -> PageViews.answered(a.visual(), desks)).toList(), ids(r), Map.of(), TYPES);
        assertEquals(List.of("desks"), list(map(one.get("view")).get("panels")).stream().map(p -> p.get("id")).toList());
        assertEquals(List.of("desks"), list(map(one.get("view")).get("controls")).get(0).get("reads"), "reads limited to the answered panels");
    }

    @Test
    void aVisualThatCannotBeAnsweredIsOnePanelInWordsNeverABlankPage() {
        Report r = report();
        Map<String, Object> out = PageViews.page("r", r, r.page("overview"), asked(r, "desks"), ids(r), Map.of(), TYPES);
        List<Map<String, Object>> panels = list(map(out.get("view")).get("panels"));
        assertEquals(List.of("desks", "note"), panels.stream().map(p -> p.get("id")).toList());
        assertEquals("DRS-9035 the visual cannot be asked", panels.get(0).get("error"));
        assertEquals("DRS-9035 the visual cannot be asked", map(out.get("errors")).get("desks"));
    }

    @Test
    void theReadersControlValuesBecomeTheSlicersStateTypedAsListedAndASyncGroupIsOneControl() throws Exception {
        Report r = report();
        PageViews.Ids ids = ids(r);
        assertEquals("overview_ccy", ids.control("ccy"));
        assertEquals("overview_ccy", ids.control("ccy2"), "the slicers of one sync group share one control id");
        assertEquals(List.of("ccy", "ccy2"), ids.slicersOf().get("overview_ccy"));

        Map<String, Map<String, Object>> answers = Map.of("size", answer(List.of("trade.QTY"), List.of(List.of(5L), List.of(100L))));
        Map<String, String> ctl = PageViews.controlValues(JSON.readTree("{\"ctl.overview_ccy\": \"EUR,USD\", \"overview_size\": \"5..50\", \"overview_when\": \"this-month\"}"));
        Map<String, JsonNode> s = PageViews.slicers(r, ids, ctl, JSON.readTree("{\"ccy\": [\"GBP\"], \"other\": [1]}"), answers, TYPES);
        assertEquals(JSON.readTree("[\"EUR\",\"USD\"]"), s.get("ccy"), "the control wins over the state given");
        assertEquals(JSON.readTree("[\"EUR\",\"USD\"]"), s.get("ccy2"), "one value reaches every page of the sync group");
        assertEquals(JSON.readTree("{\"from\": 5, \"to\": 50}"), s.get("size"), "a number range is numbers");
        assertEquals(JSON.readTree("{\"relative\": \"this-month\"}"), s.get("when"), "a window name: the server lowers it to days");
        assertEquals(JSON.readTree("[1]"), s.get("other"), "a choice no control sends stays as given");

        Map<String, JsonNode> cleared = PageViews.slicers(r, ids, Map.of("overview_ccy", ""), JSON.readTree("{\"ccy\": [\"GBP\"]}"), Map.of(), TYPES);
        assertFalse(cleared.containsKey("ccy"), "an empty value clears the choice");
    }

    @Test
    void eachVisualIsAskedUnderTheSharedStateTheSlicersAndItsOwnPart() throws Exception {
        ObjectNode common = (ObjectNode) JSON.readTree("{\"selections\": [{\"visual\": \"desks\", \"field\": \"trade.DESK\", \"values\": [\"FX\"]}], \"dates\": {\"from\": \"2026-10-01\"}}");
        JsonNode st = PageViews.stateFor(common, Map.of("ccy", JSON.readTree("[\"USD\"]")), JSON.readTree("{\"drill\": [\"FX\"], \"limit\": 5000, \"other\": 1}"));
        ReportState state = ReportState.of(st);
        assertEquals(List.of("ccy"), List.copyOf(state.slicers().keySet()));
        assertEquals(1, state.selections().size());
        assertEquals("2026-10-01", state.from());
        assertEquals(List.of("FX"), state.drill());
        assertEquals(5000, state.limit());
        assertFalse(st.has("other"), "only drill, rows and limit are a visual's own");
        assertFalse(common.has("slicers"), "the shared state is not changed");
    }
}
