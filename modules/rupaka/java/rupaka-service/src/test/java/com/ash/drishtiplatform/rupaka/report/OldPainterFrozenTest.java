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
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/**
 * The old painter is FROZEN: {@link OldPainter#FROZEN} is the list as of 2026-12-12 and {@code old-painter-frozen.txt} mirrors it line for line. The enum is a subset of it (nothing is
 * added), each retirement removes a name from all three places in one change, no source writes the {@code old:} word but {@link OldPainter}, and the number of shipped sample reports
 * that still have a visual the old painter draws only goes down (its ceiling is the file's last line).
 */
@Tag("kernel")
class OldPainterFrozenTest {

    private static List<String> fileLines() throws IOException {
        try (var in = OldPainterFrozenTest.class.getResourceAsStream("/old-painter-frozen.txt")) {
            return new String(in.readAllBytes(), StandardCharsets.UTF_8).lines().filter(l -> !l.isBlank() && !l.startsWith("#")).toList();
        }
    }

    @Test
    void theFrozenListIsTheFileAndTheEnumIsInsideIt() throws IOException {
        Set<String> file = fileLines().stream().filter(l -> !l.contains(":")).collect(Collectors.toCollection(LinkedHashSet::new));
        Set<String> enumNames = Arrays.stream(OldPainter.values()).map(Enum::name).collect(Collectors.toSet());
        assertThat(file).as("old-painter-frozen.txt mirrors OldPainter.FROZEN").isEqualTo(OldPainter.FROZEN);
        assertThat(OldPainter.FROZEN).as("a type is never added to the old painter").containsAll(enumNames);
        assertThat(enumNames).as("a retired type is removed from OldPainter.FROZEN and old-painter-frozen.txt too (the list shrinks, it does not go stale)").containsAll(OldPainter.FROZEN);
    }

    @Test
    void noSourceWritesTheOldWordButOldPainter() throws IOException {
        Path main = Path.of("src/main/java");
        try (Stream<Path> files = Files.walk(main)) {
            List<String> hits = files.filter(f -> f.toString().endsWith(".java") && !f.getFileName().toString().equals("OldPainter.java"))
                    .filter(f -> {
                        try {
                            return Files.readString(f).contains("\"old:");
                        } catch (IOException e) {
                            throw new IllegalStateException(e);
                        }
                    }).map(Path::toString).toList();
            assertThat(hits).as("the word old:<TYPE> is OldPainter.PREFIX + the type, written nowhere else").isEmpty();
        }
    }

    @Test
    void theShippedReportsOldPaintedNeverMoreThanTheCeiling() throws IOException {
        int ceiling = fileLines().stream().filter(l -> l.startsWith("ceiling-old-painted-reports:")).map(l -> Integer.parseInt(l.substring(l.indexOf(':') + 1).trim())).findFirst().orElseThrow();
        Path dir = Path.of("src/test/resources/rupaka/samples/reports");
        int old = 0;
        List<String> which = new java.util.ArrayList<>();
        try (Stream<Path> files = Files.list(dir)) {
            for (Path f : files.filter(x -> x.toString().endsWith(".report.yaml")).sorted().toList()) {
                Report r = ReportParser.parse(Files.readString(f)).report();
                boolean any = r != null && r.pages().stream().flatMap(p -> p.visuals().stream()).anyMatch(v -> OldPainter.of(v.type()).isPresent()
                        && (!SutraViews.PANEL_KINDS.contains(v.type()) || !PanelWords.uncarriedUsed(PanelWords.Source.of(v), 2).isEmpty()));
                if (any) {
                    old++;
                    which.add(f.getFileName().toString());
                }
            }
        }
        System.out.println("old-painted sample reports: " + old + " " + which);
        assertThat(old).as("the shipped samples with an old-painted visual: " + which + " (lower the ceiling when it falls; it never rises)").isLessThanOrEqualTo(ceiling);
    }
}
