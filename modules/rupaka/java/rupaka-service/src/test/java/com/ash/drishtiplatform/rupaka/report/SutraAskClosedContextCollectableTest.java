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

import static org.assertj.core.api.Assertions.assertThat;

import com.ash.drishtiplatform.api.kernel.security.Principal;
import com.ash.drishtiplatform.framework.server.TestRun;
import com.ash.drishtiplatform.framework.server.api.LibraryOffer;
import com.ash.drishtiplatform.framework.server.genui.GenUiVisibility;
import com.ash.drishtiplatform.framework.testkit.ClosedContextCollectable;
import java.nio.file.Path;
import org.junit.jupiter.api.Test;
import org.springframework.context.ApplicationContext;
import org.springframework.context.annotation.AnnotationConfigApplicationContext;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * A closed context that made the module's {@link SutraAsk} bean is collectable: the bean's library offer reaches the context (as the framework's offer does, through
 * {@link GenUiVisibility}'s access to the bean factory), so the static the host compiler reads the offer from must let it go when the context closes. Two contexts in a row,
 * as {@link ClosedContextCollectable} starts them: the second's offer must not keep the second alive either. A server with the module on its class path (Banking's tests,
 * a standalone host) shares the module's statics across its contexts; a hosted package has its own loader per context.
 */
class SutraAskClosedContextCollectableTest {

    /** The two beans of the module's wiring that the static touches: the framework's offer (its access holds the context) and SutraAsk over it. */
    @Configuration(proxyBeanMethods = false)
    static class Wiring {

        @Bean
        LibraryOffer libraryOffer(ApplicationContext context) {
            return new LibraryOffer(new GenUiVisibility(new GenUiVisibility.Access() {
                @Override
                public boolean moduleOn(String module) {
                    return context.containsBean(module);
                }

                @Override
                public boolean packVisible(Principal who, String pack) {
                    return true;
                }

                @Override
                public String moduleOfPack(String pack) {
                    return null;
                }
            }), null);
        }

        @Bean
        SutraAsk sutraAsk(LibraryOffer offer) {
            return new SutraAsk(null, null, null, BiReportProperties.defaults(), offer);
        }
    }

    @Test
    void aClosedContextWithTheSutraAskBeanIsCollected() throws Exception {
        String held = ClosedContextCollectable.uncollected(() -> {
            AnnotationConfigApplicationContext c = new AnnotationConfigApplicationContext(Wiring.class);
            SutraAsk.compiler();        // the host compiler is built over the context's offer, as the first Sutra a person checks builds it
            return c;
        }, dumps());
        assertThat(held).isNull();
    }

    /** Where a failure writes its live heap dump: the fork's heap-dump folder when it has one (it outlives the run), else the run's own. */
    private static Path dumps() {
        String d = java.lang.management.ManagementFactory.getRuntimeMXBean().getInputArguments().stream()
                .filter(a -> a.startsWith("-XX:HeapDumpPath=")).map(a -> a.substring("-XX:HeapDumpPath=".length())).findFirst().orElse(null);
        return d == null || d.isBlank() ? TestRun.temp("closed-context") : Path.of(d);
    }
}
