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

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.ash.drishtiplatform.ai.api.llm.ChatCompletion;
import com.ash.drishtiplatform.ai.api.llm.ChatCompletionRequest;
import com.ash.drishtiplatform.ai.api.llm.LLMFactory;
import com.ash.drishtiplatform.ai.api.llm.LLMModel;
import com.ash.drishtiplatform.api.error.DrishtiException;
import com.ash.drishtiplatform.api.kernel.security.Principal;
import com.ash.drishtiplatform.framework.identity.AuditLog;
import com.ash.drishtiplatform.framework.server.ai.AiProperties;
import java.util.List;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/**
 * The two gates in front of the model that no HTTP route shows: a subscription's narrative is written only when the AI policy lets the model see aggregates
 * ({@code drishti.bi.ai.values=aggregates}), and every hook is refused in words when the AI layer is off. The model is a stub; nothing else of the module is
 * needed, so these run without a server.
 */
@Tag("kernel")
class BiAiGatesTest {

    private static final Principal RITA = new Principal("rita", List.of("bi-risk"));

    private static BiAiService service(Boolean aiOn, String values, AtomicReference<ChatCompletionRequest> asked) {
        LLMFactory factory = mock(LLMFactory.class);
        LLMModel model = mock(LLMModel.class);
        ChatCompletion answer = mock(ChatCompletion.class);
        when(answer.text()).thenReturn("Notional stands at 300,000 across three desks.");
        when(factory.model(any(), eq("chat"), any())).thenReturn(model);
        when(model.chatCompletionsCreate(any(ChatCompletionRequest.class))).thenAnswer(i -> {
            asked.set(i.getArgument(0));
            return answer;
        });
        return new BiAiService(factory, new AiProperties(aiOn, null, null, null, null, null), new BiAiProperties(null, values, null, null, null, null, null, null, null, null),
                null, null, null, mock(AuditLog.class));
    }

    @Test
    void aNarrativeIsWrittenOnlyInAggregatesMode() {
        AtomicReference<ChatCompletionRequest> asked = new AtomicReference<>();
        assertThat(service(true, "aggregates", asked).narrate(RITA, "REPORT: Daily\nSECTION Notional\n  Desk | Notional\n  DESK-A | 100000\n"))
                .isEqualTo("Notional stands at 300,000 across three desks.");
        assertThat(asked.get().messages().get(1).text()).contains("TASK: summarise").contains("DESK-A | 100000");
        assertThatThrownBy(() -> service(true, "labels-only", new AtomicReference<>()).narrate(RITA, "REPORT: Daily\n")).isInstanceOf(DrishtiException.class)
                .hasMessageContaining("labels only");
    }

    @Test
    void everyHookIsRefusedWhenTheAiLayerIsOff() {
        BiAiService off = service(null, null, new AtomicReference<>());
        assertThatThrownBy(() -> off.ask(RITA, "file:report:any", "", "x")).isInstanceOf(DrishtiException.class).hasMessageContaining("switched off");
        assertThatThrownBy(() -> off.narrate(RITA, "x")).isInstanceOf(DrishtiException.class).hasMessageContaining("switched off");
    }
}
