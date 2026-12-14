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

import com.ash.drishtiplatform.api.kernel.security.Principal;
import com.ash.drishtiplatform.framework.server.items.ItemService;
import com.ash.drishtiplatform.rachana.brief.offer.Offer;
import com.ash.drishtiplatform.rupaka.RupakaPermissions;
import com.fasterxml.jackson.databind.JsonNode;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * The passage route of the canvas ({@code POST /api/v1/bi/studio/passage}, the {@code host.passage} port): {@code read}, {@code compose}, {@code answer} and
 * {@code describe}. The person needs {@code rupaka:passage}; the Offer is built as that person ({@link OfferSource}), so what the person may not see cannot be named.
 * With no model configured everything here works: the strict pipeline is pure code and this class reaches no model and no outside service.
 *
 * <p>Body: {@code {op, passage, text?, textDigest (required for compose, answer and describe), models?, model?, name?, take?, takeIds?, answers?: [{question, choose}], confirm?, panel?}}. {@code models} are
 * the refs the pane knows (the model of the text); the passage's own front matter {@code model:} lines add to them.
 */
public final class PassageService {

    private static final Pattern FRONT_MODEL = Pattern.compile("^models?:[ \\t]*(.+)$", Pattern.MULTILINE);

    private final ItemService bi;
    private final OfferSource offers;
    private final PassageEngine engine;

    public PassageService(ItemService bi, OfferSource offers, PassageEngine engine) {
        this.bi = bi;
        this.offers = offers;
        this.engine = engine;
    }

    public Map<String, Object> handle(Principal p, JsonNode body) {
        bi.requirePower(p, RupakaPermissions.PASSAGE);
        String op = body.path("op").asText("read");
        String passage = body.path("passage").asText("");
        switch (op) {
            case "read", "compose", "answer", "describe" -> { }
            default -> {
                return words("refused", "The passage route knows read, compose, answer and describe; '" + op + "' is none of them.");
            }
        }
        if (passage.isBlank() && !"describe".equals(op)) {
            return words("none", "Describe the page in words, one line per panel, for example: - bar: GDP by Region.");
        }
        if (!"read".equals(op) && !body.hasNonNull("textDigest")) {
            Map<String, Object> m = words("refused", "Say which text the passage is for: send textDigest, the SHA-256 (lower-case hex) of the text as the page holds it (of the empty text when there is none).");
            m.put("code", "RMK-808");
            return m;
        }
        List<String> refs = new ArrayList<>();
        if (body.hasNonNull("model")) {
            refs.add(body.get("model").asText());
        }
        body.path("models").forEach(m -> refs.add(m.asText()));
        refs.addAll(frontModels(passage));
        Offer offer = offers.of(p, refs);
        PassageEngine.Request r = request(body, passage, offer);
        return switch (op) {
            case "read" -> engine.read(r);
            case "describe" -> engine.describe(r, body.path("panel").asText(""));
            default -> engine.compose(r);
        };
    }

    private static PassageEngine.Request request(JsonNode body, String passage, Offer offer) {
        Set<String> takeIds = new LinkedHashSet<>();
        body.path("takeIds").forEach(x -> takeIds.add(x.asText()));
        Set<String> confirm = new LinkedHashSet<>();
        body.path("confirm").forEach(x -> confirm.add(x.asText()));
        List<PassageEngine.Choice> answers = new ArrayList<>();
        body.path("answers").forEach(a -> answers.add(new PassageEngine.Choice(a.path("question").asText(""), a.path("choose").asText("none"))));
        return new PassageEngine.Request(passage, body.path("text").asText(""), body.hasNonNull("textDigest") ? body.get("textDigest").asText() : null, offer,
                body.hasNonNull("name") ? body.get("name").asText() : null, body.path("take").asBoolean(false), takeIds, answers, confirm);
    }

    /** The models the passage's front matter names ({@code model: a} or {@code models: a, b}). */
    static List<String> frontModels(String passage) {
        List<String> out = new ArrayList<>();
        String[] lines = passage.replace("\r\n", "\n").split("\n", -1);
        if (lines.length == 0 || !lines[0].strip().equals("---")) {
            return out;
        }
        StringBuilder front = new StringBuilder();
        for (int i = 1; i < lines.length && !lines[i].strip().equals("---"); i++) {
            front.append(lines[i].strip()).append('\n');
        }
        Matcher m = FRONT_MODEL.matcher(front);
        while (m.find()) {
            for (String one : m.group(1).split(",")) {
                if (!one.isBlank()) {
                    out.add(one.strip().replaceAll("^[\"']|[\"']$", ""));
                }
            }
        }
        return out;
    }

    private static Map<String, Object> words(String state, String words) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("state", state);
        m.put("words", words);
        return m;
    }
}
