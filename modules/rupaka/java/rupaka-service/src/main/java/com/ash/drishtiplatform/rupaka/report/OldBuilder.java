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

import java.util.Set;

/**
 * The boundary of the fold switch-over: the one list of why a report is still served by the old query builder ({@link VisualQueries}) instead of as its Sutra through
 * {@link LoweredHost}. {@link BiReportService} names the reason in every answer it serves that way ({@code servedBy: old:<reason>}) and counts it; a cause that is not here is an
 * error, never a quiet fall-back. The list only shrinks ({@code OldBuilderBoundaryTest}); the i10b drill needs it empty ({@code tools/check_old_builder_retired.py}), after which
 * only the statement runner asks the old builder ({@link BiReportService#queryStatementBand}).
 */
public enum OldBuilder {

    /** The rows behind a mark ({@code state.rows}). */
    ROWS,
    /** The rows since a live generation ({@code state.since}) of a Perspective visual. */
    SINCE,
    /** A report on a dataset, not on a model: it has no {@code MqBound}. */
    DATASET,
    /** A visual that names a dataset of its own. */
    VISUAL_DATASET,
    /** A slicer's list of values: a control's value query. */
    SLICER_VALUES,
    /** A Python visual. */
    PYTHON,
    /** {@link BiReportService#queryRows}: every row of a table for a file. */
    QUERY_ROWS,
    /** {@link BiReportService#queryArrow}: the rows of a visual as an Arrow stream. */
    ARROW,
    /** {@link BiReportService#footprint}: what a visual would read, sized from metadata. */
    FOOTPRINT,
    /** {@link BiReportService#accessProfile}: the profile an answer may be shared under. */
    ACCESS_PROFILE,
    /** A report the migrator refuses in words (for example a sort by a field parameter, {@code MIG-107}): it has no Sutra yet. */
    MIGRATION_REFUSED,
    /** {@link BiReportService#base}: the visual's query for the designer and the AI. */
    BASE;

    /** The word the answer carries. */
    public String served() {
        return "old:" + name();
    }

    /** The word of an answer served as the Sutra's panel. */
    public static final String SUTRA = "sutra";
    /** The word of a statement's band: the statement runner keeps the old builder (owner decision 9). */
    public static final String STATEMENT = "statement";

    /** The reasons that may be served today; the guard test holds the same list and only ever loses entries. */
    public static Set<OldBuilder> today() {
        return Set.of(values());
    }
}
