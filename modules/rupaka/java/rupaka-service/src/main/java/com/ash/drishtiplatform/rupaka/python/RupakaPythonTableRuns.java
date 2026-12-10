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

import com.ash.drishtiplatform.api.kernel.security.Principal;
import com.ash.drishtiplatform.framework.server.tables.PythonTableRuns;
import com.fasterxml.jackson.databind.JsonNode;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/** The one Python runtime as the table editors use it (the port {@link PythonTableRuns}): the sample run of a Python-driven table. */
public final class RupakaPythonTableRuns implements PythonTableRuns {

    private final PythonRuns runs;
    private final PythonFrames frames;

    public RupakaPythonTableRuns(PythonRuns runs, PythonFrames frames) {
        this.runs = runs;
        this.frames = frames;
    }

    @Override
    public Optional<String> unavailable() {
        return runs.unavailable();
    }

    @Override
    public List<String> packages() {
        return runs.packages();
    }

    @Override
    public byte[] arrow(List<String> columns, List<List<Object>> rows) {
        return PythonRuns.arrow(columns, rows);
    }

    @Override
    public Frame read(Principal who, JsonNode ask, int limit) {
        PythonFrames.Read got = frames.read(who, ask, limit);
        return new Frame(got.arrow(), got.rows(), got.masked());
    }

    @Override
    public Map<String, Object> run(Principal who, Map<String, Object> manifest, Map<String, Object> params, Map<String, byte[]> files, Map<String, Object> how, String subject) {
        return runs.run(who, "transform", manifest, params, new PythonRuns.Inputs(files, how), true, subject).body();
    }
}
