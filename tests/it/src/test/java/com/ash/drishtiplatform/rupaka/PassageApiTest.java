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

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.ash.drishtiplatform.framework.server.security.TokenVerifier;
import java.util.List;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;

/**
 * The passage route on the hosted module: the module's own jar and its lib (rachana-brief, the strict pipeline) from the .dmod, the framework's server jar
 * beside them. The controller, the service and the strict reader all load here, which they did not when the module was packed without its lib jar (the host
 * refused to start it).
 */
@Tag("kernel")
@SpringBootTest(properties = {"drishti.sources.plugins.demo.settings.ticking=false", "drishti.security.enabled=true",
        "drishti.security.secret=test-secret-that-is-at-least-32-bytes-long", "drishti.packs.enabled=finance",
        "drishti.identity.database-url=jdbc:sqlite:${drishti.test.dir}/passage-api-${random.uuid}/identity.db", "drishti.packs.overlay=${drishti.test.dir}/passage-api-overlay/added.yaml",
        "drishti.items.dir=${drishti.test.dir}/passage-api-folder", "drishti.tables.root=${drishti.test.dir}/passage-api-folder/tables"})
@AutoConfigureMockMvc
class PassageApiTest {

    @Autowired MockMvc mvc;
    @Autowired TokenVerifier tokens;

    private String admin() {
        return "Bearer " + tokens.mint("drishti-dev-admin", List.of("admin"), 300);
    }

    private org.springframework.test.web.servlet.ResultActions passage(String who, String body) throws Exception {
        return mvc.perform(post("/api/v1/bi/studio/passage").header("Authorization", who).contentType(MediaType.APPLICATION_JSON).content(body));
    }

    @Test
    void anEmptyPassageSaysHowToStartAndAReadGoesThroughTheStrictReader() throws Exception {
        passage(admin(), "{\"op\":\"read\",\"passage\":\"  \",\"models\":[]}").andExpect(status().isOk()).andExpect(jsonPath("$.state").value("none"));
        passage(admin(), "{\"op\":\"read\",\"passage\":\"- bar: Notional by nonesuch\",\"models\":[]}").andExpect(status().isOk()).andExpect(jsonPath("$.state").exists());
    }

    @Test
    void aCallerWithoutTheBiPowerIsRefused() throws Exception {
        passage("Bearer " + tokens.mint("nobi", List.of("plain"), 300), "{\"op\":\"read\",\"passage\":\"- bar: x\",\"models\":[]}").andExpect(status().is(org.hamcrest.Matchers.greaterThanOrEqualTo(400)));
    }
}
