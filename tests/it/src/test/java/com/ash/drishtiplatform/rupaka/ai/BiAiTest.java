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

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.fasterxml.jackson.databind.JsonNode;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

/**
 * BI on the AI layer (docs/guides/rupaka/README.md) with the mock provider only, the policy at its default (labels only): the prompt carries the dataset model and no row, a
 * draft is shown only if the report checker passes it, a question runs on the engine as the reader (two readers, two answers; a masked field stays masked), and a number's
 * lineage and breakdown come from the engine. What the model is asked is read from the mock provider of the site ({@link PromptSpy}). Security on, a small generated lake.
 */
class BiAiTest extends BiAiSupport {

    @Test
    void theDraftPromptCarriesTheModelAndNoRowAndTheDraftPassesTheCheckerBeforeItIsShown() throws Exception {
        PromptSpy.clear();
        JsonNode d = ok(send("/api/v1/bi/ai/draft", as("wes", "report-author"), Map.of("dataset", "lake-report", "request", "notional by desk")));
        assertThat(d.path("valid").asBoolean()).isTrue();
        assertThat(d.path("yaml").asText()).contains("model: lake-report@1").doesNotContain("something-else").doesNotContain("```");
        String prompt = String.join("\n", PromptSpy.asked());
        assertThat(prompt).contains("trades.desk string - The desk that owns the trade").contains("Notional - Sum of the notional").contains("notional by desk");
        assertThat(prompt).as("no row, no value, no measure definition").doesNotContain("DESK-A").doesNotContain("T-08").doesNotContain("sum(trades.notional)").doesNotContain("24000");
        assertThat(d.path("saved").asBoolean()).isFalse();
        send("/api/v1/bi/ai/draft", as("wes", "report-author"), Map.of("dataset", "lake-report", "request", "INVALIDDRAFT")).andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.code").value("DRS-4020"));
        send("/api/v1/bi/ai/draft", as("ann", "bi-analyst"), Map.of("dataset", "lake-report", "request", "x")).andExpect(status().isForbidden());
        send("/api/v1/bi/ai/draft", as("ora", "other-author"), Map.of("dataset", "lake-report", "request", "x")).andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("DRS-4018"));                      // an author, but the AI policy opens bi-draft to report-author only
        send("/api/v1/bi/ai/draft", as("wes", "report-author"), Map.of("dataset", "lake-report", "request", " ")).andExpect(status().isBadRequest());
    }


    @Test
    void anAskedQuestionRunsOnTheEngineAsTheReaderSoTwoReadersGetTwoAnswers() throws Exception {
        JsonNode rita = ok(send("/api/v1/bi/ai/ask", as("rita", "bi-risk"), Map.of("report", REPORT, "question", "notional by desk")));
        JsonNode hana = ok(send("/api/v1/bi/ai/ask", as("hana", "desk-head"), Map.of("report", REPORT, "question", "notional by desk")));
        assertThat(rita.path("rows")).hasSize(3);
        assertThat(hana.path("rows")).as("a desk head's row rule applies to the model's query").hasSize(1);
        assertThat(hana.path("rows").get(0).get(0).asText()).isEqualTo("DESK-A");
        assertThat(rita.path("query").path("fields").toString()).isEqualTo("[\"trades.desk\"]");
        assertThat(rita.path("visual").asText()).isEqualTo("bar");
        assertThat(rita.path("summary").isNull()).as("labels-only: the model never sees the answer").isTrue();
        JsonNode total = ok(send("/api/v1/bi/ai/ask", as("rita", "bi-risk"), Map.of("dataset", "file:model:lake-report", "question", "the total")));
        assertThat(total.path("visual").asText()).isEqualTo("card");
        JsonNode ann = ok(send("/api/v1/bi/ai/ask", as("ann", "bi-analyst"), Map.of("report", REPORT, "question", "mtm by desk")));
        assertThat(ann.path("meta").path("masked").toString()).as("a masked field stays masked").contains("MTM");
        send("/api/v1/bi/ai/ask", as("rita", "bi-risk"), Map.of("report", REPORT, "question", "nonsense")).andExpect(status().isUnprocessableEntity());
        send("/api/v1/bi/ai/ask", as("rita", "bi-risk"), Map.of("report", REPORT, "question", "something with no rule")).andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.code").value("DRS-4020"));
        send("/api/v1/bi/ai/ask", as("nobi", "plain"), Map.of("report", REPORT, "question", "notional by desk")).andExpect(status().isForbidden());
    }


    @Test
    void theAskPromptHasNoRow() throws Exception {
        PromptSpy.clear();
        ok(send("/api/v1/bi/ai/ask", as("hana", "desk-head"), Map.of("report", REPORT, "question", "notional by desk")));
        List<String> labels = PromptSpy.asked();
        assertThat(labels).hasSize(1);
        assertThat(labels.get(0)).doesNotContain("DESK-A").doesNotContain("T-08").contains("trades.desk");
    }

    @Test
    void askingOnAReportOverAModelGivesTheModelItsFields() throws Exception {
        PromptSpy.clear();
        ok(send("/api/v1/bi/ai/ask", as("rita", "bi-risk"), Map.of("report", "file:report:lake-model-report", "question", "notional by desk")));
        List<String> labels = PromptSpy.asked();
        assertThat(labels).hasSize(1);
        assertThat(labels.get(0)).as("the prompt lists the model's tables and fields, as a question by the model's name does")
                .contains("trades.desk").contains("Notional");
    }


    @Test
    void explainGivesTheLineageTheEnginesBreakdownAndRespectsTheFeatureRoles() throws Exception {
        Map<String, Object> body = Map.of("report", REPORT, "page", "main", "visual", "by-desk", "state", Map.of("dates", Map.of("from", "2026-10-08", "to", "2026-10-08")));
        JsonNode r = ok(send("/api/v1/bi/ai/explain", as("rita", "bi-risk"), body));
        assertThat(r.path("measure").asText()).isEqualTo("Notional");
        assertThat(r.path("lineage").path("dataset").path("name").asText()).isEqualTo("lake-report");
        assertThat(r.path("lineage").path("measure").path("expr").asText()).isEqualTo("sum(trades.notional)");
        assertThat(r.path("lineage").path("sources").get(0).path("connector").asText()).isEqualTo("ai-lake");
        assertThat(r.path("lineage").path("sources").get(0).path("kind").asText()).isEqualTo("trade");
        assertThat(r.path("lineage").path("columns").get(0).path("name").asText()).isEqualTo("trades.notional");
        assertThat(r.path("value").asDouble()).isEqualTo(300000.0);
        JsonNode first = r.path("breakdown").get(0);
        assertThat(first.path("dimension").asText()).isEqualTo("trades.desk");
        assertThat(first.path("members")).hasSize(3);
        assertThat(first.path("members").get(0).path("share").asDouble()).isGreaterThan(0);
        assertThat(r.path("narrative").isNull()).as("labels-only: no model call, no wording").isTrue();
        send("/api/v1/bi/ai/explain", as("rita", "bi-risk"), Map.of("report", REPORT, "page", "main", "visual", "total", "measure", "Nope")).andExpect(status().isBadRequest());
    }

    @Test
    void statusSaysWhichHooksAReaderHas() throws Exception {
        mvc.perform(get("/api/v1/bi/ai/status").header("Authorization", as("wes", "report-author"))).andExpect(status().isOk()).andExpect(jsonPath("$.enabled").value(true))
                .andExpect(jsonPath("$.values").value("labels-only")).andExpect(jsonPath("$.draft").value(true));
        mvc.perform(get("/api/v1/bi/ai/status").header("Authorization", as("ann", "bi-analyst"))).andExpect(jsonPath("$.draft").value(false));
    }

    // ---- designer copilot, check explanations, dataset helper, narrative (wave D) ----------------------------------------------------


    @Test
    void theCopilotSuggestsCheckedVisualsAndSlicersFromTheModelAloneAndAppliesNothing() throws Exception {
        PromptSpy.clear();
        JsonNode http = ok(send("/api/v1/bi/ai/suggest", as("wes", "report-author"), Map.of("dataset", "lake-report", "goal", "what drives notional", "yaml", "visuals:\n  - id: by-desk\n    type: bar\n")));
        String prompt = String.join("\n", PromptSpy.asked());
        assertThat(prompt).contains("trades.desk string - The desk that owns the trade").contains("what drives notional").doesNotContain("DESK-A").doesNotContain("24000");
        assertThat(http.path("suggestions")).hasSize(3);
        assertThat(http.path("suggestions").get(0).path("id").asText()).isEqualTo("by-desk-2");           // the id the report already has is not reused
        assertThat(http.path("suggestions").get(0).path("kind").asText()).isEqualTo("visual");
        assertThat(http.path("suggestions").get(0).path("yaml").asText()).startsWith("- id: by-desk-2").contains("type: bar").contains("trades.desk");
        assertThat(http.path("suggestions").get(1).path("kind").asText()).isEqualTo("filter");
        assertThat(http.path("suggestions").get(2).path("visual").path("type").asText()).isEqualTo("card");
        assertThat(http.path("applied").asBoolean()).isFalse();
        send("/api/v1/bi/ai/suggest", as("ann", "bi-analyst"), Map.of("dataset", "lake-report", "goal", "x")).andExpect(status().isForbidden());
        send("/api/v1/bi/ai/suggest", as("wes", "report-author"), Map.of("dataset", "lake-report", "goal", " ")).andExpect(status().isBadRequest());
    }


    @Test
    void checkFailuresAreExplainedInPlainWordsAndNothingIsAskedWhenThereAreNone() throws Exception {
        String bad = "rachana: 2\nreport: bad\nversion: 1\ntitle: Bad\nmodel: lake-report@1\npages:\n  - id: p\n    title: P\n    visuals:\n"
                + "      - { id: v, type: bar, title: V, at: { x: 0, y: 0, w: 4, h: 3 }, wells: { axis: [trades.nope], values: [Nothing] } }\n";
        JsonNode r = ok(send("/api/v1/bi/ai/explain-checks", as("wes", "report-author"), Map.of("yaml", bad)));
        assertThat(r.path("valid").asBoolean()).isFalse();
        assertThat(r.path("problems").size()).isGreaterThan(0);
        assertThat(r.path("problems").get(0).path("explain").asText()).contains("does not have");
        assertThat(r.path("problems").get(0).path("fix").asText()).contains("trades.desk");
        assertThat(r.path("explained").asInt()).isGreaterThan(0);
        String good = "rachana: 2\nreport: ok\nversion: 1\ntitle: Ok\nmodel: lake-report@1\npages:\n  - id: p\n    title: P\n    visuals:\n"
                + "      - { id: v, type: bar, title: V, at: { x: 0, y: 0, w: 6, h: 4 }, wells: { axis: [trades.desk], values: [Notional] }, alt: Notional by desk }\n";
        PromptSpy.clear();
        JsonNode clean = ok(send("/api/v1/bi/ai/explain-checks", as("wes", "report-author"), Map.of("yaml", good)));
        assertThat(clean.path("valid").asBoolean()).isTrue();
        assertThat(PromptSpy.asked()).as("no problem, no model call").isEmpty();
        send("/api/v1/bi/ai/explain-checks", as("ann", "bi-analyst"), Map.of("yaml", bad)).andExpect(status().isForbidden());
        send("/api/v1/bi/ai/explain-checks", as("wes", "report-author"), Map.of("yaml", "")).andExpect(status().isBadRequest());
    }


    @Test
    void theDatasetHelperProposesOnlyItemsThatCheckAgainstTheModelAndAppliesNothing() throws Exception {
        PromptSpy.clear();
        JsonNode h = ok(send("/api/v1/bi/ai/dataset-helper", as("wes", "report-author"), Map.of("dataset", "file:table:bi.lake_report_trades")));
        List<String> prompts = PromptSpy.asked();
        assertThat(String.join("\n", prompts)).contains("lake_report_trades.desk string").contains("COLUMNS WITHOUT A DESCRIPTION").doesNotContain("DESK-A").doesNotContain("24000").doesNotContain("sum(trades.notional)");
        List<String> ids = new ArrayList<>();
        h.path("items").forEach(i -> ids.add(i.path("id").asText()));
        assertThat(ids).as(h.toString() + String.join("\n", prompts)).containsExactly("measure:Average notional", "column:lake_report_trades.book");           // the same-table relationship, the unknown column, the duplicate measure and the described column are all dropped
        assertThat(h.path("items").get(0).path("yaml").asText()).isEqualTo("Average notional: { expr: \"avg(lake_report_trades.notional)\", description: \"Mean notional of a trade\" }");
        assertThat(h.path("items").get(1).path("yaml").asText()).isEqualTo("book: { type: string, description: \"The book the trade sits in\" }");
        assertThat(h.path("applied").asBoolean()).isFalse();
        send("/api/v1/bi/ai/dataset-helper", as("ann", "bi-analyst"), Map.of("dataset", "file:table:bi.lake_report_trades")).andExpect(status().isForbidden());
    }


    @Test
    void theAuthoringHooksWorkOnAModelGroundedInItsDescribeAndPinnedToIt() throws Exception {
        PromptSpy.clear();
        JsonNode d = ok(send("/api/v1/bi/ai/draft", as("wes", "report-author"), Map.of("dataset", "lake-model@1", "request", "notional by desk")));
        assertThat(d.path("yaml").asText()).as("a report on the model").contains("rachana: 2").contains("model: lake-model@1").doesNotContain("dataset:");
        assertThat(d.path("model").asText()).isEqualTo("lake-model@1");
        assertThat(String.join("\n", PromptSpy.asked())).contains("table trades: the table bi.lake_trade 1.0.0").contains("trades.desk string - The desk that owns the trade")
                .contains("Notional - Sum of the notional").doesNotContain("sum(trades.notional)").doesNotContain("DESK-A");
        JsonNode http = ok(send("/api/v1/bi/ai/draft", as("wes", "report-author"), Map.of("dataset", "file:model:lake-model", "request", "notional by desk")));
        assertThat(http.path("valid").asBoolean()).isTrue();
        assertThat(http.path("yaml").asText()).contains("model: lake-model@1");
        JsonNode sug = ok(send("/api/v1/bi/ai/suggest", as("wes", "report-author"), Map.of("dataset", "lake-model@1", "goal", "what drives notional")));
        assertThat(sug.path("suggestions")).hasSize(3);
        assertThat(sug.path("model").asText()).isEqualTo("lake-model@1");
        String bad = "rachana: 2\nreport: bad\nversion: 1\ntitle: Bad\nmodel: lake-model@1\npages:\n  - id: p\n    title: P\n    visuals:\n"
                + "      - { id: v, type: bar, title: V, at: { x: 0, y: 0, w: 4, h: 3 }, wells: { axis: [trades.nope], values: [Nothing] } }\n";
        PromptSpy.clear();
        JsonNode explained = ok(send("/api/v1/bi/ai/explain-checks", as("wes", "report-author"), Map.of("yaml", bad)));
        assertThat(explained.path("valid").asBoolean()).isFalse();
        assertThat(String.join("\n", PromptSpy.asked())).as("the model's names go with the problems").contains("trades.desk string");
        JsonNode h = ok(send("/api/v1/bi/ai/dataset-helper", as("wes", "report-author"), Map.of("dataset", "file:model:lake-model")));
        List<String> ids = new java.util.ArrayList<>();
        h.path("items").forEach(i -> ids.add(i.path("id").asText()));
        assertThat(ids).containsExactly("measure:Average notional", "field:trades.book");
        assertThat(h.path("items").get(1).path("yaml").asText()).as("a model's fields: block").isEqualTo("trades.book: { description: \"The book the trade sits in\" }");
        assertThat(h.path("model").asText()).isEqualTo("lake-model@1");
        JsonNode asked = ok(send("/api/v1/bi/ai/ask", as("rita", "bi-risk"), Map.of("dataset", "lake-model@1", "question", "notional by desk")));
        assertThat(asked.path("rows")).hasSize(3);
        // explain's lineage names the model at the version that answered and each table's dataset by its current name and version
        JsonNode why = ok(send("/api/v1/bi/ai/explain", as("rita", "bi-risk"), Map.of("report", "file:report:lake-model-report", "page", "main", "visual", "total",
                "measure", "Notional", "state", DATES)));
        assertThat(why.path("lineage").path("model").path("version").asText()).isEqualTo("1.0.0");
        assertThat(why.path("lineage").path("dataset").path("name").asText()).isEqualTo("lake-model");
        assertThat(why.path("lineage").path("sources").get(0).path("dataset").asText() + "@" + why.path("lineage").path("sources").get(0).path("version").asText())
                .isEqualTo("bi.lake_trade@1.0.0");
    }

    /** BASE served as the visual's Sutra: what explain answered while the base query came from the old builder (recorded before the reason was retired) is what it answers now. */
    @Test
    void explainAnswersWhatTheOldBuilderBaseQueryGave() throws Exception {
        StringBuilder all = new StringBuilder();
        for (String[] c : new String[][] {{"rita", "bi-risk", "total"}, {"rita", "bi-risk", "by-desk"}, {"hana", "desk-head", "by-desk"}, {"ann", "bi-analyst", "by-desk"}}) {
            Map<String, Object> body = Map.of("report", REPORT, "page", "main", "visual", c[2], "state", Map.of("dates", Map.of("from", "2026-10-08", "to", "2026-10-08")));
            JsonNode r = ok(send("/api/v1/bi/ai/explain", as(c[0], c[1]), body));
            all.append(c[0]).append(' ').append(c[2]).append(" => ").append(r.path("value")).append(' ').append(r.path("breakdown")).append('\n');
        }
        String[] got = all.toString().split("\n");
        String[] was = RECORDED_EXPLAIN_OLD.split("\n");
        assertThat(got).hasSameSizeAs(was);
        for (int i = 0; i < got.length; i++) {
            int g = got[i].indexOf('[');
            int w = was[i].indexOf('[');
            assertThat(got[i].substring(0, g)).isEqualTo(was[i].substring(0, w));
            assertThat(new com.fasterxml.jackson.databind.ObjectMapper().readTree(got[i].substring(g))).as(got[i].substring(0, g)).isEqualTo(new com.fasterxml.jackson.databind.ObjectMapper().readTree(was[i].substring(w)));
        }
    }

    static final String RECORDED_EXPLAIN_OLD = "rita total => 300000.0 [{\"dimension\":\"trades.desk\",\"members\":[{\"member\":\"DESK-C\",\"value\":108000.0,\"share\":36.0},{\"member\":\"DESK-B\",\"value\":100000.0,\"share\":33.3},{\"member\":\"DESK-A\",\"value\":92000.0,\"share\":30.7}]},{\"dimension\":\"trades.book\",\"members\":[{\"member\":\"BOOK-3\",\"value\":108000.0,\"share\":36.0},{\"member\":\"BOOK-2\",\"value\":100000.0,\"share\":33.3},{\"member\":\"BOOK-1\",\"value\":92000.0,\"share\":30.7}]},{\"dimension\":\"trades.currency\",\"members\":[{\"member\":\"EUR\",\"value\":156000.0,\"share\":52.0},{\"member\":\"USD\",\"value\":144000.0,\"share\":48.0}]}]\n" +
            "rita by-desk => 300000.0 [{\"dimension\":\"trades.desk\",\"members\":[{\"member\":\"DESK-C\",\"value\":108000.0,\"share\":36.0},{\"member\":\"DESK-B\",\"value\":100000.0,\"share\":33.3},{\"member\":\"DESK-A\",\"value\":92000.0,\"share\":30.7}]},{\"dimension\":\"trades.book\",\"members\":[{\"member\":\"BOOK-3\",\"value\":108000.0,\"share\":36.0},{\"member\":\"BOOK-2\",\"value\":100000.0,\"share\":33.3},{\"member\":\"BOOK-1\",\"value\":92000.0,\"share\":30.7}]},{\"dimension\":\"trades.currency\",\"members\":[{\"member\":\"EUR\",\"value\":156000.0,\"share\":52.0},{\"member\":\"USD\",\"value\":144000.0,\"share\":48.0}]}]\n" +
            "hana by-desk => 92000.0 [{\"dimension\":\"trades.desk\",\"members\":[{\"member\":\"DESK-A\",\"value\":92000.0,\"share\":100.0}]},{\"dimension\":\"trades.book\",\"members\":[{\"member\":\"BOOK-1\",\"value\":92000.0,\"share\":100.0}]},{\"dimension\":\"trades.currency\",\"members\":[{\"member\":\"EUR\",\"value\":52000.0,\"share\":56.5},{\"member\":\"USD\",\"value\":40000.0,\"share\":43.5}]}]\n" +
            "ann by-desk => 300000.0 [{\"dimension\":\"trades.desk\",\"members\":[{\"member\":\"DESK-C\",\"value\":108000.0,\"share\":36.0},{\"member\":\"DESK-B\",\"value\":100000.0,\"share\":33.3},{\"member\":\"DESK-A\",\"value\":92000.0,\"share\":30.7}]},{\"dimension\":\"trades.book\",\"members\":[{\"member\":\"BOOK-3\",\"value\":108000.0,\"share\":36.0},{\"member\":\"BOOK-2\",\"value\":100000.0,\"share\":33.3},{\"member\":\"BOOK-1\",\"value\":92000.0,\"share\":30.7}]},{\"dimension\":\"trades.currency\",\"members\":[{\"member\":\"EUR\",\"value\":156000.0,\"share\":52.0},{\"member\":\"USD\",\"value\":144000.0,\"share\":48.0}]}]\n";
}
