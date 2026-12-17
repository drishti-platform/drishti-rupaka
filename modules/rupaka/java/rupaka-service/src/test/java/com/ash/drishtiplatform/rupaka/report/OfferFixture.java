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

import com.ash.drishtiplatform.api.kernel.security.Principal;
import com.ash.drishtiplatform.framework.rachana.DrishtiLibraries;
import com.ash.drishtiplatform.framework.rachana.DrishtiRachana;
import com.ash.drishtiplatform.framework.rachana.LibraryProperties;
import com.ash.drishtiplatform.framework.rachana.ModuleLibraryNames;
import com.ash.drishtiplatform.framework.server.api.LibraryOffer;
import com.ash.drishtiplatform.framework.server.genui.GenUiVisibility;
import java.util.Collection;
import java.util.List;
import java.util.Set;

/**
 * A13: a {@link LibraryOffer} over a fake platform for the Studio's library tests. The {@code banking} module names the six domain libraries; the framework libraries (core, ai, ops) are
 * everyone's. {@code ana} is entitled to banking, {@code bob} is not. {@link #resolve} makes all ten libraries resolvable, as the framework does with every installed module's names.
 */
final class OfferFixture {

    static final Set<String> BUNDLED = Set.of("core", "ai", "ops");
    static final List<String> BANKING = List.of("finance", "market-risk", "credit-risk", "liquidity", "treasury", "regulatory");

    static final Principal ANA = new Principal("ana", List.of());
    static final Principal BOB = new Principal("bob", List.of());

    private OfferFixture() {}

    static final class Fake implements GenUiVisibility.Access {
        volatile Set<String> entitled = Set.of("ana");

        @Override
        public boolean moduleOn(String module) {
            return true;
        }

        @Override
        public boolean moduleAllowed(Principal who, String module) {
            return entitled.contains(who.user());
        }

        @Override
        public boolean moduleActive(Principal who, String module) {
            return moduleAllowed(who, module);
        }

        @Override
        public String moduleOfPack(String pack) {
            return null;
        }

        @Override
        public boolean packVisible(Principal who, String pack) {
            return true;
        }

        @Override
        public List<String> modulesOfLibrary(String library) {
            return BANKING.contains(library) ? List.of("banking") : List.of();
        }

        @Override
        public boolean libraryEveryones(String library) {
            return BUNDLED.contains(library) || modulesOfLibrary(library).isEmpty();
        }
    }

    /** The libraries the framework resolves for the installed modules: the bundled ones and the two domain libraries the tests use. */
    static void resolve() {
        DrishtiRachana.libraries(DrishtiLibraries.of(LibraryProperties.defaults(), List.of("market-risk", "finance")));
    }

    static void unresolve() {
        DrishtiRachana.libraries(null);
    }

    static LibraryOffer offer(Fake access, String... named) {
        ModuleLibraryNames names = new ModuleLibraryNames() {
            @Override
            public Collection<String> names() {
                return List.of(named);
            }

            @Override
            public AutoCloseable onChange(Runnable r) {
                return () -> { };
            }
        };
        return new LibraryOffer(new GenUiVisibility(access), names);
    }
}
