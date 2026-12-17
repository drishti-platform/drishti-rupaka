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

import com.ash.drishtiplatform.rachana.model.Panel;
import com.ash.drishtiplatform.rachana.model.Sutra;
import com.ash.drishtiplatform.rachana.table.DataRecord;
import com.ash.drishtiplatform.rachana.table.TableSchema;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/** A13 D: the rows of a fragment's panels on the canvas Page, with a fake reader (the person's tables and rows): what is read, once, and what the panel says when it cannot be drawn. */
class FragmentRowsTest {

    private static final String USE = "      - use: core/data-table@1\n        with:\n          rows: $.%s\n          columns: [ { label: Desk, bind: \"@.DESK\" }, { label: Notional, bind: \"@.NOTIONAL\", fmt: amount0, total: true } ]\n";

    private static String text(String entries, String panels) {
        return "rachana: 1.8\nsutra: frag\nversion: 1\nlibraries: [core@1]\ndata:\n" + entries + "panels:\n" + panels;
    }

    private static final TableSchema TRADES = new TableSchema("trades", List.of(new TableSchema.Column("DESK", "string", true, false), new TableSchema.Column("NOTIONAL", "decimal", true, false)),
            List.of(), java.util.Set.of("filter"), Map.of("name", "trades"));

    /** A fake model: one table, rows given; records every read. */
    static final class Fake implements FragmentRows.Reader {
        final List<List<Object>> reads = new ArrayList<>();
        final List<Map<String, Object>> rows = List.of(row("FX", 5), row("FX", 2000000), row("RATES", 3000000));
        Integer total;
        List<String> masked = List.of();

        static Map<String, Object> row(String desk, Object n) {
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("DESK", desk);
            m.put("NOTIONAL", n);
            return m;
        }

        @Override
        public Map<String, TableSchema> schemas() {
            return Map.of("trades", TRADES);
        }

        @Override
        public FragmentRows.Read read(String table, List<String> columns, Map<String, Object> filter, int limit) {
            reads.add(java.util.Arrays.asList(table, columns, filter, limit));
            List<Map<String, Object>> kept = rows.size() > limit ? rows.subList(0, limit) : rows;
            return new FragmentRows.Read(new DataRecord.Rows(TRADES, kept), total, masked);
        }
    }

    @BeforeEach
    void resolve() {
        OfferFixture.resolve();
        new SutraAsk(null, null, null, BiReportProperties.defaults(), OfferFixture.offer(new OfferFixture.Fake()));
    }

    @AfterEach
    void back() {
        OfferFixture.unresolve();
    }

    private static Sutra compile(String t) {
        return SutraAsk.compiler().parser().parse(t, "sutra.yaml", "host");
    }

    private static List<Panel> all(Sutra s) {
        return com.ash.drishtiplatform.rachana.analytic.Lowering.flatten(s.panels());
    }

    @Test
    void aFragmentPanelOnATableEntryIsDrawnWithThePersonsRows() {
        Sutra s = compile(text("  t: { table: trades }\n", String.format(USE, "t")));
        Fake fake = new Fake();
        FragmentRows.Result r = FragmentRows.panels(s, all(s), fake, 100);
        assertThat(fake.reads).hasSize(1);
        assertThat(r.panels()).hasSize(1);
        Map<String, Object> panel = r.panels().values().iterator().next();
        assertThat(panel).doesNotContainKey("error");
        assertThat(String.valueOf(panel)).contains("RATES").contains("FX");
        assertThat(r.marks()).hasSize(1);
        assertThat(r.marks().get(0)).containsEntry("rows", 3);
    }

    @Test
    void twoPanelsOnOneEntryReadOnce() {
        Sutra s = compile(text("  t: { table: trades }\n", String.format(USE, "t").replace("- use: core/data-table@1\n", "- use: core/data-table@1\n        as: first\n") + String.format(USE, "t").replace("- use: core/data-table@1\n", "- use: core/data-table@1\n        as: second\n")));
        Fake fake = new Fake();
        FragmentRows.Result r = FragmentRows.panels(s, all(s), fake, 100);
        assertThat(fake.reads).hasSize(1);
        assertThat(r.panels()).hasSize(2);
    }

    @Test
    void aTableOutsideThePersonsOfferIsSaidInWords() {
        Sutra s = compile(text("  t: { table: secret }\n", String.format(USE, "t")));
        FragmentRows.Result r = FragmentRows.panels(s, all(s), new Fake(), 100);
        assertThat(r.panels().values().iterator().next().get("error")).isEqualTo("the table secret is not one you may read in this model");
    }

    @Test
    void aMaskedColumnCarriesTheMaskAndAnOverCapReadSaysFirstNOfM() {
        Sutra s = compile(text("  t: { table: trades }\n", String.format(USE, "t")));
        Fake fake = new Fake();
        fake.masked = List.of("NOTIONAL");
        fake.total = 3;
        FragmentRows.Result r = FragmentRows.panels(s, all(s), fake, 2);
        assertThat(r.marks().get(0)).containsEntry("masked", List.of("NOTIONAL")).containsEntry("rows", 2).containsEntry("cut", Map.of("rows", 2, "total", 3));
    }

    @Test
    void aWhereOfTheEntryIsPushedIntoTheQueryAndIsAppliedAgainByTheRecord() {
        Sutra s = compile(text("  t: { table: trades, where: \"@.DESK == 'FX' and @.NOTIONAL > 1000000\" }\n", String.format(USE, "t")));
        Fake fake = new Fake();
        FragmentRows.Result r = FragmentRows.panels(s, all(s), fake, 100);
        assertThat(fake.reads.get(0).get(2)).isNotNull();
        assertThat(FragmentRows.pushed((Map<String, Object>) fake.reads.get(0).get(2), "trades")).containsExactly(
                Map.of("field", "trades.DESK", "op", "eq", "values", List.of("FX")), Map.of("field", "trades.NOTIONAL", "op", "gt", "values", List.of("1000000")));
        String shown = String.valueOf(r.panels().values().iterator().next());
        assertThat(shown).contains("2,000,000").doesNotContain("RATES");        // the fake returned every row: the Sutra's own record applied the where again
    }
}
