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

import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/** A13 R: what the Studio's catalogue is sent ({@code GET /studio/libraries}): the files it needs, as the person's offer, once per library, with an ETag of the offer. */
class StudioLibrariesTest {

    private final OfferFixture.Fake access = new OfferFixture.Fake();

    @BeforeEach
    void resolve() {
        OfferFixture.resolve();
    }

    @AfterEach
    void back() {
        OfferFixture.unresolve();
    }

    @SuppressWarnings("unchecked")
    private static List<Map<String, Object>> libraries(Map<String, Object> body) {
        return (List<Map<String, Object>>) body.get("libraries");
    }

    @SuppressWarnings("unchecked")
    private static Map<String, String> files(Map<String, Object> library) {
        return (Map<String, String>) library.get("files");
    }

    @Test
    void filesHoldTheManifestEveryFragmentAndOnlyBaseGoldens() {
        StudioLibraries libs = new StudioLibraries(OfferFixture.offer(access));
        Map<String, Object> core = libraries(libs.of(OfferFixture.ANA)).stream().filter(l -> "core".equals(l.get("name"))).findFirst().orElseThrow();
        Map<String, String> files = files(core);
        assertThat(files).containsKey("core.rachana-lib.yaml");
        assertThat(files.keySet().stream().filter(k -> k.startsWith("fragments/")).count()).isGreaterThan(40);
        assertThat(files.keySet()).allMatch(k -> k.equals("core.rachana-lib.yaml") || k.startsWith("fragments/") && k.endsWith(".fragment.yaml") || k.startsWith("goldens/") && k.endsWith(".viewmodel.json"));
        assertThat(files.keySet()).noneMatch(k -> k.contains("-full.") || k.startsWith("examples/") || k.contains("README") || k.contains("LICENSE") || k.contains("PROPOSALS"));
        assertThat(files.keySet().stream().filter(k -> k.startsWith("goldens/")).count()).isGreaterThan(40);
    }

    @Test
    void twoPeopleWithDifferentOffersGetDifferentListsAndTags() {
        StudioLibraries libs = new StudioLibraries(OfferFixture.offer(access));
        List<String> ana = libraries(libs.of(OfferFixture.ANA)).stream().map(l -> (String) l.get("name")).toList();
        List<String> bob = libraries(libs.of(OfferFixture.BOB)).stream().map(l -> (String) l.get("name")).toList();
        assertThat(ana).containsExactly("ai", "core", "finance", "market-risk", "ops");
        assertThat(bob).containsExactly("ai", "core", "ops");
        assertThat(libs.etag(OfferFixture.ANA)).isNotEqualTo(libs.etag(OfferFixture.BOB));
        assertThat(libs.etag(OfferFixture.ANA)).isEqualTo(libs.etag(OfferFixture.ANA));
    }

    @Test
    void aLibraryIsKeptOnceWhoeverAsked() {
        StudioLibraries libs = new StudioLibraries(OfferFixture.offer(access));
        Object forAna = files(libraries(libs.of(OfferFixture.ANA)).stream().filter(l -> "core".equals(l.get("name"))).findFirst().orElseThrow());
        Object forBob = files(libraries(libs.of(OfferFixture.BOB)).stream().filter(l -> "core".equals(l.get("name"))).findFirst().orElseThrow());
        assertThat(forBob).isSameAs(forAna);
    }

    @Test
    void problemsPassThrough() {
        assertThat(new StudioLibraries(OfferFixture.offer(access, "finance", "nope")).of(OfferFixture.ANA)).containsEntry("problems", List.of("nope"));
        assertThat(new StudioLibraries(OfferFixture.offer(access)).of(OfferFixture.ANA)).containsEntry("problems", List.of());
    }
}
