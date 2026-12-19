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
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.ash.drishtiplatform.api.error.DrishtiException;
import com.ash.drishtiplatform.framework.server.api.LibraryOffer;
import com.ash.drishtiplatform.rachana.Rachana;
import com.ash.drishtiplatform.rachana.RachanaOptions;
import com.ash.drishtiplatform.rachana.SutraException;
import com.ash.drishtiplatform.rachana.analytic.AnalyticProfile;
import com.ash.drishtiplatform.rachana.model.HostKind;
import com.ash.drishtiplatform.rachana.profile.Profile;
import com.ash.drishtiplatform.rupaka.report.migrate.Migration;
import com.ash.drishtiplatform.rupaka.report.migrate.ReportMigrator;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.dataformat.yaml.YAMLFactory;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.stream.Stream;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/**
 * A13 R: the gate on a draft (a library the person is not offered is one {@code RCH-2110} at the {@code libraries:} line, in {@code check} and {@code preview} only), and D2a: the one compiler of the host,
 * now at the host level with the libraries, gives the same problems and the same compiled Sutra as the old level-1.7 compiler without libraries for every Sutra the host served before. The old builder lives only here.
 */
class StudioLibraryCheckTest {

    private final OfferFixture.Fake access = new OfferFixture.Fake();

    @BeforeEach
    void resolve() {
        OfferFixture.resolve();
    }

    @AfterEach
    void back() {
        OfferFixture.unresolve();
    }

    private LibraryOffer offer() {
        return OfferFixture.offer(access);
    }

    /** The first example of a library that is not a {@code -full} one: a whole Sutra that uses its fragment. */
    private String example(String library) {
        Map<String, byte[]> files = offer().bundle(library).orElseThrow().files();
        String path = files.keySet().stream().filter(k -> k.startsWith("examples/") && k.endsWith(".sutra.yaml") && !k.endsWith("-full.sutra.yaml")).sorted().findFirst().orElseThrow();
        return new String(files.get(path), StandardCharsets.UTF_8);
    }

    @SuppressWarnings("unchecked")
    private static List<Map<String, Object>> problems(Map<String, Object> checked) {
        return (List<Map<String, Object>>) checked.get("problems");
    }

    @Test
    void aCoreUseHasNoProblem() {
        SutraAsk asker = new SutraAsk(null, null, null, BiReportProperties.defaults(), offer());
        assertThat(problems(asker.check(OfferFixture.BOB, example("core")))).isEmpty();
        assertThat(problems(asker.check(OfferFixture.ANA, example("core")))).isEmpty();
    }

    @Test
    void aLibraryThePersonIsNotOfferedIsOneRch2110AtTheLibrariesLine() {
        SutraAsk asker = new SutraAsk(null, null, null, BiReportProperties.defaults(), offer());
        String text = example("market-risk");
        List<Map<String, Object>> bob = problems(asker.check(OfferFixture.BOB, text));
        assertThat(bob).hasSize(1);
        assertThat(bob.get(0)).containsEntry("code", "RCH-2110").containsEntry("severity", "error");
        assertThat((String) bob.get(0).get("message")).contains("market-risk").contains("not offered to you");
        String[] lines = text.split("\\R", -1);
        int expected = 1;
        for (int i = 0; i < lines.length; i++) {
            if (lines[i].startsWith("libraries:")) {
                expected = i + 1;
                break;
            }
        }
        assertThat(bob.get(0).get("range")).isEqualTo(Map.of("start", Map.of("line", expected, "column", 1)));
        assertThat(problems(asker.check(OfferFixture.ANA, text))).isEmpty();
    }

    @Test
    void previewRefusesTheDraftAsItRefusesACompileFailure() {
        SutraAsk asker = new SutraAsk(null, null, null, BiReportProperties.defaults(), offer());
        assertThatThrownBy(() -> asker.preview(OfferFixture.BOB, example("market-risk"), Map.of(), null)).isInstanceOf(DrishtiException.class).hasMessageContaining("RCH-2110");
    }

    @Test
    void aReaderIsNeverCheckedAgainstTheOfferWhenAReportIsOnlyRead() {
        SutraAsk asker = new SutraAsk(null, null, null, BiReportProperties.defaults(), offer());
        assertThat(asker.panelIds(example("market-risk"))).isNotNull();       // ask, values, panelIds: no gate (Q2: a saved report opens whatever the reader's offer)
    }

    // ---- D2a: the byte check against the old compiler (level 1.7, no libraries), kept only here

    @SuppressWarnings("unchecked")
    private static Rachana old() {
        Profile.Builder host = Profile.named("rupaka");
        try (InputStream in = StudioLibraryCheckTest.class.getClassLoader().getResourceAsStream("META-INF/drishti/host-kinds.yaml")) {
            Map<String, Object> doc = new ObjectMapper(new YAMLFactory()).readValue(in, Map.class);
            for (Object k : (List<Object>) doc.get("kinds")) {
                host.hostKind(HostKind.of((Map<String, Object>) k));
            }
        } catch (java.io.IOException e) {
            throw new IllegalStateException(e);
        }
        return Rachana.at(ReportMigrator.LEVEL, RachanaOptions.DEFAULTS, Profile.core(), AnalyticProfile.profile(), host.build());
    }

    private static String compiled(Rachana r, String text) {
        try {
            return new ObjectMapper().writeValueAsString(r.parser().parse(text, "sutra.yaml", "host"));
        } catch (SutraException e) {
            return "problems:" + e.problems().stream().map(p -> p.code() + " " + p.message()).toList();
        } catch (com.fasterxml.jackson.core.JsonProcessingException e) {
            throw new IllegalStateException(e);
        }
    }

    private static final String CANVAS = "rachana: 1.7\nsutra: draft\nversion: 1\nmodel: trades\ninteract: filter\npages:\n  - id: one\n    panels:\n"
            + "      - { id: bar, kind: chart, type: bar, title: By desk, wells: { axis: [trade.DESK], values: [MTM] } }\n"
            + "      - id: tab\n        kind: table\n        wells:\n          columns: [trade.DESK, Trades]\n"
            + "  - id: two\n    panels:\n      - { id: other, kind: chart, type: line, wells: { axis: [trade.TRADE_DATE], values: [MTM] } }\n";

    @Test
    void theHostCompilerGivesTheSameProblemsAndTheSameSutraAsTheOldOneForEverySutraItServedBefore() throws Exception {
        new SutraAsk(null, null, null, BiReportProperties.defaults(), offer());       // wires the offer: the compiler reads the framework's library set
        List<String> corpus = new ArrayList<>(List.of(CANVAS, CANVAS.replace("kind: table", "kind: nonesuch")));
        try (Stream<Path> fixtures = Files.list(Path.of("src/test/resources/rupaka/fold-fixtures"))) {
            for (Path f : fixtures.filter(p -> p.toString().endsWith(".report.yaml")).sorted().toList()) {
                Migration m = ReportMigrator.migrate(Files.readString(f, StandardCharsets.UTF_8));
                if (m.ok()) {
                    corpus.add(m.yaml());
                }
            }
        }
        assertThat(corpus.size()).isGreaterThan(3);
        Rachana was = old();
        for (String text : corpus) {
            assertThat(compiled(SutraAsk.compiler(), text)).isEqualTo(compiled(was, text));
        }
    }
}
