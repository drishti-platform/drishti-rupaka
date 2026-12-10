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
package com.ash.drishtiplatform;

import com.ash.drishtiplatform.framework.server.DrishtiApplication;
import org.springframework.boot.SpringBootConfiguration;
import org.springframework.context.annotation.Import;

/**
 * The application the module's server tests start: the framework's own ({@link DrishtiApplication}), nothing more. The rupaka module is not named
 * here: the module host finds its package in {@code drishti.modules.home} (staged by this project's pom, with {@code first-party.yaml}) and loads
 * it in its own child context with its own wiring, as a running server does. A {@code @SpringBootTest} of these tests finds this class by searching
 * its packages upwards. It lives above the module's packages, never inside them: the module's own scan must not meet it.
 */
@SpringBootConfiguration
@Import(DrishtiApplication.class)
public class RupakaItApplication {
}
