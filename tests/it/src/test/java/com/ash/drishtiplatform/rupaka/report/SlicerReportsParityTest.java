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
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.ash.drishtiplatform.framework.server.security.TokenVerifier;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestInstance;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;

/**
 * A9b: the shipped slicer reports give the same answer rows on the old slicer path and on the page view. The reports are the slicer reports of the migrator corpus,
 * one row per slicer in the migrator's golden {@code rupaka/migrator/slicer-controls.tsv} (written by {@code ReportMigratorGoldenTest} from the framework and Banking
 * checkouts: report, page, slicer, mode, scope, sync group, and the control the migrated Sutra made of it). Each report is placed here as it is to the slicer path: its
 * pages and slicers with their ids, mode, scope and sync group; its slicers read a field of this test's lake of the same kind (a list or a dropdown a text field, a range
 * the notional or the trade date as the control's kind says, a relative date the trade date); each page carries a card, a bar and a table, and one more page without a
 * slicer is there for the report-scoped ones.
 *
 * <p>For every slicer, each of its choices (one value, two values; a closed and an open range; two windows) is asked both ways, as two readers (all rows; one desk):
 * <b>before</b> = the per-visual route {@code /query} with the choice as {@code state.slicers} (every slicer of its sync group set, as the old page did); <b>after</b> =
 * the page route {@code /pages/{page}/view} with the choice as the control's text in {@code controls}. The rows of every data visual of every page are equal, the page
 * view names the migrated control ids, and the number of rows compared per report is the recorded column of {@code page-view/slicer-reports.tsv} (record again with
 * {@code -Drupaka.parity.record=true}), so the check never passes on empty answers. Each report must also have a choice that narrows some visual. The time of every page
 * view is written to {@code target/slicer-parity.tsv} (the i12 stop rule on slicer lists over 1 s is about the demo lake; this lake is small).
 */
@Tag("kernel")
@SpringBootTest(properties = {"drishti.sources.connectors-dir=${drishti.test.dir}/connectors/rupaka-report-api", "drishti.sources.plugins.demo.settings.ticking=false",
        "drishti.security.enabled=true", "drishti.security.secret=test-secret-that-is-at-least-32-bytes-long", "drishti.packs.enabled=finance",
        "drishti.identity.database-url=jdbc:sqlite:${drishti.test.dir}/slicer-parity-${random.uuid}/identity.db", "drishti.items.dir=${drishti.test.dir}/slicer-parity-folder",
        "drishti.tables.root=${drishti.test.dir}/slicer-parity-folder/tables", "drishti.items.folder-refresh=1s",
        "drishti.analytics.query.store-dir=${drishti.test.dir}/slicer-parity-store/${random.uuid}", "drishti.packs.samples=developers",
        "drishti.sources.plugins.file.enabled=false", "drishti.business-date.today=2026-10-08"})
@AutoConfigureMockMvc
@TestInstance(TestInstance.Lifecycle.PER_CLASS)
class SlicerReportsParityTest {

    /** The migrator's golden of the corpus slicers (this test runs in tests/it). */
    static final Path CONTROLS = Path.of("../../modules/rupaka/java/rupaka-service/src/test/resources/rupaka/migrator/slicer-controls.tsv");
    static final Path RECORDED = Path.of("src/test/resources/page-view/slicer-reports.tsv");
    static final String DATES = "{\"from\":\"2026-10-07\",\"to\":\"2026-10-08\"}";
    static final List<String> TEXT_FIELDS = List.of("trades.currency", "trades.desk", "trades.book");

    /** One slicer of the corpus as the golden lists it. */
    record Slicer(String page, String id, String mode, String scope, String sync, String control, String kind) {}

    /** One shipped slicer report: its corpus path, the id it is placed under here, its slicers in the corpus order. */
    record Shipped(String path, String name, List<Slicer> slicers) {
        List<String> pages() {
            List<String> out = new ArrayList<>();
            slicers.forEach(s -> {
                if (!out.contains(s.page())) {
                    out.add(s.page());
                }
            });
            return out;
        }
    }

    static Path root;
    static final List<Shipped> SHIPPED = new ArrayList<>();

    @Autowired MockMvc mvc;
    @Autowired TokenVerifier tokens;
    final ObjectMapper json = new ObjectMapper();

    static {
        com.ash.drishtiplatform.framework.server.ConnectorFixtures.copy("rupaka-report-api");
        try {
            Map<String, List<Slicer>> by = new LinkedHashMap<>();
            List<String> lines = Files.readAllLines(CONTROLS, StandardCharsets.UTF_8);
            for (String line : lines.subList(1, lines.size())) {
                if (line.isBlank()) {
                    continue;
                }
                String[] c = line.split("\t", -1);
                by.computeIfAbsent(c[0], k -> new ArrayList<>()).add(new Slicer(c[1], c[2], c[3], c[4], c[5], c[6], c[7]));
            }
            int n = 0;
            for (Map.Entry<String, List<Slicer>> e : by.entrySet()) {
                SHIPPED.add(new Shipped(e.getKey(), String.format("parity-%02d", ++n), e.getValue()));
            }
            Path reports = com.ash.drishtiplatform.framework.server.TestRun.root().resolve("slicer-parity-folder/reports");
            Files.createDirectories(reports);
            for (Shipped s : SHIPPED) {
                Files.writeString(reports.resolve(s.name() + ".report.yaml"), yaml(s), StandardCharsets.UTF_8);
            }
            com.ash.drishtiplatform.framework.server.analytics.items.TablesFolder.place(reports.getParent(), "SlicerReportsParityTest");
        } catch (java.io.IOException e) {
            throw new java.io.UncheckedIOException(e);
        }
    }

    /** The field a slicer reads here: a field of this lake of the slicer's kind. */
    static String field(Slicer s, int k) {
        return switch (s.kind()) {
            case "number-range" -> "trades.notional";
            case "date-range", "relative-date" -> "trades.tradeDate";
            default -> TEXT_FIELDS.get(k % TEXT_FIELDS.size());
        };
    }

    /** The report as the slicer path sees it: the shipped pages and slicers (ids, mode, scope, sync group), three data visuals a page, and a page without a slicer. */
    static String yaml(Shipped s) {
        StringBuilder y = new StringBuilder("report: " + s.name() + "\ntitle: \"Slicer parity of " + s.path() + "\"\nmodel: slicer-parity@1\npages:\n");
        List<String> pages = new ArrayList<>(s.pages());
        pages.add("parity-other");
        for (String page : pages) {
            y.append("  - id: ").append(page).append("\n    title: ").append(page).append("\n    visuals:\n");
            int x = 0;
            for (int k = 0; k < s.slicers().size(); k++) {
                Slicer sl = s.slicers().get(k);
                if (!sl.page().equals(page)) {
                    continue;
                }
                y.append("      - { id: ").append(sl.id()).append(", type: slicer, title: ").append(sl.id()).append(", at: { x: ").append(x % 12).append(", y: 0, w: 3, h: 2 }, wells: { field: [")
                        .append(field(sl, k)).append("] }, format: { mode: ").append(sl.mode()).append(", scope: ").append(sl.scope())
                        .append(sl.sync().isEmpty() ? "" : ", syncGroup: " + sl.sync()).append(" } }\n");
                x += 3;
            }
            y.append("      - { id: ").append(page).append("-total, type: card, title: Notional, at: { x: 0, y: 2, w: 3, h: 2 }, wells: { values: [Notional] } }\n");
            y.append("      - { id: ").append(page).append("-by-desk, type: bar, title: By desk, at: { x: 3, y: 2, w: 9, h: 4 }, wells: { axis: [trades.desk], values: [Notional, Trades] } }\n");
            y.append("      - { id: ").append(page).append("-rows, type: table, title: Trades, at: { x: 0, y: 6, w: 12, h: 4 }, wells: { columns: [trades.tradeId, trades.desk, trades.book, trades.currency, trades.tradeDate, Notional] },")
                    .append(" sort: { by: trades.tradeId }, limit: 100 }\n");
        }
        return y.toString();
    }

    static String tradeLine(String day, int i) {
        String desk = i % 3 == 0 ? "DESK-A" : i % 3 == 1 ? "DESK-B" : "DESK-C";
        return "{\"id\":\"T-" + day.substring(8) + "-" + i + "\",\"tradeId\":\"T-" + day.substring(8) + "-" + i + "\",\"desk\":\"" + desk + "\",\"book\":\"BOOK-" + (i % 4 + 1)
                + "\",\"currency\":\"" + List.of("USD", "EUR", "GBP").get(i % 3 == 0 ? i % 2 : 2 - i % 2) + "\",\"notional\":" + 1000.0 * (i + 1) + ",\"mtm\":" + ((i % 5) - 2) * 100.0
                + ",\"tradeDate\":\"" + day + "\"}";
    }

    @DynamicPropertySource
    static void lake(DynamicPropertyRegistry r) throws Exception {
        root = com.ash.drishtiplatform.framework.server.TestRun.temp("drishti-slicer-parity-lake");
        for (String day : List.of("2026-10-07", "2026-10-08")) {
            List<String> lines = new ArrayList<>();
            for (int i = 0; i < 24; i++) {
                lines.add(tradeLine(day, i));
            }
            Path f = root.resolve("lake").resolve(day).resolve("trade.jsonl");
            Files.createDirectories(f.getParent());
            Files.write(f, lines, StandardCharsets.UTF_8);
        }
        r.add("test-connectors.rep-lake.root", () -> root.resolve("lake").toString());
    }

    String as(String user, String... roles) {
        return "Bearer " + tokens.mint(user, List.of(roles), 300);
    }

    @BeforeAll
    void setUp() throws Exception {
        String admin = as("drishti-dev-admin", "admin");
        for (String[] role : new String[][] {{"bi-risk"}, {"desk-head"}}) {
            var res = mvc.perform(put("/api/v1/admin/role-definitions/" + role[0]).header("Authorization", admin).contentType(MediaType.APPLICATION_JSON)
                    .content(json.writeValueAsString(Map.of("kinds", List.of("*"), "approve", false, "raw", true, "bi", List.of("bi"))))).andReturn().getResponse();
            assertThat(res.getStatus()).as(res.getContentAsString()).isEqualTo(200);
        }
        for (String u : List.of("rita:bi-risk:", "hana:desk-head:DESK-A")) {
            String[] n = u.split(":", -1);
            mvc.perform(post("/api/v1/admin/users").header("Authorization", admin).contentType(MediaType.APPLICATION_JSON)
                    .content(json.writeValueAsString(Map.of("username", n[0], "displayName", n[0], "email", n[0] + "@desk.test", "desk", n[2], "roles", List.of(n[1]),
                            "packs", List.of("finance"), "password", "long-enough-pass-1")))).andExpect(status().isCreated());
        }
    }

    JsonNode ask(String path, String who, String body) throws Exception {
        var res = mvc.perform(post(java.net.URI.create(path)).header("Authorization", who).contentType(MediaType.APPLICATION_JSON).content(body)).andReturn().getResponse();
        assertThat(res.getStatus()).as(path + " " + body + ": " + res.getContentAsString()).isBetween(200, 299);
        return json.readTree(res.getContentAsString());
    }

    /** One choice of one slicer: the control's text (after) and the slicer's state (before). */
    record Choice(String how, String text, JsonNode state) {}

    List<Choice> choices(Slicer s, JsonNode control) {
        List<Choice> out = new ArrayList<>();
        switch (s.kind()) {
            case "number-range" -> {
                out.add(new Choice("5000..15000", "5000..15000", json.createObjectNode().put("from", 5000).put("to", 15000)));
                out.add(new Choice("..9000", "..9000", json.createObjectNode().putNull("from").put("to", 9000)));
            }
            case "date-range" -> {
                out.add(new Choice("the 8th", "2026-10-08..2026-10-08", json.createObjectNode().put("from", "2026-10-08").put("to", "2026-10-08")));
                out.add(new Choice("from the 8th", "2026-10-08..", json.createObjectNode().put("from", "2026-10-08").putNull("to")));
            }
            case "relative-date" -> {
                JsonNode opts = control.path("options");
                for (JsonNode o : List.of(opts.get(0), opts.get(opts.size() - 1))) {
                    out.add(new Choice(o.path("value").asText(), o.path("value").asText(), json.createObjectNode().put("relative", o.path("value").asText())));
                }
            }
            default -> {
                List<String> values = new ArrayList<>();
                control.path("options").forEach(o -> values.add(o.path("value").asText()));
                assertThat(values).as("the control of " + s + " lists the slicer's values").isNotEmpty();
                ArrayNode one = json.createArrayNode().add(values.get(0));
                out.add(new Choice(values.get(0), values.get(0), one));
                if (values.size() > 1) {
                    ArrayNode two = json.createArrayNode().add(values.get(0)).add(values.get(1));
                    out.add(new Choice(values.get(0) + "," + values.get(1), values.get(0) + "," + values.get(1), two));
                }
            }
        }
        return out;
    }

    @Test
    void everyShippedSlicerReportAnswersTheSameRowsOnTheOldSlicerPathAndOnThePageView() throws Exception {
        assertThat(SHIPPED).as("the shipped slicer reports of the migrator corpus").isNotEmpty();
        List<String> recorded = Files.readAllLines(RECORDED, StandardCharsets.UTF_8).stream().filter(l -> !l.isBlank() && !l.startsWith("#")).toList();
        List<String> rows = new ArrayList<>(List.of("report\tname\tslicers\trows"));
        List<String> times = new ArrayList<>(List.of("report\tpage\treader\tchoice\tms"));
        Map<String, String> readers = new LinkedHashMap<>();
        readers.put("rita", as("rita", "bi-risk"));
        readers.put("hana", as("hana", "desk-head"));
        for (Shipped s : SHIPPED) {
            String id = "file:report:" + s.name();
            List<String> pages = new ArrayList<>(s.pages());
            pages.add("parity-other");
            int compared = 0;
            boolean narrows = false;
            for (Map.Entry<String, String> reader : readers.entrySet()) {
                Map<String, JsonNode> plain = new LinkedHashMap<>();
                Map<String, JsonNode> controls = new LinkedHashMap<>();
                for (String page : pages) {
                    long t0 = System.nanoTime();
                    JsonNode view = ask("/api/v1/bi/reports/" + id + "/pages/" + page + "/view", reader.getValue(), "{\"state\":{\"dates\":" + DATES + "}}");
                    times.add(s.path() + "\t" + page + "\t" + reader.getKey() + "\tnone\t" + (System.nanoTime() - t0) / 1_000_000);
                    assertThat(view.path("errors").size()).as(s.path() + " " + page + ": " + view.path("errors")).isZero();
                    for (Slicer sl : s.slicers()) {
                        if (sl.page().equals(page)) {
                            assertThat(view.path("controlIds").path(sl.id()).asText()).as(s.path() + ": the page view names the migrated control of " + sl.id())
                                    .isEqualTo(sl.sync().isEmpty() ? sl.control() : view.path("controlIds").path(sl.id()).asText());
                            view.path("view").path("controls").forEach(c -> {
                                if (c.path("id").asText().equals(view.path("controlIds").path(sl.id()).asText())) {
                                    controls.put(sl.id(), c);
                                }
                            });
                        }
                    }
                    for (String v : List.of("-total", "-by-desk", "-rows")) {
                        plain.put(page + v, view.path("answers").path(page + v).path("rows"));
                    }
                }
                for (Slicer sl : s.slicers()) {
                    JsonNode control = controls.get(sl.id());
                    assertThat(control).as(s.path() + ": the slicer " + sl.id() + " is a control of its page's row").isNotNull();
                    String controlId = control.path("id").asText();
                    for (Choice ch : choices(sl, control)) {
                        ObjectNode before = json.createObjectNode();
                        before.set("dates", json.readTree(DATES));
                        ObjectNode slicers = before.putObject("slicers");
                        s.slicers().stream().filter(o -> o == sl || !sl.sync().isEmpty() && sl.sync().equals(o.sync())).forEach(o -> slicers.set(o.id(), ch.state()));
                        for (String page : pages) {
                            long t0 = System.nanoTime();
                            JsonNode after = ask("/api/v1/bi/reports/" + id + "/pages/" + page + "/view", reader.getValue(),
                                    "{\"state\":{\"dates\":" + DATES + "},\"controls\":" + json.writeValueAsString(Map.of(controlId, ch.text())) + "}");
                            times.add(s.path() + "\t" + page + "\t" + reader.getKey() + "\t" + sl.id() + "=" + ch.how() + "\t" + (System.nanoTime() - t0) / 1_000_000);
                            assertThat(after.path("errors").size()).as(s.path() + " " + page + ": " + after.path("errors")).isZero();
                            for (String v : List.of("-total", "-by-desk", "-rows")) {
                                String visual = page + v;
                                JsonNode old = ask("/api/v1/bi/reports/" + id + "/query", reader.getValue(),
                                        "{\"page\":\"" + page + "\",\"visual\":\"" + visual + "\",\"state\":" + before + "}").path("rows");
                                JsonNode now = after.path("answers").path(visual).path("rows");
                                assertThat(now).as(s.path() + " as " + reader.getKey() + ": " + visual + " under " + sl.id() + " = " + ch.how() + " (before = after)").isEqualTo(old);
                                compared += old.size();
                                narrows |= !old.equals(plain.get(visual));
                            }
                        }
                    }
                }
            }
            assertThat(narrows).as(s.path() + ": some choice of its slicers narrows some visual (the check is not on answers no slicer reaches)").isTrue();
            rows.add(s.path() + "\t" + s.name() + "\t" + s.slicers().size() + "\t" + compared);
        }
        Files.createDirectories(Path.of("target"));
        Files.write(Path.of("target/slicer-parity.tsv"), times, StandardCharsets.UTF_8);
        Files.write(Path.of("target/slicer-reports.tsv"), rows, StandardCharsets.UTF_8);
        if (Boolean.getBoolean("rupaka.parity.record")) {
            List<String> out = new ArrayList<>(List.of("# A9b: the shipped slicer reports (the migrator corpus, rupaka/migrator/slicer-controls.tsv) and the answer rows SlicerReportsParityTest compared",
                    "# equal on the old slicer path and on the page view (two readers, every choice, every data visual of every page). Record: -Drupaka.parity.record=true"));
            out.addAll(rows);
            Files.write(RECORDED, out, StandardCharsets.UTF_8);
            recorded = rows;
        }
        assertThat(rows).as("the reports and the rows compared before = after (record again with -Drupaka.parity.record=true)").isEqualTo(recorded);
    }
}
