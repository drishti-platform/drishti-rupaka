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

import com.fasterxml.jackson.databind.ObjectMapper;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

/** The plan a stored report serves as, and the slots the reader's state becomes ({@link SutraPlans}). */
class SutraPlansTest {

    private static final Path FIXTURE = Path.of("src/test/resources/rupaka/fold-fixtures/fold-fp-statement.report.yaml");
    private static final ObjectMapper JSON = new ObjectMapper();

    @Test
    void aReportServesAsItsSutraWithTheQueryOfEveryDataVisual() throws Exception {
        SutraPlans.Plan plan = SutraPlans.of(Files.readString(FIXTURE, StandardCharsets.UTF_8)).orElseThrow();
        assertThat(plan.queryOf("overview", "chart")).as("the chart's lowered query").isNotNull();
        assertThat(plan.queryOf("overview", "choice")).isNotNull();
        assertThat(plan.queryOf("statement", "intro")).as("a text panel asks nothing").isNull();
        assertThat(plan.paramControls()).as("the field-parameter controls of the Sutra").isNotEmpty();
        assertThat(SutraPlans.of(Files.readString(FIXTURE, StandardCharsets.UTF_8))).as("kept by the report's text").containsSame(plan);
        assertThat(SutraPlans.of("not: a report")).isEmpty();
    }

    @Test
    void whatTheReaderDidBecomesTheSlotsOfTheQuery() throws Exception {
        String text = Files.readString(FIXTURE, StandardCharsets.UTF_8);
        SutraPlans.Plan plan = SutraPlans.of(text).orElseThrow();
        Report report = ReportParser.parse(text).report();
        ReportState state = ReportState.of(JSON.readTree("{\"drill\": [\"2026\", 3], \"carry\": [{\"field\": \"trade.CURRENCY\", \"values\": [\"USD\"]}],"
                + " \"selections\": [{\"visual\": \"chart\", \"field\": \"trade.DESK\", \"values\": [\"desk-0\"], \"highlight\": true}]}"));
        LoweredHost.Slots slots = SutraPlans.slots(plan, "overview", report.page("overview").visual("choice"), state, Map.of(
                "breakdown", new com.ash.drishtiplatform.framework.server.model.layer.ModelDef.Parameter("breakdown", "field", "trade.DESK", null, null, null, List.of(), List.of("trade.DESK", "trade.CURRENCY"), "By", null),
                "metric", new com.ash.drishtiplatform.framework.server.model.layer.ModelDef.Parameter("metric", "field", null, null, null, null, List.of(), List.of("MTM", "Notional"), "Show", null)));
        assertThat(slots.params().values()).as("each field parameter's choice: its default, else its first choice").containsExactlyInAnyOrder("trade.DESK", "MTM");
        assertThat(slots.drill()).containsExactly("2026", "3");
        assertThat(slots.carry()).extracting(ReportState.Carry::field).containsExactly("trade.CURRENCY");
        assertThat(slots.selections()).containsKey(plan.panelOf("overview", "chart"));
        LoweredHost.Selection chosen = slots.selections().get(plan.panelOf("overview", "chart"));
        assertThat(chosen.values()).isEqualTo(List.of("desk-0"));
        assertThat(chosen.highlight()).as("a table does not draw a highlight: the mark filters it").isNull();
    }
}
