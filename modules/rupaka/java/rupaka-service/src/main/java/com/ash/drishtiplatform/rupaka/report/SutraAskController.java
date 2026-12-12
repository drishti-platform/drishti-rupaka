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

import com.ash.drishtiplatform.api.kernel.security.Principal;
import com.fasterxml.jackson.databind.JsonNode;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestAttribute;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * {@code POST /api/v1/bi/sutra/ask}: the answers of a Sutra's panels as the caller ({@link SutraAsk}). Body {@code {sutra, panels?, controls?, date?}}.
 * It only reads, so a personal API token may call it (the module's {@code token-scopes.yaml}).
 */
@RestController
@RequestMapping("/api/v1/bi/sutra")
public class SutraAskController {

    private final SutraAsk asker;

    public SutraAskController(SutraAsk asker) {
        this.asker = asker;
    }

    @PostMapping("/ask")
    public Map<String, Object> ask(@RequestBody JsonNode body, @RequestAttribute(Principal.ATTRIBUTE) Principal p) {
        Set<String> only = new HashSet<>();
        body.path("panels").forEach(n -> only.add(n.asText()));
        return asker.ask(p, body.path("sutra").asText(""), only, controls(body), body.hasNonNull("date") ? body.get("date").asText() : null);
    }

    /** {@code POST /api/v1/bi/sutra/values}: body {@code {sutra, control, controls?, date?, limit?}}: the values the control lists for the caller ({@link SutraAsk#values}). */
    @PostMapping("/values")
    public Map<String, Object> values(@RequestBody JsonNode body, @RequestAttribute(Principal.ATTRIBUTE) Principal p) {
        return asker.values(p, body.path("sutra").asText(""), body.path("control").asText(""), controls(body), body.hasNonNull("date") ? body.get("date").asText() : null,
                Math.max(1, Math.min(body.path("limit").asInt(1000), 5000)));
    }

    private static Map<String, List<Object>> controls(JsonNode body) {
        Map<String, List<Object>> controls = new LinkedHashMap<>();
        body.path("controls").fields().forEachRemaining(e -> {
            List<Object> values = new java.util.ArrayList<>();
            e.getValue().forEach(v -> values.add(v.isNumber() ? (Object) v.numberValue() : v.asText()));
            controls.put(e.getKey(), values);
        });
        return controls;
    }
}
