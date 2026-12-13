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
 * Sutra painter nor listed here is an error in words, never a quiet fall-back. The list only shrinks (a type that is also a panel kind is old-painted per visual, only when it uses a key of {@code PanelWords.UNCARRIED}) ({@code OldPainterBoundaryTest}); the i10b drill needs it empty
 * ({@code tools/check_old_builder_retired.py}), except that statements are not drawn on the page.
 */
public enum OldPainter {

    SLICER("slicer"), PERSPECTIVE_GRID("perspective-grid"),
    PERSPECTIVE_PIVOT("perspective-pivot"), PERSPECTIVE_CHART("perspective-chart"), PYTHON("python"), VEGA_LITE("vega-lite"), LIVE_CHART("live-chart"),
    ENTITY_VIEW("entity-view"), TILE("tile"), IMAGE("image"), BUTTON("button"), DECOMPOSITION("decomposition"), BOX("box"),
    /** Partly: a matrix whose colour scale spans several figures ({@link PanelWords#UNCARRIED}); the matrix is otherwise drawn by the Sutra painter. A visual of these panel kinds that uses a key {@link PanelWords#UNCARRIED} lists; every other visual of the type is drawn by the Sutra painter. */
    MATRIX("matrix"),
    /** Partly: the chart visuals that use a key {@link PanelWords#UNCARRIED} lists (labels, axes, colours, a legend's look, the period, a conditional colour) or words the chart panel cannot carry. */
    BAR("bar"), COLUMN("column"), LINE("line"), AREA("area"), COMBO("combo"), PIE("pie"), DONUT("donut"), FUNNEL("funnel"), CALENDAR("calendar"), HEATMAP("heatmap"),
    /** The map has no panel word for its regions' shade yet (the Fable gate: {@code map.shade}). */
    MAP("map");

    /** The prefix of the word of an answer an old painter draws ({@code old:<TYPE>}); the only place the literal is written. */
    public static final String PREFIX = "old:";

    /**
     * The types on the list today, FROZEN: the same names, one per line, are in {@code src/test/resources/old-painter-frozen.txt} (a test holds the two equal and the enum a subset).
     * A type that retires is removed from the enum, from this set and from the file in the same change; nothing is ever added.
     */
    public static final Set<String> FROZEN = Set.of("MATRIX", "SLICER", "PERSPECTIVE_GRID", "PERSPECTIVE_PIVOT", "PERSPECTIVE_CHART", "PYTHON", "VEGA_LITE", "LIVE_CHART",
            "ENTITY_VIEW", "TILE", "IMAGE", "BUTTON", "DECOMPOSITION", "BOX", "BAR", "COLUMN", "LINE", "AREA", "COMBO", "PIE", "DONUT", "FUNNEL",
            "CALENDAR", "HEATMAP", "MAP");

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
        return PREFIX + name();
    }

    /** The word of an answer for any visual type drawn by the old painter, listed or not (the report page's painter setting {@code old} asks it of every type): formed from the type. */
    public static String wordOf(String type) {
        return PREFIX + type.toUpperCase(java.util.Locale.ROOT).replace('-', '_');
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
