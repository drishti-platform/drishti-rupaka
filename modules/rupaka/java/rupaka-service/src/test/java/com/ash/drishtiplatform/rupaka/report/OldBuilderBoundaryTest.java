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

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.Set;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/**
 * The boundary of the fold switch-over holds still. The reasons a report is still served by the old query builder are the enum {@link OldBuilder}; the list below is today's, and
 * it only shrinks: a reason is removed here when its way moves to the Sutra, and none is added (a new cause is an error in {@link BiReportService}, not a new entry). The old
 * builder is asked by choice from one place, the statement runner's band. The pre-drill check {@code tools/check_old_builder_retired.py} is the same facts with the list empty.
 */
@Tag("kernel")
class OldBuilderBoundaryTest {

    /** Today's reasons: shrink-only. None is left: the last, MIGRATION_REFUSED, went with the sort by a field parameter (level 1.7, P5 step 2). */
    private static final Set<String> TODAY = Set.of();

    private static final Path MAIN = Path.of("src/main/java/com/ash/drishtiplatform/rupaka");

    @Test
    void theListOfReasonsOnlyShrinks() {
        Set<String> now = Arrays.stream(OldBuilder.values()).map(Enum::name).collect(Collectors.toSet());
        assertThat(TODAY).as("a reason that is no more is removed from this list too; a new one is never added").containsAll(now);
        assertThat(now).as("the pre-drill check wants it empty").isEmpty();
    }

    @Test
    void aReportTheMigratorRefusesIsAnErrorInWordsNotAFallBackToTheOldBuilder() throws IOException {
        String service = Files.readString(MAIN.resolve("report/BiReportService.java"));
        assertThat(service).contains("the migrator refuses it (").doesNotContain("OldBuilder.MIGRATION");
    }

    @Test
    void everyReasonIsNamedByTheCodeThatServesItAndByNothingElse() throws IOException {
        String service = Files.readString(MAIN.resolve("report/BiReportService.java"));
        for (OldBuilder reason : OldBuilder.values()) {
            assertThat(service).as(reason + " is a dead entry").contains("OldBuilder." + reason.name());
        }
    }

    @Test
    void theOldBuilderIsAskedByChoiceFromTheStatementRunnerOnly() throws IOException {
        long callers;
        try (Stream<Path> files = Files.walk(MAIN)) {
            callers = files.filter(f -> f.toString().endsWith(".java") && !f.endsWith("report/BiReportService.java")).mapToLong(f -> {
                try {
                    return Files.readAllLines(f).stream().filter(l -> l.contains(".queryStatementBand(")).count();
                } catch (IOException e) {
                    throw new java.io.UncheckedIOException(e);
                }
            }).sum();
        }
        assertThat(callers).as("queryStatementBand is called from BiExporter.section, which StatementService alone asks with statement = true").isEqualTo(1);
        String statements = Files.readString(MAIN.resolve("dist/StatementService.java"));
        assertThat(statements).contains("limits.maxRows() : null, true)");
        String exporter = Files.readString(MAIN.resolve("dist/BiExporter.java"));
        assertThat(exporter).as("a page, visual or report export is never a statement band").contains("return section(who, reportId, yaml, p, v, state, name, whole, false);");
    }
}
