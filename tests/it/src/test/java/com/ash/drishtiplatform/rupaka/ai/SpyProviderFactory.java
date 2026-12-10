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

import com.ash.drishtiplatform.ai.MockProvider;
import com.ash.drishtiplatform.ai.api.Capability;
import com.ash.drishtiplatform.ai.api.ChatRequest;
import com.ash.drishtiplatform.ai.api.ChatResponse;
import com.ash.drishtiplatform.ai.api.EmbeddingModel;
import com.ash.drishtiplatform.ai.api.LlmException;
import com.ash.drishtiplatform.ai.api.LlmModel;
import com.ash.drishtiplatform.ai.api.LlmProvider;
import com.ash.drishtiplatform.ai.api.ModelInfo;
import com.ash.drishtiplatform.ai.api.ProviderConfig;
import com.ash.drishtiplatform.ai.api.ProviderFactory;
import java.util.List;
import java.util.Optional;
import java.util.Set;

/**
 * {@code type: spy}: the platform's mock provider (the same rules and replies) that tells {@link PromptSpy} every prompt it is given. Found by the platform's
 * provider discovery (a service entry of this test project), so the hosted module reaches it exactly as it reaches any provider of the site.
 */
public final class SpyProviderFactory implements ProviderFactory {

    @Override
    public String type() {
        return "spy";
    }

    @Override
    public LlmProvider create(ProviderConfig config) throws LlmException {
        LlmProvider mock = new MockProvider.Factory().create(config);
        return new LlmProvider() {
            @Override public String id() { return mock.id(); }
            @Override public String type() { return mock.type(); }
            @Override public Set<Capability> capabilities() { return mock.capabilities(); }
            @Override public List<ModelInfo> models() { return mock.models(); }
            @Override public Optional<EmbeddingModel> embeddingModel(String name) { return mock.embeddingModel(name); }
            @Override public Readiness check() { return mock.check(); }
            @Override public void close() throws Exception { mock.close(); }

            @Override
            public Optional<LlmModel> chatModel(String name) {
                return mock.chatModel(name).map(m -> new LlmModel() {
                    @Override public ModelInfo info() { return m.info(); }

                    @Override
                    public ChatResponse chat(ChatRequest request) throws LlmException {
                        PromptSpy.record(request);
                        return m.chat(request);
                    }
                });
            }
        };
    }
}
