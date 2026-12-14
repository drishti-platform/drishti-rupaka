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
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** A1 S5: a pack carries its BI content in {@code config/rupaka}; the old {@code config/bi} is refused in words naming the new folder. */
@Tag("kernel")
class PackBiFolderTest {

    @TempDir
    Path pack;

    @Test
    void thePacksRupakaFolderIsRead() throws Exception {
        Files.createDirectories(pack.resolve("config/rupaka/reports"));
        Files.writeString(pack.resolve("config/rupaka/reports/r1.report.yaml"), "title: One\n");
        assertThat(PackBi.read(pack, "p")).singleElement().satisfies(i -> assertThat(i.kind()).isEqualTo("report"));
    }

    @Test
    void theOldBiFolderIsRefusedNamingTheNewOne() throws Exception {
        Files.createDirectories(pack.resolve("config/bi/reports"));
        Files.writeString(pack.resolve("config/bi/reports/r1.report.yaml"), "title: One\n");
        assertThatThrownBy(() -> PackBi.read(pack, "p")).isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("config/bi").hasMessageContaining("config/rupaka");
    }
}
