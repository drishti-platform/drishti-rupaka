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
package com.ash.drishtiplatform.rupaka.report.migrate;

import static org.assertj.core.api.Assertions.assertThat;

import com.ash.drishtiplatform.framework.server.analytics.host.mq.MqService;
import com.ash.drishtiplatform.framework.server.analytics.host.query.Layers;
import com.ash.drishtiplatform.framework.server.analytics.host.query.QueryService;
import com.ash.drishtiplatform.framework.server.model.dataset.Dataset;
import com.ash.drishtiplatform.framework.server.model.dataset.ExpectedValue;
import com.ash.drishtiplatform.framework.server.model.layer.ModelDef;
import com.ash.drishtiplatform.framework.server.model.mq.LoadedDataset;
import com.ash.drishtiplatform.framework.server.model.mq.ModelView;
import com.ash.drishtiplatform.framework.server.model.mq.MqHarness;
import com.ash.drishtiplatform.framework.server.model.mq.SampleLake;
import com.ash.drishtiplatform.rachana.analytic.Lowering;
import com.ash.drishtiplatform.rachana.model.Panel;
import com.ash.drishtiplatform.rachana.model.Sutra;
import com.ash.drishtiplatform.rupaka.ExpectedValueRunner;
import com.ash.drishtiplatform.rupaka.report.BiReportProperties;
import com.ash.drishtiplatform.rupaka.report.LoweredHost;
import com.ash.drishtiplatform.rupaka.report.ReportState;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.junit.jupiter.api.Test;

/**
 * Check (report tests) on a Sutra: the tests are those of the migrated Sutra's {@code tests:} (read by Check's own parser), the table of a visual test is the panel's
 * lowered query asked through {@link LoweredHost} with the test's conditions and date, and the verdict is {@link ExpectedValueRunner#judge}, the one evaluator. One test
 * passes and one fails, on the model {@code fold-fp} over the sample lake.
 */
class SutraCheckTest {

    private static final ObjectMapper JSON = new ObjectMapper();
    private static final Path FIXTURES = Path.of("src/test/resources/rupaka/fold-fixtures").toAbsolutePath().normalize();

    @Test
    void aVisualTestOfASutraPassesWhenTheFigureIsRightAndFailsWhenItIsNot() throws Exception {
        Path file = FIXTURES.resolve("fold-fp-statement.report.yaml");
        Migration m = ReportMigrator.migrate(Files.readString(file, StandardCharsets.UTF_8));
        assertThat(m.ok()).as(String.valueOf(m.refusals())).isTrue();
        Sutra sutra = SutraProbe.parse(m.yaml());
        List<ExpectedValue.Problem> problems = new ArrayList<>();
        List<ExpectedValue> tests = ExpectedValueRunner.parseSutraTests((List<?>) sutra.extension("tests"), problems);
        assertThat(problems).isEmpty();
        String panelId = m.ids().panels().values().stream().map(x -> x.get("trades")).filter(java.util.Objects::nonNull).findFirst().orElseThrow();
        ExpectedValue card = tests.stream().filter(t -> panelId.equals(t.visual())).findFirst().orElseThrow();       // a Sutra test names the panel the visual became
        ExpectedValue wrong = new ExpectedValue("The trades card is wrong", card.visual(), card.measure(), card.by(), card.row(), card.column(), card.filters(), card.date(), card.expect() + 1,
                card.min(), card.max(), card.absolute(), card.percent(), card.role());

        FoldDatasets catalogue = new FoldDatasets(List.of(FIXTURES));
        FoldDatasets.Texts texts = catalogue.texts("fold-fp@1", file);
        ModelView view = MqHarness.model(texts.model(), k -> Optional.empty(), texts.tables().toArray(String[]::new));
        Dataset flat = view.flat();
        Map<String, ModelDef.Parameter> params = view.def().calculation() == null ? Map.of() : view.def().calculation().parameters();
        Map<String, Object> query = Lowering.queries(sutra).stream().filter(q -> panelId.equals(q.get("panel"))).findFirst().orElseThrow();
        Panel panel = Lowering.flatten(sutra.panels()).stream().filter(p -> p.id().equals(panelId)).findFirst().orElseThrow();

        Path scratch = Path.of("target", "sutra-check");
        Files.createDirectories(scratch);
        try (QueryService service = FoldExecute.service(scratch, new SampleLake(List.of(flat)), false)) {
            String key = "check:fold-fp";
            LoadedDataset loaded = new LoadedDataset(key, Layers.key(key), flat, "h");
            MqHarness h = new MqHarness(service, SampleLake.DAY2);
            MqService mq = new MqService(com.ash.drishtiplatform.framework.server.model.mq.MqProperties.defaults());
            MqHarness.Reader admin = new MqHarness.Reader("ada", true, "", List.of("admin"));
            List<ReportState.Carry> carry = card.filters().stream().map(c -> new ReportState.Carry(c.field(), c.op(), c.values().stream().<Object>map(String::valueOf).toList())).toList();
            LoweredHost.Slots slots = new LoweredHost.Slots(Map.of(), Map.of(), List.of(), Map.of(), LoweredHost.params(LoweredHost.parameterControls(sutra), params, Map.of())).carrying(carry);
            LoweredHost.Time time = card.date() == null ? FoldTime.HOST : FoldTime.HOST.asking(card.date(), card.date());
            var answered = LoweredHost.ask(mq, h.bind(view, admin, key), flat, query, panel, slots, BiReportProperties.defaults(), time);
            String measure = ((List<?>) ((Map<?, ?>) ((Map<?, ?>) query.get("mq")).get("select")).get("measures")).get(0).toString();

            ExpectedValueRunner.Outcome pass = ExpectedValueRunner.judge(card, "visual", card.visual(), answered.result(), card.column() != null ? card.column() : measure, null);
            ExpectedValueRunner.Outcome fail = ExpectedValueRunner.judge(wrong, "visual", wrong.visual(), answered.result(), card.column() != null ? card.column() : measure, null);
            assertThat(pass.status()).as(pass.message()).isEqualTo("pass");
            assertThat(fail.status()).as(fail.message()).isEqualTo("fail");
            assertThat(fail.message()).contains("expected").contains("got");
        }
    }
}
