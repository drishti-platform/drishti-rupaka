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

import java.util.HashMap;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/** The one table of report types and panel kinds ({@link Kinds}) is read both ways: the migrator forward, the canvas's preview backward. Every row goes there and back. */
@Tag("kernel")
class KindsReverseTest {

    /** Two types that share a kind and options read back as the first of the table. */
    private static final Set<String> SHARED = Set.of("kpi", "multirow-card", "button", "bubble", "live-chart");

    @Test
    void everyRowOfTheTableReadsBackAsItself() {
        for (String type : Kinds.types()) {
            Kinds k = Kinds.of(type);
            Map<String, Object> options = new HashMap<>(k.extra());
            if (k.type() != null) {
                options.put("type", k.type());
            }
            String back = ReportMigrator.visualType(k.kind(), options);
            if (SHARED.contains(type)) {
                assertThat(Kinds.of(back).kind()).as(type + " reads back as a type of the same kind").isEqualTo(k.kind());
            } else {
                assertThat(back).as(type + " -> " + k.kind() + " -> back").isEqualTo(type);
            }
        }
    }

    @Test
    void aTreeWithoutAModeIsASunburstAndAChartWithoutATypeIsAColumn() {
        assertThat(ReportMigrator.visualType("tree", Map.of())).isEqualTo("sunburst");
        assertThat(ReportMigrator.visualType("chart", Map.of())).isEqualTo("column");
        assertThat(ReportMigrator.visualType("markdown", Map.of())).isEqualTo("text");
        assertThat(ReportMigrator.visualType("slicer-x", Map.of())).as("a kind the table does not know is itself").isEqualTo("slicer-x");
    }
}
