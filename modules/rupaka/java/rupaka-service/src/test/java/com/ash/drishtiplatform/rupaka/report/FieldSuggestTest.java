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

import com.ash.drishtiplatform.rupaka.report.FieldSuggest.Field;
import java.util.List;
import org.junit.jupiter.api.Test;

/** The suggestion equals what the old designer's drop made for the same fields ({@code autoRetype}, one case per branch). */
class FieldSuggestTest {

    private static Field dim(String n) { return new Field(n, false, false); }
    private static Field date(String n) { return new Field(n, false, true); }
    private static Field m(String n) { return new Field(n, true, false); }

    @Test
    void oneMeasureIsACardSeveralAreAMultiRowCard() {
        assertThat(FieldSuggest.suggest(List.of(m("MTM"))).type()).isEqualTo("card");
        assertThat(FieldSuggest.suggest(List.of(m("MTM"))).wells()).containsEntry("values", List.of("MTM"));
        assertThat(FieldSuggest.suggest(List.of(m("MTM"), m("PV"))).type()).isEqualTo("multirow-card");
    }

    @Test
    void aFieldAndMeasuresAreALineOverADateElseABar() {
        assertThat(FieldSuggest.suggest(List.of(date("DAY"), m("MTM"))).type()).isEqualTo("line");
        FieldSuggest.Suggestion bar = FieldSuggest.suggest(List.of(dim("DESK"), m("MTM")));
        assertThat(bar.type()).isEqualTo("bar");
        assertThat(bar.wells()).containsEntry("axis", List.of("DESK")).containsEntry("values", List.of("MTM"));
    }

    @Test
    void twoFieldsAndMeasuresAreAMatrixUnlessTheFirstIsADate() {
        FieldSuggest.Suggestion x = FieldSuggest.suggest(List.of(dim("DESK"), dim("CCY"), m("MTM")));
        assertThat(x.type()).isEqualTo("matrix");
        assertThat(x.wells()).containsEntry("rows", List.of("DESK")).containsEntry("columns", List.of("CCY"));
        assertThat(FieldSuggest.suggest(List.of(date("DAY"), dim("CCY"), m("MTM"))).type()).isNull();
    }

    @Test
    void fieldsAloneAreATableAndTheSameNameTwiceIsOnce() {
        assertThat(FieldSuggest.suggest(List.of(dim("DESK"), dim("CCY"))).wells()).containsEntry("columns", List.of("DESK", "CCY"));
        assertThat(FieldSuggest.suggest(List.of(dim("DESK"), dim("DESK"))).wells()).containsEntry("columns", List.of("DESK"));
        assertThat(FieldSuggest.suggest(List.of()).type()).isNull();
    }
}
