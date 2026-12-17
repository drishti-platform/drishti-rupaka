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

import com.ash.drishtiplatform.framework.rachana.DrishtiLibraries;
import com.ash.drishtiplatform.framework.rachana.LibraryProperties;
import com.ash.drishtiplatform.rachana.lib.Library;
import com.ash.drishtiplatform.rachana.lib.LibraryBundle;
import com.ash.drishtiplatform.rachana.lib.LibrarySet;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

/**
 * A13 R: all ten libraries load through one library set, each with the fragments its manifest exports, a base golden view that reads as a view with panels for each, and an example per fragment. (Whether every example compiles with the host compiler is not asserted here:
 * ai/examples/transcript is refused with RCH-2305: a fragment panel with at: on a page with no placed layout.)
 */
class EveryLibraryLoadsTest {

    private static final List<String> TEN = List.of("ai", "core", "credit-risk", "finance", "genomics", "liquidity", "market-risk", "ops", "regulatory", "treasury");
    private static final ObjectMapper JSON = new ObjectMapper();

    private static final LibrarySet SET = DrishtiLibraries.of(LibraryProperties.defaults(), TEN);

    @Test
    void allTenLibrariesResolveAndTheirFragmentsAreTheManifestsCount() {
        int all = 0;
        for (String name : TEN) {
            LibraryBundle bundle = SET.resolver().resolve(name, "").orElseThrow(() -> new AssertionError(name + " does not resolve"));
            Library lib = SET.load(name, 1);
            long exported = bundle.manifest().lines().filter(l -> l.startsWith("    - {\"name\"")).count();
            assertThat(lib.fragmentNames()).as(name).hasSize((int) exported);
            all += lib.fragmentNames().size();
        }
        assertThat(all).isEqualTo(192);
    }

    @Test
    void everyBaseGoldenReadsAsAViewWithPanelsAndEveryFragmentHasItsExample() throws Exception {
        int goldens = 0, examples = 0;
        for (String name : TEN) {
            Map<String, byte[]> files = SET.resolver().resolve(name, "").orElseThrow().files();
            for (Map.Entry<String, byte[]> f : files.entrySet()) {
                String path = f.getKey();
                String text = new String(f.getValue(), StandardCharsets.UTF_8);
                if (path.startsWith("goldens/") && path.endsWith(".viewmodel.json") && !path.endsWith("-full.viewmodel.json")) {
                    JsonNode view = JSON.readTree(text);
                    assertThat(view.path("panels").isArray()).as(name + "/" + path).isTrue();
                    goldens++;
                } else if (path.startsWith("examples/") && path.endsWith(".sutra.yaml") && !path.endsWith("-full.sutra.yaml")) {
                    examples++;
                }
            }
        }
        assertThat(goldens).isEqualTo(192);
        assertThat(examples).isEqualTo(192);
    }
}
