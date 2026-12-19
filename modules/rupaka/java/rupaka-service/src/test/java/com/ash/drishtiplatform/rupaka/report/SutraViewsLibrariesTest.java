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

import com.ash.drishtiplatform.rachana.Rachana;
import com.ash.drishtiplatform.rachana.SutraException;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

/**
 * The host visuals are compiled with the libraries the framework resolves NOW: a library resolved after the first host visual was drawn is read by the next one
 * (the host compiler of {@link SutraViews} follows {@link SutraAsk#compiler}, never the set of the moment its class was loaded).
 */
class SutraViewsLibrariesTest {

    @AfterEach
    void back() {
        OfferFixture.unresolve();
    }

    private static boolean compiles(Rachana r, String text) {
        try {
            r.parser().parse(text, "draft.sutra.yaml", "host");
            return true;
        } catch (SutraException e) {
            return false;
        }
    }

    @Test
    void aLibraryResolvedAfterTheFirstHostVisualIsSeenByTheNext() {
        var offer = OfferFixture.offer(new OfferFixture.Fake());
        SutraAsk asker = new SutraAsk(null, null, null, BiReportProperties.defaults(), offer);
        try {
            OfferFixture.resolve();
            Map<String, byte[]> files = offer.bundle("market-risk").orElseThrow().files();
            String path = files.keySet().stream().filter(k -> k.startsWith("examples/") && k.endsWith(".sutra.yaml") && !k.endsWith("-full.sutra.yaml")).sorted().findFirst().orElseThrow();
            String usesMarketRisk = new String(files.get(path), StandardCharsets.UTF_8);

            OfferFixture.unresolve();                                   // the framework's bundled libraries only: market-risk is not resolved
            Report.Visual image = new Report.Visual("logo", "image", "Logo", null, Map.of(), List.of(), null, null, null, null, Map.of(), null, "/static/img/x.png", "The logo", true,
                    null, null, null, null, null);
            assertThat(SutraViews.hostView(image)).isNotNull();         // the first host visual: the host compiler is made over the set of now
            assertThat(compiles(SutraViews.hostRachana(), usesMarketRisk)).as("market-risk is not resolved yet").isFalse();

            OfferFixture.resolve();                                     // a module that names market-risk is installed: the framework re-resolves
            assertThat(SutraViews.hostView(image)).isNotNull();
            assertThat(compiles(SutraViews.hostRachana(), usesMarketRisk)).as("the re-resolved market-risk is read").isTrue();
        } finally {
            asker.close();
        }
    }
}
