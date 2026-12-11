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

import com.ash.drishtiplatform.rachana.Rachana;
import com.ash.drishtiplatform.rachana.RachanaOptions;
import com.ash.drishtiplatform.rachana.SutraException;
import com.ash.drishtiplatform.rachana.SutraExpressions;
import com.ash.drishtiplatform.rachana.SutraProblem;
import com.ash.drishtiplatform.rachana.analytic.AnalyticProfile;
import com.ash.drishtiplatform.rachana.el.ElCompiler;
import com.ash.drishtiplatform.rachana.el.ElLimits;
import com.ash.drishtiplatform.rachana.model.HostKind;
import com.ash.drishtiplatform.rachana.profile.Profile;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.dataformat.yaml.YAMLFactory;
import java.io.IOException;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * Compiles a migrated Sutra with Rachana's own compiler: Core, the {@code analytic} profile and the module's host kinds
 * ({@code META-INF/drishti/host-kinds.yaml}). The problems come back as text; an empty list is a clean compile.
 */
final class SutraProbe {

    private static final Rachana RACHANA = build();

    private SutraProbe() {}

    @SuppressWarnings("unchecked")
    private static Rachana build() {
        Profile.Builder host = Profile.named("rupaka");
        try (InputStream in = SutraProbe.class.getClassLoader().getResourceAsStream("META-INF/drishti/host-kinds.yaml")) {
            Map<String, Object> doc = new ObjectMapper(new YAMLFactory()).readValue(in, Map.class);
            for (Object k : (List<Object>) doc.get("kinds")) {
                host.hostKind(HostKind.of((Map<String, Object>) k));
            }
        } catch (IOException e) {
            throw new IllegalStateException(e);
        }
        return Rachana.at(ReportMigrator.LEVEL, RachanaOptions.DEFAULTS, Profile.core(), AnalyticProfile.profile(), host.build());
    }

    /** The compiled Sutra of {@code yaml} (throws {@link SutraException} when it does not compile); the side-by-side proof reads panels, controls and the lowered queries from it. */
    static com.ash.drishtiplatform.rachana.model.Sutra parse(String yaml) {
        return RACHANA.parser().parse(yaml, "migrated.sutra.yaml", "migrator");
    }

    /** The errors of compiling {@code yaml} (warnings are not counted), as {@code CODE message (line:column)}. */
    static List<String> problems(String yaml) {
        List<SutraProblem> ps = new ArrayList<>();
        try {
            var sutra = RACHANA.parser().parse(yaml, "migrated.sutra.yaml", "migrator");
            ps.addAll(new SutraExpressions(new ElCompiler(10_000, ElLimits.DEFAULTS, RACHANA.functions(), RACHANA.grammar().level())).check(sutra));
        } catch (SutraException e) {
            ps.addAll(e.problems());
        }
        return ps.stream().filter(p -> SutraProblem.ERROR.equals(p.severity())).map(p -> p.code() + " " + p.message() + " (" + p.location().line() + ":" + p.location().column() + ")").toList();
    }
}
