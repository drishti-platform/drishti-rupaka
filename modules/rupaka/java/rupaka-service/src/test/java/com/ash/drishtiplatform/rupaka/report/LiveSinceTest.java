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

import com.ash.drishtiplatform.framework.server.model.dataset.Dataset;
import java.io.IOException;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/** Live {@code since} (a filter on the change counter of a live table) and the marks the server gives an answer, as the host works them out. */
@Tag("kernel")
class LiveSinceTest {

    static Map<String, Object> query(String field) {
        Map<String, Object> select = new LinkedHashMap<>();
        select.put("fields", new ArrayList<>(List.of(field)));
        Map<String, Object> mq = new LinkedHashMap<>();
        mq.put("select", select);
        mq.put("where", new ArrayList<>());
        return mq;
    }

    @Test
    void sinceFiltersTheChangeCounterOfALiveTable() throws IOException {
        Dataset live = ReportParserTest.dataset("live-trading");
        Map<String, Object> mq = LoweredHost.sinceOf(query("trade.DESK"), live, 41L);
        assertThat(mq.get("where").toString()).contains("trade.updateSeq").contains("gt").contains("41");
    }

    @Test
    void sinceIsNotUsedOnATableThatIsNotLiveOrWhenAbsent() throws IOException {
        assertThat(LoweredHost.sinceOf(query("trade.DESK"), ReportParserTest.dataset("trades-basic"), 5L).get("where")).isEqualTo(List.of());
        assertThat(LoweredHost.sinceOf(query("trade.DESK"), ReportParserTest.dataset("live-trading"), null).get("where")).isEqualTo(List.of());
    }

    @Test
    void theMarksSayAsOfCountAndSinceWhenAStaleSourceIsBehind() {
        LoweredHost.Time time = new LoweredHost.Time(() -> LocalDate.of(2026, 12, 11), null, null, null, "2026-12-10");
        Instant old = Instant.parse("2026-12-10T08:00:00Z");
        Map<String, Object> marks = LoweredHost.marks(time, List.of("trade", "curve"), k -> "trade".equals(k) ? Optional.of(old) : Optional.of(old.plusSeconds(60)), 24, null);
        assertThat(marks).containsEntry("asOf", "2026-12-10").containsEntry("count", 24).containsEntry("staleSince", old.toEpochMilli());
        Map<String, Object> fresh = LoweredHost.marks(new LoweredHost.Time(() -> LocalDate.of(2026, 12, 11), null, null, null, null), List.of("trade"), k -> Optional.empty(), 500, 1200);
        assertThat(fresh).containsEntry("asOf", "2026-12-11").containsEntry("count", 1200).doesNotContainKey("staleSince");
    }
}
