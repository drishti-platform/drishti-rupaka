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
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/** The boundary of the canvas fold holds still: what the old report designer still has is the enum {@link OldDesigner}; today's list only shrinks and every entry names files that exist. */
@Tag("kernel")
class OldDesignerBoundaryTest {

    private static final Path PLUGIN = Path.of("../../../../console-plugin/rupaka");

    /** Today's entries: shrink-only. */
    private static final Set<String> TODAY = Set.of("REPORT_DESIGNER", "ADD_DATA_DRAWER", "DESIGNER_START", "STUDIO_PANES", "THEME_DESIGNER");

    @Test
    void theListOnlyShrinks() {
        Set<String> now = Arrays.stream(OldDesigner.values()).map(Enum::name).collect(Collectors.toSet());
        assertThat(TODAY).as("an entry that is no more is removed from this list too; a new one is never added").containsAll(now);
    }

    @Test
    void everyEntryNamesFilesThatExist() {
        for (String f : OldDesigner.allFiles()) {
            assertThat(PLUGIN.resolve(f)).as(f + " is listed in OldDesigner: remove the entry when the file goes").exists();
        }
    }

    @Test
    void theOldDesignerFilesAreNothingButTheListedOnes() throws IOException {
        try (var s = Files.list(PLUGIN.resolve("static/js"))) {
            Set<String> designer = s.map(p -> "static/js/" + p.getFileName()).filter(n -> n.startsWith("static/js/drishti_rupaka-design")).collect(Collectors.toSet());
            assertThat(OldDesigner.allFiles()).as("a drishti_rupaka-design* script that no entry names would escape the list").containsAll(designer);
        }
    }

    @Test
    void theCanvasPageIsNotPartOfTheOldDesigner() {
        assertThat(OldDesigner.allFiles()).noneMatch(f -> f.contains("rupaka-studio-host") || f.endsWith("rupaka/studio_canvas.html"));
    }
}
