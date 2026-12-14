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
package com.ash.drishtiplatform.rupaka;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.ash.drishtiplatform.framework.server.security.TokenVerifier;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.util.List;
import java.util.Map;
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
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

/**
 * The {@code tests:} of a Sutra saved from the canvas (a report item whose body is a Sutra) over the whole stack, security on: the same {@code POST /items/{id}/tests} as an old
 * report's, with {@code panel:} where the old report said {@code visual:}; publishing refuses a failing test in the test's own words and publishes a passing one; the tests run
 * as the caller and as a role (a steward may check as any role, a writer only as one they hold).
 *
 * <p>Users: ann writes (bi-author, role writer), sue is a steward (bi-steward).
 */
@Tag("kernel")
@SpringBootTest(properties = {"drishti.sources.plugins.demo.settings.ticking=false", "drishti.security.enabled=true",
        "drishti.security.secret=test-secret-that-is-at-least-32-bytes-long", "drishti.packs.enabled=finance",
        "drishti.identity.database-url=jdbc:sqlite:${drishti.test.dir}/bi-sutra-tests-${random.uuid}/identity.db", "drishti.packs.overlay=${drishti.test.dir}/bi-sutra-tests-overlay/added.yaml",
        "drishti.items.dir=${drishti.test.dir}/bi-sutra-tests-folder", "drishti.items.folder-refresh=1s", "drishti.analytics.query.store-dir=${drishti.test.dir}/bi-sutra-tests-store/${random.uuid}"})
@AutoConfigureMockMvc
@TestInstance(TestInstance.Lifecycle.PER_CLASS)
@TestMethodOrder(MethodOrderer.OrderAnnotation.class)
class SutraTestsApiTest {

    private static final String DATASET = "rachana: 3\ntable: tst.st\nversion: 1.0.0\ntitle: Sutra tested\nfrom: { kind: trade }\ncolumns:\n"
            + "  a: { path: \"$.a\", type: string }\n  b: { path: \"$.b\", type: string }\n";

    @Autowired MockMvc mvc;
    @Autowired TokenVerifier tokens;
    final ObjectMapper json = new ObjectMapper();

    String as(String user, String... roles) {
        return "Bearer " + tokens.mint(user, List.of(roles), 300);
    }

    String admin() {
        return as("drishti-dev-admin", "admin");
    }

    String ann() {
        return as("ann", "writer");
    }

    String sue() {
        return as("sue", "steward");
    }

    ResultActions call(String method, String path, String who, Object body) throws Exception {
        var req = switch (method) {
            case "POST" -> post(java.net.URI.create(path));
            default -> put(java.net.URI.create(path));
        };
        req.header("Authorization", who);
        if (body != null) {
            req.contentType(MediaType.APPLICATION_JSON).content(json.writeValueAsString(body));
        }
        return mvc.perform(req);
    }

    JsonNode ok(ResultActions r) throws Exception {
        var res = r.andReturn().getResponse();
        assertThat(res.getStatus()).as(res.getContentAsString()).isBetween(200, 299);
        return json.readTree(res.getContentAsString());
    }

    void role(String name, List<String> bi) throws Exception {
        mvc.perform(put("/api/v1/admin/role-definitions/" + name).header("Authorization", admin()).contentType(MediaType.APPLICATION_JSON)
                .content(json.writeValueAsString(Map.of("kinds", List.of("*"), "approve", false, "bi", bi)))).andExpect(status().isOk());
    }

    String ws;
    String rep;
    long count;

    /** A Sutra over the table's implicit model: a metric panel and the tests the caller gives. */
    static String sutra(String tests) {
        return "rachana: 1.7\nsutra: tested-sutra\nversion: 1\nmodel: \"table:tst.st\"\npages:\n  - id: main\n    title: Main\n    layout: { grid: placed }\n    panels:\n"
                + "      - { id: n, kind: metric, title: N, at: { x: 0, \"y\": 0, w: 3, h: 2 }, wells: { values: [Count of st] } }\n"
                + "tests:\n" + tests;
    }

    String item(String id) {
        return "/api/v1/bi/items/" + id;
    }

    @BeforeAll
    void setUp() throws Exception {
        role("writer", List.of("bi", "bi-author"));
        role("reader", List.of("bi"));
        role("steward", List.of("bi", "bi-steward"));
        for (String u : List.of("ann:writer", "sue:steward")) {
            String[] n = u.split(":");
            mvc.perform(post("/api/v1/admin/users").header("Authorization", admin()).contentType(MediaType.APPLICATION_JSON)
                    .content(json.writeValueAsString(Map.of("username", n[0], "displayName", n[0], "email", n[0] + "@desk.test", "roles", List.of(n[1]),
                            "packs", List.of("finance"), "password", "long-enough-pass-1")))).andExpect(status().isCreated());
        }
        ws = ok(call("POST", "/api/v1/bi/workspaces", ann(), Map.of("name", "Sutra Tests Desk"))).path("id").asText();
        call("POST", "/api/v1/bi/workspaces/" + ws + "/items", ann(), Map.of("kind", "table", "title", "Sutra tested", "body", DATASET, "audienceRoles", List.of("steward", "reader")))
                .andExpect(status().isCreated());
        rep = ok(call("POST", "/api/v1/bi/workspaces/" + ws + "/items", ann(), Map.of("kind", "report", "title", "Tested Sutra", "body", sutra("  - { name: probe, panel: n, expect: -1 }\n"))))
                .path("id").asText();
        JsonNode probe = ok(call("POST", item(rep) + "/tests", ann(), Map.of()));
        count = probe.path("results").get(0).path("actual").asLong();
        assertThat(count).as(probe.toString()).isPositive();
    }

    @Test @Order(1)
    void aSutrasTestsPassFailOrCannotRunThroughTheEndpointAnOldReportUses() throws Exception {
        String tests = "  - { name: panel shows the count, panel: n, expect: " + count + " }\n"
                + "  - { name: panel is wrong, panel: n, expect: 1 }\n"
                + "  - { name: measure of the model, measure: Count of st, expect: { min: 1 } }\n";
        call("PUT", item(rep), ann(), Map.of("body", sutra(tests))).andExpect(status().isOk());
        JsonNode r = ok(call("POST", item(rep) + "/tests", ann(), Map.of()));
        Map<String, String> got = new java.util.LinkedHashMap<>();
        r.path("results").forEach(x -> got.put(x.path("name").asText(), x.path("status").asText()));
        assertThat(got).containsEntry("panel shows the count", "pass").containsEntry("panel is wrong", "fail").containsEntry("measure of the model", "pass");
        assertThat(r.path("total").asInt()).isEqualTo(3);
        assertThat(r.path("ok").asBoolean()).isFalse();
        JsonNode wrong = null;
        for (JsonNode x : r.path("results")) {
            if (x.path("name").asText().equals("panel is wrong")) {
                wrong = x;
            }
        }
        assertThat(wrong.path("kind").asText()).isEqualTo("panel");
        assertThat(wrong.path("message").asText()).contains("expected 1").contains("got " + count);
        // an unsaved draft is checked from its text, as an old report's is
        JsonNode draft = ok(call("POST", item(rep) + "/tests", ann(), Map.of("yaml", sutra("  - { name: draft, panel: n, expect: " + count + " }\n"))));
        assertThat(draft.path("ok").asBoolean()).isTrue();
    }

    @Test @Order(2)
    void theTestsRunAsTheCallerAndAsARoleAStewardMayCheckAsAny() throws Exception {
        call("PUT", "/api/v1/bi/workspaces/" + ws + "/members/sue", ann(), Map.of("role", "member")).andExpect(status().isOk());
        JsonNode asWriter = ok(call("POST", item(rep) + "/tests", ann(), Map.of("role", "writer")));
        assertThat(asWriter.path("role").asText()).isEqualTo("writer");
        assertThat(asWriter.path("passed").asInt()).isEqualTo(2);
        JsonNode asReader = ok(call("POST", item(rep) + "/tests", ann(), Map.of("role", "reader")));
        assertThat(asReader.path("errors").asInt()).isEqualTo(3);
        assertThat(asReader.path("results").get(0).path("message").asText()).contains("does not hold the role 'reader'");
        JsonNode steward = ok(call("POST", item(rep) + "/tests", sue(), Map.of("role", "reader")));
        assertThat(steward.path("passed").asInt()).as("a steward may run as any role").isEqualTo(2);
        assertThat(steward.path("errors").asInt()).isZero();
    }
    @Test @Order(3)
    void publishingASutraWithAFailingTestIsRefusedInTheTestsWordsAndAPassingOnePublishes() throws Exception {
        call("POST", item(rep) + "/publish", ann(), Map.of("note", "first")).andExpect(status().is(409)).andExpect(jsonPath("$.code").value("DRS-9043"))
                .andExpect(jsonPath("$.detail").value(org.hamcrest.Matchers.containsString("panel is wrong: expected 1, got " + count)));
        call("PUT", item(rep), ann(), Map.of("body", sutra("  - { name: panel shows the count, panel: n, expect: " + count + " }\n  - { name: measure, measure: Count of st, expect: { min: 1 } }\n")))
                .andExpect(status().isOk());
        JsonNode published = ok(call("POST", item(rep) + "/publish", ann(), Map.of("note", "mended")));
        assertThat(published.path("publishedVersion").asInt()).isEqualTo(1);
    }

    /**
     * A test that names a panel the Sutra does not have is refused when the Sutra is compiled (Rachana 1.8, RCH-2304), not run to an "error" result: the check and the
     * publish say so in words (DRS-9035, the Sutra does not compile) and name the panel; a draft is checked the same way.
     */
    @Test @Order(4)
    void aTestThatNamesAMissingPanelIsRefusedAtCompileInWordsByTheCheckAndThePublish() throws Exception {
        String ghost = sutra("  - { name: a panel that is not there, panel: ghost, expect: 1 }\n  - { name: panel shows the count, panel: n, expect: " + count + " }\n");
        call("PUT", item(rep), ann(), Map.of("body", ghost)).andExpect(status().isOk());
        call("POST", item(rep) + "/tests", ann(), Map.of()).andExpect(status().is(422)).andExpect(jsonPath("$.code").value("DRS-9035"))
                .andExpect(jsonPath("$.detail").value(org.hamcrest.Matchers.allOf(org.hamcrest.Matchers.containsString("RCH-2304"),
                        org.hamcrest.Matchers.containsString("'ghost'"), org.hamcrest.Matchers.containsString("does not have"))));
        call("POST", item(rep) + "/tests", ann(), Map.of("yaml", ghost)).andExpect(status().is(422)).andExpect(jsonPath("$.detail").value(org.hamcrest.Matchers.containsString("RCH-2304")));
        call("POST", item(rep) + "/publish", ann(), Map.of("note", "ghost")).andExpect(status().is4xxClientError())
                .andExpect(jsonPath("$.detail").value(org.hamcrest.Matchers.allOf(org.hamcrest.Matchers.containsString("RCH-2304"), org.hamcrest.Matchers.containsString("'ghost'"))));
    }

}
