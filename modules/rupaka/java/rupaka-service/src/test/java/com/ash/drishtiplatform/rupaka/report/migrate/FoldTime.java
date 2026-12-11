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

import com.ash.drishtiplatform.rachana.el.BusinessCalendar;
import com.ash.drishtiplatform.rupaka.report.AsOfRule;
import com.ash.drishtiplatform.rupaka.report.LoweredHost;
import com.ash.drishtiplatform.rupaka.report.Report;
import com.ash.drishtiplatform.rupaka.report.ReportState;
import java.time.LocalDate;
import java.util.function.Function;
import java.util.function.Supplier;

/**
 * The time both sides of the fold proof share: the current business date (that of the sample lake's clock), the weekend calendar and the aligned date (the day
 * before). The old side's reader state goes through {@link AsOfRule#apply}, the new side's host through {@link LoweredHost.Time}; both end in {@link AsOfRule#day},
 * so the dates each asks are compared, not assumed.
 */
final class FoldTime {

    static final LocalDate CURRENT = LocalDate.of(2026, 10, 9);
    static final BusinessCalendar CALENDAR = BusinessCalendar.of("WEEKENDS");
    static final Function<LocalDate, LocalDate> ALIGNED = d -> d.minusDays(1);
    private static final Supplier<LocalDate> NOW = () -> CURRENT;

    /** The host's time of the proof. */
    static final LoweredHost.Time HOST = new LoweredHost.Time(NOW, CALENDAR, ALIGNED, null, null);

    private FoldTime() {}

    /** The old path's state for a reader's state, with the report's as-of rule worked out. */
    static ReportState old(Report report, ReportState state) {
        return AsOfRule.apply(report, state, NOW, CALENDAR, ALIGNED);
    }
}
