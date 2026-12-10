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
package com.ash.drishtiplatform.rupaka.dist;

import static org.assertj.core.api.Assertions.assertThat;

import com.ash.drishtiplatform.framework.server.dist.ExportDoc;
import java.util.List;
import org.junit.jupiter.api.Test;

/** What the subscription narrative is told of a document (moved with the AI narrator to the rupaka module). */
class AiNarratorFactsTest {

    @Test
    void theNarrativeFactsLeaveOutMaskedColumnsAndCutLongTables() {
        List<List<Object>> rows = new java.util.ArrayList<>();
        for (int i = 0; i < 5; i++) {
            rows.add(java.util.Arrays.asList("FX" + i, "****", (long) i));
        }
        ExportDoc doc = new ExportDoc("Daily risk", "Data as of 2026-11-25", List.of(), List.of(
                new ExportDoc.Section("v", "Exposure", ExportDoc.TABLE, List.of("Desk", "MTM", "Trades"), rows, null, List.of("MTM")),
                new ExportDoc.Section("c", "Total", ExportDoc.CARD, List.of("MTM"), List.of(java.util.Collections.singletonList("****")), null, List.of("MTM"))));
        String facts = AiNarrator.facts(doc, 3);
        assertThat(facts).contains("REPORT: Daily risk").contains("Desk | Trades").contains("FX2 | 2").doesNotContain("FX3").contains("(2 more rows not shown)");
        assertThat(facts).doesNotContain("MTM").doesNotContain("****").doesNotContain("SECTION Total");
    }
}
