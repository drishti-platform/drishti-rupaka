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
import static org.mockito.ArgumentMatchers.eq;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.ash.drishtiplatform.api.error.DrishtiException;
import com.ash.drishtiplatform.api.error.ErrorCode;
import com.ash.drishtiplatform.api.kernel.security.Principal;
import com.ash.drishtiplatform.framework.server.items.ItemService;
import com.ash.drishtiplatform.rachana.brief.Canon;
import com.ash.drishtiplatform.rachana.brief.offer.Offer;
import com.ash.drishtiplatform.rupaka.RupakaPermissions;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

/** The passage route over HTTP (the controller in a standalone MockMvc): the person's permission, the Offer as that person, the strict read, the stale text refused in words. */
@Tag("kernel")
class PassageRouteTest {

    ItemService bi = Mockito.mock(ItemService.class);
    Principal rita = Mockito.mock(Principal.class);
    Principal ann = Mockito.mock(Principal.class);
    Principal nobody = Mockito.mock(Principal.class);
    MockMvc mvc;

    @BeforeEach
    void setUp() {
        Mockito.doThrow(new DrishtiException(ErrorCode.BI_INVALID, "needs rupaka:passage")).when(bi).requirePower(eq(nobody), eq(RupakaPermissions.PASSAGE));
        OfferSource.Models models = new OfferSource.Models() {
            @Override
            public List<Map<String, Object>> list(Principal p) {
                return List.of(Map.of("kind", "model", "name", "acc-trades", "version", "1.0.0"));
            }

            @Override
            public Map<String, Object> describe(Principal p, String ref) {
                return OfferSourceTest.describe(p == rita);
            }
        };
        PassageService service = new PassageService(bi, new OfferSource(models, p -> List.of()), new StrictPipelineEngine());
        mvc = MockMvcBuilders.standaloneSetup(new PassageController(service)).build();
    }

    org.springframework.test.web.servlet.ResultActions call(Principal who, String body) throws Exception {
        return mvc.perform(post("/api/v1/bi/studio/passage").requestAttr(Principal.ATTRIBUTE, who).contentType(MediaType.APPLICATION_JSON).content(body));
    }

    static String json(String op, String passage) {
        return "{\"op\":\"" + op + "\",\"passage\":" + quote(passage) + ",\"models\":[\"acc-trades\"]}";
    }

    static String quote(String s) {
        return "\"" + s.replace("\\", "\\\\").replace("\"", "\\\"").replace("\n", "\\n") + "\"";
    }

    static final String FRONT = "---\nmodel: acc-trades\n---\n";

    @Test
    void readAnswersThePlanAndTheReportButAppliesNothingAndNeverCachesIt() throws Exception {
        call(rita, json("read", FRONT + "# Desks\n- bar: Notional by desk\n- table: Notional by Trading book")).andExpect(status().isOk()).andExpect(header().string("Cache-Control", "no-store"))
                .andExpect(jsonPath("$.state").value("ready")).andExpect(jsonPath("$.plan.entries").isNotEmpty()).andExpect(jsonPath("$.questions.length()").value(0))
                .andExpect(jsonPath("$.ops").doesNotExist()).andExpect(jsonPath("$.text").doesNotExist()).andExpect(jsonPath("$.textDigest").value(Canon.sha256("")));
    }

    @Test
    void aNameTheOfferDoesNotHaveIsAQuestionNeverAGuess() throws Exception {
        call(rita, json("read", "- bar: Notional by nonesuch")).andExpect(status().isOk()).andExpect(jsonPath("$.state").value("questions"))
                .andExpect(jsonPath("$.questions.length()").value(1)).andExpect(jsonPath("$.findings[0].code").value("RMK-805"));
    }

    @Test
    void whatThePersonMayNotSeeCannotBeNamed() throws Exception {
        String passage = FRONT + "- bar: MTM by desk";
        call(rita, json("read", passage)).andExpect(jsonPath("$.state").value("ready"));
        call(ann, json("read", passage)).andExpect(jsonPath("$.state").value("questions")).andExpect(jsonPath("$.questions[0].subject").exists());
    }

    @Test
    void aTextThatChangedSinceItWasReadIsRefusedInWords() throws Exception {
        String stale = "{\"op\":\"compose\",\"passage\":\"- bar: Notional by desk\",\"text\":\"model: acc-trades\",\"textDigest\":\"" + Canon.sha256("model: other") + "\",\"models\":[\"acc-trades\"]}";
        call(rita, stale).andExpect(jsonPath("$.state").value("refused")).andExpect(jsonPath("$.code").value("RMK-808"))
                .andExpect(jsonPath("$.message").value(org.hamcrest.Matchers.containsString("changed since the passage was read")));
    }

    @Test
    void anEmptyPassageSaysHowToStartAndAnUnknownOpIsRefusedInWords() throws Exception {
        call(rita, json("read", "  ")).andExpect(jsonPath("$.state").value("none")).andExpect(jsonPath("$.words").value(org.hamcrest.Matchers.containsString("one line per panel")));
        call(rita, json("plan", "- bar: x")).andExpect(jsonPath("$.state").value("refused")).andExpect(jsonPath("$.words").value(org.hamcrest.Matchers.containsString("read, compose, answer and describe")));
    }

    @Test
    void composeOfAnEmptyDocumentAnswersTheWholeTextWrittenWithTheNamesTheModelGaveAndDescribeSaysItIsNotHereYet() throws Exception {
        String digest = ",\"textDigest\":\"" + Canon.sha256("") + "\"";
        call(rita, json("compose", FRONT + "- bar: Notional by desk").replace(",\"models\"", digest + ",\"models\"")).andExpect(jsonPath("$.state").value("ready"))
                .andExpect(jsonPath("$.text").value(org.hamcrest.Matchers.allOf(org.hamcrest.Matchers.containsString("wells:"), org.hamcrest.Matchers.containsString("trades.desk"))))
                .andExpect(jsonPath("$.ops").doesNotExist());
        call(rita, "{\"op\":\"describe\",\"panel\":\"p\"" + digest + "}").andExpect(jsonPath("$.state").value("none"));
    }

    @Test
    void composeAsTwoPeopleWritesOnlyWhatEachMayName() throws Exception {
        String digest = ",\"textDigest\":\"" + Canon.sha256("") + "\"";
        String body = json("compose", FRONT + "- bar: MTM by desk").replace(",\"models\"", digest + ",\"models\"");
        call(rita, body).andExpect(jsonPath("$.text").value(org.hamcrest.Matchers.containsString("MTM")));
        call(ann, body).andExpect(jsonPath("$.text").value(org.hamcrest.Matchers.not(org.hamcrest.Matchers.containsString("MTM"))));
    }

    @Test
    void composeWithoutADigestOfTheTextIsRefusedAndAnOfferInTheRequestIsIgnored() throws Exception {
        call(rita, json("compose", "- bar: Notional by desk")).andExpect(jsonPath("$.state").value("refused")).andExpect(jsonPath("$.words").value(org.hamcrest.Matchers.containsString("textDigest")));
        String sneaky = "{\"op\":\"read\",\"passage\":\"- bar: MTM by desk\",\"models\":[\"acc-trades\"],\"offer\":{\"offer\":2,\"models\":[]},\"plan\":{}}";
        call(ann, sneaky).andExpect(jsonPath("$.state").value("questions"));
    }

    @Test
    void withoutThePassagePermissionTheRouteRefusesAndNothingIsRead() throws Exception {
        org.assertj.core.api.Assertions.assertThatThrownBy(() -> call(nobody, json("read", "- bar: Notional by desk"))).as("the platform's handler answers it 403; here it is the refusal itself")
                .hasRootCauseInstanceOf(DrishtiException.class).hasRootCauseMessage("DRS-9003 needs rupaka:passage");
    }

    @Test
    void theFrontMatterModelsJoinTheModelsThePaneSent() {
        assertThat(PassageService.frontModels("---\nmodel: a@1\nmodels: b, \"c\"\ntitle: x\n---\n- bar: x")).containsExactly("a@1", "b", "c");
        assertThat(PassageService.frontModels("- bar: model: nope")).isEmpty();
    }

    @Test
    void theOfferOfTwoPeopleDiffers() {
        Offer a = new OfferSource(new OfferSource.Models() {
            public List<Map<String, Object>> list(Principal p) { return List.of(); }
            public Map<String, Object> describe(Principal p, String r) { return OfferSourceTest.describe(true); }
        }, null).of(rita, List.of("acc-trades"));
        Offer b = new OfferSource(new OfferSource.Models() {
            public List<Map<String, Object>> list(Principal p) { return List.of(); }
            public Map<String, Object> describe(Principal p, String r) { return OfferSourceTest.describe(false); }
        }, null).of(ann, List.of("acc-trades"));
        assertThat(a.digest()).isNotEqualTo(b.digest());
    }
}
