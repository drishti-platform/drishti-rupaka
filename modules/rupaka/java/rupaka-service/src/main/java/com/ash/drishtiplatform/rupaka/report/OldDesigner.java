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
import java.util.Set;
import java.util.stream.Collectors;

/**
 * The boundary of the canvas fold: the one list of what still opens in the old report designer instead of Rachana Studio's canvas (the owner's store decision: the canvas and the old
 * designer read the same item; the old designer stays reachable behind this list). Each entry names a part of the old designer and the {@code console-plugin/rupaka} files it
 * lives in. The list only shrinks ({@code OldDesignerBoundaryTest}); the canvas switch removes the files in one commit when it is empty
 * ({@code tools/check_old_builder_retired.py} reports what is left), the way {@link OldPainter} and {@link OldBuilder} retire.
 */
public enum OldDesigner {

    /** The report designer page and its canvas, panes, model binding, datasets, phone layout and the second-generation controls. */
    REPORT_DESIGNER("templates/rupaka/design.html", "static/js/drishti_rupaka-design.js", "static/js/drishti_rupaka-design-canvas.js", "static/js/drishti_rupaka-design-panes.js",
            "static/js/drishti_rupaka-design-model.js", "static/js/drishti_rupaka-design-datasets.js", "static/js/drishti_rupaka-design-v2.js", "static/js/drishti_rupaka-design-phone.js",
            "static/css/drishti_rupaka-design.css"),
    /** The Add data drawer the old designer carries (the canvas calls the console's one drawer through {@code host.addData}). */
    ADD_DATA_DRAWER("static/js/drishti_rupaka-design-adddata.js"),
    /** The designer's start page (new report, drafts, samples, boards). */
    DESIGNER_START("templates/rupaka/designer.html"),
    /** BI Studio's panes: the format pane and its rules, and the studio script. */
    STUDIO_PANES("static/js/drishti_rupaka-studio.js", "static/css/drishti_rupaka-studio.css", "static/js/drishti_rupaka-format-pane.js", "static/js/drishti_rupaka-format-rules.js"),
    /** The theme designer. */
    THEME_DESIGNER("templates/rupaka/design_theme.html", "static/js/drishti_rupaka-theme-designer.js");

    private final java.util.List<String> files;

    OldDesigner(String... files) {
        this.files = java.util.List.of(files);
    }

    /** The files of the console part this entry stands for (relative to {@code console-plugin/rupaka}). */
    public java.util.List<String> files() {
        return files;
    }

    /** Every file the old designer still has. */
    public static Set<String> allFiles() {
        return Arrays.stream(values()).flatMap(o -> o.files.stream()).collect(Collectors.toSet());
    }
}
