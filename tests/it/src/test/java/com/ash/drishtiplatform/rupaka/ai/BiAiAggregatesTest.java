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
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.fasterxml.jackson.databind.JsonNode;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.test.context.TestPropertySource;

/**
 * BI on the AI layer with the policy that lets the model see the reader's own aggregates ({@code drishti.bi.ai.values=aggregates}): what an ask and an explain give the model, and
 * what stays out (rows of other readers, masked columns).
 */
@TestPropertySource(properties = "drishti.bi.ai.values=aggregates")
class BiAiAggregatesTest extends BiAiSupport {

    @Test
    void aggregatesModeGivesTheModelOnlyTheReadersOwnUnmaskedAggregates() throws Exception {
        PromptSpy.clear();
        JsonNode a = ok(send("/api/v1/bi/ai/ask", as("hana", "desk-head"), Map.of("report", REPORT, "question", "notional by desk")));
        List<String> agg = PromptSpy.asked();
        assertThat(agg).hasSize(2);
        assertThat(agg.get(1)).contains("DESK-A").doesNotContain("DESK-B").doesNotContain("DESK-C");
        assertThat(a.path("summary").isNull()).isFalse();
        PromptSpy.clear();
        ok(send("/api/v1/bi/ai/ask", as("ann", "bi-analyst"), Map.of("report", REPORT, "question", "mtm by desk")));
        List<String> masked = PromptSpy.asked();
        assertThat(masked.get(1)).as("a column masked for the reader is not worded by the model").doesNotContain("MTM").contains("trades.desk");
    }

    @Test
    void explainWordsTheBreakdownFromTheReadersOwnAggregatesOnly() throws Exception {
        PromptSpy.clear();
        JsonNode w = ok(send("/api/v1/bi/ai/explain", as("rita", "bi-risk"), Map.of("report", REPORT, "page", "main", "visual", "by-desk", "state", DATES)));
        assertThat(w.path("narrative").isNull()).isFalse();
        assertThat(PromptSpy.asked().get(0)).contains("TOTAL: 300000").contains("DESK-A").doesNotContain("T-08");
    }
}
