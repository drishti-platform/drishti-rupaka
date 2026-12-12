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

import com.ash.drishtiplatform.rachana.brief.offer.Offer;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * The strict passage pipeline behind one interface, with no model: read a passage, compose it, describe a panel. The host (this module) owns the person, the
 * Offer and the route; the engine owns the language. Every answer is a plain map in the shape of the {@code host.passage} port:
 * {@code {state, words?, plan?, questions?, ops? | text?, ...}}.
 */
public interface PassageEngine {

    /**
     * What the pane sends: the passage, the Sutra text it holds and the SHA-256 of that text, the person's Offer, and the person's choices.
     *
     * @param textDigest the digest of the text the pane read when it asked; a text that no longer has it is refused in words (null: not checked)
     * @param take true: "take the passage": the answer is a whole text
     * @param takeIds panel ids whose passage version replaces what the canvas changed
     * @param answers the person's choices for questions (question id to the chosen Offer id, or {@code none})
     * @param confirm entries the person confirms, as {@code intent|subject}
     */
    record Request(String passage, String text, String textDigest, Offer offer, String name, boolean take, Set<String> takeIds, List<Choice> answers, Set<String> confirm) {
        public Request {
            passage = passage == null ? "" : passage;
            text = text == null ? "" : text;
            takeIds = takeIds == null ? Set.of() : Set.copyOf(takeIds);
            answers = answers == null ? List.of() : List.copyOf(answers);
            confirm = confirm == null ? Set.of() : Set.copyOf(confirm);
        }
    }

    record Choice(String question, String choose) {}

    /** The passage read and bound: plan, questions and findings; nothing is composed. */
    Map<String, Object> read(Request r);

    /** The passage composed into the text: {@code ops} patching an existing text, or {@code text} for an empty document or "take the passage". */
    Map<String, Object> compose(Request r);

    /** A panel as a passage line (Describe). */
    Map<String, Object> describe(Request r, String panelId);
}
