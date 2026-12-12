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
 * {@link LoweredHost}. It is EMPTY: the last reason (a report the migrator refused, {@code MIG-107}) went with the sort by a field parameter, which the Sutra now has a form for
 * ({@code sort: { by: { param } }}). {@link BiReportService} would name a reason in every answer it served that way ({@code servedBy: old:<reason>}); a cause that is not here is an
 * error in words, never a quiet fall-back. The list only shrinks ({@code OldBuilderBoundaryTest}); the i10b drill needs it empty ({@code tools/check_old_builder_retired.py}), and
 * only the statement runner asks the old builder ({@link BiReportService#queryStatementBand}).
 */
public enum OldBuilder {

    ;

    /** The word the answer carries. */
    public String served() {
        return OldPainter.PREFIX + name();
    }

    /** The word of an answer served as the Sutra's panel. */
    public static final String SUTRA = "sutra";
    /** The word of a statement's band: the statement runner keeps the old builder (owner decision 9). */
    public static final String STATEMENT = "statement";

    /** The reasons that may be served today (none); the guard test holds the same list and only ever loses entries. */
    public static Set<OldBuilder> today() {
        return Set.of(values());
    }
}
