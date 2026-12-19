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
import org.springframework.http.CacheControl;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestAttribute;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * The server half of the canvas's StudioHost (port 1): {@code GET /api/v1/bi/studio/libraries} (the fragment libraries offered to the caller), {@code POST /api/v1/bi/studio/check} (the server's compiler on the posted text), {@code /preview} (the posted draft text,
 * never stored, answered as the published path answers: {@link SutraAsk#preview}) {@code /suggest} (the best visual for dropped fields) and {@code /open} (an item's body for the canvas: a Sutra as it is, an old report converted,
 * {@link StudioOpen}). Saving is the item API's ({@code PUT /items/{id}} with the item's etag as {@code baseEtag}; a new item for a converted report): bytes in are bytes out.
 */
@RestController("rupakaStudioController")     // not the default name: the framework has a StudioController of its own, and a context that holds both (Banking's tests serve Rupaka beside the server) refuses two of one name
@RequestMapping("/api/v1/bi/studio")
public class StudioController {

    private final SutraAsk asker;
    private final StudioLibraries libraries;

    public StudioController(SutraAsk asker, StudioLibraries libraries) {
        this.asker = asker;
        this.libraries = libraries;
    }

    /** {@code {libraries: [{name, version, source, files}], problems}}: the fragment libraries offered to the caller (manifest, fragments, base goldens); {@code ETag} and {@code 304} on an unchanged offer. */
    @GetMapping("/libraries")
    public ResponseEntity<Map<String, Object>> libraries(@RequestHeader(value = "If-None-Match", required = false) String ifNoneMatch, @RequestAttribute(Principal.ATTRIBUTE) Principal p) {
        String tag = "\"" + libraries.etag(p) + "\"";
        if (tag.equals(ifNoneMatch)) {
            return ResponseEntity.status(304).eTag(tag).cacheControl(CacheControl.noCache().cachePrivate()).build();
        }
        return ResponseEntity.ok().eTag(tag).cacheControl(CacheControl.noCache().cachePrivate()).body(libraries.of(p));
    }

    /** Body {@code {sutra}}: {@code {problems: [{code, severity, message, range}]}}. */
    @PostMapping("/check")
    public Map<String, Object> check(@RequestBody JsonNode body, @RequestAttribute(Principal.ATTRIBUTE) Principal p) {
        return asker.check(p, body.path("sutra").asText(""));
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

    /** Body {@code {fields: [{name, measure?, date?}]}}: {@code {visual, wells}} the best visual for the dropped fields (the old designer's rule), {@code visual} null when none fits. */
    @PostMapping("/suggest")
    public Map<String, Object> suggest(@RequestBody JsonNode body, @RequestAttribute(Principal.ATTRIBUTE) Principal p) {
        List<FieldSuggest.Field> dropped = new java.util.ArrayList<>();
        body.path("fields").forEach(f -> dropped.add(new FieldSuggest.Field(f.path("name").asText(""), f.path("measure").asBoolean(false), f.path("date").asBoolean(false))));
        FieldSuggest.Suggestion s = FieldSuggest.suggest(dropped);
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("visual", s.type());
        if (s.type() != null) {
            out.put("panel", com.ash.drishtiplatform.rupaka.report.migrate.ReportMigrator.panelOf(s.type()));
        }
        out.put("wells", s.wells());
        return out;
    }

    /** {@code {visuals: [{id, label, panel: {kind, type?, horizontal?, mode?}, wells: [..]}]}}: the visuals of the picker, from the migrator's one table ({@link com.ash.drishtiplatform.rupaka.report.migrate.ReportMigrator#visuals}). */
    @GetMapping("/visuals")
    public Map<String, Object> visuals(@RequestAttribute(Principal.ATTRIBUTE) Principal p) {
        return Map.of("visuals", com.ash.drishtiplatform.rupaka.report.migrate.ReportMigrator.visuals());
    }

    /** {@code {types, families}}: each visual type's format family and each family's {@code order} and resolved {@code properties} (the Format pane is generated from them; the raw files are the old designer's). */
    @GetMapping("/format-schemas")
    public Map<String, Object> formatSchemas(@RequestAttribute(Principal.ATTRIBUTE) Principal p) {
        Map<String, Object> all = FormatSchemas.get().toMap();
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("types", all.get("types"));
        out.put("families", all.get("families"));
        return out;
    }

    /** Body {@code {body}} (an item's body): {@code {text, migrated, notes}}. */
    @PostMapping("/open")
    public Map<String, Object> open(@RequestBody JsonNode body, @RequestAttribute(Principal.ATTRIBUTE) Principal p) {
        return StudioOpen.open(body.path("body").asText(""));
    }
}
