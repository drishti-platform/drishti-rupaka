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
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.ash.drishtiplatform.framework.server.security.TokenVerifier;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import org.assertj.core.api.SoftAssertions;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.MethodOrderer;
import org.junit.jupiter.api.Order;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestInstance;
import org.junit.jupiter.api.TestMethodOrder;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

/**
 * Rupaka phase 3 over the whole stack, security on, over a small generated lake read through a real file connector: a shipped report on a shipped dataset
 * is read, each kind of visual query runs on the engine as three different people (rows and masks), slicers, cross-filter, highlight, drill-down, top-N
 * and "show the rows" give the right numbers, the designer's endpoints check and write YAML, and the refusals carry their DRS codes.
 */
@Tag("kernel")
@SpringBootTest(properties = {"drishti.sources.connectors-dir=${drishti.test.dir}/connectors/rupaka-report-api", "drishti.sources.plugins.demo.settings.ticking=false", "drishti.security.enabled=true",
        "drishti.security.secret=test-secret-that-is-at-least-32-bytes-long", "drishti.packs.enabled=finance",
        "drishti.identity.database-url=jdbc:sqlite:${drishti.test.dir}/bi-report-${random.uuid}/identity.db", "drishti.packs.overlay=${drishti.test.dir}/bi-report-overlay/added.yaml",
        "drishti.items.dir=${drishti.test.dir}/bi-report-folder", "drishti.tables.root=${drishti.test.dir}/bi-report-folder/tables", "drishti.items.folder-refresh=1s", "drishti.analytics.query.store-dir=${drishti.test.dir}/bi-report-store/${random.uuid}",
        "drishti.packs.samples=developers", "drishti.sources.plugins.file.enabled=false", "drishti.business-date.today=2026-10-08",
        "drishti.analytics.live.resync=1s", "drishti.analytics.live.batch=100ms"})
@AutoConfigureMockMvc
@TestInstance(TestInstance.Lifecycle.PER_CLASS)
@TestMethodOrder(MethodOrderer.OrderAnnotation.class)
class BiReportApiTest {

    static {
        com.ash.drishtiplatform.framework.server.ConnectorFixtures.copy("rupaka-report-api");
    }

    static final String REPORT = "file:report:lake-report";
    static Path root;
    static Path lateRoot;
    static Path liveRoot;

    @Autowired MockMvc mvc;
    @Autowired TokenVerifier tokens;
    final ObjectMapper json = new ObjectMapper();

    static String desk(int i) {
        return i % 3 == 0 ? "DESK-A" : i % 3 == 1 ? "DESK-B" : "DESK-C";
    }

    static String tradeLine(String id, int i, String day) {
        return "{\"id\":\"" + id + "\",\"tradeId\":\"" + id + "\",\"desk\":\"" + desk(i) + "\",\"book\":\"BOOK-" + (i % 3 + 1)
                + "\",\"currency\":\"" + (i % 2 == 0 ? "USD" : "EUR") + "\",\"notional\":" + 1000.0 * (i + 1) + ",\"mtm\":" + ((i % 5) - 2) * 100.0 + ",\"tradeDate\":\"" + day + "\"}";
    }

    static void day(String day) throws Exception {
        List<String> lines = new ArrayList<>();
        for (int i = 0; i < 24; i++) {
            lines.add("{\"id\":\"T-" + day.substring(8) + "-" + i + "\",\"tradeId\":\"T-" + day.substring(8) + "-" + i + "\",\"desk\":\"" + desk(i) + "\",\"book\":\"BOOK-" + (i % 3 + 1)
                    + "\",\"currency\":\"" + (i % 2 == 0 ? "USD" : "EUR") + "\",\"notional\":" + 1000.0 * (i + 1) + ",\"mtm\":" + ((i % 5) - 2) * 100.0 + ",\"tradeDate\":\"" + day + "\"}");
        }
        Path f = root.resolve("lake").resolve(day).resolve("trade.jsonl");
        Files.createDirectories(f.getParent());
        Files.write(f, lines, StandardCharsets.UTF_8);
    }

    @DynamicPropertySource
    static void lake(DynamicPropertyRegistry r) throws Exception {
        root = com.ash.drishtiplatform.framework.server.TestRun.temp("drishti-bi-report-lake");
        day("2026-10-07");
        day("2026-10-08");
        r.add("test-connectors.rep-lake.root", () -> root.resolve("lake").toString());
        lateRoot = root.resolve("late");                    // a second lake whose connector is behind its stale-after (0s) as soon as it holds a file
        List<String> late = new ArrayList<>();
        for (int i = 0; i < 6; i++) {
            late.add("{\"id\":\"L-" + i + "\",\"tradeId\":\"L-" + i + "\",\"desk\":\"" + desk(i) + "\",\"notional\":" + 100.0 * (i + 1) + "}");
        }
        liveRoot = root.resolve("live");                    // the live table's own lake (kind live-trade, rescanned every second): the same 24 rows as the lake of 2026-10-08
        List<String> live = new ArrayList<>();
        for (int i = 0; i < 24; i++) {
            live.add(tradeLine("T-08-" + i, i, "2026-10-08"));
        }
        Files.createDirectories(liveRoot.resolve("2026-10-08"));
        Files.write(liveRoot.resolve("2026-10-08").resolve("live-trade.jsonl"), live, StandardCharsets.UTF_8);
        r.add("test-connectors.live-lake.root", () -> liveRoot.toString());
        Files.createDirectories(lateRoot.resolve("2026-10-08"));
        Files.write(lateRoot.resolve("2026-10-08").resolve("late-trade.jsonl"), late, StandardCharsets.UTF_8);
        r.add("test-connectors.late-lake.root", () -> lateRoot.toString());
    }

    static {
        try {
            Path datasets = com.ash.drishtiplatform.framework.server.TestRun.root().resolve("bi-report-folder/datasets");
            Path reports = com.ash.drishtiplatform.framework.server.TestRun.root().resolve("bi-report-folder/reports");
            Files.createDirectories(datasets);
            Files.createDirectories(reports);
            Files.writeString(reports.resolve("lake-report.report.yaml"), """
                    report: lake-report
                    title: Lake report
                    model: lake-report@1
                    pages:
                      - id: main
                        title: Main
                        visuals:
                          - { id: total, type: card, title: Notional, at: { x: 0, y: 0, w: 3, h: 2 }, wells: { values: [Notional] } }
                          - { id: ccy, type: slicer, title: Currency, at: { x: 3, y: 0, w: 3, h: 2 }, wells: { field: [trades.currency] }, format: { mode: list } }
                          - { id: by-desk, type: bar, title: Notional by desk, at: { x: 0, y: 2, w: 6, h: 4 }, wells: { axis: [trades.desk], values: [Notional] }, hierarchy: Desk and book }
                          - { id: by-ccy, type: column, title: Notional by currency, at: { x: 6, y: 2, w: 6, h: 4 }, wells: { axis: [trades.currency], values: [Notional] } }
                          - { id: top2, type: bar, title: Top 2 desks, at: { x: 0, y: 6, w: 6, h: 4 }, wells: { axis: [trades.desk], values: [Notional] },
                              filters: [{ field: trades.desk, op: top, n: 2, by: Notional }] }
                          - { id: rows, type: table, title: Trades, at: { x: 6, y: 6, w: 6, h: 4 }, wells: { columns: [trades.tradeId, trades.desk, Notional] }, limit: 5 }
                          - { id: pgrid, type: perspective-grid, title: Trades grid, at: { x: 0, y: 10, w: 12, h: 4 }, wells: { columns: [trades.tradeId, trades.desk, trades.notional] } }
                      - id: other
                        title: Other
                        visuals: []
                    """);
            Files.writeString(reports.resolve("dated-slicers.report.yaml"), """
                    report: dated-slicers
                    title: Dated slicers
                    model: lake-report@1
                    pages:
                      - id: main
                        title: Main
                        visuals:
                          - { id: total, type: card, title: Notional, at: { x: 0, y: 0, w: 3, h: 2 }, wells: { values: [Notional] } }
                          - { id: when, type: slicer, title: When, at: { x: 3, y: 0, w: 3, h: 2 }, wells: { field: [trades.tradeDate] }, format: { mode: relative-date, default: last-7-days } }
                          - { id: size, type: slicer, title: Size, at: { x: 6, y: 0, w: 3, h: 2 }, wells: { field: [trades.notional] }, format: { mode: range } }
                    """);
            Files.writeString(reports.resolve("slicer-lists.report.yaml"), """
                    report: slicer-lists
                    title: Slicer lists
                    model: lake-report@1
                    filters: [{ field: trades.desk, op: in, values: [DESK-A, DESK-B] }]
                    pages:
                      - id: main
                        title: Main
                        visuals:
                          - { id: total, type: card, title: Notional, at: { x: 0, y: 0, w: 3, h: 2 }, wells: { values: [Notional] } }
                          - { id: book, type: slicer, title: Book, at: { x: 3, y: 0, w: 3, h: 2 }, wells: { field: [trades.book] }, format: { mode: list } }
                          - { id: desk, type: slicer, title: Desk, at: { x: 6, y: 0, w: 3, h: 2 }, wells: { field: [trades.desk] }, format: { mode: dropdown } }
                          - { id: bookb, type: slicer, title: Book of desk B, at: { x: 9, y: 0, w: 3, h: 2 }, wells: { field: [trades.book] }, format: { mode: list },
                              filters: [{ field: trades.desk, op: in, values: [DESK-B] }] }
                          - { id: rows, type: table, title: Trades, at: { x: 0, y: 2, w: 12, h: 4 }, wells: { columns: [trades.tradeId, trades.desk, Notional] } }
                          - { id: bymtm, type: table, title: By MTM, at: { x: 0, y: 6, w: 12, h: 4 }, wells: { columns: [trades.tradeId, trades.mtm] }, sort: { by: trades.mtm, desc: true } }
                    """);
            Files.writeString(reports.resolve("tooltip-drill.report.yaml"), """
                    report: tooltip-drill
                    title: Tooltip and drill
                    model: lake-report@1
                    pages:
                      - id: main
                        title: Main
                        visuals:
                          - { id: by-desk, type: bar, title: Notional by desk, at: { x: 0, y: 0, w: 8, h: 4 }, wells: { axis: [trades.desk], values: [Notional] }, tooltip: tip,
                              drillthrough: { page: detail, field: trades.desk } }
                      - id: tip
                        title: Desk tooltip
                        tooltip: true
                        visuals:
                          - { id: tip-notional, type: card, title: Notional, at: { x: 0, y: 0, w: 6, h: 2 }, wells: { values: [Notional] } }
                          - { id: tip-trades, type: card, title: Trades, at: { x: 6, y: 0, w: 6, h: 2 }, wells: { values: [Trades] } }
                      - id: detail
                        title: Trades of a desk
                        drillthrough: { fields: [trades.desk] }
                        visuals:
                          - { id: rows, type: table, title: Trades, at: { x: 0, y: 0, w: 12, h: 4 }, wells: { columns: [trades.tradeId, trades.desk, Notional] } }
                    bookmarks:
                      - { name: Desk B only, page: detail, filters: [{ field: trades.desk, op: in, values: [DESK-B] }] }
                    """);
            Files.writeString(reports.resolve("painter-kinds.report.yaml"), """
                    report: painter-kinds
                    title: Painter kinds
                    model: lake-report@1
                    pages:
                      - id: main
                        title: Main
                        visuals:
                          - { id: card, type: card, title: Notional, at: { x: 0, y: 0, w: 3, h: 2 }, wells: { values: [Notional] } }
                          - { id: kpi, type: kpi, title: Notional kpi, at: { x: 3, y: 0, w: 3, h: 2 }, wells: { values: [Notional] } }
                          - { id: multi, type: multirow-card, title: Per desk, at: { x: 6, y: 0, w: 3, h: 2 }, wells: { axis: [trades.desk], values: [Notional] } }
                          - { id: table, type: table, title: Trades, at: { x: 0, y: 2, w: 6, h: 4 }, wells: { columns: [trades.desk, trades.currency, Notional] },
                              format: { conditional: [{ measure: Notional, op: lt, value: 100000, colour: "#b3261e" }] } }
                          - { id: waterfall, type: waterfall, title: Waterfall, at: { x: 6, y: 2, w: 6, h: 4 }, wells: { axis: [trades.desk], values: [Notional] } }
                          - { id: treemap, type: treemap, title: Treemap, at: { x: 0, y: 6, w: 4, h: 4 }, wells: { axis: [trades.desk], values: [Notional] } }
                          - { id: gauge, type: gauge, title: Gauge, at: { x: 4, y: 6, w: 4, h: 4 }, wells: { values: [Notional] } }
                          - { id: sun, type: sunburst, title: Sunburst, at: { x: 8, y: 6, w: 4, h: 4 }, wells: { axis: [trades.desk, trades.book], values: [Notional] } }
                          - { id: bars, type: table, title: Bars, at: { x: 0, y: 10, w: 6, h: 4 }, wells: { columns: [trades.desk, Notional] }, format: { dataBars: [Notional], totals: true } }
                    """);
            Files.writeString(reports.resolve("live-report.report.yaml"), """
                    report: live-report
                    title: Live report
                    model: live-lake-report@1
                    pages:
                      - id: main
                        title: Main
                        visuals:
                          - { id: total, type: card, title: Notional, at: { x: 0, y: 0, w: 3, h: 2 }, wells: { values: [Notional] } }
                          - { id: lgrid, type: perspective-grid, title: Live trades, at: { x: 0, y: 2, w: 12, h: 4 }, wells: { columns: [trades.tradeId, trades.desk, trades.notional] } }
                          - { id: py, type: python, title: Python, at: { x: 0, y: 6, w: 12, h: 4 }, wells: { columns: [trades.desk, trades.notional] }, format: { python: no-such-item } }
                    """);
            Files.writeString(reports.resolve("late-report.report.yaml"), """
                    report: late-report
                    title: Late report
                    model: late-lake-report@1
                    pages:
                      - id: main
                        title: Main
                        visuals:
                          - { id: total, type: card, title: Notional, at: { x: 0, y: 0, w: 3, h: 2 }, wells: { values: [Notional] } }
                          - { id: by-desk, type: bar, title: Notional by desk, at: { x: 0, y: 2, w: 6, h: 4 }, wells: { axis: [trades.desk], values: [Notional] } }
                    """);
            Files.writeString(reports.resolve("uses-restricted.report.yaml"), "report: uses-restricted\nmodel: restricted@1\npages:\n  - id: p\n    visuals:\n"
                    + "      - { id: n, type: card, at: { x: 0, y: 0, w: 3, h: 2 }, wells: { values: [Trades] } }\n");
            Files.writeString(reports.resolve("one-bad.report.yaml"), "report: one-bad\nmodel: lake-report@1\npages:\n  - id: p\n    visuals:\n"
                    + "      - { id: good, type: card, at: { x: 0, y: 0, w: 3, h: 2 }, wells: { values: [Notional] } }\n"
                    + "      - { id: bad, type: card, at: { x: 3, y: 0, w: 3, h: 2 }, wells: { values: [NoSuchMeasure] } }\n");
            Files.writeString(reports.resolve("broken.report.yaml"), "report: broken\ndataset: no-such-dataset\npages:\n  - { id: p, visuals: [] }\n");
            Files.writeString(reports.resolve("ds-lake.report.yaml"), """
                    report: ds-lake
                    title: A report on a table
                    dataset: bi.lake_report_trades
                    pages:
                      - id: main
                        title: Main
                        visuals:
                          - { id: total, type: card, title: Notional, at: { x: 0, y: 0, w: 3, h: 2 }, wells: { values: [Sum of notional] } }
                          - { id: mtm, type: card, title: MTM, at: { x: 3, y: 0, w: 3, h: 2 }, wells: { values: [Sum of mtm] } }
                          - { id: ccy, type: slicer, title: Currency, at: { x: 6, y: 0, w: 3, h: 2 }, wells: { field: [lake_report_trades.currency] }, format: { mode: list } }
                          - { id: by-desk, type: bar, title: Notional by desk, at: { x: 0, y: 2, w: 6, h: 4 }, wells: { axis: [lake_report_trades.desk], values: [Sum of notional] } }
                          - { id: rows, type: table, title: Trades, at: { x: 6, y: 2, w: 6, h: 4 }, wells: { columns: [lake_report_trades.tradeId, lake_report_trades.desk, Sum of notional] }, limit: 5 }
                    """);
            Files.writeString(reports.resolve("ds-model.report.yaml"), """
                    report: ds-model
                    title: The same report on the table's model
                    model: lake-report@1
                    pages:
                      - id: main
                        title: Main
                        visuals:
                          - { id: total, type: card, title: Notional, at: { x: 0, y: 0, w: 3, h: 2 }, wells: { values: [Notional] } }
                          - { id: mtm, type: card, title: MTM, at: { x: 3, y: 0, w: 3, h: 2 }, wells: { values: [MTM] } }
                          - { id: by-desk, type: bar, title: Notional by desk, at: { x: 0, y: 2, w: 6, h: 4 }, wells: { axis: [trades.desk], values: [Notional] } }
                    """);
            Files.writeString(reports.resolve("ds-restricted.report.yaml"), "report: ds-restricted\ndataset: bi.restricted_trades\npages:\n  - id: main\n    visuals:\n"
                    + "      - { id: n, type: card, at: { x: 0, y: 0, w: 3, h: 2 }, wells: { values: [Count of restricted_trades] } }\n");
            Files.writeString(reports.resolve("ds-two.report.yaml"), """
                    report: ds-two
                    title: Two tables
                    dataset: bi.lake_report_trades
                    links:
                      - fields: [restricted_trades.desk, lake_report_trades.desk]
                    pages:
                      - id: main
                        title: Main
                        visuals:
                          - { id: total, type: card, title: Notional, at: { x: 0, y: 0, w: 3, h: 2 }, wells: { values: [Sum of notional] } }
                          - { id: desk, type: slicer, title: Desk (restricted), dataset: bi.restricted_trades, at: { x: 3, y: 0, w: 3, h: 2 }, wells: { field: [restricted_trades.desk] }, format: { mode: list } }
                          - { id: book, type: slicer, title: Book (restricted), dataset: bi.restricted_trades, at: { x: 6, y: 0, w: 3, h: 2 }, wells: { field: [restricted_trades.book] }, format: { mode: list } }
                          - { id: by-desk, type: bar, title: Notional by desk, at: { x: 0, y: 2, w: 6, h: 4 }, wells: { axis: [lake_report_trades.desk], values: [Sum of notional] } }
                          - { id: by-book, type: donut, title: Restricted by book, dataset: bi.restricted_trades, at: { x: 6, y: 2, w: 6, h: 4 }, wells: { axis: [restricted_trades.book], values: [Sum of notional] } }
                    """);
            Files.writeString(reports.resolve("ds-pack.report.yaml"), "report: ds-pack\nmodel: \"dataset:pack.finance.trade\"\npages:\n  - id: main\n    visuals:\n"
                    + "      - { id: n, type: card, at: { x: 0, y: 0, w: 3, h: 2 }, wells: { values: [Count of trade] } }\n"
                    + "      - { id: by-desk, type: bar, at: { x: 0, y: 2, w: 6, h: 4 }, wells: { axis: [trade.desk], values: [Count of trade] } }\n");
            Files.writeString(reports.resolve("ds-run.report.yaml"), """
                    report: ds-run
                    title: A promoted run
                    model: "dataset:bi.lake_report_trades"
                    pages:
                      - id: main
                        title: Main
                        visuals:
                          - { id: total, type: card, title: Notional, at: { x: 0, y: 0, w: 3, h: 2 }, wells: { values: [Sum of notional] } }
                          - { id: by-desk, type: bar, title: Notional by desk, at: { x: 0, y: 2, w: 6, h: 4 }, wells: { axis: [lake_report_trades.desk], values: [Sum of notional] } }
                    """);
            com.ash.drishtiplatform.framework.server.analytics.items.TablesFolder.place(datasets.getParent(), "BiReportApiTest");
        } catch (java.io.IOException e) {
            throw new java.io.UncheckedIOException(e);
        }
    }

    String as(String user, String... roles) {
        return "Bearer " + tokens.mint(user, List.of(roles), 300);
    }

    String admin() {
        return as("drishti-dev-admin", "admin");
    }

    String rita() {
        return as("rita", "bi-risk");
    }

    String hana() {
        return as("hana", "desk-head");
    }

    String ann() {
        return as("ann", "bi-analyst");
    }

    String wes() {
        return as("wes", "report-author");
    }

    String nobi() {
        return as("nobi", "plain");
    }

    ResultActions call(String method, String path, String who, Object body) throws Exception {
        var req = switch (method) {
            case "POST" -> post(java.net.URI.create(path));
            case "PUT" -> put(java.net.URI.create(path));
            default -> get(java.net.URI.create(path));
        };
        req.header("Authorization", who);
        if (body != null) {
            req.contentType(MediaType.APPLICATION_JSON).content(body instanceof String s ? s : json.writeValueAsString(body));
        }
        return mvc.perform(req);
    }

    JsonNode ok(ResultActions r) throws Exception {
        var res = r.andReturn().getResponse();
        assertThat(res.getStatus()).as(res.getContentAsString()).isBetween(200, 299);
        return json.readTree(res.getContentAsString());
    }

    /** The measures a model declares (its implicit ones, such as Count of trades, left out). */
    static List<JsonNode> declared(JsonNode measures) {
        List<JsonNode> out = new ArrayList<>();
        measures.forEach(m -> {
            if (!m.path("implicit").asBoolean()) {
                out.add(m);
            }
        });
        return out;
    }

    void refused(ResultActions r, int status, String code) throws Exception {
        r.andExpect(status().is(status)).andExpect(jsonPath("$.code").value(code));
    }

    /** One visual under a state; the lake holds 2026-10-07 and 2026-10-08, so unless the state names dates the query reads the 8th. */
    /** The values a slicer lists, sorted, with the way it was served. */
    List<String> listed(String report, String visual, String state, String servedBy) throws Exception {
        com.fasterxml.jackson.databind.node.ObjectNode st = (com.fasterxml.jackson.databind.node.ObjectNode) json.readTree(state);
        st.putObject("dates").put("from", "2026-10-08").put("to", "2026-10-08");
        JsonNode a = ok(call("POST", "/api/v1/bi/reports/" + report + "/query", rita(), "{\"page\":\"main\",\"visual\":\"" + visual + "\",\"state\":" + st + "}"));
        assertThat(a.path("servedBy").asText()).isEqualTo(servedBy);
        List<String> out = new ArrayList<>();
        a.path("rows").forEach(r -> out.add(r.get(0).asText()));
        java.util.Collections.sort(out);
        return out;
    }

    JsonNode visual(String who, String page, String visual, String state) throws Exception {
        com.fasterxml.jackson.databind.node.ObjectNode st = (com.fasterxml.jackson.databind.node.ObjectNode) json.readTree(state);
        if (!st.has("dates")) {
            st.putObject("dates").put("from", "2026-10-08").put("to", "2026-10-08");
        }
        return ok(call("POST", "/api/v1/bi/reports/" + REPORT + "/query", who, "{\"page\":\"" + page + "\",\"visual\":\"" + visual + "\",\"state\":" + st + "}"));
    }

    static Map<String, Double> byFirst(JsonNode answer, int col) {
        Map<String, Double> out = new TreeMap<>();
        for (JsonNode row : answer.path("rows")) {
            out.put(row.get(0).asText(), row.get(col).asDouble());
        }
        return out;
    }

    static double notional(java.util.function.IntPredicate which, int days) {
        double sum = 0;
        for (int i = 0; i < 24; i++) {
            if (which.test(i)) {
                sum += 1000.0 * (i + 1);
            }
        }
        return sum;
    }

    @BeforeAll
    void setUp() throws Exception {
        role("bi-risk", List.of("bi"), true);
        role("desk-head", List.of("bi"), true);
        role("bi-analyst", List.of("bi"), false);
        role("report-author", List.of("bi", "bi-author"), false);
        role("plain", List.of(), false);
        for (String u : List.of("rita:bi-risk:", "hana:desk-head:DESK-A", "ann:bi-analyst:", "wes:report-author:", "nobi:plain:")) {
            String[] n = u.split(":", -1);
            mvc.perform(post("/api/v1/admin/users").header("Authorization", admin()).contentType(MediaType.APPLICATION_JSON)
                    .content(json.writeValueAsString(Map.of("username", n[0], "displayName", n[0], "email", n[0] + "@desk.test", "desk", n[2], "roles", List.of(n[1]),
                            "packs", List.of("finance"), "password", "long-enough-pass-1")))).andExpect(status().isCreated());
        }
    }

    void role(String name, List<String> bi, boolean raw) throws Exception {
        var r = mvc.perform(put("/api/v1/admin/role-definitions/" + name).header("Authorization", admin()).contentType(MediaType.APPLICATION_JSON)
                .content(json.writeValueAsString(Map.of("kinds", List.of("*"), "approve", false, "raw", raw, "bi", bi)))).andReturn().getResponse();
        assertThat(r.getStatus()).as(r.getContentAsString()).isEqualTo(200);
    }

    // ---- the tests ---------------------------------------------------------------------------------------------------

    @Test @Order(1)
    void aReportIsReadWithItsModelItsProblemsAndItsDatasetsFields() throws Exception {
        JsonNode r = ok(call("GET", "/api/v1/bi/reports/" + REPORT, rita(), null));
        assertThat(r.path("valid").asBoolean()).isTrue();
        assertThat(r.path("report").path("pages")).hasSize(2);
        assertThat(r.path("report").path("pages").get(0).path("visuals").get(2).path("hierarchy").asText()).isEqualTo("Desk and book");
        assertThat(r.path("dataset").path("datasets").get(0).path("alias").asText()).isEqualTo("trades");      // the report's model: its tables by alias
        assertThat(declared(r.path("dataset").path("measures"))).hasSize(6);
        assertThat(r.path("dataset").has("security")).as("a reader is not told the row rules of the dataset through the report").isFalse();
        refused(call("GET", "/api/v1/bi/reports/" + REPORT, nobi(), null), 403, "DRS-9002");
        refused(call("GET", "/api/v1/bi/reports/file:dataset:lake-report", rita(), null), 404, "DRS-9001");        // a dataset is not a report
        JsonNode broken = ok(call("GET", "/api/v1/bi/reports/file:report:broken", rita(), null));
        assertThat(broken.path("valid").asBoolean()).isFalse();
        assertThat(broken.path("problems").toString()).contains("DRS-9034");
    }

    @Test @Order(2)
    void aCardAndABarAddUpOnTheEngineAndTheRowsRulesDifferPerPerson() throws Exception {
        double all = notional(i -> true, 1);
        JsonNode card = visual(rita(), "main", "total", "{\"dates\":{\"from\":\"2026-10-08\"}}");
        assertThat(card.path("rows").get(0).get(0).asDouble()).isEqualTo(all);
        assertThat(card.path("query").path("measures").toString()).isEqualTo("[\"Notional\"]");
        JsonNode bar = visual(rita(), "main", "by-desk", "{}");
        assertThat(byFirst(bar, 1)).containsEntry("DESK-A", notional(i -> i % 3 == 0, 1)).containsEntry("DESK-B", notional(i -> i % 3 == 1, 1)).hasSize(3);
        assertThat(bar.path("meta").path("millis").asDouble()).isGreaterThanOrEqualTo(0);
        assertThat(byFirst(visual(hana(), "main", "by-desk", "{}"), 1)).as("a desk head sees only her desk").containsOnlyKeys("DESK-A");
        assertThat(visual(ann(), "main", "total", "{}").path("rows").get(0).get(0).asDouble()).as("the mask is on MTM, not notional").isEqualTo(all);
    }

    @Test @Order(3)
    void aSlicerFiltersTheOthersAndASelectionCrossFiltersOrHighlights() throws Exception {
        String usd = "{\"slicers\":{\"ccy\":[\"USD\"]}}";
        assertThat(visual(rita(), "main", "by-desk", usd).path("rows").get(0).get(1).asDouble()).isPositive();
        assertThat(byFirst(visual(rita(), "main", "by-ccy", usd), 1)).as("the slicer is on currency, and the chart by currency is filtered by it").containsOnlyKeys("USD");
        assertThat(byFirst(visual(rita(), "main", "ccy", usd), 0).keySet()).as("a slicer lists every value, not only the chosen").containsExactlyInAnyOrder("USD", "EUR");
        String pick = "{\"selections\":[{\"visual\":\"by-desk\",\"field\":\"trades.desk\",\"values\":[\"DESK-B\"]}]}";
        assertThat(visual(rita(), "main", "total", pick).path("rows").get(0).get(0).asDouble()).isEqualTo(notional(i -> i % 3 == 1, 1));
        assertThat(byFirst(visual(rita(), "main", "by-desk", pick), 1)).as("the selecting visual is not filtered by itself").hasSize(3);
        String highlight = "{\"selections\":[{\"visual\":\"by-desk\",\"field\":\"trades.desk\",\"values\":[\"DESK-B\"],\"highlight\":true}]}";
        JsonNode h = visual(rita(), "main", "by-ccy", highlight);
        assertThat(byFirst(h, 1)).as("the whole answer stays").hasSize(2);
        assertThat(byFirst(h.path("highlight"), 1).values().stream().mapToDouble(Double::doubleValue).sum()).isEqualTo(notional(i -> i % 3 == 1, 1));
    }

    /** A relative-date slicer (the server works its choice out into dates) and a range slicer with one end open filter like the old builder's did: no "'null' is not a relative window" (DRS-9155). */
    @Test @Order(91)
    void aRelativeDateSlicerAndAHalfOpenRangeSlicerFilterTheCard() throws Exception {
        String dated = REPORT.replace("lake-report", "dated-slicers");
        double all = notional(i -> true, 1);
        for (String state : new String[] {"{}", "{\"slicers\":{\"when\":{\"relative\":\"last-7-days\"}}}", "{\"slicers\":{\"when\":{\"from\":\"2026-10-02\",\"to\":\"2026-10-08\",\"day\":true}}}"}) {
            assertThat(askDated(dated, state, "total").path("rows").get(0).get(0).asDouble()).as(state).isEqualTo(all);
        }
        assertThat(askDated(dated, "{\"slicers\":{\"size\":{\"from\":\"12000\"}}}", "total").path("rows").get(0).get(0).asDouble()).as("a range from 12000 up").isEqualTo(notional(i -> i >= 11, 1));
        assertThat(askDated(dated, "{\"slicers\":{\"size\":{\"to\":\"3000\"}}}", "total").path("rows").get(0).get(0).asDouble()).as("a range up to 3000").isEqualTo(notional(i -> i <= 2, 1));
    }

    JsonNode askDated(String report, String state, String visual) throws Exception {
        com.fasterxml.jackson.databind.node.ObjectNode st = (com.fasterxml.jackson.databind.node.ObjectNode) json.readTree(state);
        st.putObject("dates").put("from", "2026-10-08").put("to", "2026-10-08");
        return ok(call("POST", "/api/v1/bi/reports/" + report + "/query", rita(), "{\"page\":\"main\",\"visual\":\"" + visual + "\",\"state\":" + st + "}"));
    }

    @Test @Order(4)
    void drillingDownTopNAndShowTheRowsGiveTheRightRows() throws Exception {
        JsonNode books = visual(rita(), "main", "by-desk", "{\"drill\":[\"DESK-A\"]}");
        assertThat(books.path("columns").get(0).path("name").asText()).isEqualTo("trades.book");
        assertThat(byFirst(books, 1).values().stream().mapToDouble(Double::doubleValue).sum()).isEqualTo(notional(i -> i % 3 == 0, 1));
        JsonNode top = visual(rita(), "main", "top2", "{}");
        assertThat(top.path("rowCount").asInt()).isEqualTo(2);
        assertThat(byFirst(top, 1)).containsOnlyKeys("DESK-C", "DESK-B");                         // the two largest notionals
        JsonNode rows = visual(rita(), "main", "by-desk", "{\"rows\":{\"field\":\"trades.desk\",\"values\":[\"DESK-B\"]},\"dates\":{\"from\":\"2026-10-08\"}}");
        assertThat(rows.path("rowCount").asInt()).isEqualTo(8);
        assertThat(rows.path("columns").get(0).path("name").asText()).isEqualTo("trades.id");
        JsonNode masked = visual(ann(), "main", "by-desk", "{\"rows\":true,\"limit\":3}");
        assertThat(masked.path("rowCount").asInt()).isEqualTo(3);
        assertThat(masked.path("meta").path("masked").toString()).contains("trades.mtm");
        JsonNode table = visual(rita(), "main", "rows", "{}");
        assertThat(table.path("rowCount").asInt()).as("the visual's own limit").isEqualTo(5);
    }

    @Test @Order(5)
    void badStateAndBadReferencesAreRefusedWithTheirCodes() throws Exception {
        String base = "/api/v1/bi/reports/" + REPORT + "/query";
        refused(call("POST", base, rita(), "{\"page\":\"nope\",\"visual\":\"total\"}"), 422, "DRS-9035");
        refused(call("POST", base, rita(), "{\"page\":\"main\",\"visual\":\"nope\"}"), 422, "DRS-9035");
        refused(call("POST", base, rita(), "{\"page\":\"main\",\"visual\":\"total\",\"state\":{\"slicers\":{\"zzz\":[\"x\"]}}}"), 422, "DRS-9035");
        refused(call("POST", base, rita(), "{\"page\":\"main\",\"visual\":\"total\",\"state\":[1]}"), 422, "DRS-9035");
        refused(call("POST", base, nobi(), "{\"page\":\"main\",\"visual\":\"total\"}"), 403, "DRS-9002");
        refused(call("POST", "/api/v1/bi/reports/file:report:broken/query", rita(), "{\"page\":\"p\",\"visual\":\"x\"}"), 422, "DRS-9034");
        refused(call("POST", base, rita(), "{\"page\":\"main\",\"visual\":\"total\",\"state\":{\"slicers\":{\"ccy\":[\"USD\"]},\"drill\":[\"x\"]}}"), 422, "DRS-9035");        // the card does not drill
    }

    @Test @Order(6)
    void anAuthorChecksDraftYamlFormatsItAndPreviewsAVisualButAReaderMayNot() throws Exception {
        String yaml = """
                report: draft
                model: lake-report@1
                pages:
                  - id: p
                    visuals:
                      - { id: a, type: bar, at: { x: 0, y: 0, w: 6, h: 4 }, wells: { axis: [trades.desk], values: [Notional, trades.mtm] } }
                      - { id: b, type: shape, at: { x: 6, y: 0, w: 6, h: 4 } }
                """;
        refused(call("POST", "/api/v1/bi/reports/validate", rita(), Map.of("yaml", yaml)), 403, "DRS-9002");
        JsonNode v = ok(call("POST", "/api/v1/bi/reports/validate", wes(), Map.of("yaml", yaml, "quality", true)));
        assertThat(v.path("valid").asBoolean()).isFalse();
        assertThat(v.path("problems").toString()).contains("DRS-9032").contains("DRS-9033").contains("A11Y");
        JsonNode good = ok(call("POST", "/api/v1/bi/reports/validate", wes(), Map.of("yaml", yaml.replace(", trades.mtm", "").replace("type: shape", "type: card, wells: { values: [MTM] }"))));
        assertThat(good.path("valid").asBoolean()).isTrue();
        JsonNode written = ok(call("POST", "/api/v1/bi/reports/format", wes(), Map.of("report", good.path("report"))));
        assertThat(written.path("yaml").asText()).contains("report: draft").contains("pages:");
        JsonNode again = ok(call("POST", "/api/v1/bi/reports/validate", wes(), Map.of("yaml", written.path("yaml").asText())));
        assertThat(again.path("report")).isEqualTo(good.path("report"));
        String goodYaml = yaml.replace(", trades.mtm", "").replace("type: shape", "type: card, wells: { values: [MTM] }");
        JsonNode preview = ok(call("POST", "/api/v1/bi/reports/query", wes(), Map.of("yaml", goodYaml, "page", "p", "visual", "a", "state", Map.of("dates", Map.of("from", "2026-10-08")))));
        assertThat(preview.path("rowCount").asInt()).isGreaterThan(0);
        refused(call("POST", "/api/v1/bi/reports/query", rita(), Map.of("yaml", goodYaml, "page", "p", "visual", "a")), 403, "DRS-9002");
        JsonNode cat = ok(call("GET", "/api/v1/bi/reports/catalogue", rita(), null));
        assertThat(cat.path("visuals").has("waterfall")).isTrue();
        assertThat(cat.path("reserved").toString()).contains("shape").doesNotContain("python").doesNotContain("entity-view");
        assertThat(declared(ok(call("GET", "/api/v1/bi/reports/dataset?ref=lake-report", wes(), null)).path("measures"))).hasSize(6);
        refused(call("GET", "/api/v1/bi/reports/dataset?ref=lake-report", rita(), null), 403, "DRS-9002");
        refused(call("GET", "/api/v1/bi/reports/dataset?ref=nope", wes(), null), 422, "DRS-9034");
    }

    @Test @Order(6)
    void aPublishedReportReadsItsDatasetWithItsPublishersGrantsButADraftOnlyWithItsAuthorsOwn() throws Exception {
        // the dataset is in the catalogue for bi-risk only: ann (an analyst) cannot find it, yet the published report over it answers her, as her
        JsonNode viaReport = ok(call("POST", "/api/v1/bi/reports/file:report:uses-restricted/query", ann(),
                "{\"page\":\"p\",\"visual\":\"n\",\"state\":{\"dates\":{\"from\":\"2026-10-08\",\"to\":\"2026-10-08\"}}}"));
        assertThat(viaReport.path("rows").get(0).get(0).asInt()).isEqualTo(24);
        refused(call("GET", "/api/v1/bi/datasets/file:table:bi.restricted_trades", ann(), null), 404, "DRS-9001");
        // a draft naming it, from an author who may not read it, does not find it
        String draft = "report: d\nmodel: restricted@1\npages:\n  - id: p\n    visuals: []\n";
        assertThat(ok(call("POST", "/api/v1/bi/reports/validate", wes(), Map.of("yaml", draft))).path("problems").toString()).contains("DRS-9151").contains("no model 'restricted'");
        refused(call("GET", "/api/v1/bi/reports/dataset?ref=restricted", wes(), null), 422, "DRS-9034");
    }

    @Test @Order(7)
    void aReportDraftIsPrivateAndPublishingChecksItsStructure() throws Exception {
        String yaml = "report: mine\nmodel: lake-report@1\npages:\n  - id: p\n    visuals:\n      - { id: a, type: card, at: { x: 0, y: 0, w: 3, h: 2 }, wells: { values: [Trades] } }\n";
        JsonNode item = ok(call("POST", "/api/v1/bi/workspaces/me/items", wes(), Map.of("kind", "report", "title", "My report", "body", yaml)));
        String id = item.path("id").asText();
        refused(call("POST", "/api/v1/bi/reports/" + id + "/query", rita(), "{\"page\":\"p\",\"visual\":\"a\"}"), 404, "DRS-9001");
        assertThat(ok(call("POST", "/api/v1/bi/reports/" + id + "/query", wes(), "{\"page\":\"p\",\"visual\":\"a\",\"state\":{\"dates\":{\"from\":\"2026-10-08\"}}}")).path("rows").get(0).get(0).asDouble()).isEqualTo(24.0);
        String shared = ok(call("POST", "/api/v1/bi/workspaces", wes(), Map.of("name", "Report desk", "description", "Reports"))).path("id").asText();
        ok(call("POST", "/api/v1/bi/items/" + id + "/move", wes(), Map.of("workspace", shared)));
        ok(call("PUT", "/api/v1/bi/items/" + id, wes(), Map.of("body", "report: mine\npages: []\n")));
        refused(call("POST", "/api/v1/bi/items/" + id + "/publish", wes(), Map.of()), 422, "DRS-9030");
        ok(call("PUT", "/api/v1/bi/items/" + id, wes(), Map.of("body", yaml)));
        ok(call("POST", "/api/v1/bi/items/" + id + "/publish", wes(), Map.of()));
    }

    // ---- the visuals of wave 3: true totals, distributions, the map ----------------------------------------------------

    static final String DRAFT_HEAD = "report: d\nmodel: lake-report@1\npages:\n  - id: p\n    visuals:\n";

    JsonNode draft(String who, String visualYaml, String visual, String state) throws Exception {
        Map<String, Object> body = Map.of("yaml", DRAFT_HEAD + "      - " + visualYaml + "\n", "page", "p", "visual", visual, "state", json.readTree(state));
        return ok(call("POST", "/api/v1/bi/reports/query", who, body));
    }

    static final String DAY = "{\"dates\":{\"from\":\"2026-10-08\",\"to\":\"2026-10-08\"}}";
    static final String AT = ", at: { x: 0, y: 0, w: 12, h: 6 }";

    @Test @Order(8)
    void aMatrixCarriesThePivotEnginesTotalsForEveryMeasure() throws Exception {
        JsonNode a = draft(wes(), "{ id: m, type: matrix" + AT + ", wells: { rows: [trades.desk], columns: [trades.currency], values: [Notional, Average notional, Largest] }, format: { subtotals: true } }", "m", DAY);
        JsonNode totals = a.path("totals");
        assertThat(totals).isNotEmpty();
        JsonNode grand = null;
        JsonNode perDesk = null;
        for (JsonNode t : totals) {
            if (t.path("by").isEmpty()) {
                grand = t;
            } else if (t.path("by").toString().equals("[\"trades.desk\"]")) {
                perDesk = t;
            }
        }
        assertThat(grand).isNotNull();
        assertThat(grand.path("columns").toString()).isEqualTo("[\"Notional\",\"Average notional\",\"Largest\"]");   // every measure: the pivot engine's
        assertThat(grand.path("rows").get(0).get(0).asDouble()).isEqualTo(notional(i -> true, 1), org.assertj.core.data.Offset.offset(1e-6));
        assertThat(grand.path("rows").get(0).get(1).asDouble()).isEqualTo(notional(i -> true, 1) / 24, org.assertj.core.data.Offset.offset(1e-9));
        assertThat(grand.path("rows").get(0).get(2).asDouble()).isEqualTo(24000.0);                               // a largest is a largest, not a sum of largests
        assertThat(a.path("rows").size()).isEqualTo(6);
        // the rows of the matrix itself are untouched, and a person without the raw power gets totals under the same rules as the rows
        String hanaTotals = draft(wes(), "{ id: m, type: table" + AT + ", wells: { columns: [trades.desk, Trades, Average notional] }, format: { totals: true } }", "m", DAY).path("totals").toString();
        assertThat(hanaTotals).contains("Trades").contains("Average notional");
        JsonNode plain = draft(wes(), "{ id: m, type: matrix" + AT + ", wells: { rows: [trades.desk], values: [Average notional] } }", "m", DAY);
        assertThat(plain.path("totals").get(0).path("by").isEmpty()).as("a matrix's grand total is the engine's, subtotals or not").isTrue();
        assertThat(plain.path("totals").get(0).path("rows").get(0).get(0).asDouble()).isEqualTo(notional(i -> true, 1) / 24,
                org.assertj.core.data.Offset.offset(1e-9));
    }

    @Test @Order(9)
    void aHistogramAndABoxPlotCameBackBinnedAndSummarisedByTheServer() throws Exception {
        JsonNode h = draft(wes(), "{ id: h, type: histogram" + AT + ", wells: { axis: [trades.tradeId], values: [Notional] }, format: { bins: 4 } }", "h", DAY);
        assertThat(h.path("columns").get(0).path("name").asText()).isEqualTo("bin");
        assertThat(h.path("rows").size()).isEqualTo(4);
        long total = 0;
        for (JsonNode r : h.path("rows")) {
            total += r.get(1).asLong();
        }
        assertThat(total).isEqualTo(24);                                                                          // every trade is in one bar
        assertThat(h.path("rows").get(0).get(1).asLong()).isEqualTo(6);                                           // notional 1000..24000 in four equal bands: 6 each
        JsonNode b = draft(wes(), "{ id: b, type: box" + AT + ", wells: { axis: [trades.desk], details: [trades.tradeId], values: [Notional] } }", "b", DAY);
        assertThat(b.path("rows").size()).isEqualTo(3);
        assertThat(b.path("columns").get(3).path("name").asText()).isEqualTo("median");
        for (JsonNode r : b.path("rows")) {
            assertThat(r.get(6).asLong()).isEqualTo(8);
            assertThat(r.get(1).asDouble()).isLessThanOrEqualTo(r.get(3).asDouble());
            assertThat(r.get(3).asDouble()).isLessThanOrEqualTo(r.get(5).asDouble());
        }
        // a masked measure (the author lacks raw: mtm is masked) has no bars and no boxes, and says so
        JsonNode masked = draft(wes(), "{ id: h, type: histogram" + AT + ", wells: { axis: [trades.tradeId], values: [MTM] } }", "h", DAY);
        assertThat(masked.path("rows")).isEmpty();
        assertThat(masked.path("meta").path("masked").toString()).contains("MTM");
    }

    @Test @Order(10)
    void theNewVisualsAreInTheCatalogueAndAMapNeedsAPlace() throws Exception {
        JsonNode cat = ok(call("GET", "/api/v1/bi/reports/catalogue", wes(), null));
        for (String t : List.of("map", "funnel", "histogram", "box", "bubble")) {
            assertThat(cat.path("visuals").has(t)).as(t).isTrue();
            assertThat(cat.path("reserved").toString()).doesNotContain("\"" + t + "\"");
        }
        assertThat(cat.path("visuals").path("map").path("wells").has("latitude")).isTrue();
        JsonNode v = ok(call("POST", "/api/v1/bi/reports/validate", wes(), Map.of("yaml", DRAFT_HEAD + "      - { id: m, type: map" + AT + ", wells: { values: [Trades] } }\n")));
        assertThat(v.path("valid").asBoolean()).isFalse();
        assertThat(v.path("problems").toString()).contains("a country code");
    }

    @Test @Order(98)
    void oneBadVisualIsOneErrorAndTheOthersStillDraw() throws Exception {
        String base = "/api/v1/bi/reports/file:report:one-bad/query";
        assertThat(ok(call("POST", base, rita(), "{\"page\":\"p\",\"visual\":\"good\"}")).path("rows").get(0).get(0).asDouble()).isPositive();
        refused(call("POST", base, rita(), "{\"page\":\"p\",\"visual\":\"bad\"}"), 422, "DRS-9034");
    }

    @Test @Order(11)
    void aTimeIntelligenceMeasureAnswersThroughAVisualAsOfTheEndOfTheDates() throws Exception {
        JsonNode card = draft(wes(), "{ id: c, type: card" + AT + ", wells: { values: [Notional ytd] } }", "c", DAY);
        assertThat(card.path("rows").get(0).get(0).asDouble()).isEqualTo(notional(i -> true, 1));               // every trade is dated this year, up to the 8th
        JsonNode ds = ok(call("GET", "/api/v1/bi/datasets/file:table:bi.lake_report_trades", wes(), null));
        assertThat(ds.path("refresh").path("scheduled").asBoolean()).isFalse();
        assertThat(ds.path("refresh").path("calendar").asText()).isNotEmpty();
        assertThat(ok(call("GET", "/api/v1/bi/datasets/file:table:bi.lake_report_trades/refresh", rita(), null)).path("scheduled").asBoolean()).isFalse();
    }

    /** A9b: one page of a report is ONE ViewModel; each visual in it is the answer the per-visual route gives (one answer builder); a slicer is a control of its controls row. */
    @Test @Order(13)
    void aPageIsOneViewModelOfTheSameAnswersWithItsSlicersAsControls() throws Exception {
        String dates = "{\"dates\":{\"from\":\"2026-10-08\",\"to\":\"2026-10-08\"}}";
        JsonNode page = ok(call("POST", "/api/v1/bi/reports/" + REPORT + "/pages/main/view", rita(), "{\"state\":" + dates + "}"));
        JsonNode view = page.path("view");
        List<String> panels = new ArrayList<>();
        view.path("panels").forEach(p -> panels.add(p.path("id").asText()));
        assertThat(panels).as("every visual of the page but its slicer, in the page's order").containsExactly("total", "by-desk", "by-ccy", "top2", "rows", "pgrid");
        assertThat(page.path("errors").size()).as(page.path("errors").toString()).isZero();
        assertThat(view.path("datasets").size()).as("the panels' rows in one dataset map").isPositive();
        assertThat(view.path("layout").path("areas").size()).as("the page's grid as the painter's picture").isPositive();
        JsonNode ctl = view.path("controls").get(0);
        String id = page.path("controlIds").path("ccy").asText();
        assertThat(ctl.path("id").asText()).isEqualTo(id);
        assertThat(ctl.path("kind").asText()).isEqualTo("multi-select");
        List<String> options = new ArrayList<>();
        ctl.path("options").forEach(o -> options.add(o.path("value").asText()));
        assertThat(options).as("the slicer's values are the control's options").containsExactly("EUR", "USD");
        for (String v : List.of("by-desk", "by-ccy", "total")) {
            assertThat(page.path("answers").path(v).path("rows")).as(v + ": the page's answer is the per-visual route's").isEqualTo(visual(rita(), "main", v, "{}").path("rows"));
        }

        JsonNode usd = ok(call("POST", "/api/v1/bi/reports/" + REPORT + "/pages/main/view", rita(), "{\"state\":" + dates + ",\"controls\":{\"" + id + "\":\"USD\"}}"));
        assertThat(byFirst(usd.path("answers").path("by-ccy"), 1)).as("the control's value is the slicer's choice").containsOnlyKeys("USD");
        assertThat(usd.path("answers").path("by-ccy").path("rows")).isEqualTo(visual(rita(), "main", "by-ccy", "{\"slicers\":{\"ccy\":[\"USD\"]}}").path("rows"));
        assertThat(usd.path("view").path("controls").get(0).path("values").get(0).asText()).as("the control says the choice the panels were asked under").isEqualTo("USD");
        assertThat(usd.path("view").path("controls").get(0).path("options").size()).as("a slicer never narrows its own list").isEqualTo(2);

        JsonNode drilled = ok(call("POST", "/api/v1/bi/reports/" + REPORT + "/pages/main/view", rita(), "{\"state\":" + dates + ",\"visuals\":{\"by-desk\":{\"drill\":[\"DESK-A\"]}}}"));
        assertThat(drilled.path("answers").path("by-desk").path("rows")).as("a visual's own part of the state (its drill path)").isEqualTo(visual(rita(), "main", "by-desk", "{\"drill\":[\"DESK-A\"]}").path("rows"));
        assertThat(drilled.path("answers").path("total").path("rows")).isEqualTo(page.path("answers").path("total").path("rows"));

        JsonNode hers = ok(call("POST", "/api/v1/bi/reports/" + REPORT + "/pages/main/view", hana(), "{\"state\":" + dates + "}"));
        assertThat(byFirst(hers.path("answers").path("by-desk"), 1)).as("each reader gets their own rows: nothing is shared between calls").containsOnlyKeys("DESK-A");
        refused(call("POST", "/api/v1/bi/reports/" + REPORT + "/pages/nope/view", rita(), "{}"), 422, "DRS-9035");
        refused(call("POST", "/api/v1/bi/reports/" + REPORT + "/pages/main/view", rita(), "{\"controls\":[1]}"), 422, "DRS-9035");
    }

    /** A9b ruling 1: {@code panels: []} answers the controls row only (no visual is asked; a control reads no panel); a listed visual is the only one answered and read. */
    @Test @Order(13)
    void panelsAnswersOnlyTheListedVisualsAndTheEmptyListIsTheControlsRowOnly() throws Exception {
        String dates = "{\"dates\":{\"from\":\"2026-10-08\",\"to\":\"2026-10-08\"}}";
        JsonNode row = ok(call("POST", "/api/v1/bi/reports/" + REPORT + "/pages/main/view", rita(), "{\"state\":" + dates + ",\"panels\":[]}"));
        assertThat(row.path("view").path("panels").size()).as("no visual is answered: the controls row only").isZero();
        assertThat(row.path("answers").size()).as(row.path("answers").toString()).isZero();
        assertThat(row.path("errors").size()).as(row.path("errors").toString()).isZero();
        JsonNode ctl = row.path("view").path("controls").get(0);
        String id = row.path("controlIds").path("ccy").asText();
        assertThat(ctl.path("id").asText()).isEqualTo(id);
        assertThat(ctl.path("reads").size()).as("a control reads only the panels answered").isZero();
        List<String> options = new ArrayList<>();
        ctl.path("options").forEach(o -> options.add(o.path("value").asText()));
        assertThat(options).as("the slicer is still answered: its values are the control's options").containsExactly("EUR", "USD");

        JsonNode usd = ok(call("POST", "/api/v1/bi/reports/" + REPORT + "/pages/main/view", rita(), "{\"state\":" + dates + ",\"panels\":[],\"controls\":{\"" + id + "\":\"USD\"}}"));
        assertThat(usd.path("slicers").path("ccy").get(0).asText()).as("the resolved slicers the page sends its visuals").isEqualTo("USD");
        assertThat(usd.path("answers").size()).isZero();

        JsonNode one = ok(call("POST", "/api/v1/bi/reports/" + REPORT + "/pages/main/view", rita(), "{\"state\":" + dates + ",\"panels\":[\"total\"]}"));
        List<String> panels = new ArrayList<>();
        one.path("view").path("panels").forEach(p -> panels.add(p.path("id").asText()));
        assertThat(panels).containsExactly("total");
        assertThat(one.path("answers").fieldNames()).toIterable().containsExactly("total");
        List<String> reads = new ArrayList<>();
        one.path("view").path("controls").get(0).path("reads").forEach(r -> reads.add(r.asText()));
        assertThat(reads).as("reads limited to the answered panels").containsExactly("total");
        assertThat(one.path("answers").path("total").path("rows")).isEqualTo(visual(rita(), "main", "total", "{}").path("rows"));

        refused(call("POST", "/api/v1/bi/reports/" + REPORT + "/pages/main/view", rita(), "{\"panels\":\"total\"}"), 422, "DRS-9035");
        refused(call("POST", "/api/v1/bi/reports/" + REPORT + "/pages/main/view", rita(), "{\"panels\":[\"nope\"]}"), 422, "DRS-9035");
    }

    /** C15 (A13 D2b, the i12 part): a saved item whose body is a Sutra is not an old report; the page view and the query refuse it in words that name the canvas, never a 500 or an empty page. */
    @Test @Order(13)
    void aSutraItemGetsAWordedRefusalOnThePageViewAndOnQueryNamingTheCanvas() throws Exception {
        String sutra = "rachana: 1.8\nsutra: canvas-made\nversion: 1\nlibraries: [core@1]\ndata:\n  orders: { rows: [ { ORDER_ID: A1, AMT_USD: 120 } ] }\npanels:\n  - use: core/data-table@1\n    with:\n      data: orders\n";
        String id = ok(call("POST", "/api/v1/bi/workspaces/me/items", wes(), Map.of("kind", "report", "title", "Canvas made", "body", sutra))).path("id").asText();
        for (String route : List.of("/pages/main/view", "/query")) {
            var r = call("POST", "/api/v1/bi/reports/" + id + route, wes(), "{\"page\":\"main\",\"visual\":\"a\"}").andReturn().getResponse();
            assertThat(r.getStatus()).as(route + ": " + r.getContentAsString()).isBetween(400, 499);
            JsonNode body = json.readTree(r.getContentAsString());
            assertThat(body.path("code").asText()).as(route + ": a code, not a bare error").startsWith("DRS-");
            assertThat(body.path("detail").asText()).as(route + ": the refusal's words (a ProblemDetail's detail)").contains("Sutra").contains("canvas");
        }
    }

    // ---- what the fold switch-over carries: served as the Sutra, with the report path's features ------------------------------------

    static final String BOTH_DAYS = "{\"dates\":{\"from\":\"2026-10-07\",\"to\":\"2026-10-08\"}}";

    @Test @Order(12)
    void aVisualAndASlicerAreServedAsTheirSutra() throws Exception {
        assertThat(visual(rita(), "main", "total", "{}").path("servedBy").asText()).isEqualTo("sutra");
        assertThat(visual(rita(), "main", "ccy", "{}").path("servedBy").asText()).isEqualTo("sutra");
        assertThat(visual(rita(), "main", "total", "{\"rows\":{\"field\":\"trades.desk\",\"values\":[\"DESK-A\"]}}").path("servedBy").asText()).as("the rows behind a mark are the Sutra's too").isEqualTo("sutra");
    }

    /** P2: every kind that moved from the bridge and the old painter is served with the ViewModel Rachana binds over its rows, whose figures are the answer's. */
    @Test @Order(11)
    void everyMovedKindIsTheViewModelOfTheAnswersRows() throws Exception {
        for (String[] k : new String[][] {{"card", "metric"}, {"kpi", "metric"}, {"multi", "table"}, {"table", "table"}, {"waterfall", "waterfall"}, {"treemap", "treemap"}, {"sun", "tree"}}) {
            JsonNode a = ok(call("POST", "/api/v1/bi/reports/file:report:painter-kinds/query", rita(), "{\"page\":\"main\",\"visual\":\"" + k[0] + "\",\"state\":{\"dates\":{\"from\":\"2026-10-08\",\"to\":\"2026-10-08\"}}}"));
            assertThat(a.path("paintedBy").asText()).as(k[0]).isEqualTo("sutra");
            JsonNode panel = a.path("view").path("panels").get(0);
            assertThat(panel.path("kind").asText()).as(k[0]).isEqualTo(k[1]);
            assertThat(panel.path("error").isMissingNode() || panel.path("error").isNull()).as(k[0] + " " + panel.path("error")).isTrue();
        }
    }

    /** P5 step 2: data bars and the engine's totals are the table's own words (Cell.bar, totalFrom), not a reason for the old painter. */
    @Test @Order(11)
    void aTableWithDataBarsAndTotalsIsTheViewModelsToo() throws Exception {
        JsonNode a = ok(call("POST", "/api/v1/bi/reports/file:report:painter-kinds/query", rita(), "{\"page\":\"main\",\"visual\":\"bars\",\"state\":{\"dates\":{\"from\":\"2026-10-08\",\"to\":\"2026-10-08\"}}}"));
        assertThat(a.path("paintedBy").asText()).isEqualTo("sutra");
        JsonNode table = a.path("view").path("panels").get(0).path("data");
        assertThat(table.path("rows").get(0).path("cells").get(1).path("bar").isNumber()).as("the data bar").isTrue();
        assertThat(table.path("total").path("cells").get(1).path("text").asText()).as("the engine's total of Notional, as the old page footed it").isNotBlank();
    }

    /** P5 step 2: the gauge is the ViewModel's dial (language 1.7: min, show, tone), printing the value in the measure's format. */
    @Test @Order(11)
    void theGaugeIsTheViewModelDialOfTheAnswersFirstRow() throws Exception {
        JsonNode a = ok(call("POST", "/api/v1/bi/reports/file:report:painter-kinds/query", rita(), "{\"page\":\"main\",\"visual\":\"gauge\",\"state\":{\"dates\":{\"from\":\"2026-10-08\",\"to\":\"2026-10-08\"}}}"));
        assertThat(a.path("paintedBy").asText()).isEqualTo("sutra");
        JsonNode dial = a.path("view").path("panels").get(0);
        assertThat(dial.path("kind").asText()).isEqualTo("gauge");
        assertThat(dial.path("data").path("tone").asText()).as("the old dial was one colour: the painter's own thresholds stay off").isEqualTo("link");
    }

    /** P2: a card and a table are painted from the ViewModel Rachana binds over the answer's rows: the cell text is the server's, and the rows are the answer's. */
    @Test @Order(11)
    void aCardAndATableAreTheViewModelOfTheAnswersRows() throws Exception {
        JsonNode card = visual(rita(), "main", "total", "{}");
        assertThat(card.path("paintedBy").asText()).isEqualTo("sutra");
        JsonNode metric = card.path("view").path("panels").get(0);
        assertThat(metric.path("kind").asText()).isEqualTo("metric");
        assertThat(metric.path("data").path("value").path("text").asText()).as("the server's text, grouped as the old page printed a plain number").isEqualTo("300,000");
        JsonNode table = visual(rita(), "main", "rows", "{}");
        assertThat(table.path("paintedBy").asText()).isEqualTo("sutra");
        JsonNode shown = table.path("view").path("panels").get(0);
        assertThat(shown.path("kind").asText()).isEqualTo("table");
        assertThat(shown.path("data").path("rows").size()).isEqualTo(table.path("rows").size());
        assertThat(shown.path("data").path("rows").get(0).path("cells").size()).isEqualTo(table.path("columns").size());
        assertThat(table.path("viewFields").size()).isEqualTo(table.path("columns").size());
    }

    /** The value lists the old builder gave (checked on the old builder before it was retired for slicers), for two reports and seven slicer states. */
    @Test @Order(12)
    void aSlicerListsTheSameValuesAsTheOldBuilderDid() throws Exception {
        String lake = "file:report:lake-report";
        assertThat(listed(lake, "ccy", "{}", "sutra")).containsExactly("EUR", "USD");
        assertThat(listed(lake, "ccy", "{\"slicers\":{\"ccy\":[\"USD\"]}}", "sutra")).as("a slicer never narrows its own list").containsExactly("EUR", "USD");
        String two = "file:report:slicer-lists";
        assertThat(listed(two, "book", "{}", "sutra")).as("the report's filter narrows the list").containsExactly("BOOK-1", "BOOK-2");
        assertThat(listed(two, "desk", "{}", "sutra")).containsExactly("DESK-A", "DESK-B");
        assertThat(listed(two, "book", "{\"slicers\":{\"desk\":[\"DESK-B\"]}}", "sutra")).as("another slicer's choice narrows it").containsExactly("BOOK-2");
        assertThat(listed(two, "desk", "{\"slicers\":{\"desk\":[\"DESK-B\"]}}", "sutra")).containsExactly("DESK-A", "DESK-B");
        assertThat(listed(two, "desk", "{\"slicers\":{\"book\":[\"BOOK-1\"]}}", "sutra")).containsExactly("DESK-A");
        assertThat(listed(two, "bookb", "{}", "sutra")).as("a slicer's own filters narrow its list, as they did on the old builder").containsExactly("BOOK-2");
        assertThat(listed(two, "bookb", "{\"slicers\":{\"desk\":[\"DESK-A\"]}}", "sutra")).as("and another slicer's choice narrows it further").isEmpty();
    }

    @Test @Order(13)
    void explainIsPassedToTheModelLayerForAnAuthorOnly() throws Exception {
        String visual = "{ id: c, type: card" + AT + ", wells: { values: [Notional] } }";
        Map<String, Object> body = Map.of("yaml", DRAFT_HEAD + "      - " + visual + "\n", "page", "p", "visual", "c", "state", json.readTree(DAY));
        JsonNode plain = ok(call("POST", "/api/v1/bi/reports/query", wes(), body));
        JsonNode explained = ok(call("POST", "/api/v1/bi/reports/query?explain=true", wes(), body));
        assertThat(plain.path("servedBy").asText()).isEqualTo("sutra");
        assertThat(explained.path("servedBy").asText()).isEqualTo("sutra");
        assertThat(plain.path("meta").path("sql").asText()).as("the SQL is the author's view of an explained query").isEmpty();
        assertThat(explained.path("meta").path("sql").asText()).as("the explained query shows what ran").contains("SELECT").contains("Notional");
        assertThat(explained.path("rows")).isEqualTo(plain.path("rows"));
        JsonNode reader = ok(call("POST", "/api/v1/bi/reports/" + REPORT + "/query?explain=true", rita(), "{\"page\":\"main\",\"visual\":\"total\",\"state\":" + DAY + "}"));
        assertThat(reader.path("meta").path("sql").asText()).as("a reader is never given the SQL").isEmpty();
    }

    @Test @Order(14)
    void aCutAnswerSaysHowManyRowsThereAreInAllAndShowAllHonoursTheReadersLimit() throws Exception {
        JsonNode cut = visual(rita(), "main", "rows", "{}");                                                       // the report's table: limit 5, 24 trades on the 8th
        assertThat(cut.path("rows").size()).isEqualTo(5);
        assertThat(cut.path("limit").asInt()).isEqualTo(5);
        assertThat(cut.path("truncated").asBoolean()).isTrue();
        assertThat(cut.path("total").asInt()).isEqualTo(24);
        assertThat(cut.path("totalMore").asBoolean()).isFalse();
        JsonNode all = visual(rita(), "main", "rows", "{\"limit\":100}");                                         // "Show all"
        assertThat(all.path("rows").size()).isEqualTo(24);
        assertThat(all.path("truncated").asBoolean()).isFalse();
        assertThat(all.path("total").isMissingNode()).isTrue();
        assertThat(visual(rita(), "main", "rows", "{\"limit\":3}").path("rows").size()).as("fewer than the visual's own").isEqualTo(3);
        assertThat(all.path("servedBy").asText()).isEqualTo("sutra");
    }

    @Test @Order(15)
    void aTimeSeriesThatDoesNotFitIsAskedAgainByPeriodAndTheAxisKeepsItsName() throws Exception {
        String axis = "wells: { axis: [trades.tradeDate], values: [Notional] }";
        JsonNode auto = draft(wes(), "{ id: ts, type: line" + AT + ", " + axis + ", limit: 1 }", "ts", BOTH_DAYS);      // two days, one row allowed: by week (both days are one week)
        assertThat(auto.path("period").asText()).isEqualTo("week");
        assertThat(auto.path("rows").size()).isEqualTo(1);
        assertThat(auto.path("columns").get(0).path("name").asText()).as("the axis keeps its own name").isEqualTo("trades.tradeDate");
        JsonNode whole = draft(wes(), "{ id: ts, type: line" + AT + ", " + axis + " }", "ts", BOTH_DAYS);                                    // it fits: asked as it is, by day
        double days = 0;
        for (JsonNode r : whole.path("rows")) {
            days += r.get(1).asDouble();
        }
        assertThat(whole.path("period").isMissingNode()).isTrue();
        assertThat(days).isPositive();
        assertThat(auto.path("rows").get(0).get(1).asDouble()).as("the week holds what its days hold").isEqualTo(days);
        assertThat(auto.path("total").isMissingNode()).isTrue();
        assertThat(auto.path("highlight").isNull()).isTrue();
        JsonNode day = draft(wes(), "{ id: ts, type: line" + AT + ", " + axis + ", limit: 1, format: { period: day } }", "ts", BOTH_DAYS);     // "never bucket": counted instead
        assertThat(day.path("period").isMissingNode()).isTrue();
        assertThat(day.path("rows").size()).isEqualTo(1);
        assertThat(day.path("total").asInt()).as("the rows in all, counted").isEqualTo(whole.path("rows").size());
        assertThat(day.path("truncated").asBoolean()).isTrue();
        JsonNode month = draft(wes(), "{ id: ts, type: column" + AT + ", " + axis + ", format: { period: month } }", "ts", BOTH_DAYS);         // a fixed period is always that period
        assertThat(month.path("period").asText()).isEqualTo("month");
        assertThat(month.path("rows").size()).isEqualTo(1);
    }

    @Test @Order(16)
    void aSunburstWithAColourMeasureCarriesTheAnswerOfEachPrefixOfItsFields() throws Exception {
        JsonNode a = draft(wes(), "{ id: s, type: sunburst" + AT + ", wells: { axis: [trades.desk, trades.book], values: [Notional], colour: [Average notional] } }", "s", DAY);
        assertThat(a.path("servedBy").asText()).isEqualTo("sutra");
        assertThat(a.path("levels").size()).as("one answer for the prefix [desk]").isEqualTo(1);
        JsonNode level = a.path("levels").get(0);
        assertThat(level.path("rows").size()).isEqualTo(3);
        assertThat(level.path("columns").size()).isEqualTo(a.path("columns").size() - 1);
        JsonNode plain = draft(wes(), "{ id: s, type: sunburst" + AT + ", wells: { axis: [trades.desk, trades.book], values: [Notional] } }", "s", DAY);
        assertThat(plain.path("levels").isMissingNode()).as("no colour measure, no levels").isTrue();
    }

    // ---- one LoweredHost.rows: the rows behind a mark, a table read whole for a file, the Arrow stream ----------------------------------

    /** What an answer's rows are, in short: the columns, the count and a hash of the rows (the rows themselves were compared on the old builder before it was retired for them). */
    static String rec(JsonNode a) throws Exception {
        java.security.MessageDigest sha = java.security.MessageDigest.getInstance("SHA-256");
        StringBuilder cols = new StringBuilder();
        a.path("columns").forEach(c -> cols.append(c.path("name").asText()).append(c.path("masked").asBoolean() ? "*" : "").append(','));
        return cols + "|" + a.path("rows").size() + "|" + java.util.HexFormat.of().formatHex(sha.digest(a.path("rows").toString().getBytes(StandardCharsets.UTF_8))).substring(0, 16);
    }

    static String hash(byte[] b) throws Exception {
        return java.util.HexFormat.of().formatHex(java.security.MessageDigest.getInstance("SHA-256").digest(b)).substring(0, 16);
    }

    JsonNode ask(String report, String who, String visual, String state) throws Exception {
        com.fasterxml.jackson.databind.node.ObjectNode st = (com.fasterxml.jackson.databind.node.ObjectNode) json.readTree(state);
        if (!st.has("dates")) {
            st.putObject("dates").put("from", "2026-10-08").put("to", "2026-10-08");
        }
        return ok(call("POST", "/api/v1/bi/reports/" + report + "/query", who, "{\"page\":\"main\",\"visual\":\"" + visual + "\",\"state\":" + st + "}"));
    }

    static final String LAKE = "file:report:lake-report";
    static final String TWO = "file:report:slicer-lists";

    @Test @Order(17)
    void theRowsBehindAMarkAreTheSameRowsTheOldBuilderGaveAndAreServedAsTheReader() throws Exception {
        var soft = new org.assertj.core.api.SoftAssertions();
        JsonNode b = ask(LAKE, rita(), "by-desk", "{\"rows\":{\"field\":\"trades.desk\",\"values\":[\"DESK-B\"]}}");
        soft.assertThat(b.path("servedBy").asText()).isEqualTo("sutra");
        soft.assertThat(rec(b)).as("a mark: the rows of desk B").isEqualTo("trades.id,trades.tradeId,trades.desk,trades.book,trades.currency,trades.notional,trades.mtm,trades.tradeDate,trades.businessDate,|8|5627a65b21928a1e");
        soft.assertThat(rec(ask(LAKE, rita(), "by-desk", "{\"rows\":true,\"limit\":7}"))).as("every row of the table, cut at the reader's limit").isEqualTo("trades.id,trades.tradeId,trades.desk,trades.book,trades.currency,trades.notional,trades.mtm,trades.tradeDate,trades.businessDate,|7|ebb3f83931c7c414");
        soft.assertThat(rec(ask(LAKE, ann(), "by-desk", "{\"rows\":true,\"limit\":3}"))).as("masked for the reader").isEqualTo("trades.id,trades.tradeId,trades.desk,trades.book,trades.currency,trades.notional,trades.mtm*,trades.tradeDate,trades.businessDate,|3|2ede1ddf8e15828e");
        soft.assertThat(rec(ask(LAKE, hana(), "by-desk", "{\"rows\":true}"))).as("the reader's row rule").isEqualTo("trades.id,trades.tradeId,trades.desk,trades.book,trades.currency,trades.notional,trades.mtm,trades.tradeDate,trades.businessDate,|8|93f81a333586c394");
        soft.assertThat(rec(ask(LAKE, rita(), "by-desk", "{\"drill\":[\"DESK-A\"],\"rows\":true}"))).as("under a drill-down path").isEqualTo("trades.id,trades.tradeId,trades.desk,trades.book,trades.currency,trades.notional,trades.mtm,trades.tradeDate,trades.businessDate,|8|93f81a333586c394");
        soft.assertThat(rec(ask(LAKE, rita(), "total", "{\"slicers\":{\"ccy\":[\"EUR\"]},\"rows\":true}"))).as("under a slicer").isEqualTo("trades.id,trades.tradeId,trades.desk,trades.book,trades.currency,trades.notional,trades.mtm,trades.tradeDate,trades.businessDate,|12|48af620d9e9c70c0");
        soft.assertThat(rec(ask(TWO, rita(), "total", "{\"rows\":{\"field\":\"trades.book\",\"values\":[\"BOOK-2\"]}}"))).as("the report's own filter and a mark").isEqualTo("trades.id,trades.tradeId,trades.desk,trades.book,trades.currency,trades.notional,trades.mtm,trades.tradeDate,trades.businessDate,|8|5627a65b21928a1e");
        soft.assertThat(rec(ask(TWO, rita(), "total", "{\"slicers\":{\"desk\":[\"DESK-B\"]},\"rows\":true}"))).as("another report, a slicer").isEqualTo("trades.id,trades.tradeId,trades.desk,trades.book,trades.currency,trades.notional,trades.mtm,trades.tradeDate,trades.businessDate,|8|5627a65b21928a1e");
        soft.assertAll();
    }

    @Test @Order(18)
    void aTableReadWholeForAFileIsTheSameRowsTheOldBuilderGave() throws Exception {
        var soft = new org.assertj.core.api.SoftAssertions();
        String state = "\"state\":{\"dates\":{\"from\":\"2026-10-08\",\"to\":\"2026-10-08\"}}";
        byte[] lake = call("POST", "/api/v1/export/csv", rita(), "{\"type\":\"report\",\"id\":\"" + LAKE + "\",\"page\":\"main\",\"visual\":\"rows\"," + state + "}").andReturn().getResponse().getContentAsByteArray();
        soft.assertThat(new String(lake, StandardCharsets.UTF_8).lines().count()).as("every row (the screen's visual is cut at 5), and the header").isEqualTo(25);
        soft.assertThat(hash(lake)).isEqualTo("028b4186667faf56");
        byte[] masked = call("POST", "/api/v1/export/csv", ann(), "{\"type\":\"report\",\"id\":\"" + LAKE + "\",\"page\":\"main\",\"visual\":\"rows\"," + state + "}").andReturn().getResponse().getContentAsByteArray();
        soft.assertThat(hash(masked)).isEqualTo("028b4186667faf56");
        byte[] two = call("POST", "/api/v1/export/csv", rita(), "{\"type\":\"report\",\"id\":\"" + TWO + "\",\"page\":\"main\",\"visual\":\"rows\"," + state + "}").andReturn().getResponse().getContentAsByteArray();
        soft.assertThat(hash(two)).as("the report's own filter").isEqualTo("119272ec3e84ad5f");
        soft.assertAll();
    }

    @Test @Order(19)
    void theArrowStreamOfAVisualIsTheSameRowsTheOldBuilderGave() throws Exception {
        var soft = new org.assertj.core.api.SoftAssertions();
        String state = "\"state\":{\"dates\":{\"from\":\"2026-10-08\",\"to\":\"2026-10-08\"}}";
        for (String[] c : new String[][] {{LAKE, "rita", "by-desk", "3||7b030e848a5085d9"}, {LAKE, "ann", "rows", "5||8f66c3755488bcd0"}, {TWO, "rita", "rows", "16||49e8a9fd15ff16ba"}, {LAKE, "rita", "pgrid", "24||e9e15cc9605b0a71"}}) {
            var res = call("POST", "/api/v1/bi/reports/" + c[0] + "/query?format=arrow", c[1].equals("rita") ? rita() : ann(), "{\"page\":\"main\",\"visual\":\"" + c[2] + "\"," + state + "}").andReturn().getResponse();
            soft.assertThat(res.getStatus()).isEqualTo(200);
            soft.assertThat(res.getHeader("X-Bi-Rows") + "|" + res.getHeader("X-Bi-Masked") + "|" + hash(res.getContentAsByteArray())).as(c[0] + " " + c[1] + " " + c[2]).isEqualTo(c[3]);
        }
        soft.assertAll();
    }

    /** A table sorted by a column masked for the reader is read whole in its own order, and says so (QA2-18), as it did on the old builder. */
    @Test @Order(20)
    void aTableSortedByAColumnMaskedForTheReaderIsReadUnsortedAndSaysSo() throws Exception {
        String state = "\"state\":{\"dates\":{\"from\":\"2026-10-08\",\"to\":\"2026-10-08\"}}";
        String body = "{\"type\":\"report\",\"id\":\"" + TWO + "\",\"page\":\"main\",\"visual\":\"bymtm\"," + state + "}";
        String ann = workbook(call("POST", "/api/v1/export/xlsx", ann(), body).andReturn().getResponse().getContentAsByteArray());
        assertThat(ann).contains("Not sorted").doesNotContain("No rows");
        assertThat(workbook(call("POST", "/api/v1/export/xlsx", rita(), body).andReturn().getResponse().getContentAsByteArray())).doesNotContain("Not sorted");
    }

    /** Every part of a workbook as text. */
    static String workbook(byte[] xlsx) throws Exception {
        StringBuilder out = new StringBuilder();
        try (java.util.zip.ZipInputStream z = new java.util.zip.ZipInputStream(new java.io.ByteArrayInputStream(xlsx))) {
            for (java.util.zip.ZipEntry e = z.getNextEntry(); e != null; e = z.getNextEntry()) {
                out.append(new String(z.readAllBytes(), StandardCharsets.UTF_8));
            }
        }
        return out.toString();
    }

    // ---- reports on a table: the table's implicit model, served as the Sutra (i10b lanes B and C) -----------------------

    /** One visual of a published report under a state (the day is the 8th), as {@code who}. */
    JsonNode askDs(String report, String who, String visual, String state) throws Exception {
        com.fasterxml.jackson.databind.node.ObjectNode st = (com.fasterxml.jackson.databind.node.ObjectNode) json.readTree(state);
        st.putObject("dates").put("from", "2026-10-08").put("to", "2026-10-08");
        return ok(call("POST", "/api/v1/bi/reports/file:report:" + report + "/query", who, "{\"page\":\"main\",\"visual\":\"" + visual + "\",\"state\":" + st + "}"));
    }

    static double one(JsonNode a) {
        return a.path("rows").get(0).get(0).asDouble();
    }

    @Test @Order(21)
    void aReportOnATableIsServedAsItsSutraAndEachReaderGetsTheirRowsAndMasks() throws Exception {
        double all = notional(i -> true, 1);
        for (String visual : List.of("total", "mtm", "ccy", "by-desk", "rows")) {
            assertThat(askDs("ds-lake", rita(), visual, "{}").path("servedBy").asText()).as(visual).isEqualTo("sutra");
        }
        assertThat(one(askDs("ds-lake", rita(), "total", "{}"))).isEqualTo(all);
        assertThat(byFirst(askDs("ds-lake", rita(), "by-desk", "{}"), 1)).containsEntry("DESK-A", notional(i -> i % 3 == 0, 1)).containsEntry("DESK-B", notional(i -> i % 3 == 1, 1)).hasSize(3);
        assertThat(byFirst(askDs("ds-lake", hana(), "by-desk", "{}"), 1)).as("the row rule of the table: a desk head sees her desk").containsOnlyKeys("DESK-A");
        assertThat(byFirst(askDs("ds-lake", rita(), "by-desk", "{\"slicers\":{\"ccy\":[\"USD\"]}}"), 1).values().stream().mapToDouble(Double::doubleValue).sum()).as("a slicer of the table's own").isLessThan(all).isPositive();
        assertThat(askDs("ds-lake", rita(), "rows", "{}").path("rows")).hasSize(5);
        // the mask (MTM is masked for an analyst) is the model layer's: the table's report answers each reader as the model's report over the same table does
        for (String who : List.of(rita(), ann(), hana())) {
            for (String visual : List.of("total", "mtm", "by-desk")) {
                var onTable = call("POST", "/api/v1/bi/reports/file:report:ds-lake/query", who, "{\"page\":\"main\",\"visual\":\"" + visual + "\",\"state\":{\"dates\":{\"from\":\"2026-10-08\",\"to\":\"2026-10-08\"}}}").andReturn().getResponse();
                var onModel = call("POST", "/api/v1/bi/reports/file:report:ds-model/query", who, "{\"page\":\"main\",\"visual\":\"" + visual + "\",\"state\":{\"dates\":{\"from\":\"2026-10-08\",\"to\":\"2026-10-08\"}}}").andReturn().getResponse();
                assertThat(onTable.getStatus()).as(visual).isEqualTo(onModel.getStatus());
                if (onTable.getStatus() == 200) {
                    assertThat(json.readTree(onTable.getContentAsString()).path("rows")).as(visual).isEqualTo(json.readTree(onModel.getContentAsString()).path("rows"));
                } else {
                    assertThat(json.readTree(onTable.getContentAsString()).path("code")).as(visual).isEqualTo(json.readTree(onModel.getContentAsString()).path("code"));
                }
            }
        }
        // a report's own measures belong to a report on a model: refused on a table, as before
        String own = "report: own\ndataset: bi.lake_report_trades\nmeasures:\n  Big: { expr: \"max(lake_report_trades.notional)\" }\npages:\n  - id: p\n    visuals: []\n";
        assertThat(ok(call("POST", "/api/v1/bi/reports/validate", wes(), Map.of("yaml", own))).path("problems").toString()).contains("DRS-9140");
    }

    @Test @Order(22)
    void aPublishedReportOnATableTheReaderCannotReadIsAnsweredWithinThePublishersEnvelope() throws Exception {
        refused(call("GET", "/api/v1/bi/datasets/file:table:bi.restricted_trades", ann(), null), 404, "DRS-9001");
        JsonNode a = askDs("ds-restricted", ann(), "n", "{}");
        assertThat(a.path("servedBy").asText()).isEqualTo("sutra");
        assertThat(one(a)).isEqualTo(24);
    }

    @Test @Order(23)
    void aPromotedRunAndATableReportAreTheSameImplicitModel() throws Exception {
        assertThat(askDs("ds-run", rita(), "total", "{}").path("servedBy").asText()).isEqualTo("sutra");
        assertThat(one(askDs("ds-run", rita(), "total", "{}"))).isEqualTo(one(askDs("ds-lake", rita(), "total", "{}")));
        assertThat(byFirst(askDs("ds-run", rita(), "by-desk", "{}"), 1)).isEqualTo(byFirst(askDs("ds-lake", rita(), "by-desk", "{}"), 1));
    }

    @Test @Order(24)
    void aVisualWithATableOfItsOwnReadsThatTableAndAChoiceCrossesOnlyThroughALink() throws Exception {
        String two = "ds-two";
        for (String visual : List.of("total", "desk", "book", "by-desk", "by-book")) {
            assertThat(askDs(two, rita(), visual, "{}").path("servedBy").asText()).as(visual).isEqualTo("sutra");
        }
        double all = notional(i -> true, 1);
        double deskB = notional(i -> i % 3 == 1, 1);
        assertThat(one(askDs(two, rita(), "total", "{}"))).isEqualTo(all);
        assertThat(byFirst(askDs(two, rita(), "by-book", "{}"), 1).values().stream().mapToDouble(Double::doubleValue).sum()).isEqualTo(all);
        // a slicer with its own table lists that table's values
        assertThat(listedAs(two, "desk", "{}")).containsExactly("DESK-A", "DESK-B", "DESK-C");
        assertThat(listedAs(two, "book", "{}")).containsExactly("BOOK-1", "BOOK-2", "BOOK-3");
        // restricted_trades.desk is linked to lake_report_trades.desk: the choice reaches the visuals of the other table, mapped to its field
        String deskChoice = "{\"slicers\":{\"desk\":[\"DESK-B\"]}}";
        assertThat(one(askDs(two, rita(), "total", deskChoice))).as("across the link").isEqualTo(deskB);
        assertThat(byFirst(askDs(two, rita(), "by-desk", deskChoice), 1)).containsOnlyKeys("DESK-B");
        assertThat(byFirst(askDs(two, rita(), "by-book", deskChoice), 1).values().stream().mapToDouble(Double::doubleValue).sum()).as("on its own table").isEqualTo(deskB);
        assertThat(listedAs(two, "book", deskChoice)).as("another slicer of the table is narrowed by the choice").containsExactly("BOOK-2");
        // no link names the book: the choice does not reach the other table
        String bookChoice = "{\"slicers\":{\"book\":[\"BOOK-1\"]}}";
        assertThat(one(askDs(two, rita(), "total", bookChoice))).as("no link, no filter").isEqualTo(all);
        assertThat(byFirst(askDs(two, rita(), "by-book", bookChoice), 1)).containsOnlyKeys("BOOK-1");
        // a click on a mark of the trades' bar crosses the link to the other table's donut
        String click = "{\"selections\":[{\"visual\":\"by-desk\",\"field\":\"lake_report_trades.desk\",\"values\":[\"DESK-A\"]}]}";
        assertThat(byFirst(askDs(two, rita(), "by-book", click), 1).values().stream().mapToDouble(Double::doubleValue).sum()).isEqualTo(notional(i -> i % 3 == 0, 1));
        assertThat(byFirst(askDs(two, rita(), "by-desk", click), 1)).as("the selecting visual is not filtered by itself").hasSize(3);
        // a click on the donut's book has no link to the trades: it does not reach them
        String slice = "{\"selections\":[{\"visual\":\"by-book\",\"field\":\"restricted_trades.book\",\"values\":[\"BOOK-1\"]}]}";
        assertThat(one(askDs(two, rita(), "total", slice))).isEqualTo(all);
        // the reader with no read on the second table is answered within the publisher's envelope, and the row rules still apply
        assertThat(byFirst(askDs(two, hana(), "by-book", "{}"), 1)).as("her desk only").hasSize(1);
        assertThat(one(askDs(two, ann(), "total", "{}"))).isEqualTo(all);
    }

    @Test @Order(25)
    void aPackGeneratedTableIsTheSameImplicitModelAndTheFactsAnswersDoNotMove() throws Exception {
        JsonNode n = askDs("ds-pack", rita(), "n", "{}");
        assertThat(n.path("servedBy").asText()).isEqualTo("sutra");
        assertThat(one(n)).isEqualTo(24);
        assertThat(byFirst(askDs("ds-pack", rita(), "by-desk", "{}"), 1)).containsEntry("DESK-A", 8.0).hasSize(3);
    }

    /** E5-3: the tooltip page of a mark, the drill-through and the bookmarks, as the page host reads them; every figure of the tooltip page is the server's. */
    @Test @Order(26)
    void aMarksTooltipPageIsAnsweredByTheServerAndTheDrillThroughCarriesItsField() throws Exception {
        String report = "file:report:tooltip-drill";
        JsonNode r = ok(call("GET", "/api/v1/bi/reports/" + report, rita(), null));
        assertThat(r.path("valid").asBoolean()).as(r.path("problems").toString()).isTrue();
        JsonNode pages = r.path("report").path("pages");
        assertThat(pages.get(0).path("visuals").get(0).path("tooltip").asText()).isEqualTo("tip");
        assertThat(pages.get(0).path("visuals").get(0).path("drillthrough").path("page").asText()).isEqualTo("detail");
        assertThat(pages.get(0).path("visuals").get(0).path("drillthrough").path("field").asText()).isEqualTo("trades.desk");
        assertThat(pages.get(1).path("tooltip").asBoolean()).isTrue();
        assertThat(pages.get(2).path("drillthrough").path("fields").get(0).asText()).isEqualTo("trades.desk");
        assertThat(r.path("report").path("bookmarks").get(0).path("name").asText()).isEqualTo("Desk B only");
        // the tooltip page's cards under the mark: the numbers are the engine's, one set per mark, and the answer is a ViewModel panel the painter draws
        for (String desk : List.of("DESK-A", "DESK-B", "DESK-C")) {
            int k = desk.charAt(desk.length() - 1) - 'A';
            String state = "{\"dates\":{\"from\":\"2026-10-08\",\"to\":\"2026-10-08\"},\"carry\":[{\"field\":\"trades.desk\",\"values\":[\"" + desk + "\"]}]}";
            JsonNode n = ok(call("POST", "/api/v1/bi/reports/" + report + "/query", rita(), "{\"page\":\"tip\",\"visual\":\"tip-notional\",\"state\":" + state + "}"));
            assertThat(n.path("paintedBy").asText()).as(desk).isEqualTo("sutra");
            assertThat(one(n)).as(desk).isEqualTo(notional(i -> i % 3 == k, 1));
            JsonNode panel = n.path("view").path("panels").get(0);
            assertThat(panel.path("kind").asText()).isEqualTo("metric");
            assertThat(panel.path("error").isMissingNode() || panel.path("error").isNull()).as(panel.path("error").toString()).isTrue();
            JsonNode t = ok(call("POST", "/api/v1/bi/reports/" + report + "/query", rita(), "{\"page\":\"tip\",\"visual\":\"tip-trades\",\"state\":" + state + "}"));
            assertThat(one(t)).as(desk + " trades").isEqualTo(8.0);
        }
        // the drill-through page, opened with the mark's field carried: only that desk's rows, and the reader's own rows rules still apply
        String carried = "{\"dates\":{\"from\":\"2026-10-08\",\"to\":\"2026-10-08\"},\"carry\":[{\"field\":\"trades.desk\",\"values\":[\"DESK-B\"]}]}";
        JsonNode rows = ok(call("POST", "/api/v1/bi/reports/" + report + "/query", rita(), "{\"page\":\"detail\",\"visual\":\"rows\",\"state\":" + carried + "}"));
        assertThat(rows.path("rows")).hasSize(8);
        rows.path("rows").forEach(x -> assertThat(x.toString()).contains("DESK-B"));
        JsonNode hers = ok(call("POST", "/api/v1/bi/reports/" + report + "/query", hana(), "{\"page\":\"tip\",\"visual\":\"tip-notional\",\"state\":" + carried + "}"));
        assertThat(hers.path("rows").size() == 0 || hers.path("rows").get(0).get(0).isNull() || hers.path("rows").get(0).get(0).asDouble() == 0.0).as("a desk head asks desk B: nothing of hers: " + hers.path("rows")).isTrue();
    }

    List<String> listedAs(String report, String slicer, String state) throws Exception {
        JsonNode a = askDs(report, rita(), slicer, state);
        assertThat(a.path("servedBy").asText()).isEqualTo("sutra");
        List<String> out = new ArrayList<>();
        a.path("rows").forEach(r -> out.add(r.get(0).asText()));
        java.util.Collections.sort(out);
        return out;
    }

    @Autowired com.ash.drishtiplatform.framework.server.analytics.host.runs.RunQuestionSource reportService;   // the platform's port; the hosted module answers behind it

    /**
     * Re-homed from the framework's ModelAcceptanceTest (W7): ARCHITECTURE section 28 (BI runs, 18.2b), the access profile a report visual's answer is shared under, on the real
     * model: rob has rita's role, so her profile; ann (MTM masked) and hana (her desk only) each have their own; a state naming the viewer has none (the answer stays personal).
     */
    @Test @Order(97)
    void aReportVisualsAccessProfileIsTheSameForTheSameRolesMasksAndRowRulesOnly() throws Exception {
        JsonNode state = json.readTree("{\"dates\":{\"from\":\"2026-10-08\",\"to\":\"2026-10-08\"}}");
        Map<String, String> profile = new TreeMap<>();
        for (String[] who : new String[][] {{"rita", "bi-risk"}, {"rob", "bi-risk"}, {"ann", "bi-analyst"}, {"hana", "desk-head"}}) {
            var shared = reportService.accessProfile(new com.ash.drishtiplatform.api.kernel.security.Principal(who[0], List.of(who[1])), REPORT, "main", "by-desk", state);
            assertThat(shared).as(who[0]).isPresent();
            profile.put(who[0], shared.get().signature());
        }
        assertThat(profile.get("rob")).isEqualTo(profile.get("rita"));
        assertThat(profile.get("ann")).isNotEqualTo(profile.get("rita"));
        assertThat(profile.get("hana")).isNotEqualTo(profile.get("rita")).isNotEqualTo(profile.get("ann"));
        JsonNode mine = json.readTree("{\"dates\":{\"from\":\"2026-10-08\",\"to\":\"2026-10-08\"},\"selections\":[{\"visual\":\"total\",\"field\":\"trades.desk\",\"values\":[\"@me\"]}]}");
        assertThat(reportService.accessProfile(new com.ash.drishtiplatform.api.kernel.security.Principal("rita", List.of("bi-risk")), REPORT, "main", "by-desk", mine)).isEmpty();
    }

    // ---- POST /api/v1/bi/sutra/ask: the standalone Rupaka host's one route (a Sutra's panels asked through LoweredHost as the caller) -------------------

    static final String ASK_SUTRA = """
            rachana: 1.7
            sutra: ask-board
            version: 1
            model: lake-report@1
            controls:
              - { id: desk, kind: multi-select, label: Desk, field: trades.desk, scope: report }
            pages:
              - id: main
                title: Main
                layout: { grid: placed }
                panels:
                  - { id: total, kind: metric, title: Notional, at: { x: 0, "y": 0, w: 3, h: 2 }, wells: { values: [Notional] } }
                  - { id: by-desk, kind: chart, type: bar, title: Notional by desk, at: { x: 3, "y": 0, w: 9, h: 4 }, wells: { axis: [trades.desk], values: [Notional] } }
                  - { id: note, kind: markdown, title: Note, text: hello }
            """;

    /** A personal API token (drk_, read scope) of one of the users, as a bearer header. */
    String personal(String user, String role) throws Exception {
        var res = mvc.perform(post("/api/v1/me/tokens").header("Authorization", as(user, role)).contentType(MediaType.APPLICATION_JSON)
                .content("{\"name\":\"standalone-host\",\"days\":1}")).andReturn().getResponse();
        assertThat(res.getStatus()).as(res.getContentAsString()).isEqualTo(201);
        return "Bearer " + json.readTree(res.getContentAsString()).path("secret").asText();
    }

    JsonNode ask(String who, String controls, String date) throws Exception {
        var body = json.createObjectNode().put("sutra", ASK_SUTRA);
        if (controls != null) {
            body.set("controls", json.readTree(controls));
        }
        if (date != null) {
            body.put("date", date);
        }
        return ok(call("POST", "/api/v1/bi/sutra/ask", who, body));
    }

    static JsonNode panel(JsonNode answer, String id) {
        for (JsonNode p : answer.path("panels")) {
            if (p.path("id").asText().equals(id)) {
                return p;
            }
        }
        throw new AssertionError("no panel " + id + " in " + answer);
    }

    @Test @Order(98)
    void aStandaloneHostAsksASutraWithAPersonalTokenAndTheChoicesOfItsControlsAreSlots() throws Exception {
        String rita = personal("rita", "bi-risk");
        JsonNode all = ask(rita, null, null);
        assertThat(panel(all, "total").path("rows").get(0).get(0).asDouble()).as("the figure is the server's: the same as the report route's").isEqualTo(visual(rita(), "main", "total", "{}").path("rows").get(0).get(0).asDouble());
        assertThat(byFirst(panel(all, "by-desk"), 1)).containsOnlyKeys("DESK-A", "DESK-B", "DESK-C");
        assertThat(all.path("panels")).as("a panel with no wells (the note) is not asked").hasSize(2);
        JsonNode b = ask(rita, "{\"desk\":[\"DESK-B\"]}", null);                                      // the reader's choice goes as the slot of the control
        assertThat(byFirst(panel(b, "by-desk"), 1)).containsOnlyKeys("DESK-B");
        assertThat(panel(b, "total").path("rows").get(0).get(0).asDouble()).isEqualTo(notional(i -> i % 3 == 1, 1));
        assertThat(byFirst(panel(b, "by-desk"), 1)).isEqualTo(byFirst(visual(rita(), "main", "by-desk", "{\"selections\":[{\"visual\":\"total\",\"field\":\"trades.desk\",\"values\":[\"DESK-B\"]}]}"), 1));
        assertThat(panel(ask(rita, null, "2026-10-07"), "total").path("rows").get(0).get(0).asDouble()).as("the date the reader asked: what the report route answers for that day")
                .isEqualTo(visual(rita(), "main", "total", "{\"dates\":{\"from\":\"2026-10-07\",\"to\":\"2026-10-07\"}}").path("rows").get(0).get(0).asDouble());
    }

    @Test @Order(99)
    void theAskIsTheTokensUsersAnswerWithRowRulesAndMasksAndRefusesWhatItShould() throws Exception {
        assertThat(byFirst(panel(ask(personal("hana", "desk-head"), null, null), "by-desk"), 1)).as("a desk head sees only her desk through a token too").containsOnlyKeys("DESK-A");
        JsonNode nobody = ask(personal("hana", "desk-head"), "{\"desk\":[\"DESK-B\"]}", null);
        assertThat(panel(nobody, "by-desk").path("rows")).as("a choice cannot widen the row rule").isEmpty();
        var bad = json.createObjectNode().put("sutra", "rachana: 1.7\nnot a sutra: [");
        refused(call("POST", "/api/v1/bi/sutra/ask", rita(), bad), 422, "DRS-9035");
        JsonNode none = ask(nobi(), null, null);                                                          // a user with no BI access gets no figure: each panel says why
        assertThat(none.path("panels")).hasSize(2);
        for (JsonNode p : none.path("panels")) {
            assertThat(p.has("error")).as(p.toString()).isTrue();
            assertThat(p.has("rows")).as(p.toString()).isFalse();
        }
        assertThat(call("POST", "/api/v1/bi/sutra/ask", "Bearer drk_notatoken", json.createObjectNode().put("sutra", ASK_SUTRA)).andReturn().getResponse().getStatus()).isEqualTo(401);
        assertThat(call("POST", "/api/v1/admin/users", personal("rita", "bi-risk"), "{}").andReturn().getResponse().getStatus())
                .as("a read token cannot use a route the module did not declare a read post").isEqualTo(403);
    }

    static final String VALUES_SUTRA = """
            rachana: 1.7
            sutra: values-board
            version: 1
            model: lake-report@1
            filters: [{ field: trades.desk, op: in, values: [DESK-A, DESK-B] }]
            controls:
              - { id: book, kind: multi-select, label: Book, field: trades.book, scope: report }
              - { id: desk, kind: dropdown, label: Desk, field: trades.desk, scope: report }
            pages:
              - id: main
                title: Main
                layout: { grid: placed }
                panels:
                  - { id: total, kind: metric, title: Notional, at: { x: 0, "y": 0, w: 3, h: 2 }, wells: { values: [Notional] } }
            """;

    List<String> values(String who, String control, String controls) throws Exception {
        var body = json.createObjectNode().put("sutra", VALUES_SUTRA).put("control", control).put("date", "2026-10-08");
        if (controls != null) {
            body.set("controls", json.readTree(controls));
        }
        List<String> out = new ArrayList<>();
        ok(call("POST", "/api/v1/bi/sutra/values", who, body)).path("values").forEach(v -> out.add(v.asText()));
        return out;
    }

    /** The standalone host's lists are the console's: the same query ({@code SutraPlans.Plan.valuesOfControl}) answers a slicer of a report and a control of a Sutra asked as it stands. */
    @Test @Order(100)
    void aControlOfASutraListsTheSameValuesAsTheConsolesSlicerDoes() throws Exception {
        String two = "file:report:slicer-lists";
        String tok = personal("rita", "bi-risk");
        assertThat(values(tok, "book", null)).isEqualTo(listed(two, "book", "{}", "sutra"));
        assertThat(values(tok, "desk", null)).isEqualTo(listed(two, "desk", "{}", "sutra"));
        assertThat(values(tok, "book", "{\"desk\":[\"DESK-B\"]}")).as("another control's choice narrows it").isEqualTo(listed(two, "book", "{\"slicers\":{\"desk\":[\"DESK-B\"]}}", "sutra")).containsExactly("BOOK-2");
        assertThat(values(tok, "desk", "{\"desk\":[\"DESK-B\"]}")).as("a control never narrows its own list").containsExactly("DESK-A", "DESK-B");
        assertThat(values(tok, "desk", "{\"book\":[\"BOOK-1\"]}")).isEqualTo(listed(two, "desk", "{\"slicers\":{\"book\":[\"BOOK-1\"]}}", "sutra")).containsExactly("DESK-A");
        assertThat(values(personal("hana", "desk-head"), "desk", null)).as("the caller's row rule applies to a list").containsExactly("DESK-A");
        refused(call("POST", "/api/v1/bi/sutra/values", rita(), json.createObjectNode().put("sutra", VALUES_SUTRA).put("control", "nope")), 422, "DRS-9035");
    }

    static final String LIVE = "file:report:live-report";

    /** What the old builder answered, as a record: the columns, the row count and a hash of the rows. */
    static String live(JsonNode a) throws Exception {
        return rec(a);
    }

    /** The values of one column of an answer, by the column's name. */
    static List<String> column(JsonNode a, String name) {
        int at = -1;
        for (int i = 0; i < a.path("columns").size(); i++) {
            if (name.equals(a.path("columns").get(i).path("name").asText())) {
                at = i;
            }
        }
        List<String> out = new ArrayList<>();
        for (JsonNode r : a.path("rows")) {
            out.add(r.get(at).asText());
        }
        return out;
    }

    /**
     * A live table that serves rows (its own lake, kind live-trade, read at the pinned business date): the grid answers the fields, the table's id and the change
     * counter {@code updateSeq}; a {@code since} gives only the rows whose counter is greater (the old builder's recorded answers: 24 rows, 5 under a limit, the rest of a
     * since in counter order); and a Python visual's rows are as the old builder's (recorded before it was retired).
     */
    @Test @Order(21)
    void aSinceAndAPythonVisualGiveTheSameRowsTheOldBuilderGave() throws Exception {
        var soft = new org.assertj.core.api.SoftAssertions();
        String plain = "tradeId,desk,notional,id,|24|2ec3265e54e5d385";
        JsonNode all = ask(LIVE, rita(), "lgrid", "{}");
        soft.assertThat(all.path("columns").findValuesAsText("name")).as("the fields, then the table's id, then the change counter").containsExactly("tradeId", "desk", "notional", "id", "updateSeq");
        soft.assertThat(column(all, "tradeId")).as("every trade of the lake").hasSize(24).doesNotHaveDuplicates();
        List<Long> seqs = column(all, "updateSeq").stream().map(Long::valueOf).sorted().toList();
        soft.assertThat(seqs).as("one counter value per row, growing").hasSize(24).doesNotHaveDuplicates();
        long cut = seqs.get(2);
        JsonNode since = ask(LIVE, rita(), "lgrid", "{\"since\":" + cut + "}");
        soft.assertThat(column(since, "updateSeq").stream().map(Long::valueOf)).as("only the rows changed after the counter").hasSize(21).allMatch(q -> q > cut);
        soft.assertThat(column(all, "tradeId")).as("the rows after the counter are rows of the table").containsAll(column(since, "tradeId"));
        soft.assertThat(ask(LIVE, rita(), "lgrid", "{\"since\":" + seqs.get(23) + "}").path("rows")).as("nothing changed after the newest counter").isEmpty();
        soft.assertThat(ask(LIVE, rita(), "lgrid", "{\"since\":" + cut + ",\"limit\":5}").path("rows")).as("a client may ask for fewer rows").hasSize(5);
        soft.assertThat(ask(LIVE, ann(), "lgrid", "{\"since\":" + cut + "}").path("rows")).as("a reader with no row rule").hasSize(21);
        soft.assertThat(live(ask(LIVE, rita(), "py", "{}"))).as("a python visual's rows: the columns it names, then the table's id").isEqualTo("desk,notional,id,|24|a54f066d51f84e59");
        soft.assertThat(live(ask(LIVE, hana(), "py", "{}"))).as("a python visual as a desk head: her row rule").isEqualTo("desk,notional,id,|8|56fff83d9557a552");
        soft.assertThat(live(ask(LAKE, rita(), "pgrid", "{}"))).as("the grid of the lake report: the id column").isEqualTo(plain);
        soft.assertAll();
    }

    @Test @Order(22)
    void aSinceAndAPythonVisualAreServedAsTheirSutraWithTheServersMarks() throws Exception {
        var soft = new org.assertj.core.api.SoftAssertions();
        long cut = column(ask(LIVE, rita(), "lgrid", "{}"), "updateSeq").stream().map(Long::valueOf).sorted().toList().get(2);
        for (String[] c : new String[][] {{"lgrid", "{}", "24"}, {"lgrid", "{\"since\":" + cut + "}", "21"}, {"py", "{}", "24"}}) {
            JsonNode a = ask(LIVE, rita(), c[0], c[1]);
            soft.assertThat(a.path("servedBy").asText()).as(c[0] + " " + c[1]).isEqualTo("sutra");
            soft.assertThat(a.path("marks").path("asOf").asText()).as("the date the figures are as of").isEqualTo("2026-10-08");
            soft.assertThat(a.path("marks").path("count").asInt()).as("the rows in all").isEqualTo(Integer.parseInt(c[2]));
            soft.assertThat(a.path("marks").has("staleSince")).as("a source that is not behind says nothing").isFalse();
        }
        soft.assertThat(ask(LAKE, rita(), "pgrid", "{}").path("columns").findValuesAsText("name")).as("the Perspective JSON answer carries the table's id").containsExactly("tradeId", "desk", "notional", "id");
        soft.assertAll();
    }

    /** One reader's answer to the three questions the retired reasons asked of a visual: its footprint and its access profile. */
    String three(String who, String[] roles, String visual, String state) throws Exception {
        var p = new com.ash.drishtiplatform.api.kernel.security.Principal(who, List.of(roles));
        JsonNode st = json.readTree(state);
        var fp = reportService.footprint(p, REPORT, "main", visual, st);
        var ap = reportService.accessProfile(p, REPORT, "main", visual, st);
        return "fp=" + fp.map(f -> f.dates() + "/" + f.rollup() + "/" + f.plan().toString().replaceAll("[0-9]{4}-[0-9]{2}-[0-9]{2}T[^,)\\]]*", "T")).orElse("-")
                + " | ap=" + ap.map(a -> a.signature().substring(0, 8) + "/" + a.definition().substring(0, 8)).orElse("-");
    }

    /**
     * FOOTPRINT and ACCESS_PROFILE served as the visual's Sutra: what each answered while they were served by the old builder (recorded before the reasons were retired) is what they answer now.
     */
    @Test @Order(26)
    void theFootprintAndTheAccessProfileAreTheOldBuildersAnswers() throws Exception {
        String day = "{\"dates\":{\"from\":\"2026-10-08\",\"to\":\"2026-10-08\"}}";
        String usd = "{\"dates\":{\"from\":\"2026-10-08\",\"to\":\"2026-10-08\"},\"slicers\":{\"ccy\":[\"USD\"]}}";
        String[] risk = {"bi-risk"};
        String[] desk = {"desk-head"};
        var got = new TreeMap<String, String>();
        for (String v : new String[] {"total", "by-desk", "by-ccy", "top2", "rows", "ccy", "pgrid"}) {
            got.put("rita " + v + " day", three("rita", risk, v, day));
            got.put("rita " + v + " usd", three("rita", risk, v, usd));
        }
        got.put("hana by-desk day", three("hana", desk, "by-desk", day));
        got.put("hana top2 day", three("hana", desk, "top2", day));
        StringBuilder all = new StringBuilder();
        got.forEach((k, v) -> all.append(k).append(" => ").append(v).append('\n'));
        assertThat(all.toString()).isEqualTo(RECORDED_OLD);
    }

    static final String RECORDED_OLD = "hana by-desk day => fp=[2026-10-08]/null/Plan[tables=[Table[name=trades, connector=rep-lake, path=SCAN, dates=[DateRows[date=2026-10-08, rows=24, basis=LAYERS, built=true]], fragments=4, bytesPerRow=0]], rollup=Optional.empty, grainWords=trades.desk, grainCardinalities=[], limit=500, live=false] | ap=s_f82a28/36b05430\n" +
            "hana top2 day => fp=[2026-10-08]/null/Plan[tables=[Table[name=trades, connector=rep-lake, path=SCAN, dates=[DateRows[date=2026-10-08, rows=24, basis=LAYERS, built=true]], fragments=4, bytesPerRow=0]], rollup=Optional.empty, grainWords=trades.desk, grainCardinalities=[], limit=500, live=false] | ap=s_f82a28/36b05430\n" +
            "rita by-ccy day => fp=[2026-10-08]/null/Plan[tables=[Table[name=trades, connector=rep-lake, path=SCAN, dates=[DateRows[date=2026-10-08, rows=24, basis=LAYERS, built=true]], fragments=4, bytesPerRow=0]], rollup=Optional.empty, grainWords=trades.currency, grainCardinalities=[], limit=500, live=false] | ap=s_70fdad/36b05430\n" +
            "rita by-ccy usd => fp=[2026-10-08]/null/Plan[tables=[Table[name=trades, connector=rep-lake, path=SCAN, dates=[DateRows[date=2026-10-08, rows=24, basis=LAYERS, built=true]], fragments=4, bytesPerRow=0]], rollup=Optional.empty, grainWords=trades.currency, grainCardinalities=[], limit=500, live=false] | ap=s_70fdad/36b05430\n" +
            "rita by-desk day => fp=[2026-10-08]/null/Plan[tables=[Table[name=trades, connector=rep-lake, path=SCAN, dates=[DateRows[date=2026-10-08, rows=24, basis=LAYERS, built=true]], fragments=4, bytesPerRow=0]], rollup=Optional.empty, grainWords=trades.desk, grainCardinalities=[], limit=500, live=false] | ap=s_70fdad/36b05430\n" +
            "rita by-desk usd => fp=[2026-10-08]/null/Plan[tables=[Table[name=trades, connector=rep-lake, path=SCAN, dates=[DateRows[date=2026-10-08, rows=24, basis=LAYERS, built=true]], fragments=4, bytesPerRow=0]], rollup=Optional.empty, grainWords=trades.desk, grainCardinalities=[], limit=500, live=false] | ap=s_70fdad/36b05430\n" +
            "rita ccy day => fp=[2026-10-08]/null/Plan[tables=[Table[name=trades, connector=rep-lake, path=SCAN, dates=[DateRows[date=2026-10-08, rows=24, basis=LAYERS, built=true]], fragments=4, bytesPerRow=0]], rollup=Optional.empty, grainWords=trades.currency, grainCardinalities=[], limit=1000, live=false] | ap=s_70fdad/36b05430\n" +
            "rita ccy usd => fp=[2026-10-08]/null/Plan[tables=[Table[name=trades, connector=rep-lake, path=SCAN, dates=[DateRows[date=2026-10-08, rows=24, basis=LAYERS, built=true]], fragments=4, bytesPerRow=0]], rollup=Optional.empty, grainWords=trades.currency, grainCardinalities=[], limit=1000, live=false] | ap=s_70fdad/36b05430\n" +
            "rita pgrid day => fp=[2026-10-08]/null/Plan[tables=[Table[name=trades, connector=rep-lake, path=SCAN, dates=[DateRows[date=2026-10-08, rows=24, basis=LAYERS, built=true]], fragments=4, bytesPerRow=0]], rollup=Optional.empty, grainWords=trades.tradeId × trades.desk × trades.notional × trades.id, grainCardinalities=[], limit=20000, live=false] | ap=s_70fdad/36b05430\n" +
            "rita pgrid usd => fp=[2026-10-08]/null/Plan[tables=[Table[name=trades, connector=rep-lake, path=SCAN, dates=[DateRows[date=2026-10-08, rows=24, basis=LAYERS, built=true]], fragments=4, bytesPerRow=0]], rollup=Optional.empty, grainWords=trades.tradeId × trades.desk × trades.notional × trades.id, grainCardinalities=[], limit=20000, live=false] | ap=s_70fdad/36b05430\n" +
            "rita rows day => fp=[2026-10-08]/null/Plan[tables=[Table[name=trades, connector=rep-lake, path=SCAN, dates=[DateRows[date=2026-10-08, rows=24, basis=LAYERS, built=true]], fragments=4, bytesPerRow=0]], rollup=Optional.empty, grainWords=trades.tradeId × trades.desk, grainCardinalities=[], limit=5, live=false] | ap=s_70fdad/36b05430\n" +
            "rita rows usd => fp=[2026-10-08]/null/Plan[tables=[Table[name=trades, connector=rep-lake, path=SCAN, dates=[DateRows[date=2026-10-08, rows=24, basis=LAYERS, built=true]], fragments=4, bytesPerRow=0]], rollup=Optional.empty, grainWords=trades.tradeId × trades.desk, grainCardinalities=[], limit=5, live=false] | ap=s_70fdad/36b05430\n" +
            "rita top2 day => fp=[2026-10-08]/null/Plan[tables=[Table[name=trades, connector=rep-lake, path=SCAN, dates=[DateRows[date=2026-10-08, rows=24, basis=LAYERS, built=true]], fragments=4, bytesPerRow=0]], rollup=Optional.empty, grainWords=trades.desk, grainCardinalities=[], limit=500, live=false] | ap=s_70fdad/36b05430\n" +
            "rita top2 usd => fp=[2026-10-08]/null/Plan[tables=[Table[name=trades, connector=rep-lake, path=SCAN, dates=[DateRows[date=2026-10-08, rows=24, basis=LAYERS, built=true]], fragments=4, bytesPerRow=0]], rollup=Optional.empty, grainWords=trades.desk, grainCardinalities=[], limit=500, live=false] | ap=s_70fdad/36b05430\n" +
            "rita total day => fp=[2026-10-08]/null/Plan[tables=[Table[name=trades, connector=rep-lake, path=SCAN, dates=[DateRows[date=2026-10-08, rows=24, basis=LAYERS, built=true]], fragments=4, bytesPerRow=0]], rollup=Optional.empty, grainWords=, grainCardinalities=[], limit=500, live=false] | ap=s_70fdad/36b05430\n" +
            "rita total usd => fp=[2026-10-08]/null/Plan[tables=[Table[name=trades, connector=rep-lake, path=SCAN, dates=[DateRows[date=2026-10-08, rows=24, basis=LAYERS, built=true]], fragments=4, bytesPerRow=0]], rollup=Optional.empty, grainWords=, grainCardinalities=[], limit=500, live=false] | ap=s_70fdad/36b05430\n";

    /** The live path end to end: a trade lands in the live lake after the table started, the feed finds it, and a client holding the newest counter is given exactly that row. */
    @Test @Order(23)
    void aRowThatLandsAfterTheTableStartedIsGivenToAClientHoldingTheNewestCounter() throws Exception {
        long newest = column(ask(LIVE, rita(), "lgrid", "{}"), "updateSeq").stream().mapToLong(Long::valueOf).max().orElseThrow();
        Path f = liveRoot.resolve("2026-10-08").resolve("live-trade.jsonl");
        Files.writeString(f, tradeLine("T-08-NEW", 7, "2026-10-08") + "\n", StandardCharsets.UTF_8, java.nio.file.StandardOpenOption.APPEND);
        JsonNode a = null;
        for (int i = 0; i < 100; i++) {
            a = ask(LIVE, rita(), "lgrid", "{\"since\":" + newest + "}");
            if (a.path("rows").size() > 0) {
                break;
            }
            Thread.sleep(200);
        }
        assertThat(column(a, "tradeId")).as("the one row that landed").containsExactly("T-08-NEW");
        assertThat(Long.parseLong(column(a, "updateSeq").get(0))).isGreaterThan(newest);
        assertThat(a.path("marks").path("count").asInt()).isEqualTo(1);
        assertThat(a.path("marks").path("asOf").asText()).isEqualTo("2026-10-08");
        assertThat(a.path("marks").has("staleSince")).isFalse();
    }

    /**
     * Staleness end to end: the late lake's connector is past its {@code stale-after} (0s) as soon as it holds a file, so the kernel API's Freshness gives the time of its
     * newest file and every answer over it, a card and a bar alike, carries {@code marks.staleSince} (epoch milliseconds). Nothing else says it.
     */
    @Test @Order(24)
    void aSourcePastItsStaleAfterMarksEveryAnswerOverItWithStaleSince() throws Exception {
        long newest = Files.getLastModifiedTime(lateRoot.resolve("2026-10-08").resolve("late-trade.jsonl")).toMillis();
        var soft = new org.assertj.core.api.SoftAssertions();
        for (String visual : new String[] {"total", "by-desk"}) {
            JsonNode a = ask("file:report:late-report", rita(), visual, "{}");
            soft.assertThat(a.path("marks").path("staleSince").asLong()).as(visual + ": since when the source has been behind").isEqualTo(newest);
            soft.assertThat(a.path("marks").path("asOf").asText()).as(visual).isEqualTo("2026-10-08");
        }
        soft.assertThat(ask(LAKE, rita(), "by-desk", "{}").path("marks").has("staleSince")).as("a report over a source that is not behind").isFalse();
        soft.assertAll();
    }
    // ---- the canvas's host (StudioHost port 1): /api/v1/bi/studio/{check,preview,open} and the item API as its store -------------------------------

    JsonNode studio(String op, String who, String text) throws Exception {
        return ok(call("POST", "/api/v1/bi/studio/" + op, who, json.createObjectNode().put("sutra", text).put("date", "2026-10-08")));
    }

    static int lineOf(String text, String needle) {
        List<String> lines = text.lines().toList();
        for (int i = 0; i < lines.size(); i++) {
            if (lines.get(i).contains(needle)) {
                return i + 1;
            }
        }
        throw new AssertionError(needle);
    }

    static JsonNode vmPanel(JsonNode answer, String id) {
        for (JsonNode p : answer.path("viewModel").path("panels")) {
            if (p.path("id").asText().equals(id)) {
                return p;
            }
        }
        throw new AssertionError("no panel " + id + " in " + answer);
    }

    @Test @Order(101)
    void theCanvasPreviewIsThePostedDraftAnsweredAsThePublishedAnswerWithTheSourceLineOfEachPanel() throws Exception {
        JsonNode p = studio("preview", rita(), ASK_SUTRA);
        JsonNode asked = ask(personal("rita", "bi-risk"), null, "2026-10-08");
        assertThat(p.path("viewModel").path("panels")).as("one painted panel per panel of the Sutra, the note too").hasSize(3);
        assertThat(vmPanel(p, "by-desk").path("srcLine").asInt()).as("the line of the item that made the panel").isEqualTo(lineOf(ASK_SUTRA, "id: by-desk"));
        assertThat(vmPanel(p, "total").path("srcLine").asInt()).isEqualTo(lineOf(ASK_SUTRA, "id: total"));
        assertThat(vmPanel(p, "total").has("error")).as("a metric of wells is painted").isFalse();
        assertThat(vmPanel(p, "note").path("error").asText()).as("a panel that is not drawn is said in words, not left out").contains("no wells");
        assertThat(vmPanel(p, "note").path("srcLine").asInt()).isEqualTo(lineOf(ASK_SUTRA, "id: note"));
        assertThat(vmPanel(p, "by-desk").path("kind").asText()).as("a chart of wells is a chart panel over the answer's rows, not a bridge").isEqualTo("chart");
        JsonNode shown = p.path("viewModel").path("datasets").path("by-desk").path("values");
        assertThat(shown).as("the rows of the draft are the published answer's: the same function asked them").isEqualTo(panel(asked, "by-desk").path("rows"));
        assertThat(p.path("marks")).as("the marks of the answers, per panel").isNotEmpty();
        JsonNode mine = studio("preview", hana(), ASK_SUTRA);
        assertThat(java.util.stream.StreamSupport.stream(mine.path("viewModel").path("datasets").path("by-desk").path("values").spliterator(), false).map(r -> r.get(0).asText()).toList()).as("a desk head sees her desk in a draft too: the preview is as the person").containsExactly("DESK-A");
    }

    @Test @Order(102)
    void theCanvasChecksWithTheServersCompilerAndOpensAnOldReportConvertedInBlockStyleWithoutWritingIt() throws Exception {
        assertThat(studio("check", rita(), ASK_SUTRA).path("problems")).isEmpty();
        JsonNode bad = studio("check", rita(), ASK_SUTRA.replace("kind: chart", "kind: nonesuch"));
        assertThat(bad.path("problems")).isNotEmpty();
        assertThat(bad.path("problems").get(0).path("range").path("start").path("line").asInt()).isPositive();
        JsonNode old = ok(call("GET", "/api/v1/bi/items/" + REPORT, rita(), null));
        String oldBody = old.path("body").asText();
        JsonNode opened = ok(call("POST", "/api/v1/bi/studio/open", rita(), json.createObjectNode().put("body", oldBody)));
        assertThat(opened.path("migrated").asBoolean()).isTrue();
        String text = opened.path("text").asText();
        assertThat(text).contains("\nrachana: 1.7\n");
        assertThat(studio("check", rita(), text).path("problems")).as("the converted report compiles with the server's compiler").isEmpty();
        assertThat(studio("preview", rita(), text).path("viewModel").path("panels")).as("and previews with real data").isNotEmpty().allSatisfy(x -> assertThat(x.path("srcLine").asInt()).isPositive());
        assertThat(ok(call("GET", "/api/v1/bi/items/" + REPORT, rita(), null)).path("body").asText()).as("opening converted nothing in place").isEqualTo(oldBody);
        JsonNode same = ok(call("POST", "/api/v1/bi/studio/open", rita(), json.createObjectNode().put("body", ASK_SUTRA)));
        assertThat(same.path("migrated").asBoolean()).isFalse();
        assertThat(same.path("text").asText()).as("a Sutra opens as the same bytes").isEqualTo(ASK_SUTRA);
    }

    @Test @Order(103)
    void aSutraSavedThroughTheItemApiIsTheSameBytesBackAndItsEtagIsTheVersionAStaleOneIsRefused() throws Exception {
        JsonNode made = ok(call("POST", "/api/v1/bi/workspaces/me/items", wes(), json.createObjectNode().put("kind", "report").put("title", "Canvas draft").put("body", ASK_SUTRA)));
        String id = made.path("id").asText(), etag = made.path("etag").asText();
        assertThat(ok(call("GET", "/api/v1/bi/items/" + id, wes(), null)).path("body").asText()).as("bytes in = bytes out").isEqualTo(ASK_SUTRA);
        String edited = ASK_SUTRA.replace("title: Notional by desk", "title: By desk").replace("\n", "\r\n") + "# no final newline";     // CRLF and an unterminated last line survive a save
        JsonNode saved = ok(call("PUT", "/api/v1/bi/items/" + id, wes(), json.createObjectNode().put("body", edited).put("baseEtag", etag)));
        assertThat(saved.path("body").asText()).isEqualTo(edited);
        assertThat(saved.path("etag").asText()).as("the version moves with the save").isNotEqualTo(etag);
        refused(call("PUT", "/api/v1/bi/items/" + id, wes(), json.createObjectNode().put("body", ASK_SUTRA).put("baseEtag", etag)), 409, "DRS-9007");
        assertThat(ok(call("GET", "/api/v1/bi/items/" + id, wes(), null)).path("body").asText()).as("the refused save wrote nothing").isEqualTo(edited);
        call("GET", "/api/v1/bi/reports/" + id, wes(), null).andExpect(status().isOk()).andExpect(jsonPath("$.valid").value(false)).andExpect(jsonPath("$.problems[0].code").value("DRS-9030"))
                .andExpect(jsonPath("$.problems[0].message").value(org.hamcrest.Matchers.containsString("open it in the canvas")));     // the report page says so in words, never a parser error about unknown keys
    }
    JsonNode suggest(String who, String fieldsJson) throws Exception {
        return ok(call("POST", "/api/v1/bi/studio/suggest", who, json.readTree("{\"fields\":" + fieldsJson + "}")));
    }

    @Test @Order(104)
    void theCanvasAsksTheServerForTheBestVisualOfDroppedFieldsOverHttpAndTheAnswerIsAPanelWithItsWells() throws Exception {
        String revenue = "{\"name\":\"Revenue\",\"measure\":true}", cost = "{\"name\":\"Cost\",\"measure\":true}", desk = "{\"name\":\"Desk\"}", day = "{\"name\":\"TradeDate\",\"date\":true}", book = "{\"name\":\"Book\"}";
        SoftAssertions soft = new SoftAssertions();
        JsonNode one = suggest(rita(), "[" + revenue + "]");
        soft.assertThat(one.path("visual").asText()).as("one measure").isEqualTo("card");
        soft.assertThat(one.path("panel").path("kind").asText()).as("the answer is a panel the canvas writes, not a report type").isEqualTo("metric");
        soft.assertThat(one.path("wells").path("values")).extracting(JsonNode::asText).containsExactly("Revenue");
        soft.assertThat(suggest(rita(), "[" + revenue + "," + cost + "]").path("visual").asText()).as("two measures").isEqualTo("multirow-card");
        JsonNode bar = suggest(rita(), "[" + desk + "," + revenue + "]");
        soft.assertThat(bar.path("visual").asText()).as("a field and a measure").isEqualTo("bar");
        soft.assertThat(bar.path("panel").path("kind").asText()).isEqualTo("chart");
        soft.assertThat(bar.path("wells").path("axis")).extracting(JsonNode::asText).containsExactly("Desk");
        JsonNode line = suggest(rita(), "[" + day + "," + revenue + "]");
        soft.assertThat(line.path("visual").asText()).as("a date and a measure").isEqualTo("line");
        soft.assertThat(line.path("panel").path("type").asText()).isEqualTo("line");
        JsonNode matrix = suggest(rita(), "[" + desk + "," + book + "," + revenue + "]");
        soft.assertThat(matrix.path("visual").asText()).as("two fields and a measure").isEqualTo("matrix");
        soft.assertThat(matrix.path("wells").path("rows")).extracting(JsonNode::asText).containsExactly("Desk");
        soft.assertThat(matrix.path("wells").path("columns")).extracting(JsonNode::asText).containsExactly("Book");
        JsonNode table = suggest(rita(), "[" + desk + "," + book + "]");
        soft.assertThat(table.path("visual").asText()).as("fields alone").isEqualTo("table");
        soft.assertThat(table.path("wells").path("columns")).hasSize(2);
        soft.assertThat(suggest(rita(), "[" + revenue + "," + revenue + "]").path("wells").path("values")).as("a field dropped twice counts once").hasSize(1);
        JsonNode none = suggest(rita(), "[" + day + "," + book + "," + revenue + "]");
        soft.assertThat(none.path("visual").isNull()).as("no visual fits: null, never a guess").isTrue();
        soft.assertThat(none.has("panel")).isFalse();
        soft.assertThat(suggest(rita(), "[]").path("visual").isNull()).as("nothing dropped").isTrue();
        soft.assertAll();
        assertThat(call("POST", "/api/v1/bi/studio/suggest", "Bearer drk_notatoken", json.readTree("{\"fields\":[" + revenue + "]}")).andReturn().getResponse().getStatus()).as("no person, no answer").isEqualTo(401);
    }
    @Test @Order(105)
    void theCanvasAsksTheServerWhichVisualsThereAreAndWhatEachFormatHoldsAndTheTwoAgreeWithTheMigrator() throws Exception {
        JsonNode visuals = ok(call("GET", "/api/v1/bi/studio/visuals", rita(), null)).path("visuals");
        List<String> ids = new java.util.ArrayList<>();
        visuals.forEach(v -> ids.add(v.path("id").asText()));
        SoftAssertions soft = new SoftAssertions();
        soft.assertThat(ids).as("a visual in its own right, in the migrator's order").contains("bar", "column", "line", "card", "table", "matrix", "pie", "scatter", "map").doesNotContain("kpi", "multirow-card", "button");
        JsonNode column = null;
        for (JsonNode v : visuals) {
            if (v.path("id").asText().equals("column")) {
                column = v;
            }
            soft.assertThat(v.path("panel").path("kind").asText()).as(v.path("id").asText() + " is a panel kind").isNotBlank();
            soft.assertThat(v.path("label").asText()).isNotBlank();
        }
        soft.assertThat(column.path("panel").path("type").asText()).isEqualTo("bar");
        soft.assertThat(column.path("panel").has("horizontal")).as("a column is a bar chart that is not horizontal").isFalse();
        soft.assertThat(column.path("wells")).extracting(JsonNode::asText).containsExactly("axis", "legend", "split", "values", "details");
        for (JsonNode v : visuals) {
            if (v.path("id").asText().equals("matrix")) {
                soft.assertThat(v.path("panel").path("kind").asText()).isEqualTo("pivot");
                soft.assertThat(v.path("wells")).extracting(JsonNode::asText).containsExactly("rows", "columns", "values");
            }
        }
        JsonNode formats = ok(call("GET", "/api/v1/bi/studio/format-schemas", rita(), null));
        soft.assertThat(formats.path("families").size()).as("the eight families").isEqualTo(8);
        soft.assertThat(formats.has("schemas")).as("the raw files are the old designer's").isFalse();
        for (String id : ids) {
            soft.assertThat(formats.path("types").has(id)).as(id + " has a format family").isTrue();
        }
        JsonNode chart = formats.path("families").path("chart");
        soft.assertThat(chart.path("properties").path("stacked").path("x-group").asText()).as("resolved: x-keys kept, $ref followed").isEqualTo("Values");
        soft.assertAll();
        assertThat(call("GET", "/api/v1/bi/studio/visuals", "Bearer drk_notatoken", null).andReturn().getResponse().getStatus()).isEqualTo(401);
    }
}
