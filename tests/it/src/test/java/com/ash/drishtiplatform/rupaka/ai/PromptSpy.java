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
package com.ash.drishtiplatform.rupaka.ai;
package com.ash.drishtiplatform.rupaka.ai;

import com.ash.drishtiplatform.ai.api.ChatRequest;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;

/**
 * What the mock model was asked, as the hosted module asked it: the system text and the last message of every chat request, in order. The provider of
 * type {@code spy} ({@link SpyProviderFactory}) records them; a test clears before the call it watches and reads after. Prompts are worded by the module
 * through the platform's gateway, so this is the one place a test sees what the model would be given.
 */
final class PromptSpy {

    private static final List<String> SEEN = new CopyOnWriteArrayList<>();

    private PromptSpy() {}

    static void record(ChatRequest request) {
        SEEN.add(request.system() + "\n" + request.messages().get(request.messages().size() - 1).content());
    }

    /** Forgets what was asked so far. */
    static void clear() {
        SEEN.clear();
    }

    /** What was asked since the last clear. */
    static List<String> asked() {
        return new ArrayList<>(SEEN);
    }
}
