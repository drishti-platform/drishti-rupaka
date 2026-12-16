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

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;

import com.fasterxml.jackson.databind.ObjectMapper;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

/**
 * A4b, end to end up to the ViewModel: a visual of each chart family with its looks runs through {@link SutraViews#panel} and the ViewModel carries the looks as the panel's words
 * (a hex colour as its nearest tone, the multiples as a split mapping), the document at language 1.8; the same visuals with no look word give, byte for byte, the ViewModel they gave
 * before the looks existed ({@code rupaka/chart-looks/no-looks.json}; {@code -Drupaka.chartlooks.record=true} writes it again).
 */
class ChartLooksViewTest {

    private static final ObjectMapper JSON = new ObjectMapper().enable(com.fasterxml.jackson.databind.SerializationFeature.ORDER_MAP_ENTRIES_BY_KEYS);
    private static final Path GOLDEN = Path.of("src/test/resources/rupaka/chart-looks/no-looks.json");

    private static Report.Visual visual(String type, Map<String, List<String>> wells, Map<String, Object> format) {
        return new Report.Visual("v1", type, "P&L", null, wells, List.of(), null, null, null, null, format, null, null, null, true, null, null, null, null, null);
    }

    private static Map<String, Object> answer(List<String> names, List<List<Object>> rows) {
        return Map.of("columns", names.stream().map(n -> (Object) Map.of("name", n, "type", "string")).toList(), "rows", rows, "meta", Map.of());
    }

    private static final Map<String, Object> DESKS = answer(List.of("trade.DESK", "MTM", "trade.BOOK"),
            List.of(List.of("FX", 12, "a"), List.of("Rates", -4, "a"), List.of("Credit", 3, "b"), List.of("FX", 5, "b")));
    private static final Map<String, List<String>> WELLS = Map.of("axis", List.of("trade.DESK"), "values", List.of("MTM"));
    private static final Map<String, List<String>> SPLIT = Map.of("axis", List.of("trade.DESK"), "values", List.of("MTM"), "split", List.of("trade.BOOK"));

    /** The visuals of the four families with their looks. */
    private static Map<String, Report.Visual> withLooks() {
        Map<String, Object> bar = new LinkedHashMap<>();
        bar.put("labelDensity", 50);
        bar.put("labelPosition", "inside");
        bar.put("valueAxis", Map.of("min", 0, "log", false));
        bar.put("categoryAxis", Map.of("rotate", 45));
        bar.put("legend", "right");
        bar.put("seriesColours", Map.of("MTM", "#d62728"));
        bar.put("multiples", Map.of("columns", 2, "max", 4));
        Map<String, Report.Visual> out = new LinkedHashMap<>();
        out.put("bar", visual("bar", SPLIT, bar));
        out.put("pie", visual("pie", WELLS, Map.of("labelStyle", "percent")));
        out.put("heatmap", visual("heatmap", Map.of("axis", List.of("trade.DESK"), "values", List.of("MTM"), "legend", List.of("trade.BOOK")), Map.of("legend", "none")));
        out.put("funnel", visual("funnel", WELLS, Map.of("seriesColours", Map.of("FX", "#2ca02c"))));
        return out;
    }

    /** The same visuals with no look word. */
    private static Map<String, Report.Visual> withoutLooks() {
        Map<String, Report.Visual> out = new LinkedHashMap<>();
        out.put("bar", visual("bar", SPLIT, Map.of()));
        out.put("pie", visual("pie", WELLS, Map.of()));
        out.put("heatmap", visual("heatmap", Map.of("axis", List.of("trade.DESK"), "values", List.of("MTM"), "legend", List.of("trade.BOOK")), Map.of()));
        out.put("funnel", visual("funnel", WELLS, Map.of()));
        return out;
    }

    @SuppressWarnings("unchecked")
    private static Map<String, Object> data(SutraViews.Painted p) {
        assertNotNull(p);
        return (Map<String, Object>) ((Map<String, Object>) ((List<?>) p.view().get("panels")).get(0)).get("data");
    }

    @Test
    void theLooksReachTheViewModelAsTheWordsOfThePanel() {
        Map<String, Report.Visual> v = withLooks();
        Map<String, Object> bar = data(SutraViews.panel(v.get("bar"), DESKS, List.of(), null));
        assertEquals(50L, ((Number) bar.get("labelDensity")).longValue());
        assertEquals("inside", bar.get("labelPosition"));
        assertEquals(0L, ((Number) ((Map<?, ?>) bar.get("valueAxis")).get("min")).longValue());
        assertEquals(false, ((Map<?, ?>) bar.get("valueAxis")).get("log"));
        assertEquals(45L, ((Number) ((Map<?, ?>) bar.get("categoryAxis")).get("rotate")).longValue());
        assertEquals("right", bar.get("legend"));
        assertEquals(Map.of("MTM", "bad"), bar.get("tones"), "#d62728 is the nearest tone, bad");
        assertEquals("trade_BOOK", bar.get("split"), "the split is the field of the split well");
        Map<?, ?> multiples = (Map<?, ?>) bar.get("multiples");
        assertEquals(2L, ((Number) multiples.get("columns")).longValue());
        assertEquals(4L, ((Number) multiples.get("max")).longValue());
        assertEquals("percent", data(SutraViews.panel(v.get("pie"), DESKS, List.of(), null)).get("labelStyle"));
        assertEquals("none", data(SutraViews.panel(v.get("heatmap"), DESKS, List.of(), null)).get("legend"));
        assertEquals(Map.of("FX", "ok"), data(SutraViews.panel(v.get("funnel"), DESKS, List.of(), null)).get("tones"), "#2ca02c is the nearest tone, ok; a funnel is coloured by its stage");
        for (Report.Visual one : v.values()) {
            assertEquals("sutra", SutraViews.paintedBy(one, SutraViews.panel(one, DESKS, List.of(), null)), one.type());
        }
    }

    @Test
    void aVisualWithLooksIsADocumentAtLevel18AndOneWithoutIsAtLevel17() {
        for (Report.Visual one : withLooks().values()) {
            assertEquals("1.8", SutraViews.panel(one, DESKS, List.of(), null).view().get("contract"), one.type() + " with looks is written at language 1.8");
        }
        for (Report.Visual one : withoutLooks().values()) {
            assertEquals("1.7", SutraViews.panel(one, DESKS, List.of(), null).view().get("contract"), one.type() + " with no look is written at language 1.7");
        }
    }

    @Test
    void theViewModelOfAVisualWithNoLooksIsWhatItWasBeforeTheLooks() throws IOException {
        Map<String, Object> now = new LinkedHashMap<>();
        for (Map.Entry<String, Report.Visual> e : withoutLooks().entrySet()) {
            now.put(e.getKey(), SutraViews.panel(e.getValue(), DESKS, List.of(), null).view());
        }
        String text = JSON.writerWithDefaultPrettyPrinter().writeValueAsString(now) + "\n";
        if (Boolean.getBoolean("rupaka.chartlooks.record")) {
            Files.createDirectories(GOLDEN.getParent());
            Files.writeString(GOLDEN, text, StandardCharsets.UTF_8);
        }
        assertEquals(Files.readString(GOLDEN, StandardCharsets.UTF_8), text, "the ViewModel of the visuals with no look word (record again with -Drupaka.chartlooks.record=true)");
    }
}
