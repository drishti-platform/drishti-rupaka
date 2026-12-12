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
package com.ash.drishtiplatform.rupaka.report.migrate;

import java.util.List;
import java.util.Map;

/**
 * The outcome of migrating one report file to a Sutra of the {@code analytic} profile ({@link ReportMigrator}).
 *
 * @param sutraName the name of the Sutra ({@code sutra:}), or null when the report was refused
 * @param yaml the Sutra's text (canonical: two-space block YAML, fixed key order, LF), or null when the report was refused
 * @param item the governance fields of the report file (name, sample, endorsement, endorsedBy, tags, owner, audience): properties of the
 *     workspace item, not of the document (C3 section 2.1); empty when refused
 * @param notes what the migration changed or could not carry as written (never silent); each is also written into the Sutra's {@code notes:}
 * @param refusals why the report was not migrated ({@code MIG-101} to {@code MIG-105}); empty when it was
 * @param ids the ids the Sutra gave the report's pages, visuals and slicers (what a host that serves the report by its old ids needs); {@link Ids#NONE} when refused
 */
public record Migration(String sutraName, String yaml, Map<String, Object> item, List<Finding> notes, List<Finding> refusals, Ids ids) {

    /**
     * The new ids of the old names, by the report's own page id: the Sutra's page id, each visual's panel id and each slicer's control id (both by the visual's report id); {@code slicerFilters} are the slicers' own filters by control id (Sutra filter form), which the host applies to the control's list of values; {@code slicerModels} are the models of the slicers that name a dataset of their own, by control id ({@code table:<name>}): the model that
     * lists the control's values (a control that is not here reads the report's model).
     */
    public record Ids(Map<String, String> pages, Map<String, Map<String, String>> panels, Map<String, Map<String, String>> controls,
            Map<String, List<Object>> slicerFilters, Map<String, String> slicerModels) {
        public static final Ids NONE = new Ids(Map.of(), Map.of(), Map.of(), Map.of(), Map.of());

        /** Ids without the slicers' own models. */
        public Ids(Map<String, String> pages, Map<String, Map<String, String>> panels, Map<String, Map<String, String>> controls, Map<String, List<Object>> slicerFilters) {
            this(pages, panels, controls, slicerFilters, Map.of());
        }

        /** Ids without slicer filters. */
        public Ids(Map<String, String> pages, Map<String, Map<String, String>> panels, Map<String, Map<String, String>> controls) {
            this(pages, panels, controls, Map.of());
        }
    }

    /** A migration that carries no ids (a Sutra that was already one, a refusal). */
    public Migration(String sutraName, String yaml, Map<String, Object> item, List<Finding> notes, List<Finding> refusals) {
        this(sutraName, yaml, item, notes, refusals, Ids.NONE);
    }

    /** One finding: a code ({@code MIG-0xx} a note, {@code MIG-1xx} a refusal), the path of the key in the report, and words. */
    public record Finding(String code, String path, String message) {
        @Override
        public String toString() {
            return code + (path.isEmpty() ? "" : " " + path) + ": " + message;
        }
    }

    /** True when the report migrated (possibly with notes). */
    public boolean ok() {
        return refusals.isEmpty() && yaml != null;
    }

    /** The result in one word: {@code clean}, {@code notes} or {@code refused}. */
    public String result() {
        return !ok() ? "refused" : notes.isEmpty() ? "clean" : "notes";
    }
}
