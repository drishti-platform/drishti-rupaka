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

import java.util.Arrays;
import java.util.Optional;
import java.util.Set;

/**
 * The boundary of the painter fold: the one list of the visual types the report page still draws with its own old painter instead of the Elements views painter (see
 * {@link SutraViews}). {@link BiReportService} names the painter in every answer ({@code paintedBy: sutra | old:<TYPE>}) and the page obeys it; a type that is neither drawn by the
 * Sutra painter nor listed here is an error in words, never a quiet fall-back. The list only shrinks (a type that is also a panel kind is old-painted per visual, only when it uses a key of {@code PanelWords.UNCARRIED}; a matrix only when it has data bars, rules or conditional colours) ({@code OldPainterBoundaryTest}); the i10b drill needs it empty
 * ({@code tools/check_old_builder_retired.py}), except that statements are not drawn on the page.
 */
public enum OldPainter {

    SLICER("slicer"), PERSPECTIVE_GRID("perspective-grid"),
    PERSPECTIVE_PIVOT("perspective-pivot"), PERSPECTIVE_CHART("perspective-chart"), PYTHON("python"), VEGA_LITE("vega-lite"), LIVE_CHART("live-chart"),
    ENTITY_VIEW("entity-view"), TILE("tile"), TEXT("text"), IMAGE("image"), BUTTON("button"), DECOMPOSITION("decomposition"), BOX("box"),
    /** The gauge: the ViewModel dial loses the value's format and the minimum (P5 step 0); it returns with the gauge keys. */
    GAUGE("gauge"),
    /** Partly: a visual of these panel kinds that uses a key {@link PanelWords#UNCARRIED} lists (P5 step 0); every other visual of the type is drawn by the Sutra painter. */
    TABLE("table"), MATRIX("matrix"), MULTIROW_CARD("multirow-card"), CARD("card"), KPI("kpi"), SUNBURST("sunburst"), ICICLE("icicle");

    /** The word of an answer the Sutra painter draws. */
    public static final String SUTRA = "sutra";

    private final String type;

    OldPainter(String type) {
        this.type = type;
    }

    /** The visual type this entry stands for. */
    public String type() {
        return type;
    }

    /** The word the answer carries. */
    public String painted() {
        return "old:" + name();
    }

    /** The entry of a visual type, if the old painter still draws it. */
    public static Optional<OldPainter> of(String type) {
        return Arrays.stream(values()).filter(o -> o.type.equals(type)).findFirst();
    }

    /** The types the old painter still draws today. */
    public static Set<String> types() {
        return Set.of(Arrays.stream(values()).map(o -> o.type).toArray(String[]::new));
    }
}
