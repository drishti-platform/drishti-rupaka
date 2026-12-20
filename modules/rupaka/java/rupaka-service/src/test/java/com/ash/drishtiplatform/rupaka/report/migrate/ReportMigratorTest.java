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

import com.ash.drishtiplatform.rupaka.report.migrate.Migration.Finding;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.dataformat.yaml.YAMLFactory;
import java.io.ByteArrayOutputStream;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** The migrator, rule by rule (C3 M1 to M9) and refusal by refusal (MIG-101 to MIG-106); every migrated text compiles with no problem under the analytic profile. */
@Tag("kernel")
class ReportMigratorTest {

    private static final ObjectMapper YAML = new ObjectMapper(new YAMLFactory());

    private static final String HEAD = """
            # A leading comment of the author.
            rachana: 2
            report: Sales_Report
            version: 3
            title: Sales
            description: What sells
            sample: true
            endorsement: promoted
            tags: [sample, sales]
            model: sales@2
            """;

    private static String bar(String id, int x, int y) {
        return "      - { id: " + id + ", type: bar, title: Revenue, at: { x: " + x + ", y: " + y + ", w: 6, h: 4 }, wells: { axis: [sales.region], values: [Revenue] } }\n";
    }

    private static String report(String extraTop, String pages) {
        return HEAD + extraTop + "pages:\n" + pages;
    }

    private static final String ONE_PAGE = "  - id: overview\n    title: Overview\n    visuals:\n" + bar("rev", 0, 0);

    private static Migration clean(String yaml) {
        Migration m = ReportMigrator.migrate(yaml);
        assertThat(m.refusals()).as("refusals").isEmpty();
        assertThat(SutraProbe.problems(m.yaml())).as(m.yaml()).isEmpty();
        return m;
    }

    @SuppressWarnings("unchecked")
    private static Map<String, Object> read(String yaml) throws Exception {
        return YAML.readValue(yaml, Map.class);
    }

    private static boolean has(List<Finding> fs, String code) {
        return fs.stream().anyMatch(f -> f.code().equals(code));
    }

    // ---- tests: a test of a visual names the panel the visual became --------------------------------------------------

    @Test
    void testsNameThePanelNotTheVisual() throws Exception {
        String tests = "tests:\n  - { name: Revenue, visual: rev, expect: 8 }\n  - { name: Total, measure: Revenue, expect: 8 }\n"
                + "  - { name: Gone, visual: nowhere, row: { sales.region: east }, filters: [{ field: sales.region, op: in, values: [east] }], date: \"2026-10-09\", expect: [1, 2], tolerance: '0.5%', role: reader }\n";
        Migration m = ReportMigrator.migrate(report(tests, ONE_PAGE));            // not clean(): the Sutra's own check names the panel 'nowhere' (RCH-2304), as it should
        assertThat(m.refusals()).isEmpty();
        List<?> out = (List<?>) read(m.yaml()).get("tests");
        assertThat(out).hasSize(3);
        @SuppressWarnings("unchecked") Map<String, Object> first = (Map<String, Object>) out.get(0);
        assertThat(first).doesNotContainKey("visual").containsEntry("panel", m.ids().panels().get("overview").get("rev")).containsEntry("name", "Revenue").containsEntry("expect", 8);
        assertThat(first.keySet()).containsExactly("name", "panel", "expect");                  // the author's order is kept
        @SuppressWarnings("unchecked") Map<String, Object> measure = (Map<String, Object>) out.get(1);
        assertThat(measure).containsEntry("measure", "Revenue").doesNotContainKey("panel");
        @SuppressWarnings("unchecked") Map<String, Object> gone = (Map<String, Object>) out.get(2);
        assertThat(gone).containsEntry("panel", "nowhere").containsKeys("row", "filters", "date", "tolerance", "role");   // an unknown visual keeps its id: the Sutra's check names it
    }

    // ---- M1 names ----------------------------------------------------------------------------------------------------

    @Test
    void m1NamesAreKebabAndPanelIdsAreQualifiedByPage() throws Exception {
        Migration m = clean(report("", ONE_PAGE + "  - id: Detail_Page\n    title: Detail\n    visuals:\n" + bar("rev", 0, 0)));
        Map<String, Object> s = read(m.yaml());
        assertThat(s.get("sutra")).isEqualTo("sales-report");
        assertThat(m.sutraName()).isEqualTo("sales-report");
        assertThat(m.item().get("name")).isEqualTo("Sales_Report");
        assertThat(has(m.notes(), "MIG-002")).isTrue();
        List<Map<String, Object>> pages = (List<Map<String, Object>>) s.get("pages");
        assertThat(pages).extracting(p -> p.get("id")).containsExactly("overview", "detail-page");
        assertThat(((List<Map<String, Object>>) pages.get(0).get("panels")).get(0).get("id")).isEqualTo("overview-rev");
        assertThat(((List<Map<String, Object>>) pages.get(1).get("panels")).get(0).get("id")).isEqualTo("detail-page-rev");
    }

    // ---- M2 keys -----------------------------------------------------------------------------------------------------

    @Test
    @SuppressWarnings("unchecked")
    void m2KeysAreRenamedOrMovedAndUnknownKeysAreDroppedWithANote() throws Exception {
        String pages = "  - id: p1\n    title: One\n    filters: [{ field: sales.year, op: eq, value: 2026 }]\n    drillthrough: { fields: [sales.region] }\n    visuals:\n"
                + "      - { id: a, type: column, title: A, at: { x: 0, y: 0, w: 6, h: 4 }, wells: { axis: [sales.region], values: [Revenue] }, sort: Revenue desc, limit: 5,\n"
                + "          filters: [{ field: sales.region, op: top, n: 3, by: Revenue }], hierarchy: geo, drillthrough: { page: p2, field: sales.region }, interacts: false,\n"
                + "          tooltip: tip, alt: Bars, bogus: 1 }\n"
                + "  - id: p2\n    title: Two\n    drillthrough: { fields: [sales.region] }\n    visuals:\n" + bar("b", 0, 0)
                + "  - id: tip\n    title: Tip\n    tooltip: true\n    visuals:\n" + bar("t", 0, 0);
        Migration m = clean(report("measures: { Margin: \"sum(sales.margin)\", Total: { expr: \"sum(sales.amount)\", format: money } }\nperspective: finance\nas-of: aligned\nselection: crossfilter\n"
                + "dates: { from: 2026-01-01, to: 2026-01-31 }\nfilters: [{ field: sales.country, op: in, values: [US, CA] }]\nlinks: [{ fields: [sales.region, targets.region] }]\nmystery: 1\n", pages));
        Map<String, Object> s = read(m.yaml());
        assertThat(s).containsKeys("measures", "perspective", "as-of", "selection", "dates", "filters", "links", "model");
        assertThat(((Map<String, Object>) s.get("dates")).get("from")).isEqualTo("2026-01-01");
        assertThat(s.get("links")).isEqualTo(List.of(List.of("sales.region", "targets.region")));
        List<Map<String, Object>> filters = (List<Map<String, Object>>) s.get("filters");
        assertThat(filters.get(0)).isEqualTo(Map.of("field", "sales.country", "op", "in", "values", List.of("US", "CA")));
        Map<String, Object> p1 = ((List<Map<String, Object>>) s.get("pages")).get(0);
        assertThat(p1.get("filters")).isEqualTo(List.of(Map.of("field", "sales.year", "op", "eq", "values", List.of(2026))));
        assertThat(p1.get("drill-target")).isEqualTo(List.of("sales.region"));
        Map<String, Object> panel = ((List<Map<String, Object>>) p1.get("panels")).get(0);
        assertThat(panel.get("kind")).isEqualTo("chart");
        assertThat(panel.get("type")).isEqualTo("bar");
        assertThat(panel.get("sort")).isEqualTo(Map.of("by", "Revenue", "desc", true));
        assertThat(panel.get("limit")).isEqualTo(5);
        assertThat(panel.get("drill-to")).isEqualTo(Map.of("page", "p2", "field", "sales.region"));
        assertThat(panel.get("tooltip")).isEqualTo("tip");
        assertThat(panel.get("interact")).isEqualTo("none");                       // GL1: interacts: false is interact: none
        assertThat(panel).doesNotContainKey("interacts");
        assertThat(s.get("selection")).isEqualTo("crossfilter");                  // a word the report wrote is kept
        assertThat(panel.get("hierarchy")).isEqualTo("geo");
        assertThat(((List<Map<String, Object>>) panel.get("filters")).get(0)).isEqualTo(Map.of("field", "sales.region", "op", "top", "n", 3, "by", "Revenue", "dir", "desc"));
        assertThat(m.notes()).extracting(Finding::code).contains("MIG-001");
        assertThat(m.notes().stream().filter(f -> f.code().equals("MIG-001")).map(Finding::path)).contains("mystery", "pages[0].visuals[0].bogus");
            }

    // ---- M3 order ----------------------------------------------------------------------------------------------------

    @Test
    @SuppressWarnings("unchecked")
    void m3Decision5PanelsAreWrittenInTheFilesOrder() throws Exception {
        Migration m = clean(report("", "  - id: p\n    title: P\n    visuals:\n" + bar("late", 6, 4) + bar("right", 6, 0) + bar("left", 0, 0)));
        List<Map<String, Object>> panels = (List<Map<String, Object>>) ((List<Map<String, Object>>) read(m.yaml()).get("pages")).get(0).get("panels");
        assertThat(panels).extracting(p -> p.get("id")).containsExactly("p-late", "p-right", "p-left");
        assertThat(panels.get(0).get("at")).isEqualTo(Map.of("x", 6, "y", 4, "w", 6, "h", 4));
        assertThat(m.notes()).extracting(Finding::code).doesNotContain("MIG-003");
    }

    // ---- M4 formats --------------------------------------------------------------------------------------------------

    @Test
    @SuppressWarnings("unchecked")
    void m4FormatsAreCarriedAsWritten() throws Exception {
        String pages = "  - id: p\n    title: P\n    visuals:\n      - { id: t, type: table, title: T, at: { x: 0, y: 0, w: 12, h: 4 }, wells: { columns: [sales.region, Revenue] },\n"
                + "          format: { conditional: [{ measure: Revenue, op: lt, value: 0, colour: \"#b3261e\" }], numberFormat: signed0, bogusKey: yes } }\n";
        Map<String, Object> panel = ((List<Map<String, Object>>) ((List<Map<String, Object>>) read(clean(report("", pages)).yaml()).get("pages")).get(0).get("panels")).get(0);
        Map<String, Object> format = (Map<String, Object>) panel.get("format");
        assertThat(format.keySet()).containsExactly("conditional", "numberFormat", "bogusKey");
        assertThat(format.get("numberFormat")).isEqualTo("signed0");
        assertThat(format.get("bogusKey")).isEqualTo(true);                                    // carried, never fixed: the compiler's schema check reports it
    }

    // ---- M5 slicers --------------------------------------------------------------------------------------------------

    @Test
    @SuppressWarnings("unchecked")
    void m5SlicersBecomeControlsAndBookmarksSetControls() throws Exception {
        String pages = "  - id: p\n    title: P\n    visuals:\n"
                + "      - { id: region, type: slicer, title: Region, at: { x: 0, y: 0, w: 3, h: 2 }, wells: { field: [sales.region] }, format: { mode: dropdown, scope: report, syncGroup: geo } }\n"
                + "      - { id: day, type: slicer, title: Day, at: { x: 3, y: 0, w: 3, h: 2 }, wells: { field: [sales.sale_date] }, format: { mode: relative-date, default: last-30-days, options: [last-7-days, last-30-days, all] } }\n"
                + "      - { id: amount, type: slicer, title: Amount, at: { x: 6, y: 0, w: 3, h: 2 }, wells: { field: [sales.amount] }, format: { mode: range, scope: page } }\n"
                + "      - { id: team, type: slicer, title: Team, at: { x: 9, y: 0, w: 3, h: 2 }, wells: { field: [sales.team] }, format: { style: tiles, color: red } }\n"
                + bar("rev", 0, 2);
        Migration m = clean(report("bookmarks:\n  - { name: Europe, page: p, slicers: { region: [EMEA], team: A } }\n", pages));
        Map<String, Object> s = read(m.yaml());
        List<Map<String, Object>> controls = (List<Map<String, Object>>) s.get("controls");
        assertThat(controls).extracting(c -> c.get("id")).containsExactly("region", "p_day", "p_amount", "p_team");
        assertThat(controls.get(0)).containsEntry("kind", "multi-select").containsEntry("style", "dropdown").containsEntry("scope", "report").containsEntry("sync", "geo")
                .containsEntry("field", "sales.region");
        assertThat(controls.get(1)).containsEntry("kind", "relative-date").containsEntry("default", "last-30-days").containsEntry("windows", List.of("last-7-days", "last-30-days", "all"));
        assertThat(controls.get(2)).containsEntry("kind", "number-range");
        assertThat(controls.get(3)).containsEntry("style", "tiles");
        Map<String, Object> bookmark = ((List<Map<String, Object>>) s.get("bookmarks")).get(0);
        assertThat(bookmark.get("controls")).isEqualTo(Map.of("region", List.of("EMEA"), "p_team", List.of("A")));
        assertThat(bookmark.get("page")).isEqualTo("p");
        assertThat(has(m.notes(), "MIG-005")).isTrue();
        assertThat(has(m.notes(), "MIG-006")).isTrue();
        assertThat(((List<Map<String, Object>>) ((List<Map<String, Object>>) s.get("pages")).get(0).get("panels"))).hasSize(1);
    }

    /**
     * A9b: the page view reads these controls. The slicers of one sync group on two pages are each a control of its own page with the group as {@code sync} (the page view
     * gives the group ONE control id, the first slicer's); a relative-date slicer that lists no windows carries none (the page offers the server's windows); a list slicer
     * is a multi-select in the list style and a dropdown slicer a multi-select in the dropdown style.
     */
    @Test
    @SuppressWarnings("unchecked")
    void a9bSyncGroupsAcrossPagesAndWindowsAreWhatThePageViewReads() throws Exception {
        String pages = "  - id: p\n    title: P\n    visuals:\n"
                + "      - { id: ccy, type: slicer, title: Currency, at: { x: 0, y: 0, w: 3, h: 2 }, wells: { field: [sales.currency] }, format: { mode: list, syncGroup: Money } }\n"
                + "      - { id: when, type: slicer, title: When, at: { x: 3, y: 0, w: 3, h: 2 }, wells: { field: [sales.sale_date] }, format: { mode: relative-date } }\n"
                + bar("rev", 0, 2)
                + "  - id: q\n    title: Q\n    visuals:\n"
                + "      - { id: ccy2, type: slicer, title: Currency, at: { x: 0, y: 0, w: 3, h: 2 }, wells: { field: [sales.currency] }, format: { mode: dropdown, syncGroup: Money } }\n"
                + bar("rev2", 0, 2);
        Migration m = clean(report("", pages));
        List<Map<String, Object>> controls = (List<Map<String, Object>>) read(m.yaml()).get("controls");
        assertThat(controls).extracting(c -> c.get("id")).containsExactly("p_ccy", "p_when", "q_ccy2");
        assertThat(controls.get(0)).containsEntry("kind", "multi-select").containsEntry("style", "list").containsEntry("scope", "page").containsEntry("page", "p")
                .containsEntry("sync", "money");
        assertThat(controls.get(2)).containsEntry("kind", "multi-select").containsEntry("style", "dropdown").containsEntry("scope", "page").containsEntry("page", "q")
                .containsEntry("sync", "money");
        assertThat(controls.get(1)).containsEntry("kind", "relative-date").doesNotContainKeys("windows", "style", "default");
        assertThat(m.ids().controls()).isEqualTo(Map.of("p", Map.of("ccy", "p_ccy", "when", "p_when"), "q", Map.of("ccy2", "q_ccy2")));
    }

    @Test
    void aSlicersOwnFiltersAreCarriedBesideTheControl() throws Exception {
        String pages = "  - id: p\n    title: P\n    visuals:\n      - { id: b, type: slicer, title: B, at: { x: 0, y: 0, w: 3, h: 2 }, wells: { field: [sales.book] }, format: { mode: list },"
                + " filters: [{ field: sales.desk, op: in, values: [DESK-B] }] }\n" + bar("rev", 0, 2);
        Migration m = clean(report("", pages));
        assertThat(m.ids().slicerFilters().get("p_b")).hasSize(1);
        assertThat(m.ids().slicerFilters().get("p_b").get(0)).isEqualTo(Map.of("field", "sales.desk", "op", "in", "values", List.of("DESK-B")));
        assertThat(m.notes()).noneMatch(n -> n.path().endsWith(".filters"));
    }

    @Test
    void m5ADateFieldRangeSlicerIsADateRange() throws Exception {
        String pages = "  - id: p\n    title: P\n    visuals:\n      - { id: when, type: slicer, title: When, at: { x: 0, y: 0, w: 3, h: 2 }, wells: { field: [sales.trade_date] }, format: { mode: range } }\n" + bar("rev", 0, 2);
        assertThat(clean(report("", pages)).yaml()).contains("kind: date-range");
    }

    // ---- M6 host kinds -----------------------------------------------------------------------------------------------

    @Test
    @SuppressWarnings("unchecked")
    void m6HostKindsAreCarriedWithNoChangeOfMeaning() throws Exception {
        String pages = "  - id: board\n    title: Board\n    layout: board\n    visuals:\n"
                + "      - { id: t1, type: tile, title: MTM, at: { x: 0, y: 0, w: 4, h: 3 }, from: { report: desk, page: main, visual: mtm }, alert: { on: MTM, warn: { op: lt, value: 0 }, hysteresis: 5 } }\n"
                + "  - id: py\n    title: Python\n    visuals:\n"
                + "      - { id: run, type: python, title: Run, at: { x: 0, y: 0, w: 12, h: 6 }, wells: { columns: [sales.region], values: [Revenue] }, format: { run: server } }\n"
                + "      - { id: ev, type: entity-view, title: View, at: { x: 0, y: 6, w: 12, h: 6 }, wells: { key: [sales.id] }, format: { kind: sale } }\n"
                + "      - { id: pg, type: perspective-grid, title: Grid, at: { x: 0, y: 12, w: 12, h: 6 }, wells: { columns: [sales.region, sales.amount] } }\n"
                + "      - { id: lc, type: live-chart, title: Live, at: { x: 0, y: 18, w: 12, h: 6 }, wells: { values: [Revenue] } }\n"
                + "      - { id: vl, type: vega-lite, title: Vega, at: { x: 0, y: 24, w: 12, h: 6 }, wells: { axis: [sales.region], values: [Revenue] }, format: { spec: { mark: bar } } }\n";
        Migration m = clean(report("board: { rotate: \"20s\" }\n", pages));
        Map<String, Object> s = read(m.yaml());
        assertThat(s.get("board")).isEqualTo(Map.of("rotate", "20s"));
        List<Map<String, Object>> tiles = (List<Map<String, Object>>) ((List<Map<String, Object>>) s.get("pages")).get(0).get("panels");
        assertThat(tiles.get(0)).containsEntry("kind", "rupaka.tile").containsEntry("report", "desk").containsEntry("page", "main").containsEntry("visual", "mtm");
        assertThat(tiles.get(0).get("alert")).isEqualTo("{\"on\":\"MTM\",\"warn\":{\"op\":\"lt\",\"value\":0},\"hysteresis\":5}");
        assertThat(((Map<String, Object>) ((List<Map<String, Object>>) s.get("pages")).get(0).get("layout"))).containsEntry("kind", "board");
        List<Map<String, Object>> py = (List<Map<String, Object>>) ((List<Map<String, Object>>) s.get("pages")).get(1).get("panels");
        assertThat(py).extracting(p -> p.get("kind")).containsExactly("rupaka.python", "rupaka.entity-view", "rupaka.perspective-grid", "chart", "rupaka.vega-lite");
        assertThat(((Map<String, Object>) py.get(4).get("format")).get("spec")).isEqualTo(Map.of("mark", "bar"));
        // the old painter gave a selection from no host kind: none writes interact (Rachana SPEC 2.15.6: a host kind takes by default and gives only when an author says by:)
        assertThat(py).allSatisfy(p -> assertThat(p).doesNotContainKey("interact"));
    }

    @Test
    @SuppressWarnings("unchecked")
    void m6StatementsAreCarriedAsBlocks() throws Exception {
        Migration m = clean(report("statement: { paper: A4, margins: 10 }\n", "  - id: s\n    title: S\n    layout: statement\n    visuals:\n      - { id: a, type: table, at: { x: 0, y: 0, w: 12, h: 4 }, wells: { columns: [sales.region, Revenue] } }\n"));
        assertThat(read(m.yaml()).get("statement")).isEqualTo(Map.of("paper", "A4", "margins", 10));
    }

    @Test
    @SuppressWarnings("unchecked")
    void m10AFieldParameterInAWellIsAFieldParameterControlAndAWellOfThatControl() throws Exception {
        String page = "  - id: overview\n    visuals:\n      - { id: c, type: column, at: { x: 0, y: 0, w: 8, h: 4 }, wells: { axis: [param.breakdown], values: [param.metric] } }\n"
                + "      - { id: t, type: table, at: { x: 0, y: 4, w: 8, h: 4 }, wells: { columns: [param.breakdown, Revenue] } }\n";
        Migration m = clean(report("", page));
        Map<String, Object> sutra = read(m.yaml());
        assertThat((List<Map<String, Object>>) sutra.get("controls")).extracting(c -> c.get("id") + ":" + c.get("field-parameter") + ":" + c.get("scope")).containsExactly("breakdown:breakdown:report", "metric:metric:report");
        List<Map<String, Object>> panels = (List<Map<String, Object>>) ((Map<String, Object>) ((List<?>) sutra.get("pages")).get(0)).get("panels");
        assertThat(((Map<String, Object>) panels.get(0).get("wells")).get("axis")).isEqualTo(List.of(Map.of("param", "breakdown")));
        assertThat(((Map<String, Object>) panels.get(1).get("wells")).get("columns")).isEqualTo(List.of(Map.of("param", "breakdown"), "Revenue"));
        assertThat(m.yaml()).doesNotContain("- param.breakdown");
        assertThat(has(m.notes(), "MIG-009")).isTrue();
        assertThat(ReportMigrator.migrate(m.yaml()).yaml()).as("a migrated Sutra is returned unchanged").isEqualTo(m.yaml());
    }

    @Test
    void m10AParameterControlNeverTakesASlicersIdAndASortByAParameterIsTheWellsForm() throws Exception {
        String slicer = "      - { id: breakdown, type: slicer, at: { x: 8, y: 0, w: 4, h: 2 }, wells: { field: [sales.region] }, format: { scope: report } }\n";
        String page = "  - id: overview\n    visuals:\n" + slicer + "      - { id: c, type: column, at: { x: 0, y: 0, w: 8, h: 4 }, wells: { axis: [param.breakdown], values: [Revenue] } }\n";
        Migration m = clean(report("", page));
        assertThat(m.yaml()).contains("id: breakdown_2").contains("param: breakdown_2").contains("field-parameter: breakdown");
        Migration sorted = ReportMigrator.migrate(report("", "  - id: o\n    visuals:\n      - { id: c, type: column, at: { x: 0, y: 0, w: 8, h: 4 }, wells: { axis: [param.breakdown], values: [Revenue] }, sort: { by: param.breakdown } }\n"));
        assertThat(sorted.ok()).isTrue();
        assertThat(sorted.refusals()).isEmpty();
        assertThat(sorted.yaml()).as("a sort by a field parameter is { param: <control id> } (level 1.7)").contains("sort:").contains("param: breakdown");
        assertThat(has(sorted.notes(), "MIG-009")).isTrue();
        Migration hosted = ReportMigrator.migrate(report("", "  - id: o\n    visuals:\n      - { id: p, type: perspective-grid, at: { x: 0, y: 0, w: 8, h: 4 }, wells: { columns: [param.breakdown] } }\n"));
        assertThat(hosted.refusals()).as("the wells of a host kind take { param } too (SPEC 2.14.6)").isEmpty();
        assertThat(hosted.yaml()).contains("param: breakdown");
    }

    @Test
    void aRulesHexColourIsAToneAndTheNoteNamesTheColourWritten() {
        String visuals = "  - id: p\n    visuals:\n      - { id: t, type: table, at: { x: 0, y: 0, w: 6, h: 4 }, wells: { columns: [sales.region, Revenue] }, format: { conditional: [ { measure: Revenue, op: lt, value: 0, colour: '#b3261e' } ],"
                + " rules: [ { type: rule, apply: Revenue, op: gt, value: 5, background: '#2e7d32' }, { type: gradient, apply: Revenue, min: '#ffffff', max: '#ff0000' } ] } }\n";
        Migration m = ReportMigrator.migrate(report("", visuals));
        assertThat(m.refusals()).isEmpty();
        List<String> notes = m.notes().stream().filter(f -> f.code().equals("MIG-003")).map(Finding::message).toList();
        assertThat(notes).anyMatch(t -> t.contains("#b3261e") && t.contains("'bad'"));
        assertThat(notes).anyMatch(t -> t.contains("#2e7d32") && t.contains("'ok'"));
        assertThat(notes).anyMatch(t -> t.contains("colour scale") && t.contains("heat"));
        assertThat(m.yaml()).as("the report's format is carried whole").contains("#b3261e");
    }

    // ---- the profile's kinds, one report with most of them ------------------------------------------------------------

    @Test
    @SuppressWarnings("unchecked")
    void everyVisualTypeLandsOnACompilingPanel() throws Exception {
        StringBuilder v = new StringBuilder("  - id: all\n    title: All\n    visuals:\n");
        int y = 0;
        for (String t : List.of("bar", "column", "line", "area", "pie", "donut", "funnel", "histogram", "heatmap", "calendar", "treemap", "waterfall")) {
            v.append("      - { id: ").append(t).append(", type: ").append(t).append(", at: { x: 0, y: ").append(y++).append(", w: 6, h: 4 }, wells: { axis: [sales.region]")
                    .append("heatmap".equals(t) ? ", legend: [sales.team]" : "").append(", values: [Revenue] } }\n");
        }
        v.append("      - { id: combo, type: combo, at: { x: 0, y: 20, w: 6, h: 4 }, wells: { axis: [sales.region], values: [Revenue], secondary: [Margin] } }\n");
        v.append("      - { id: box, type: box, at: { x: 0, y: 21, w: 6, h: 4 }, wells: { details: [sales.id], values: [Revenue] } }\n");
        v.append("      - { id: sc, type: scatter, at: { x: 0, y: 22, w: 6, h: 4 }, wells: { details: [sales.id], x: [Revenue], y: [Margin] } }\n");
        v.append("      - { id: bb, type: bubble, at: { x: 0, y: 23, w: 6, h: 4 }, wells: { details: [sales.id], x: [Revenue], y: [Margin], size: [Units] } }\n");
        v.append("      - { id: mp, type: map, at: { x: 0, y: 24, w: 6, h: 4 }, wells: { location: [sales.country], values: [Revenue] } }\n");
        v.append("      - { id: sb, type: sunburst, at: { x: 0, y: 25, w: 6, h: 4 }, wells: { axis: [sales.region, sales.country], values: [Revenue] } }\n");
        v.append("      - { id: ic, type: icicle, at: { x: 0, y: 26, w: 6, h: 4 }, wells: { axis: [sales.region], values: [Revenue] } }\n");
        v.append("      - { id: cd, type: card, at: { x: 0, y: 27, w: 3, h: 2 }, wells: { values: [Revenue] } }\n");
        v.append("      - { id: kp, type: kpi, at: { x: 3, y: 27, w: 3, h: 2 }, wells: { values: [Revenue], target: [Margin] } }\n");
        v.append("      - { id: gg, type: gauge, at: { x: 6, y: 27, w: 3, h: 2 }, wells: { values: [Revenue], target: [Margin] } }\n");
        v.append("      - { id: mr, type: multirow-card, at: { x: 0, y: 29, w: 6, h: 3 }, wells: { axis: [sales.region], values: [Revenue, Margin] } }\n");
        v.append("      - { id: tb, type: table, at: { x: 0, y: 32, w: 12, h: 4 }, wells: { columns: [sales.region, Revenue] } }\n");
        v.append("      - { id: mx, type: matrix, at: { x: 0, y: 36, w: 12, h: 4 }, wells: { rows: [sales.region], columns: [sales.team], values: [Revenue] } }\n");
        v.append("      - { id: tx, type: text, text: Hello, at: { x: 0, y: 40, w: 6, h: 2 } }\n");
        v.append("      - { id: im, type: image, src: /static/logo.png, alt: Logo, at: { x: 6, y: 40, w: 6, h: 2 } }\n");
        v.append("      - { id: bt, type: button, title: Go to detail, at: { x: 0, y: 42, w: 3, h: 1 }, action: { navigate: all } }\n");
        v.append("      - { id: bm, type: button, title: Europe, at: { x: 3, y: 42, w: 3, h: 1 }, action: { bookmark: Europe } }\n");
        Migration m = clean(report("bookmarks:\n  - { name: Europe, page: all }\n", v.toString()));
        List<Map<String, Object>> panels = (List<Map<String, Object>>) ((List<Map<String, Object>>) read(m.yaml()).get("pages")).get(0).get("panels");
        Map<String, Object> byId = new java.util.LinkedHashMap<>();
        panels.forEach(p -> byId.put((String) p.get("id"), p));
        assertThat(((Map<String, Object>) byId.get("all-bar"))).containsEntry("horizontal", true);
        assertThat(((Map<String, Object>) byId.get("all-column"))).doesNotContainKey("horizontal");
        assertThat(((Map<String, Object>) byId.get("all-sb"))).containsEntry("kind", "tree").containsEntry("mode", "sunburst");
        assertThat(((Map<String, Object>) byId.get("all-mr"))).containsEntry("kind", "table");
        assertThat(((Map<String, Object>) byId.get("all-mx"))).containsEntry("kind", "pivot");
        assertThat(((Map<String, Object>) byId.get("all-im"))).containsEntry("kind", "rupaka.image").containsEntry("src", "/static/logo.png");
        assertThat(m.notes().stream().filter(f -> f.code().equals("MIG-004")).count()).isEqualTo(5);   // kpi, multirow-card, an image, two buttons
    }

    // ---- layouts, interactions -----------------------------------------------------------------------------------------

    @Test
    @SuppressWarnings("unchecked")
    void phoneAndTabletLayoutsAndInteractionsMoveToThePage() throws Exception {
        String pages = "  - id: p\n    title: P\n    interactions: { a: { b: highlight, s: none }, s: { a: none } }\n    visuals:\n"
                + "      - { id: s, type: slicer, at: { x: 0, y: 0, w: 3, h: 2 }, wells: { field: [sales.region] } }\n" + bar("a", 0, 2) + bar("b", 6, 2);
        Migration m = clean(report("layouts:\n  phone: { p: { order: [b, a], hide: [s], span: { a: 6, b: 20 } } }\n  tablet: { p: { wide: [a] } }\n", pages));
        Map<String, Object> page = ((List<Map<String, Object>>) read(m.yaml()).get("pages")).get(0);
        assertThat(page).doesNotContainKey("interactions");                                                                                   // GL1: the matrix is interact.to of the source panel
        Map<String, Object> source = ((List<Map<String, Object>>) page.get("panels")).stream().filter(p -> "p-a".equals(p.get("id"))).findFirst().orElseThrow();
        assertThat(source.get("interact")).isEqualTo(Map.of("to", Map.of("p-b", "highlight")));
        assertThat(read(m.yaml()).get("interact")).isEqualTo("filter");                                                                       // linking is opt-in at 1.7: the page links, as it did at 1.6
        assertThat(read(m.yaml()).get("selection")).isEqualTo("single");                                                                      // no word: the old default, kept
        assertThat(page.get("phone")).isEqualTo(Map.of("order", List.of("p-b", "p-a"), "span", Map.of("p-a", 12, "p-b", 12)));          // decision 3: full width on the phone
        assertThat(page.get("tablet")).isEqualTo(Map.of("wide", List.of("p-a")));
        assertThat(m.notes().stream().filter(f -> f.code().equals("MIG-007")).count()).isGreaterThanOrEqualTo(2);
        assertThat(m.notes().stream().filter(f -> f.code().equals("MIG-003")).map(Finding::message)).anyMatch(t -> t.contains("phone span of 'b'") && t.contains("full width"));
        assertThat(has(m.notes(), "MIG-003")).isTrue();
    }

    @Test
    @SuppressWarnings("unchecked")
    void gl1LinkingIsWrittenAtTheNewestLevelAndOnlyWhereTheOldReportLinked() throws Exception {
        Migration one = clean(report("", ONE_PAGE));
        assertThat(read(one.yaml())).doesNotContainKey("interact").containsEntry("selection", "single");     // one panel: nothing to link
        String pages = "  - id: p\n    title: P\n    visuals:\n" + bar("a", 0, 0) + bar("b", 6, 0) + "      - { id: c, type: bar, title: C, interacts: false, at: { x: 0, y: 4, w: 6, h: 4 }, wells: { axis: [sales.region], values: [Revenue] } }\n";
        Migration two = clean(report("", pages));
        Map<String, Object> s = read(two.yaml());
        assertThat(s).containsEntry("interact", "filter").containsEntry("rachana", 1.7);
        List<Map<String, Object>> panels = (List<Map<String, Object>>) ((List<Map<String, Object>>) s.get("pages")).get(0).get("panels");
        assertThat(panels.get(0)).doesNotContainKey("interact");
        assertThat(panels.get(2).get("interact")).isEqualTo("none");
        assertThat(SutraProbe.problems(two.yaml())).isEmpty();
    }

    @Test
    @SuppressWarnings("unchecked")
    void themeAndModelDatasetAndOldNames() throws Exception {
        Migration m = clean(report("theme: { palette: colour-blind, background: \"#ffffff\" }\n", ONE_PAGE));
        assertThat((Map<String, Object>) read(m.yaml()).get("theme")).containsEntry("background", "#ffffff").containsKey("palette").doesNotContainKey("use");
        assertThat(has(m.notes(), "MIG-003")).isTrue();
        Migration table = ReportMigrator.migrate("rachana: 1\nreport: t\ndataset: trading.trades\npages:\n  - id: p\n    visuals:\n" + bar("a", 0, 0));
        assertThat(table.ok()).isTrue();
        assertThat(table.yaml()).contains("model: \"table:trading.trades\"");
        assertThat(SutraProbe.problems(table.yaml())).isEmpty();
    }

    // ---- the owner's decisions of 2026-12-11 (migrator open questions 1 to 11) ---------------------------------------------

    @Test
    @SuppressWarnings("unchecked")
    void decision1PanelIdsArePageVisualAndWhatNamesThemIsRewritten() throws Exception {
        String pages = "  - id: p1\n    title: One\n    interactions: { a: { b: filter } }\n    visuals:\n" + bar("a", 0, 0) + bar("b", 6, 0)
                + "      - { id: go, type: button, title: Go, at: { x: 0, y: 4, w: 2, h: 1 }, action: { navigate: p2 } }\n"
                + "  - id: p2\n    title: Two\n    visuals:\n" + bar("a", 0, 0);
        Migration m = clean(report("", pages));
        Map<String, Object> s = read(m.yaml());
        List<Map<String, Object>> ps = (List<Map<String, Object>>) s.get("pages");
        assertThat(((List<Map<String, Object>>) ps.get(0).get("panels")).stream().map(p -> p.get("id"))).containsExactly("p1-a", "p1-b", "p1-go");
        assertThat(((List<Map<String, Object>>) ps.get(1).get("panels")).get(0).get("id")).isEqualTo("p2-a");
        assertThat(ps.get(0)).doesNotContainKey("interactions");
        assertThat(((List<Map<String, Object>>) ps.get(0).get("panels")).get(0).get("interact")).isEqualTo(Map.of("to", Map.of("p1-b", "filter")));
    }

    @Test
    @SuppressWarnings("unchecked")
    void decision2APageScopedSlicerIsTheControlPageUnderscoreId() throws Exception {
        String pages = "  - id: sales-page\n    title: P\n    visuals:\n"
                + "      - { id: region, type: slicer, at: { x: 0, y: 0, w: 3, h: 2 }, wells: { field: [sales.region] } }\n"
                + "      - { id: year, type: slicer, at: { x: 3, y: 0, w: 3, h: 2 }, wells: { field: [sales.year] }, format: { scope: report } }\n" + bar("rev", 0, 2);
        Migration m = clean(report("bookmarks:\n  - { name: B, page: sales-page, slicers: { region: [EMEA] } }\n", pages));
        List<Map<String, Object>> controls = (List<Map<String, Object>>) read(m.yaml()).get("controls");
        assertThat(controls).extracting(c -> c.get("id")).containsExactly("sales_page_region", "year");
        assertThat(controls.get(0)).containsEntry("scope", "page").containsEntry("page", "sales-page");       // G4-2 (Rachana 1.7): a page-scoped control says its page
        assertThat(controls.get(1)).containsEntry("scope", "report").doesNotContainKey("page");
        assertThat(((List<Map<String, Object>>) read(m.yaml()).get("bookmarks")).get(0).get("controls")).isEqualTo(Map.of("sales_page_region", List.of("EMEA")));
    }

    @Test
    @SuppressWarnings("unchecked")
    void decision4APlaceThatDoesNotFitTheGridSnapsToTheNearestCellWithANote() throws Exception {
        String pages = "  - id: board\n    title: B\n    layout: board\n    visuals:\n"
                + "      - { id: a, type: bar, at: { x: 9, y: 2.4, w: 6, h: 0 }, wells: { axis: [sales.region], values: [Revenue] } }\n";
        Migration m = clean(report("", pages));
        Map<String, Object> panel = ((List<Map<String, Object>>) ((List<Map<String, Object>>) read(m.yaml()).get("pages")).get(0).get("panels")).get(0);
        assertThat(panel.get("at")).isEqualTo(Map.of("x", 6, "y", 2, "w", 6, "h", 1));
        assertThat(m.notes().stream().filter(f -> f.code().equals("MIG-003")).map(Finding::path)).contains("pages[0].visuals[0].at");
    }

    @Test
    @SuppressWarnings("unchecked")
    void decision6APaletteNameIsTheNearestSeriesTokensElseANamedTheme() throws Exception {
        Migration dflt = clean(report("theme: { palette: default }\n", ONE_PAGE));
        assertThat(read(dflt.yaml())).doesNotContainKey("theme");
        assertThat(has(dflt.notes(), "MIG-003")).isTrue();
        Migration blind = clean(report("theme: colour-blind\n", ONE_PAGE));
        assertThat(((List<String>) ((Map<String, Object>) read(blind.yaml()).get("theme")).get("palette"))).hasSize(8).startsWith("#0072b2");
        Migration mono = clean(report("theme: { palette: mono }\n", ONE_PAGE));
        assertThat(read(mono.yaml()).get("theme")).isEqualTo(Map.of("use", "mono"));
        Migration named = clean(report("theme: house-style\n", ONE_PAGE));
        assertThat(read(named.yaml()).get("theme")).isEqualTo(Map.of("use", "house-style"));
    }

    @Test
    void decision7ARangeSlicerIsARangeControlWithANoteOfTheDifferences() {
        String pages = "  - id: p\n    title: P\n    visuals:\n      - { id: amt, type: slicer, title: Amount, at: { x: 0, y: 0, w: 3, h: 2 }, wells: { field: [sales.amount] }, format: { mode: range } }\n" + bar("rev", 0, 2);
        Migration m = clean(report("", pages));
        assertThat(m.yaml()).contains("kind: number-range");
        assertThat(m.notes().stream().filter(f -> f.code().equals("MIG-006")).map(Finding::message)).anyMatch(t -> t.contains("lowest and a highest") && t.contains("not carried"));
    }

    @Test
    void decision8TheTypedOptionsOfAHostKindAreCheckedAndRefusedInWords() {
        String tile = "  - id: b\n    title: B\n    layout: board\n    visuals:\n      - { id: t, type: tile, at: { x: 0, y: 0, w: 4, h: 3 } }\n";
        Migration m = ReportMigrator.migrate(report("", tile));
        assertThat(m.ok()).as(m.refusals().toString()).isFalse();
        String image = "  - id: b\n    title: B\n    visuals:\n      - { id: i, type: image, at: { x: 0, y: 0, w: 4, h: 3 } }\n";
        Migration noSrc = ReportMigrator.migrate(report("", image));
        assertThat(noSrc.refusals()).extracting(Finding::code).contains("MIG-106");
        String half = "  - id: b\n    title: B\n    layout: board\n    visuals:\n      - { id: t, type: tile, at: { x: 0, y: 0, w: 4, h: 3 }, from: { page: main } }\n";
        assertThat(ReportMigrator.migrate(report("", half)).ok()).isFalse();                  // the report parser refuses a half-written from: in words
        String alert = "  - id: b\n    title: B\n    layout: board\n    visuals:\n      - { id: t, type: tile, at: { x: 0, y: 0, w: 4, h: 3 }, from: { report: d, visual: v }, alert: red }\n";
        assertThat(ReportMigrator.migrate(report("", alert)).ok()).isFalse();
    }

    @Test
    @SuppressWarnings("unchecked")
    void decision9PerspectiveChartsStayHostedPanelsAndALiveChartIsALineChart() throws Exception {
        String pages = "  - id: p\n    title: P\n    visuals:\n"
                + "      - { id: pc, type: perspective-chart, at: { x: 0, y: 0, w: 6, h: 4 }, wells: { values: [Revenue] } }\n"
                + "      - { id: lc, type: live-chart, at: { x: 6, y: 0, w: 6, h: 4 }, wells: { values: [Revenue] } }\n";
        Migration m = clean(report("", pages));
        List<Map<String, Object>> panels = (List<Map<String, Object>>) ((List<Map<String, Object>>) read(m.yaml()).get("pages")).get(0).get("panels");
        assertThat(panels).extracting(p -> p.get("kind")).containsExactly("rupaka.perspective-chart", "chart");
        assertThat(panels.get(1)).containsEntry("type", "line").doesNotContainKeys("last", "bucket", "agg", "window", "rows");     // A3b follow-up: a plain line chart; the page keeps the points
        assertThat(((Map<String, Object>) panels.get(1).get("wells"))).containsEntry("values", List.of("Revenue"));
    }

    @Test
    @SuppressWarnings("unchecked")
    void decision10AnImageIsTheImagePanelAndItsPathIsChecked() throws Exception {
        String ok = "  - id: p\n    title: P\n    visuals:\n      - { id: logo, type: image, src: /static/logo.png, alt: Logo, at: { x: 0, y: 0, w: 3, h: 2 } }\n" + bar("rev", 0, 2);
        Migration m = clean(report("", ok));
        Map<String, Object> panel = ((List<Map<String, Object>>) ((List<Map<String, Object>>) read(m.yaml()).get("pages")).get(0).get("panels")).get(0);
        assertThat(panel).containsEntry("kind", "rupaka.image").containsEntry("src", "/static/logo.png");
        for (String bad : List.of("https://example.com/a.png", "/static/../etc/passwd", "logo.png")) {
            String pages = "  - id: p\n    title: P\n    visuals:\n      - { id: logo, type: image, src: \"" + bad + "\", at: { x: 0, y: 0, w: 3, h: 2 } }\n";
            Migration r = ReportMigrator.migrate(report("", pages));
            assertThat(r.ok()).as(bad).isFalse();
            assertThat(r.refusals().get(0).message()).contains("/static/");
        }
    }

    @Test
    void decision11TheCommandWritesOnlyWhereAskedAndNothingWithCheck(@TempDir Path dir) throws Exception {
        Path in = dir.resolve("r.report.yaml");
        Files.writeString(in, report("", ONE_PAGE));
        Path out = dir.resolve("out");
        assertThat(MigrateReportCli.run(new String[] {"--check", in.toString()}, new PrintStream(new ByteArrayOutputStream()), new PrintStream(new ByteArrayOutputStream()))).isZero();
        assertThat(out).doesNotExist();
        assertThat(dir.resolve("sales-report.sutra.yaml")).doesNotExist();
        assertThat(MigrateReportCli.run(new String[] {"--out", out.toString(), in.toString()}, new PrintStream(new ByteArrayOutputStream()), new PrintStream(new ByteArrayOutputStream()))).isZero();
        assertThat(out.resolve("sales-report.sutra.yaml")).exists();
    }

    // ---- M7 refusals ---------------------------------------------------------------------------------------------------

    @Test
    void mig101AVisualTypeTheProfileDoesNotCarry() {
        Migration m = ReportMigrator.migrate(report("", "  - id: p\n    visuals:\n      - { id: a, type: sparkline, at: { x: 0, y: 0, w: 6, h: 4 }, wells: { values: [Revenue] } }\n"));
        assertThat(m.ok()).isFalse();
        assertThat(m.result()).isEqualTo("refused");
        assertThat(m.refusals()).extracting(Finding::code).containsExactly("MIG-101");
        assertThat(m.refusals().get(0).message()).contains("sparkline");
        assertThat(m.yaml()).isNull();
    }

    @Test
    void mig102ADatasetThatIsNotATable() {
        Migration m = ReportMigrator.migrate("rachana: 1\nreport: t\ndataset: trades-basic\npages:\n  - id: p\n    visuals:\n" + bar("a", 0, 0));
        assertThat(m.refusals()).extracting(Finding::code).contains("MIG-102");
        assertThat(m.refusals().get(0).message()).contains("make a model");
        Migration visual = ReportMigrator.migrate(report("", "  - id: p\n    visuals:\n      - { id: a, type: bar, dataset: trades-basic, at: { x: 0, y: 0, w: 6, h: 4 }, wells: { axis: [x.y], values: [Revenue] } }\n"));
        assertThat(visual.refusals()).extracting(Finding::code).contains("MIG-102");
    }

    @Test
    void mig103AReservedType() {
        Migration m = ReportMigrator.migrate(report("", "  - id: p\n    visuals:\n      - { id: a, type: shape, at: { x: 0, y: 0, w: 6, h: 4 } }\n"));
        assertThat(m.refusals()).extracting(Finding::code).containsExactly("MIG-103");
    }

    @Test
    void mig104AReportThatDoesNotRead() {
        assertThat(ReportMigrator.migrate("report: [unclosed").refusals()).extracting(Finding::code).containsExactly("MIG-104");
        assertThat(ReportMigrator.migrate("- a\n- b\n").refusals()).extracting(Finding::code).containsExactly("MIG-104");
        assertThat(ReportMigrator.migrate("").refusals()).extracting(Finding::code).containsExactly("MIG-104");
        Migration noPages = ReportMigrator.migrate("rachana: 2\nreport: x\nmodel: m@1\n");
        assertThat(noPages.refusals()).extracting(Finding::code).containsOnly("MIG-104");
        Migration badBookmark = ReportMigrator.migrate(report("bookmarks:\n  - { name: B, page: overview, slicers: { nothing: [1] } }\n", ONE_PAGE));
        assertThat(badBookmark.refusals()).extracting(Finding::code).containsExactly("MIG-104");
        assertThat(badBookmark.refusals().get(0).message()).contains("nothing");
    }

    @Test
    void aKpisAxisIsTheMetricKeySparkOverTheMeasuresField() {
        Migration kpi = ReportMigrator.migrate(report("", "  - id: p\n    visuals:\n      - { id: k, type: kpi, at: { x: 0, y: 0, w: 3, h: 2 }, wells: { values: [Revenue], axis: [sales.month] } }\n"));
        assertThat(kpi.refusals()).isEmpty();
        assertThat(has(kpi.notes(), "MIG-001")).as("the axis is carried, not dropped").isFalse();
        assertThat(kpi.yaml()).contains("spark: \"$.rows[*].Revenue\"");
        assertThat(kpi.yaml()).doesNotContain("axis");
    }

    // ---- M8 idempotence, M9 item record ---------------------------------------------------------------------------------

    @Test
    void m8TheSameInputGivesTheSameBytesAndASutraIsReturnedUnchanged() {
        String in = report("theme: { palette: default }\n", ONE_PAGE);
        Migration a = ReportMigrator.migrate(in);
        Migration b = ReportMigrator.migrate(in);
        assertThat(a.yaml()).isEqualTo(b.yaml());
        assertThat(a.yaml().getBytes(StandardCharsets.UTF_8)).isEqualTo(b.yaml().getBytes(StandardCharsets.UTF_8));
        assertThat(a.yaml()).doesNotContain("\r").endsWith("\n");
        Migration again = ReportMigrator.migrate(a.yaml());
        assertThat(again.ok()).isTrue();
        assertThat(again.yaml()).isEqualTo(a.yaml());
    }

    @Test
    void m9GovernanceFieldsGoToTheItemRecordNotTheDocument() throws Exception {
        Migration m = clean(report("endorsedBy: ops\nowner: ash\naudience: [desk]\n", ONE_PAGE));
        assertThat(m.item()).containsEntry("name", "Sales_Report").containsEntry("sample", true).containsEntry("endorsement", "promoted").containsEntry("endorsedBy", "ops")
                .containsEntry("owner", "ash").containsEntry("tags", List.of("sample", "sales")).containsEntry("audience", List.of("desk"));
        Map<String, Object> s = read(m.yaml());
        assertThat(s).doesNotContainKeys("sample", "endorsement", "endorsedBy", "tags", "owner", "audience", "title");
        assertThat(s.get("page")).isEqualTo(Map.of("title", "Sales"));
        assertThat((String) s.get("notes")).contains("A leading comment of the author.").doesNotContain("PROPRIETARY");
        assertThat(s.get("rachana")).isEqualTo(1.7);
    }

    @Test
    void theCommandWritesTheSutraAndItsItemRecordAndRefusesInWords(@TempDir Path dir) throws Exception {
        Path good = dir.resolve("good.report.yaml");
        Files.writeString(good, report("", ONE_PAGE));
        Path bad = dir.resolve("bad.report.yaml");
        Files.writeString(bad, report("", "  - id: p\n    visuals:\n      - { id: a, type: shape, at: { x: 0, y: 0, w: 6, h: 4 } }\n"));
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        ByteArrayOutputStream err = new ByteArrayOutputStream();
        int ok = MigrateReportCli.run(new String[] {"--out", dir.resolve("out").toString(), good.toString()}, new PrintStream(out), new PrintStream(err));
        assertThat(ok).isZero();
        assertThat(dir.resolve("out/sales-report.sutra.yaml")).exists();
        assertThat(Files.readString(dir.resolve("out/sales-report.item.yaml"))).contains("name: Sales_Report");
        int refused = MigrateReportCli.run(new String[] {bad.toString()}, new PrintStream(out), new PrintStream(err));
        assertThat(refused).isEqualTo(1);
        assertThat(err.toString(StandardCharsets.UTF_8)).contains("MIG-103").contains("refused");
        assertThat(MigrateReportCli.run(new String[] {}, new PrintStream(out), new PrintStream(err))).isEqualTo(2);
    }

    @Test
    void theYamlWriterQuotesWhatCouldBeReadBackAsAnotherType() throws Exception {
        Map<String, Object> m = new java.util.LinkedHashMap<>();
        for (String s : List.of("yes", "No", "null", "2026-01-31", "1.6", "12", "a: b", "# x", "@at", "plain words (ok)", "tab\there", "line\nbreak", " lead", "trail ", "#fff", "é ü", "20s")) {
            m.put("k" + m.size(), s);
        }
        m.put("empty", "");
        m.put("list", List.of(List.of("a", "b"), Map.of("x", 1)));
        m.put("emptyMap", Map.of());
        String text = MigrationYaml.write(m);
        Map<String, Object> back = read(text);
        m.forEach((k, v) -> assertThat(back.get(k)).as(k + " in\n" + text).isEqualTo(v));
    }
}
