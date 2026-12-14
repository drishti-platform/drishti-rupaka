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
package com.ash.drishtiplatform.rupaka.tables;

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
 * Rupaka phase 2 over the whole stack, security on, over a small generated lake read through a real file connector: the dataset API (list, model,
 * validate, query as JSON and Arrow, explain), row rules and masks for three roles, the layers (rollup, columns), the result cache and a data-load
 * signal that rebuilds exactly the date it names, sample visibility, the model started from the packs, and the refusals with their DRS codes.
 *
 * <p>Roles: bi-risk (raw), desk-head (raw, rows of their desks), analyst (no raw), author (bi-author), plain (no BI power).
 */
@Tag("kernel")
@SpringBootTest(properties = {"drishti.sources.connectors-dir=${drishti.test.dir}/connectors/dataset-api", "drishti.sources.plugins.demo.settings.ticking=false", "drishti.security.enabled=true",
        "drishti.security.secret=test-secret-that-is-at-least-32-bytes-long", "drishti.packs.enabled=finance",
        "drishti.identity.database-url=jdbc:sqlite:${drishti.test.dir}/bi-dataset-${random.uuid}/identity.db", "drishti.packs.overlay=${drishti.test.dir}/bi-dataset-overlay/added.yaml",
        "drishti.items.dir=${drishti.test.dir}/bi-dataset-folder", "drishti.tables.root=${drishti.test.dir}/bi-dataset-folder/tables", "drishti.items.folder-refresh=1s", "drishti.analytics.query.store-dir=${drishti.test.dir}/bi-dataset-store/${random.uuid}",
        "drishti.packs.samples=developers", "drishti.sources.plugins.file.enabled=false"})
@AutoConfigureMockMvc
@TestInstance(TestInstance.Lifecycle.PER_CLASS)
@TestMethodOrder(MethodOrderer.OrderAnnotation.class)
class DatasetApiTest {

    static {
        com.ash.drishtiplatform.framework.server.ConnectorFixtures.copy("dataset-api");
    }

    /** The trades of lake-test a table of the layer (its model is lake-test). */
    static final String DS = "file:table:bi.lake_test_trades";
    static Path root;

    @Autowired MockMvc mvc;
    @Autowired TokenVerifier tokens;
    final ObjectMapper json = new ObjectMapper();

    static String trade(String id, String desk, String book, String ccy, String cp, double notional, double mtm, String day) {
        return "{\"id\":\"" + id + "\",\"tradeId\":\"" + id + "\",\"desk\":\"" + desk + "\",\"book\":\"" + book + "\",\"currency\":\"" + ccy + "\",\"counterparty\":{\"id\":\"" + cp
                + "\"},\"notional\":" + notional + ",\"mtm\":" + mtm + ",\"tradeDate\":\"" + day + "\"}";
    }

    static void day(String day, double scale) throws Exception {
        List<String> lines = new ArrayList<>();
        for (int i = 0; i < 24; i++) {
            lines.add(trade("T-" + day.substring(8) + "-" + i, i % 3 == 0 ? "DESK-A" : i % 3 == 1 ? "DESK-B" : "DESK-C", "BOOK-" + (i % 3 + 1), i % 2 == 0 ? "USD" : "EUR", "CP-" + (i % 4),
                    1000.0 * (i + 1) * scale, ((i % 5) - 2) * 100.0, day));
        }
        Path f = root.resolve("lake").resolve(day).resolve("trade.jsonl");
        Files.createDirectories(f.getParent());
        Files.write(f, lines, StandardCharsets.UTF_8);
    }

    @DynamicPropertySource
    static void lake(DynamicPropertyRegistry r) throws Exception {
        root = com.ash.drishtiplatform.framework.server.TestRun.temp("drishti-bi-lake");
        day("2026-10-07", 1);
        day("2026-10-08", 1);
        Files.createDirectories(root.resolve("ref"));
        Files.write(root.resolve("ref").resolve("book.jsonl"), List.of("{\"id\":\"BOOK-1\",\"bookId\":\"BOOK-1\",\"name\":\"Rates one\",\"desk\":\"DESK-A\"}",
                "{\"id\":\"BOOK-2\",\"bookId\":\"BOOK-2\",\"name\":\"FX one\",\"desk\":\"DESK-B\"}", "{\"id\":\"BOOK-3\",\"bookId\":\"BOOK-3\",\"name\":\"Credit one\",\"desk\":\"DESK-C\"}"));
        r.add("test-connectors.test-lake.root", () -> root.resolve("lake").toString());
        r.add("test-connectors.test-ref.root", () -> root.resolve("ref").toString());
    }

    static {
        try {
            Path datasets = com.ash.drishtiplatform.framework.server.TestRun.root().resolve("bi-dataset-folder/datasets");
            Files.createDirectories(datasets);
            // a dataset is asked through its model: lake-test.s tables and model are under tables/
            com.ash.drishtiplatform.framework.server.analytics.items.TablesFolder.place(datasets.getParent(), "DatasetApiTest");
        } catch (java.io.IOException e) {
            throw new java.io.UncheckedIOException(e);
        }
    }

    // ---- plumbing ----------------------------------------------------------------------------------------------------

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

    String hugo() {
        return as("hugo", "desk-head");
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
        return json.readTree(r.andExpect(status().is2xxSuccessful()).andReturn().getResponse().getContentAsString());
    }

    void refused(ResultActions r, int status, String code) throws Exception {
        r.andExpect(status().is(status)).andExpect(jsonPath("$.code").value(code));
    }

    static final String MODEL = "lake-test@1";
    static final java.util.Set<String> MEASURES = java.util.Set.of("Notional", "MTM", "Trades", "Big");

    /** A 2.1 dataset query written as the model query it is since 2.2 (what the 410 of POST /datasets/{id}/query hands back). */
    String mq(String body) throws Exception {
        JsonNode b = json.readTree(body);
        Map<String, Object> q = new java.util.LinkedHashMap<>();
        q.put("mq", 1);
        q.put("model", MODEL);
        Map<String, Object> select = new java.util.LinkedHashMap<>();
        select.put("fields", b.path("fields").isArray() ? json.convertValue(b.path("fields"), List.class) : List.of());
        select.put("measures", b.path("measures").isArray() ? json.convertValue(b.path("measures"), List.class) : List.of());
        q.put("select", select);
        List<Object> where = new ArrayList<>();
        List<Object> having = new ArrayList<>();
        for (JsonNode f : b.path("filters")) {
            Map<String, Object> one = new java.util.LinkedHashMap<>();
            boolean measure = MEASURES.contains(f.path("field").asText());
            one.put(measure ? "measure" : "field", f.path("field").asText());
            one.put("op", f.path("op").asText());
            if (f.has("values")) {
                one.put(measure ? "value" : "values", measure ? json.convertValue(f.path("values").get(0), Object.class) : json.convertValue(f.path("values"), List.class));
            }
            (measure ? having : where).add(one);
        }
        if (!where.isEmpty()) {
            q.put("where", where);
        }
        if (!having.isEmpty()) {
            q.put("having", having);
        }
        JsonNode d = b.path("dates");
        if (d.has("from")) {
            q.put("time", !d.has("to") || d.path("to").asText().equals(d.path("from").asText()) ? Map.of("as-of", d.path("from").asText())
                    : Map.of("window", Map.of("from", d.path("from").asText(), "to", d.path("to").asText())));
        }
        return json.writeValueAsString(q);
    }

    JsonNode query(String who, String body) throws Exception {
        return ok(call("POST", "/api/v1/bi/mq", who, mq(body)));
    }

    static Map<String, Double> byFirstColumn(JsonNode answer, int valueColumn) {
        Map<String, Double> out = new TreeMap<>();
        for (JsonNode row : answer.path("rows")) {
            out.put(row.get(0).asText(), row.get(valueColumn).isNull() ? null : row.get(valueColumn).asDouble());
        }
        return out;
    }

    static double expected(String desk, int day, double scale) {
        double sum = 0;
        for (int i = 0; i < 24; i++) {
            String d = i % 3 == 0 ? "DESK-A" : i % 3 == 1 ? "DESK-B" : "DESK-C";
            if (desk == null || d.equals(desk)) {
                sum += 1000.0 * (i + 1) * scale;
            }
        }
        return sum;
    }

    @BeforeAll
    void setUp() throws Exception {
        role("bi-risk", List.of("bi"), true, false);
        role("desk-head", List.of("bi"), true, false);
        role("bi-analyst", List.of("bi"), false, false);
        role("report-author", List.of("bi", "bi-author"), false, false);
        role("plain", List.of(), false, false);
        for (String u : List.of("rita:bi-risk:", "hana:desk-head:DESK-A", "hugo:desk-head:DESK-B; DESK-C", "ann:bi-analyst:", "wes:report-author:", "nobi:plain:")) {
            String[] n = u.split(":", -1);
            mvc.perform(post("/api/v1/admin/users").header("Authorization", admin()).contentType(MediaType.APPLICATION_JSON)
                    .content(json.writeValueAsString(Map.of("username", n[0], "displayName", n[0], "email", n[0] + "@desk.test", "desk", n[2], "roles", List.of(n[1]),
                            "packs", List.of("finance"), "password", "long-enough-pass-1")))).andExpect(status().isCreated());
        }
    }

    void role(String name, List<String> bi, boolean raw, boolean approve) throws Exception {
        var r = mvc.perform(put("/api/v1/admin/role-definitions/" + name).header("Authorization", admin()).contentType(MediaType.APPLICATION_JSON)
                .content(json.writeValueAsString(Map.of("kinds", List.of("*"), "approve", approve, "raw", raw, "bi", bi)))).andReturn().getResponse();
        assertThat(r.getStatus()).as(r.getContentAsString()).isEqualTo(200);
    }

    // ---- the tests ---------------------------------------------------------------------------------------------------

    List<String> maskedColumns(JsonNode model) {
        List<String> out = new ArrayList<>();
        model.path("tables").forEach(t -> t.path("columns").forEach(c -> {
            if (c.path("masked").asBoolean()) {
                out.add(t.path("name").asText() + "." + c.path("name").asText());
            }
        }));
        return out;
    }

    static String explain(String mq) {
        return mq.substring(0, mq.length() - 1) + ",\"options\":{\"explain\":true}}";
    }

    @Test @Order(13)
    void aCopyInMyWorkspaceIsADraftOnlyItsOwnerReads() throws Exception {
        String yaml = java.nio.file.Files.readString(com.ash.drishtiplatform.framework.server.TestRun.root().resolve("bi-dataset-folder/tables/bi/lake_test_trades.table.yaml"))
                .replace("table: bi.lake_test_trades", "table: bi.my_trades");
        JsonNode created = ok(call("POST", "/api/v1/bi/workspaces/me/items", wes(), Map.of("kind", "table", "title", "My copy", "body", yaml)));
        String id = created.path("id").asText();
        refused(call("GET", "/api/v1/bi/datasets/" + id, rita(), null), 404, "DRS-9001");                 // a personal draft is private
        JsonNode mine = ok(call("GET", "/api/v1/bi/datasets/" + id, wes(), null));
        assertThat(mine.path("tables").size()).isEqualTo(1);
    }
}
