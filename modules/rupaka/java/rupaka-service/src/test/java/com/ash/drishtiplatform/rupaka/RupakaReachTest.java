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
package com.ash.drishtiplatform.rupaka;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Set;
import java.util.TreeSet;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/**
 * Rupaka's sources build as their own unit (modules/rupaka, KERNEL_AND_MODULES.md section 8.10) against the kernel API and a recorded
 * list of the kernel internals they still reach: {@code modules/rupaka/java/kernel-internals.txt}, one package per line. The list stays true
 * both ways: a package rupaka starts to reach must be added on purpose (in review), and a package it no longer reaches must be removed
 * (the list only shrinks towards the kernel API alone, which rupaka needs to pass conformance check C1).
 */
@Tag("module")
@Tag("module-rupaka")
class RupakaReachTest {

    /** The Maven project folder (java/rupaka-service): surefire runs with it as the working folder. */
    private static final Path SERVICE = Path.of(System.getProperty("basedir", System.getProperty("user.dir"))).toAbsolutePath().normalize();
    private static final Pattern REF = Pattern.compile("\\bcom\\.ash\\.drishtiplatform\\.((?:[a-z0-9_]+\\.)*[a-z0-9_]+)\\.[A-Z]");

    @Test
    void theKernelInternalsRupakaReachesAreExactlyTheRecordedList() throws IOException {
        Set<String> reached = new TreeSet<>();
        try (Stream<Path> files = Files.walk(SERVICE.resolve("src/main/java"))) {
            for (Path f : (Iterable<Path>) files.filter(p -> p.toString().endsWith(".java"))::iterator) {
                for (String line : Files.readAllLines(f)) {
                    String t = line.trim();
                    if (t.startsWith("*") || t.startsWith("/*") || t.startsWith("//")) {
                        continue;                                           // Javadoc and comments name classes without reaching them
                    }
                    Matcher m = REF.matcher(line);
                    while (m.find()) {
                        String pkg = "com.ash.drishtiplatform." + m.group(1);
                        // the kernel API (drishti-kernel-api and drishti-api) is every module's to use; the packages of rupaka and of the platform's
                        // other products (tools, rachana, lake, drishti-ai's API) are not kernel internals
                        if (!pkg.equals("com.ash.drishtiplatform.api") && !pkg.startsWith("com.ash.drishtiplatform.api.")
                                && !pkg.startsWith("com.ash.drishtiplatform.rupaka") && !pkg.startsWith("com.ash.drishtiplatform.tools.")
                                && !pkg.equals("com.ash.drishtiplatform.rachana") && !pkg.startsWith("com.ash.drishtiplatform.rachana.") && !pkg.startsWith("com.ash.drishtiplatform.lake.")
                                && !pkg.equals("com.ash.drishtiplatform.ai.api") && !pkg.startsWith("com.ash.drishtiplatform.ai.api.")) {
                            reached.add(pkg);
                        }
                    }
                }
            }
        }
        Set<String> recorded = new TreeSet<>();
        for (String line : Files.readAllLines(SERVICE.resolve("../kernel-internals.txt").normalize())) {
            assertThat(line).as("the kernel's libraries reach every module through its class loader: no \"# library\" line in "
                    + "kernel-internals.txt").doesNotContain("# library");
            if (!line.isBlank() && !line.startsWith("#") && !line.contains("#")) {
                recorded.add(line.trim());
            }
        }
        Set<String> added = new TreeSet<>(reached);
        added.removeAll(recorded);
        Set<String> gone = new TreeSet<>(recorded);
        gone.removeAll(reached);
        assertThat(added).as("rupaka reaches kernel internals that are not in modules/rupaka/java/kernel-internals.txt: use the kernel API "
                + "(drishti-kernel-api) instead, or add the package to the list on purpose").isEmpty();
        assertThat(gone).as("rupaka no longer reaches these packages: remove them from modules/rupaka/java/kernel-internals.txt "
                + "(the list only shrinks)").isEmpty();
    }
}
