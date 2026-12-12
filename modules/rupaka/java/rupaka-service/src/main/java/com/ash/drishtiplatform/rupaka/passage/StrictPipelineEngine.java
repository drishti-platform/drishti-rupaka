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
package com.ash.drishtiplatform.rupaka.passage;

import com.ash.drishtiplatform.rachana.brief.Canon;
import com.ash.drishtiplatform.rachana.brief.answer.Answer;
import com.ash.drishtiplatform.rachana.brief.answer.PassageService;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * The strict pipeline of Rachana (module rachana-brief: reader, binder, guard, composer, answer), behind {@link PassageEngine}. Pure code: no model, no HTTP,
 * the same request gives the same bytes. {@code read} is a compose that is not applied (no {@code ops}, no {@code text}); {@code compose} answers the ops that patch
 * the text, or the whole text for an empty document or "take the passage". Describe (a panel as a passage line) is not in this pipeline yet and says so in words.
 */
public final class StrictPipelineEngine implements PassageEngine {

    @Override
    public Map<String, Object> read(Request r) {
        Map<String, Object> m = new LinkedHashMap<>(run(r).toMap());
        m.remove("ops");
        m.remove("text");
        return m;
    }

    @Override
    public Map<String, Object> compose(Request r) {
        return run(r).toMap();
    }

    @Override
    public Map<String, Object> describe(Request r, String panelId) {
        return Map.of("state", "none", "words", "Describing a panel in words is not available in this build yet.");
    }

    private static Answer run(Request r) {
        String digest = r.textDigest() != null ? r.textDigest() : Canon.sha256(r.text());
        List<com.ash.drishtiplatform.rachana.brief.answer.Request.Choice> answers = r.answers().stream()
                .map(c -> new com.ash.drishtiplatform.rachana.brief.answer.Request.Choice(c.question(), c.choose())).toList();
        return PassageService.compose(new com.ash.drishtiplatform.rachana.brief.answer.Request(r.passage(), r.text(), digest, r.offer(), r.name(), r.take(), r.takeIds(), answers,
                r.confirm()));
    }
}
