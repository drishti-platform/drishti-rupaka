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

import com.ash.drishtiplatform.api.error.DrishtiException;
import com.ash.drishtiplatform.api.error.ErrorCode;
import com.ash.drishtiplatform.rupaka.report.migrate.Migration;
import com.ash.drishtiplatform.rupaka.report.migrate.ReportMigrator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * What the canvas gets when it opens an item's body (a LOAD, never a command, never a write): a body that is already a Sutra comes back as the same bytes; the YAML of an old
 * report is converted by {@link ReportMigrator} (block style) and says so ({@code migrated: true}, with the notes of the migration). The old item is never converted in place:
 * the canvas writes the Sutra only when the person saves, as a NEW item.
 */
final class StudioOpen {

    private static final com.fasterxml.jackson.databind.ObjectMapper YAML = new com.fasterxml.jackson.databind.ObjectMapper(new com.fasterxml.jackson.dataformat.yaml.YAMLFactory());

    private StudioOpen() {}

    /** Whether a body is a Sutra (not an old report): {@code sutra:} is a first-level key of its parse (a block scalar that holds the word does not count). */
    static boolean isSutra(String body) {
        if (body == null || body.isBlank()) {
            return false;
        }
        try {
            return YAML.readTree(body) instanceof com.fasterxml.jackson.databind.node.ObjectNode n && n.has("sutra");
        } catch (java.io.IOException | RuntimeException e) {
            return false;
        }
    }

    /** {@code {text, migrated, notes}}; the refusal of a report that cannot be converted is an error in words (the old designer still opens it). */
    static Map<String, Object> open(String body) {
        Map<String, Object> out = new LinkedHashMap<>();
        if (isSutra(body)) {
            out.put("text", body);
            out.put("migrated", false);
            out.put("notes", List.of());
            return out;
        }
        Migration m = ReportMigrator.migrate(body == null ? "" : body);
        if (!m.ok()) {
            throw new DrishtiException(ErrorCode.REPORT_STATE, "this report cannot be opened in the canvas yet (" + m.refusals().stream().map(Object::toString).findFirst().orElse("not convertible")
                    + "); it still opens in the old designer");
        }
        // the canvas offers the library's fragments, and a Sutra uses fragments of its own level only (RCH-2008): what it opens stands at the host's level
        out.put("text", m.yaml().replaceFirst("(?m)^rachana: " + java.util.regex.Pattern.quote(ReportMigrator.LEVEL) + "$", "rachana: " + SutraAsk.HOST_LEVEL));
        out.put("migrated", true);
        out.put("notes", m.notes().stream().map(Object::toString).toList());
        return out;
    }
}
