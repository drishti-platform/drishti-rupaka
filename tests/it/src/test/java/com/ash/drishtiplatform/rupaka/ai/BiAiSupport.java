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
package com.ash.drishtiplatform.rupaka.ai;
package com.ash.drishtiplatform.rupaka.ai;


import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.ash.drishtiplatform.framework.server.security.TokenVerifier;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.TestInstance;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;


/**
 * The BI AI cases' common ground: a small generated lake, the report and model files of the cases, the mock model of the site (type {@code spy}, which tells
 * {@link PromptSpy} what it is asked), the readers and authors with their roles; security on. The module answers over the platform's HTTP surface, as hosted.
 */
@Tag("kernel")
@SpringBootTest(properties = {"drishti.sources.connectors-dir=${drishti.test.dir}/connectors/bi-ai", "drishti.sources.plugins.demo.settings.ticking=false", "drishti.security.enabled=true",
        "drishti.security.secret=test-secret-that-is-at-least-32-bytes-long", "drishti.packs.enabled=finance",
        "drishti.identity.database-url=jdbc:sqlite:${drishti.test.dir}/bi-ai-${random.uuid}/identity.db", "drishti.packs.overlay=${drishti.test.dir}/bi-ai-overlay/added.yaml",
        "drishti.bi.dir=${drishti.test.dir}/bi-ai-folder", "drishti.tables.root=${drishti.test.dir}/bi-ai-folder/tables", "drishti.bi.folder-refresh=1s", "drishti.bi.query.store-dir=${drishti.test.dir}/bi-ai-store/${random.uuid}",
        "drishti.packs.samples=developers", "drishti.sources.plugins.file.enabled=false",
        "drishti.ai.enabled=true", "drishti.ai.dir=${drishti.test.dir}/bi-ai/ai", "drishti.ai.default-model=mock/m", "drishti.ai.watch=off",
        "drishti.ai.policy.features.[bi-draft].roles[0]=report-author"})
@AutoConfigureMockMvc
@TestInstance(TestInstance.Lifecycle.PER_CLASS)
abstract class BiAiSupport {

    static {
        com.ash.drishtiplatform.framework.server.ConnectorFixtures.copy("bi-ai");
    }

    static final String REPORT = "file:report:lake-report";
    static final JsonNode DATES = new ObjectMapper().createObjectNode().set("dates", new ObjectMapper().createObjectNode().put("from", "2026-10-08").put("to", "2026-10-08"));
    static Path root;

    @Autowired MockMvc mvc;
    @Autowired TokenVerifier tokens;
    final ObjectMapper json = new ObjectMapper();

    static void day(String day) throws Exception {
        List<String> lines = new ArrayList<>();
        for (int i = 0; i < 24; i++) {
            lines.add("{\"id\":\"T-" + day.substring(8) + "-" + i + "\",\"tradeId\":\"T-" + day.substring(8) + "-" + i + "\",\"desk\":\"DESK-" + (char) ('A' + i % 3)
                    + "\",\"book\":\"BOOK-" + (i % 3 + 1) + "\",\"currency\":\"" + (i % 2 == 0 ? "USD" : "EUR") + "\",\"notional\":" + 1000.0 * (i + 1) + ",\"mtm\":"
                    + ((i % 5) - 2) * 100.0 + ",\"tradeDate\":\"" + day + "\"}");
        }
        Path f = root.resolve("lake").resolve(day).resolve("trade.jsonl");
        Files.createDirectories(f.getParent());
        Files.write(f, lines, StandardCharsets.UTF_8);
    }

    @DynamicPropertySource
    static void lake(DynamicPropertyRegistry r) throws Exception {
        root = com.ash.drishtiplatform.framework.server.TestRun.temp("drishti-bi-ai-lake");
        day("2026-10-08");
        r.add("test-connectors.ai-lake.root", () -> root.resolve("lake").toString());
    }

    static {
        try {
            Path datasets = com.ash.drishtiplatform.framework.server.TestRun.root().resolve("bi-ai-folder/datasets");
            Path reports = com.ash.drishtiplatform.framework.server.TestRun.root().resolve("bi-ai-folder/reports");
            Path ai = com.ash.drishtiplatform.framework.server.TestRun.root().resolve("bi-ai/ai");
            Files.createDirectories(datasets);
            Files.createDirectories(reports);
            Files.createDirectories(ai);
            Files.writeString(reports.resolve("lake-report.report.yaml"), """
                    report: lake-report
                    title: Lake report
                    model: lake-report@1
                    pages:
                      - id: main
                        title: Main
                        visuals:
                          - { id: total, type: card, title: Notional, at: { x: 0, y: 0, w: 3, h: 2 }, wells: { values: [Notional] } }
                          - { id: by-desk, type: bar, title: Notional by desk, at: { x: 0, y: 2, w: 6, h: 4 }, wells: { axis: [trades.desk], values: [Notional] } }
                    """);
            Path models = com.ash.drishtiplatform.framework.server.TestRun.root().resolve("bi-ai-folder/models");
            Files.createDirectories(models);
            // the same lake through the model layer: a rachana 2 dataset and a model over it
            Files.writeString(reports.resolve("lake-model-report.report.yaml"), """
                    rachana: 2
                    report: lake-model-report
                    version: 1
                    title: Lake model report
                    model: lake-model@1
                    pages:
                      - id: main
                        title: Main
                        visuals:
                          - { id: total, type: card, title: Notional, at: { x: 0, y: 0, w: 3, h: 2 }, wells: { values: [Notional] } }
                    """);
            Files.writeString(ai.resolve("mock.yaml"), """
                    type: spy
                    models:
                      - name: m
                    mock:
                      rules:
                        - match: "INVALIDDRAFT"
                          reply: "report: bad\\nmodel: lake-report@1\\npages:\\n  - id: p\\n    visuals:\\n      - { id: v, type: bar, at: { x: 0, y: 0, w: 4, h: 3 }, wells: { axis: [trades.nope], values: [Nothing] } }\\n"
                        - match: "TASK: suggest-visuals"
                          reply: |
                            rachana: 1
                            report: suggestions
                            version: 1
                            title: Suggestions
                            dataset: something-else
                            pages:
                              - id: main
                                title: Main
                                visuals:
                                  - { id: by-desk, type: bar, title: Notional by desk, at: { x: 0, y: 0, w: 6, h: 4 }, wells: { axis: [trades.desk], values: [Notional] }, alt: Which desks carry the notional }
                                  - { id: desk-filter, type: slicer, title: Desk, at: { x: 6, y: 0, w: 3, h: 4 }, wells: { field: [trades.desk] }, alt: Filter the page to one desk }
                                  - { id: total-card, type: card, title: Total notional, at: { x: 9, y: 0, w: 3, h: 2 }, wells: { values: [Notional] }, alt: The total at a glance }
                        - match: "TASK: explain-checks"
                          reply: '{"items":[{"n":1,"explain":"The bar chart reads a field the dataset does not have.","fix":"Use trades.desk instead."},{"n":2,"explain":"Second one.","fix":"Fix it."}]}'
                        - match: "DATASET bi.lake_report_trades"
                          reply: '{"relationships":[{"from":"lake_report_trades.currency","to":"lake_report_trades.desk","why":"same table"}],"measures":[{"name":"Average notional","expr":"avg(lake_report_trades.notional)","description":"Mean notional of a trade"},{"name":"Bad","expr":"sum(lake_report_trades.nothing)","description":"x"},{"name":"Count of lake_report_trades","expr":"count(lake_report_trades)","description":"already there"}],"columns":[{"field":"lake_report_trades.book","description":"The book the trade sits in"},{"field":"lake_report_trades.desk","description":"already described"},{"field":"lake_report_trades.ghost","description":"not a column"}]}'
                        - match: "TASK: dataset-helper"
                          reply: '{"relationships":[{"from":"trades.currency","to":"trades.desk","why":"same table"},{"from":"trades.nope","to":"x.y"}],"measures":[{"name":"Average notional","expr":"avg(trades.notional)","description":"Mean notional of a trade"},{"name":"Bad","expr":"sum(trades.nothing)","description":"x"},{"name":"MTM","expr":"sum(trades.mtm)","description":"already there"}],"columns":[{"field":"trades.book","description":"The book the trade sits in"},{"field":"trades.desk","description":"already described"},{"field":"trades.ghost","description":"not a column"}]}'
                        - match: "TASK: summarise\\nREPORT"
                          reply: "Notional stands at 300,000 across three desks."
                        - match: "TASK: draft-report"
                          reply: |
                            ```yaml
                            rachana: 1
                            report: drafted
                            version: 1
                            title: Drafted
                            dataset: something-else
                            pages:
                              - id: main
                                title: Main
                                visuals:
                                  - { id: by-desk, type: bar, title: Notional by desk, at: { x: 0, y: 0, w: 6, h: 4 }, wells: { axis: [trades.desk], values: [Notional] }, alt: Bar chart of notional by desk }
                            ```
                        - match: "QUESTION: [^\\n]*mtm"
                          reply: '{"fields":["trades.desk"],"measures":["MTM"],"dates":{"from":"2026-10-08","to":"2026-10-08"}}'
                        - match: "QUESTION: [^\\n]*nonsense"
                          reply: '{"fields":["trades.nope"],"measures":["Notional"]}'
                        - match: "QUESTION: [^\\n]*desk"
                          reply: '{"fields":["trades.desk"],"measures":["Notional"],"dates":{"from":"2026-10-08","to":"2026-10-08"},"orderBy":[{"by":"Notional","desc":true}]}'
                        - match: "QUESTION: [^\\n]*total"
                          reply: '{"fields":[],"measures":["Notional"],"dates":{"from":"2026-10-08","to":"2026-10-08"}}'
                    """);
            com.ash.drishtiplatform.framework.server.bi.TablesFolder.place(datasets.getParent(), "BiAiTest");
        } catch (java.io.IOException e) {
            throw new java.io.UncheckedIOException(e);
        }
    }

    String as(String user, String... roles) {
        return "Bearer " + tokens.mint(user, List.of(roles), 300);
    }

    ResultActions send(String path, String who, Object body) throws Exception {
        return mvc.perform(post(java.net.URI.create(path)).header("Authorization", who).contentType(MediaType.APPLICATION_JSON).content(json.writeValueAsString(body)));
    }

    JsonNode ok(ResultActions r) throws Exception {
        return json.readTree(r.andExpect(status().isOk()).andReturn().getResponse().getContentAsString());
    }

    @BeforeAll
    void setUp() throws Exception {
        String admin = as("drishti-dev-admin", "admin");
        role(admin, "bi-risk", List.of("bi"), true);
        role(admin, "desk-head", List.of("bi"), true);
        role(admin, "bi-analyst", List.of("bi"), false);
        role(admin, "report-author", List.of("bi", "bi-author"), false);
        role(admin, "other-author", List.of("bi", "bi-author"), false);
        role(admin, "plain", List.of(), false);
        for (String u : List.of("rita:bi-risk:", "hana:desk-head:DESK-A", "ann:bi-analyst:", "wes:report-author:", "ora:other-author:", "nobi:plain:")) {
            String[] n = u.split(":", -1);
            mvc.perform(post("/api/v1/admin/users").header("Authorization", admin).contentType(MediaType.APPLICATION_JSON)
                    .content(json.writeValueAsString(Map.of("username", n[0], "displayName", n[0], "email", n[0] + "@desk.test", "desk", n[2], "roles", List.of(n[1]),
                            "packs", List.of("finance"), "password", "long-enough-pass-1")))).andExpect(status().isCreated());
        }
    }

    void role(String admin, String name, List<String> biPowers, boolean raw) throws Exception {
        mvc.perform(put("/api/v1/admin/role-definitions/" + name).header("Authorization", admin).contentType(MediaType.APPLICATION_JSON)
                .content(json.writeValueAsString(Map.of("kinds", List.of("*"), "approve", false, "raw", raw, "bi", biPowers)))).andExpect(status().isOk());
    }
}
