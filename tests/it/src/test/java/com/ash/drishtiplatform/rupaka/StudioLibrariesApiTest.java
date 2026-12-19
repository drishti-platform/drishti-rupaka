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
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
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
 * The Studio's fragment catalogue on the hosted module: {@code GET /api/v1/bi/studio/libraries} answers the libraries the author is offered with an ETag (a repeated ETag is a 304), and a draft that
 * uses a library of the framework has no problem at {@code POST /studio/check}. The per-role module grant pair (a person without Banking sees no banking library) is covered by the unit matrix
 * ({@code StudioLibrariesTest}, {@code StudioLibraryCheckTest}): this IT stack has no second role with a module grant to test it with.
 */
@Tag("kernel")
@SpringBootTest(properties = {"drishti.sources.plugins.demo.settings.ticking=false", "drishti.security.enabled=true",
        "drishti.security.secret=test-secret-that-is-at-least-32-bytes-long", "drishti.packs.enabled=finance",
        "drishti.identity.database-url=jdbc:sqlite:${drishti.test.dir}/studio-libraries-api-${random.uuid}/identity.db", "drishti.packs.overlay=${drishti.test.dir}/studio-libraries-api-overlay/added.yaml",
        "drishti.items.dir=${drishti.test.dir}/studio-libraries-api-folder", "drishti.tables.root=${drishti.test.dir}/studio-libraries-api-folder/tables"})
@AutoConfigureMockMvc
class StudioLibrariesApiTest {

    @Autowired MockMvc mvc;
    @Autowired TokenVerifier tokens;

    private String admin() {
        return "Bearer " + tokens.mint("drishti-dev-admin", List.of("admin"), 300);
    }

    @Test
    void anAuthorIsOfferedTheFrameworkLibrariesAndARepeatedETagIs304() throws Exception {
        var first = mvc.perform(get("/api/v1/bi/studio/libraries").header("Authorization", admin())).andExpect(status().isOk())
                .andExpect(jsonPath("$.libraries[?(@.name=='core')]").exists()).andExpect(jsonPath("$.libraries[?(@.name=='ai')]").exists())
                .andExpect(jsonPath("$.libraries[?(@.name=='ops')]").exists()).andReturn();
        String etag = first.getResponse().getHeader("ETag");
        assertThat(etag).isNotBlank();
        mvc.perform(get("/api/v1/bi/studio/libraries").header("Authorization", admin()).header("If-None-Match", etag)).andExpect(status().isNotModified());
    }

    @Test
    void aDraftThatUsesACoreFragmentChecksWithNoProblem() throws Exception {
        String sutra = "rachana: 1.8\nsutra: catalogue-draft\nversion: 1\nlibraries: [core@1]\ndata:\n  orders: { rows: [ { ORDER_ID: A1, AMT_USD: 120 } ] }\npanels:\n  - use: core/data-table@1\n    with:\n"
                + "      rows: $.orders\n      columns: [ { label: Order, bind: \"@.ORDER_ID\" } ]\n";
        mvc.perform(post("/api/v1/bi/studio/check").header("Authorization", admin()).contentType(MediaType.APPLICATION_JSON)
                .content(new com.fasterxml.jackson.databind.ObjectMapper().writeValueAsString(java.util.Map.of("sutra", sutra)))).andExpect(status().isOk()).andExpect(jsonPath("$.problems").isEmpty());
    }
}
