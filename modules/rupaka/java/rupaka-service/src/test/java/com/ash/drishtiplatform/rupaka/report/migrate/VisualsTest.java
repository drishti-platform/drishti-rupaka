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
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/** The visuals of the canvas's picker are the migrator's one table ({@link Kinds}): each is a type in its own right, its panel words read back as itself, its wells are the kind's. */
@Tag("kernel")
class VisualsTest {

    @Test
    void everyVisualIsATypeOfItsOwnAndItsPanelReadsBackAsIt() {
        List<Map<String, Object>> visuals = ReportMigrator.visuals();
        assertThat(visuals).extracting(v -> v.get("id")).doesNotContain("kpi", "multirow-card", "button", "bubble", "text").contains("bar", "column", "line", "card", "table", "matrix", "scatter");
        for (Map<String, Object> v : visuals) {
            @SuppressWarnings("unchecked")
            Map<String, Object> panel = (Map<String, Object>) v.get("panel");
            Map<String, Object> options = new HashMap<>(panel);
            String kind = String.valueOf(options.remove("kind"));
            assertThat(ReportMigrator.visualType(kind, options)).as(v.get("id") + " -> " + panel + " -> back").isEqualTo(v.get("id"));
            assertThat(v.get("wells")).as(v.get("id") + " takes the wells of its kind").isEqualTo(Kinds.of(String.valueOf(v.get("id"))).wells());
            assertThat(String.valueOf(v.get("label"))).isNotBlank();
        }
    }

    @Test
    void aBarIsHorizontalAndAColumnIsNotAndAMatrixIsAPivot() {
        Map<String, Map<String, Object>> by = new HashMap<>();
        ReportMigrator.visuals().forEach(v -> by.put(String.valueOf(v.get("id")), v));
        assertThat(by.get("bar").get("panel")).isEqualTo(Map.of("kind", "chart", "type", "bar", "horizontal", true));
        assertThat(by.get("column").get("panel")).isEqualTo(Map.of("kind", "chart", "type", "bar"));
        assertThat(((Map<?, ?>) by.get("matrix").get("panel")).get("kind")).isEqualTo("pivot");
        assertThat(by.get("matrix").get("wells")).isEqualTo(List.of("rows", "columns", "values"));
    }
}
