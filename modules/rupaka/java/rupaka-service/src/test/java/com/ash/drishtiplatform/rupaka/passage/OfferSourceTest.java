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
package com.ash.drishtiplatform.rupaka.passage;

import static org.assertj.core.api.Assertions.assertThat;

import com.ash.drishtiplatform.api.kernel.security.Principal;
import com.ash.drishtiplatform.rachana.brief.offer.Offer;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;

/** The Offer of one person from the model layer's describe: names, types and marks, never a value; what the person may not see is not in it. */
@Tag("kernel")
class OfferSourceTest {

    static Map<String, Object> field(String full, String type, boolean masked) {
        return new java.util.LinkedHashMap<>(Map.of("field", full, "type", type, "masked", masked));
    }

    /** A model as its describe answers it; {@code seesMtm} false: the reader's role masks MTM and the server hides the cpty column for them. */
    static Map<String, Object> describe(boolean seesMtm) {
        List<Object> fields = new ArrayList<>(List.of(field("trades.desk", "string", false), field("trades.trade_date", "date", false), field("trades.notional", "decimal", false)));
        Map<String, Object> hidden = field("trades.secret", "string", false);
        hidden.put("hidden", true);
        fields.add(hidden);
        Map<String, Object> shown = field("trades.book", "string", false);
        shown.put("display", "Trading book");
        shown.put("folder", "Organisation");
        fields.add(shown);
        fields.add(field("trades.cpty", "string", !seesMtm));
        List<Object> measures = new ArrayList<>();
        measures.add(Map.of("name", "Notional", "additive", true, "masked", false, "format", "amount0", "description", "Sum of notional"));
        measures.add(Map.of("name", "MTM", "additive", true, "masked", !seesMtm));
        measures.add(Map.of("name", "Internal", "additive", false, "masked", false, "hidden", true));
        return Map.of("name", "acc-trades", "version", "1.0.0", "description", "Trades", "datasets", List.of(Map.of("alias", "trades", "fields", fields)), "measures", measures,
                "perspectives", List.of(Map.of("name", "Overview", "title", "Overview")));
    }

    static OfferSource source(Map<String, Map<String, Object>> byRole, Principal who, String role) {
        return new OfferSource(new OfferSource.Models() {
            @Override
            public List<Map<String, Object>> list(Principal p) {
                return List.of(Map.of("kind", "model", "name", "acc-trades", "version", "1.0.0"), Map.of("kind", "dataset", "name", "ignored"));
            }

            @Override
            public Map<String, Object> describe(Principal p, String ref) {
                if (!ref.startsWith("acc-trades")) {
                    throw new IllegalStateException("no such model " + ref);
                }
                return byRole.get(role);
            }
        }, p -> List.of(Map.of("name", "Dark"), Map.of("name", "Dark"), Map.of("name", "Light")));
    }

    @Test
    void hiddenAndMaskedFieldsAndMeasuresAreNotOfferedSoTheyCannotBeNamed() {
        Principal p = Mockito.mock(Principal.class);
        Offer rita = source(Map.of("rita", describe(true)), p, "rita").of(p, List.of("acc-trades"));
        Offer ann = source(Map.of("ann", describe(false)), p, "ann").of(p, List.of("acc-trades"));
        Offer.ModelOffer r = rita.models().get(0), a = ann.models().get(0);
        assertThat(r.id()).isEqualTo("acc-trades@1");
        assertThat(r.fields().stream().map(Offer.OfferField::name)).containsExactly("desk", "trade_date", "notional", "Trading book", "cpty");
        assertThat(r.measures().stream().map(Offer.OfferMeasure::name)).as("a hidden measure is never offered").containsExactly("Notional", "MTM");
        assertThat(a.fields().stream().map(Offer.OfferField::name)).as("a masked column is absent for ann").doesNotContain("cpty");
        assertThat(a.measures().stream().map(Offer.OfferMeasure::name)).as("a masked measure is absent for ann").containsExactly("Notional");
        assertThat(rita.digest()).isNotEqualTo(ann.digest());
        assertThat(rita.ids()).as("what ann may name, rita may name").containsAll(ann.ids());
    }

    @Test
    void typesFoldersDescriptionsDisplayNamesPerspectivesAndThemesAreOffered() {
        Principal p = Mockito.mock(Principal.class);
        Offer o = source(Map.of("rita", describe(true)), p, "rita").of(p, List.of("acc-trades@1"));
        Offer.ModelOffer m = o.models().get(0);
        assertThat(m.fields().stream().filter(f -> f.name().equals("trade_date")).findFirst().orElseThrow().type()).isEqualTo("date");
        assertThat(m.fields().stream().filter(f -> f.name().equals("notional")).findFirst().orElseThrow().type()).isEqualTo("number");
        assertThat(m.fields().stream().filter(f -> f.name().equals("desk")).findFirst().orElseThrow().type()).isEqualTo("string");
        assertThat(m.fields().stream().filter(f -> f.name().equals("Trading book")).findFirst().orElseThrow().folder()).isEqualTo("Organisation");
        assertThat(m.fields().stream().filter(f -> f.name().equals("Trading book")).findFirst().orElseThrow().written()).as("a Sutra writes alias.column, not the display name").isEqualTo("trades.book");
        assertThat(m.measures().get(0).written()).isEqualTo("Notional");
        assertThat(m.measures().get(0).additive()).isTrue();
        assertThat(m.measures().get(0).format()).isEqualTo("amount0");
        assertThat(m.perspectives()).extracting(Offer.Perspective::name).containsExactly("Overview");
        assertThat(o.themes()).as("themes by name, once").extracting(Offer.ThemeOffer::name).containsExactly("Dark", "Light");
        assertThat(o.fragments()).as("this host has no fragment libraries").isEmpty();
        assertThat(o.digest()).isNotNull();
    }

    @Test
    void theSameInputsGiveTheSameOfferBytesAndIdsAreStable() {
        Principal p = Mockito.mock(Principal.class);
        OfferSource s = source(Map.of("rita", describe(true)), p, "rita");
        assertThat(s.of(p, List.of("acc-trades")).toMap()).isEqualTo(s.of(p, List.of("acc-trades")).toMap());
        Offer one = s.of(p, List.of("acc-trades"));
        assertThat(one.models().get(0).fields().get(0).id()).as("an id is the kind letter and ten hex digits of the model-qualified field").matches("c:[0-9a-f]{10}");
    }

    @Test
    void noModelNamedOffersEveryModelThePersonMayReadAndAnUnreadableOneIsAbsent() {
        Principal p = Mockito.mock(Principal.class);
        OfferSource s = source(Map.of("rita", describe(true)), p, "rita");
        assertThat(s.of(p, List.of()).models()).extracting(Offer.ModelOffer::name).containsExactly("acc-trades");
        assertThat(s.of(p, List.of("nonesuch@1")).models()).as("naming a model the person cannot read leaves it out; the reader then asks").isEmpty();
    }

    @Test
    void versionMajorsAndTypesFollowTheClosedLists() {
        assertThat(OfferSource.major("2.3.1")).isEqualTo("2");
        assertThat(OfferSource.major(null)).isEqualTo("1");
        assertThat(OfferSource.major("v7")).isEqualTo("7");
        assertThat(OfferSource.type("TIMESTAMP")).isEqualTo("date");
        assertThat(OfferSource.type("boolean")).isEqualTo("boolean");
        assertThat(OfferSource.type("blob")).isEqualTo("unknown");
        assertThat(OfferSource.type(null)).isEqualTo("unknown");
    }
}
