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

import com.ash.drishtiplatform.engines.analytics.scale.ScaleMarks;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

/** An answer the row limit cut carries the engine's {@code partial} mark under the names of {@code ScaleMarks.Names}; an uncut one says {@code partial: false}. */
class ScaleMarkedTest {

    @Test
    void aCutAnswerIsPartialWithTheEnginesWords() {
        Map<String, Object> base = new LinkedHashMap<>(Map.of("count", 900));
        Map<String, Object> marks = BiReportService.scaleMarked(base, new LoweredHost.Fit(500, null, 900, false, List.of()));
        assertThat(marks).containsEntry(ScaleMarks.Names.PARTIAL, true).containsEntry(ScaleMarks.Names.CAP, 500L)
                .containsEntry(ScaleMarks.Names.ROWS_SEEN, 900L).containsEntry(ScaleMarks.Names.COUNT, 900).containsEntry(ScaleMarks.Names.THINNED, false);
        assertThat(marks).containsKeys(ScaleMarks.Names.CUT, ScaleMarks.Names.REASON, ScaleMarks.Names.WHY);
        assertThat(ScaleMarks.Names.ALL).containsAll(marks.keySet());
    }

    @Test
    void anUncutAnswerIsNotPartialAndNotThinned() {
        Map<String, Object> marks = BiReportService.scaleMarked(new LinkedHashMap<>(), LoweredHost.Fit.NONE);
        assertThat(marks).containsEntry(ScaleMarks.Names.PARTIAL, false).containsEntry(ScaleMarks.Names.THINNED, false).doesNotContainKey(ScaleMarks.Names.CAP);
    }
}
