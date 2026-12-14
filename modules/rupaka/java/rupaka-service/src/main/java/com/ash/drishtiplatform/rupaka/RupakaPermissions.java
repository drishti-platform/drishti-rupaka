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

import com.ash.drishtiplatform.api.kernel.security.Principal;
import com.ash.drishtiplatform.framework.server.items.ItemAccess;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;

/**
 * The permissions of the rupaka module, mapped from the BI powers the roles hold today (owner 2026-12-09: per-user control through {@code rupaka:*}; same
 * people, same access). The roles keep storing the powers {@code bi}, {@code bi-author}, {@code bi-steward} and {@code bi-admin} (no migration); while the module is on,
 * each permission below is the power it stands for, so a role that held the power holds the permission, and no other does. The pivot and function powers are
 * not here: they are the platform's ({@code analytics:*}, {@code AnalyticsAccess#PERMISSIONS}) and hold on every site. The table is also
 * {@code META-INF/drishti/permissions.yaml}.
 *
 * <pre>
 *   rupaka:open     = bi            open Rupaka and published content (reports, boards, the catalogue)
 *   rupaka:author   = bi-author     make and change reports and boards, run their tests, publish
 *   rupaka:steward  = bi-steward    certify, decide approvals, read governance
 *   rupaka:admin    = bi-admin      Rupaka settings, every workspace; holds every other permission
 *   rupaka:passage  = bi-author     describe a board in words (BI AI: the passage, the copilot, drafts)
 * </pre>
 */
public final class RupakaPermissions {

    public static final String OPEN = "rupaka:open";
    public static final String AUTHOR = "rupaka:author";
    public static final String STEWARD = "rupaka:steward";
    public static final String ADMIN = "rupaka:admin";
    public static final String PASSAGE = "rupaka:passage";

    /** Each permission and the stored power it stands for. */
    public static final Map<String, String> POWER = Map.of(OPEN, "bi", AUTHOR, "bi-author", STEWARD, "bi-steward", ADMIN, "bi-admin", PASSAGE, "bi-author");

    private RupakaPermissions() {
    }

    /** Registers the names with the platform's access check while the module is on. */
    static void register() {
        POWER.forEach(ItemAccess::alias);
    }

    /** Withdraws them when the module goes. */
    static void withdraw() {
        POWER.keySet().forEach(ItemAccess::unalias);
    }

    /** The permissions {@code p} holds, sorted. */
    public static Set<String> held(ItemAccess access, Principal p) {
        Set<String> out = new TreeSet<>();
        POWER.forEach((permission, power) -> {
            if (access.has(p, power)) {
                out.add(permission);
            }
        });
        return out;
    }
}
