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

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

/**
 * A bar over a date axis with {@code format: {period: month}} (A4b, review K2: {@code period} is a word of the host, never a key of the Sutra panel). The host asks the date axis bucketed by
 * the period ({@link LoweredHost#bucketed}), the answer names the period ({@link LoweredHost.Fit#period}) and gives the bucket under the axis's own name, and the panel
 * {@link SutraViews#panel} builds from that answer carries those rows, the labels of the old answer, and no {@code period}.
 */
class PeriodBucketTest {

    private static final String AXIS = "trade.TRADE_DATE";

    @SuppressWarnings("unchecked")
    private static Map<String, Object> query() {
        Map<String, Object> select = new LinkedHashMap<>();
        select.put("fields", new ArrayList<>(List.of(AXIS, "MTM")));
        Map<String, Object> mq = new LinkedHashMap<>();
        mq.put("select", select);
        mq.put("where", new ArrayList<>());
        mq.put("sort", new ArrayList<>());
        mq.put("limit", 500);
        return mq;
    }

    @Test
    @SuppressWarnings("unchecked")
    void theDateAxisIsAskedBucketedByTheMonthInDateOrder() {
        Map<String, Object> bucketed = LoweredHost.bucketed(query(), AXIS, "month", 500);
        assertThat((List<String>) ((Map<String, Object>) bucketed.get("select")).get("fields")).containsExactly(AXIS + ".month_start", "MTM");
        List<Map<String, Object>> sort = (List<Map<String, Object>>) bucketed.get("sort");
        assertThat(sort).hasSize(1);
        assertThat(sort.get(0)).containsEntry("by", AXIS + ".month_start").containsEntry("desc", false);
        assertThat(bucketed.get("limit")).isEqualTo(500);
    }

    @Test
    @SuppressWarnings("unchecked")
    void thePanelCarriesTheBucketedRowsUnderTheAxisAndNoPeriod() {
        List<List<Object>> months = List.of(List.of("2026-01-01", 12), List.of("2026-02-01", -4), List.of("2026-03-01", 7));
        Map<String, Object> answer = Map.of("columns", List.of(Map.of("name", AXIS, "type", "date"), Map.of("name", "MTM", "type", "number")), "rows", months, "meta", Map.of());
        Report.Visual v = new Report.Visual("v1", "bar", "MTM by month", null, Map.of("axis", List.of(AXIS), "values", List.of("MTM")), List.of(), null, null, null, null,
                Map.of("period", "month"), null, null, null, true, null, null, null, null, null);
        LoweredHost.Fit fit = new LoweredHost.Fit(500, "month", null, false, List.of());
        assertThat(fit.period()).isEqualTo("month");
        SutraViews.Painted p = SutraViews.panel(v, answer, List.of(), null);
        assertThat(p).isNotNull();
        Map<String, Object> panel = (Map<String, Object>) ((List<?>) p.view().get("panels")).get(0);
        assertThat(panel.toString()).as("period stays a word of the host: the panel has no such key").doesNotContain("period");
        Map<String, Object> data = (Map<String, Object>) panel.get("data");
        assertThat(data.get("x")).isEqualTo(SutraViews.fieldName(AXIS));
        Map<String, Object> dataset = (Map<String, Object>) ((Map<String, Object>) p.view().get("datasets")).values().iterator().next();
        List<List<Object>> values = (List<List<Object>>) dataset.get("values");
        assertThat(values.stream().map(r -> r.get(0)).toList()).as("the labels of the old answer, the first of each month").containsExactly("2026-01-01", "2026-02-01", "2026-03-01");
    }
}
