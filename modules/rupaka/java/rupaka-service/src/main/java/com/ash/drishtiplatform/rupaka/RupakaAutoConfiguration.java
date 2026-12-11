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
package com.ash.drishtiplatform.rupaka;

import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.context.TypeExcludeFilter;
import org.springframework.context.annotation.ComponentScan;
import org.springframework.context.annotation.FilterType;

/**
 * The rupaka module's configuration: the manifest's {@code java.spring}, made by the module host in the module's own child context when the server loads
 * {@code rupaka-<version>.dmod}. Not loaded (removed, or off by the site's switch), nothing below exists: no report, board, designer, governance, BI AI, theme or
 * Python visual, and no {@code /api/v1/bi} shell. The API is under {@code /api/v1/bi}.
 */
@AutoConfiguration
// as the application's own scan: test configurations excluded (TypeExcludeFilter), and this class itself not scanned twice
@ComponentScan(basePackages = "com.ash.drishtiplatform.rupaka", excludeFilters = {
        @ComponentScan.Filter(type = FilterType.CUSTOM, classes = TypeExcludeFilter.class),
        @ComponentScan.Filter(type = FilterType.ASSIGNABLE_TYPE, classes = RupakaAutoConfiguration.class)})
public class RupakaAutoConfiguration {
}
