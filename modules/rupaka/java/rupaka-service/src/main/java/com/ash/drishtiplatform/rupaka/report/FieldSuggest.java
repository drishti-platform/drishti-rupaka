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

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * The best visual for the fields dropped on the canvas: the rule the old designer's drop used ({@code autoRetype} of {@code drishti_rupaka-design-canvas.js}), here on the
 * server so the canvas (which never fits, joins or aggregates) asks it through {@code StudioHost.suggest}. Measures alone: a card for one, a multi-row card for
 * several; one field and measures: a line when the field is a date, else a bar; two fields (the first not a date) and measures: a matrix; fields alone: a table;
 * anything else: none. Pure: the caller says what each name is.
 */
final class FieldSuggest {

    /** One dropped field: its name, whether it is a measure and whether it is a date. */
    record Field(String name, boolean measure, boolean date) {}

    /** The answer: a report visual type and its wells, or none ({@code type} null). */
    record Suggestion(String type, Map<String, List<String>> wells) {}

    private FieldSuggest() {}

    static Suggestion suggest(List<Field> dropped) {
        List<Field> all = new ArrayList<>();
        for (Field f : dropped) {
            if (all.stream().noneMatch(x -> x.name().equals(f.name()))) {
                all.add(f);
            }
        }
        List<Field> fields = all.stream().filter(f -> !f.measure()).toList();
        List<String> measures = all.stream().filter(Field::measure).map(Field::name).toList();
        Map<String, List<String>> wells = new LinkedHashMap<>();
        if (fields.isEmpty() && !measures.isEmpty()) {
            wells.put("values", measures);
            return new Suggestion(measures.size() == 1 ? "card" : "multirow-card", wells);
        }
        if (fields.size() == 1 && !measures.isEmpty()) {
            wells.put("axis", List.of(fields.get(0).name()));
            wells.put("values", measures);
            return new Suggestion(fields.get(0).date() ? "line" : "bar", wells);
        }
        if (fields.size() == 2 && !measures.isEmpty() && !fields.get(0).date()) {
            wells.put("rows", List.of(fields.get(0).name()));
            wells.put("columns", List.of(fields.get(1).name()));
            wells.put("values", measures);
            return new Suggestion("matrix", wells);
        }
        if (!fields.isEmpty() && measures.isEmpty()) {
            wells.put("columns", fields.stream().map(Field::name).toList());
            return new Suggestion("table", wells);
        }
        return new Suggestion(null, Map.of());
    }
}
