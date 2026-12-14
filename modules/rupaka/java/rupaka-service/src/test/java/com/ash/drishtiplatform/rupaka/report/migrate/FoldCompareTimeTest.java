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

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.function.UnaryOperator;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/**
 * The fold proof compares the dates each side asks after it has worked out the time: the old path through {@code AsOfRule.apply}, the host through
 * {@code LoweredHost.Time}. No report of the corpus writes an as-of rule or dates, so this test writes them into the module's Trades overview sample, one rule at a
 * time, and expects the comparison to find no difference of dates, in the as-of rule or in the report's dates; and, as the other controls of the proof do, to see a
 * migrated Sutra whose rule was changed by hand.
 */
@Tag("kernel")
class FoldCompareTimeTest {

    private static final Path SAMPLES = Path.of("src/test/resources/rupaka/samples");
    private static final Path REPORT = SAMPLES.resolve("reports/trades-overview.report.yaml");

    private static List<String> codes(String lines, UnaryOperator<String> mutate) throws Exception {
        String text = Files.readString(REPORT, StandardCharsets.UTF_8).replace("model: trades-basic@1", lines + "model: trades-basic@1");
        FoldDatasets catalogue = new FoldDatasets(List.of(SAMPLES.toAbsolutePath()));
        return FoldCompare.compare(text, REPORT.toAbsolutePath(), catalogue, mutate, false).diffs().stream().filter(d -> !d.documented()).map(FoldCompare.Diff::code).distinct().toList();
    }

    @Test
    void everyRuleKindAndTheDatesAskTheSameDatesOnBothSides() throws Exception {
        String[] rules = {"as-of: 2026-09-30\n", "as-of: aligned\n", "as-of: last-business-day\n", "as-of: previous-month\n", "as-of: last-5-business-days\n", "as-of: this-quarter\n",
                "as-of: previous-year\n", "as-of: per-table\n", "as-of: last-business-day\ndates: { from: 2026-10-11, to: 2026-10-11 }\n", "dates: { from: 2026-10-01, to: 2026-10-07 }\n", "as-of: previous-month\ndates: { from: 2026-10-01, to: 2026-10-07 }\n",
                "as-of: previous-month\ndates: { from: 2026-11-15, to: 2026-11-15 }\n", "dates: { from: 2026-10-07, to: 2026-10-07 }\n"};
        for (String rule : rules) {
            assertThat(codes(rule, UnaryOperator.identity())).as(rule).isEmpty();
        }
    }

    @Test
    void aRuleChangedByHandInTheMigratedSutraIsSeen() throws Exception {
        String rule = "as-of: previous-month\n";
        assertThat(codes(rule, y -> {
            assertThat(y).contains("as-of: previous-month");
            return y.replace("as-of: previous-month", "as-of: previous-year");
        })).contains("F-AS-OF", "F-QUERY-DATES");
        assertThat(codes("dates: { from: 2026-10-01, to: 2026-10-07 }\n", y -> {
            assertThat(y).containsPattern("to: [\"']?2026-10-07[\"']?");
            return y.replaceAll("to: [\"']?2026-10-07[\"']?", "to: 2026-10-06");
        })).contains("F-QUERY-DATES");
    }
}
