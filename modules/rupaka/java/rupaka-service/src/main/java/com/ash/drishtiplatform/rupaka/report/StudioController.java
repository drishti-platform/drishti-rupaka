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
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestAttribute;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * The server half of the canvas's StudioHost (port 1): {@code POST /api/v1/bi/studio/check} (the server's compiler on the posted text), {@code /preview} (the posted draft text,
 * never stored, answered as the published path answers: {@link SutraAsk#preview}) and {@code /open} (an item's body for the canvas: a Sutra as it is, an old report converted,
 * {@link StudioOpen}). Saving is the item API's ({@code PUT /items/{id}} with the item's etag as {@code baseEtag}; a new item for a converted report): bytes in are bytes out.
 */
@RestController
@RequestMapping("/api/v1/bi/studio")
public class StudioController {

    private final SutraAsk asker;

    public StudioController(SutraAsk asker) {
        this.asker = asker;
    }

    /** Body {@code {sutra}}: {@code {problems: [{code, severity, message, range}]}}. */
    @PostMapping("/check")
    public Map<String, Object> check(@RequestBody JsonNode body, @RequestAttribute(Principal.ATTRIBUTE) Principal p) {
        return asker.check(body.path("sutra").asText(""));
    }

    /** Body {@code {sutra, controls?, date?}}: {@code {viewModel, marks}} as the caller. */
    @PostMapping("/preview")
    public Map<String, Object> preview(@RequestBody JsonNode body, @RequestAttribute(Principal.ATTRIBUTE) Principal p) {
        Map<String, List<Object>> controls = new LinkedHashMap<>();
        body.path("controls").fields().forEachRemaining(e -> {
            List<Object> values = new java.util.ArrayList<>();
            e.getValue().forEach(v -> values.add(v.isNumber() ? (Object) v.numberValue() : v.asText()));
            controls.put(e.getKey(), values);
        });
        return asker.preview(p, body.path("sutra").asText(""), controls, body.hasNonNull("date") ? body.get("date").asText() : null);
    }

    /** Body {@code {body}} (an item's body): {@code {text, migrated, notes}}. */
    @PostMapping("/open")
    public Map<String, Object> open(@RequestBody JsonNode body, @RequestAttribute(Principal.ATTRIBUTE) Principal p) {
        return StudioOpen.open(body.path("body").asText(""));
    }
}
