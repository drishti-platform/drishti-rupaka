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
package com.ash.drishtiplatform.rupaka.python;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.TimeUnit;

/**
 * The interpreter for the tests that run code people write: the interpreter with pandas and pyarrow
 * ({@code -Ddrishti.compute.test.python}, {@code DRISHTI_PYTHON}, the console's virtual environment, or {@code python3}). Whether the pool may run here (Linux with Landlock, the pinned versions) is the
 * server's own answer ({@code GET /api/v1/bi/python/runtime}): a test skips with that reason, never fails, where it cannot.
 */
public final class PythonPoolForTests {

    private static volatile String found;
    private static volatile boolean looked;

    private PythonPoolForTests() {}

    /** The interpreter, or null when none carries pandas and pyarrow. */
    public static String interpreter() {
        if (!looked) {
            synchronized (PythonPoolForTests.class) {
                if (!looked) {
                    found = look();
                    looked = true;
                }
            }
        }
        return found;
    }

    private static String look() {
        List<String> candidates = new ArrayList<>();
        for (String c : new String[] {System.getProperty("drishti.compute.test.python"), System.getenv("DRISHTI_PYTHON")}) {
            if (c != null && !c.isBlank()) {
                candidates.add(c);
            }
        }
        candidates.add("python3");
        for (String c : candidates) {
            try {
                Process p = new ProcessBuilder(c, "-c", "import pandas, pyarrow").redirectErrorStream(true).start();
                if (p.waitFor(60, TimeUnit.SECONDS) && p.exitValue() == 0) {
                    return c;
                }
            } catch (Exception ignored) {
                // the next
            }
        }
        return null;
    }
}
