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

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.dataformat.yaml.YAMLFactory;
import java.io.IOException;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/**
 * The guard over the keys of {@code spec/1/analytic-format}: for every visual type the Sutra painter draws from a panel, each format key of the type is carried by
 * {@link PanelWords} ({@code CARRIED}), listed in {@code UNCARRIED} (the visual is old-painted), or on the named look-only list; a new key of the spec fails here until it is one of those.
 */
@Tag("kernel")
class PanelWordsKeysTest {

    private static final ObjectMapper YAML = new ObjectMapper(new YAMLFactory());

    private static JsonNode spec(String file) throws IOException {
        try (InputStream in = PanelWordsKeysTest.class.getResourceAsStream("/spec/1/analytic-format/" + file + ".yaml")) {
            assertThat(in).as("spec/1/analytic-format/" + file + ".yaml on the test classpath (rachana-conformance-cases)").isNotNull();
            return YAML.readTree(in);
        }
    }

    private static Set<String> keysOf(String type) throws IOException {
        Set<String> keys = new HashSet<>();
        for (String file : List.of("card", "table", "chart", "other-chart", "matrix", "code")) {
            JsonNode doc = spec(file);
            List<String> types = new ArrayList<>();
            doc.get("x-types").forEach(t -> types.add(t.asText()));
            if (!types.contains(type)) {
                continue;
            }
            for (Iterator<Map.Entry<String, JsonNode>> it = doc.get("properties").fields(); it.hasNext();) {
                Map.Entry<String, JsonNode> e = it.next();
                JsonNode own = e.getValue().get("x-types");
                boolean applies = own == null;
                if (own != null) {
                    for (JsonNode t : own) {
                        applies |= type.equals(t.asText());
                    }
                }
                if (applies) {
                    keys.add(e.getKey());
                }
            }
        }
        return keys;
    }

    private static String base(String listed) {
        return listed.contains(".") ? listed.substring(0, listed.indexOf('.')) : listed;
    }

    @Test
    void everyFormatKeyOfAPanelTypeIsCarriedOrListedOrLookOnly() throws IOException {
        for (String type : PanelWords.CARRIED.keySet()) {
            Set<String> keys = keysOf(type);
            assertThat(keys).as("the analytic-format keys of " + type).isNotEmpty();
            Set<String> known = new HashSet<>(PanelWords.CARRIED.get(type));
            PanelWords.UNCARRIED.getOrDefault(type, Set.of()).stream().filter(k -> !k.startsWith("well:")).map(PanelWordsKeysTest::base).forEach(known::add);
            known.addAll(PanelWords.LOOK_ONLY);
            assertThat(keys).as("a key of the " + type + " format that PanelWords neither carries (CARRIED) nor lists (UNCARRIED) nor names as a look").isSubsetOf(known);
        }
    }

    @Test
    void theListIsSpecificAndHasNoStaleKey() throws IOException {
        for (Map.Entry<String, Set<String>> e : PanelWords.UNCARRIED.entrySet()) {
            Set<String> keys = keysOf(e.getKey());
            for (String k : e.getValue()) {
                if (!k.startsWith("well:")) {
                    assertThat(keys).as(k + " listed for " + e.getKey() + " is a key of its analytic-format").contains(base(k));
                }
            }
        }
        assertThat(PanelWords.CARRIED.keySet()).as("every panel type is guarded").containsAll(SutraViews.PANEL_KINDS);
    }
}
