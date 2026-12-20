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
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

/** A chart's series go by the names of the dataset's measures, as a person reads them in the legend, and never by the identifiers the Sutra of the visual needs. */
class ChartFigureNamesTest {

    private static final String EE = "Exposure (EE peak)", PFE = "Exposure (PFE peak)";

    private static Report.Visual visual(String type, Map<String, List<String>> wells, Map<String, Object> format) {
        return new Report.Visual("v1", type, "T", null, wells, List.of(), null, null, null, null, format, null, null, null, true, null, null, null, null, null);
    }

    private static Map<String, Object> answer(List<String> names, List<List<Object>> rows) {
        return Map.of("columns", names.stream().map(n -> (Object) Map.of("name", n, "type", "string")).toList(), "rows", rows, "meta", Map.of());
    }

    private static SutraViews.Painted paint(String type, List<String> figures, Map<String, Object> format, Map<String, Object> answer) {
        SutraViews.Painted p = SutraViews.panel(visual(type, Map.of("axis", List.of("cpty.NAME"), "values", figures), format), answer, List.of(), null);
        assertNotNull(p, type);
        return p;
    }

    @SuppressWarnings("unchecked")
    private static Map<String, Object> data(SutraViews.Painted p) {
        return (Map<String, Object>) ((List<Map<String, Object>>) p.view().get("panels")).get(0).get("data");
    }

    /** The dataset's rows as the painter reads them: a value by the name of its field. */
    @SuppressWarnings("unchecked")
    private static List<Map<String, Object>> rows(SutraViews.Painted p) {
        Map<String, Object> set = ((Map<String, Map<String, Object>>) p.view().get("datasets")).get(data(p).get("dataset"));
        List<Map<String, Object>> fields = (List<Map<String, Object>>) set.get("fields");
        List<Map<String, Object>> out = new ArrayList<>();
        for (List<Object> row : (List<List<Object>>) set.get("values")) {
            Map<String, Object> o = new LinkedHashMap<>();
            for (int i = 0; i < fields.size(); i++) {
                assertNull(o.put(String.valueOf(fields.get(i).get("name")), row.get(i)), "two fields of one name");
            }
            out.add(o);
        }
        return out;
    }

    @SuppressWarnings("unchecked")
    private static List<String> series(SutraViews.Painted p) {
        return ((List<Map<String, Object>>) data(p).get("y")).stream().map(y -> String.valueOf(y.get("field"))).toList();
    }

    private static double at(Map<String, Object> row, String key) {
        return ((Number) row.get(key)).doubleValue();
    }

    @Test
    void theSeriesAreTheMeasuresByTheirOwnNamesEachWithItsOwnFigures() {
        for (String type : List.of("bar", "column", "line", "area")) {
            SutraViews.Painted p = paint(type, List.of(EE, PFE), Map.of(), answer(List.of("cpty.NAME", EE, PFE), List.of(List.of("A", 1.0, 10.0), List.of("B", 2.0, 20.0))));
            assertEquals(List.of(EE, PFE), series(p), type);
            assertEquals(1.0, at(rows(p).get(0), EE), type);
            assertEquals(20.0, at(rows(p).get(1), PFE), type);
            assertEquals(EE, p.fields().get(EE), "the page finds the figure's column by the same map");
            assertEquals("cpty_NAME", data(p).get("x"), "a field keeps its identifier: selections and filters go by it");
            assertEquals("cpty_NAME", p.fields().get("cpty.NAME"));
        }
    }

    @Test
    void twoNamesWithTheSameIdentifierStayTwoSeries() {
        SutraViews.Painted p = paint("column", List.of("P&L-1d", "P&L 1d"), Map.of(), answer(List.of("cpty.NAME", "P&L-1d", "P&L 1d"), List.of(List.of("A", 1.0, 10.0))));
        assertEquals(List.of("P&L-1d", "P&L 1d"), series(p));
        assertEquals(1.0, at(rows(p).get(0), "P&L-1d"));
        assertEquals(10.0, at(rows(p).get(0), "P&L 1d"));
    }

    @Test
    void aNameIsTextWhateverItHolds() {
        List<String> odd = List.of("<b>\"x\"</b> & 'y'", "risk.net {{a}}", "% of limit");
        SutraViews.Painted p = paint("bar", odd, Map.of(), answer(List.of("cpty.NAME", odd.get(0), odd.get(1), odd.get(2)), List.of(List.of("A", 3.0, 4.0, 5.0))));
        assertEquals(odd, series(p));
        assertEquals(3.0, at(rows(p).get(0), odd.get(0)));
        assertEquals(4.0, at(rows(p).get(0), odd.get(1)));
        assertEquals(5.0, at(rows(p).get(0), odd.get(2)));
    }

    @Test
    void aMeasureNamedAsAnotherColumnsIdentifierNeverTakesItsPlace() {
        SutraViews.Painted p = paint("column", List.of("cpty_NAME"), Map.of(), answer(List.of("cpty.NAME", "cpty_NAME"), List.of(List.of("A", 7.0))));
        assertEquals("A", rows(p).get(0).get("cpty_NAME"), "the axis");
        assertEquals(7.0, at(rows(p).get(0), series(p).get(0)), "the figure");
        assertFalse(series(p).contains("cpty_NAME"));
    }

    @Test
    void aFiguresToneFollowsItsName() {
        SutraViews.Painted p = paint("column", List.of(EE), Map.of("colour", "#c62828"), answer(List.of("cpty.NAME", EE), List.of(List.of("A", 1.0))));
        assertEquals(Map.of(EE, PanelWords.toneOf("#c62828")), data(p).get("tones"));
    }

    @Test
    void aValuesToneFollowsItsName() {
        SutraViews.Painted p = paint("pie", List.of(EE), Map.of("seriesColours", Map.of("Real Estate (EU)", "#c62828")), answer(List.of("cpty.NAME", EE), List.of(List.of("Real Estate (EU)", 1.0))));
        assertEquals(Map.of("Real Estate (EU)", PanelWords.toneOf("#c62828")), data(p).get("tones"));
    }
}
