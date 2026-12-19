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
package com.ash.drishtiplatform.rupaka.report;

import static org.assertj.core.api.Assertions.assertThat;

import com.ash.drishtiplatform.framework.server.analytics.host.mq.MqService;
import com.ash.drishtiplatform.framework.server.analytics.host.query.BiLiveProperties;
import com.ash.drishtiplatform.framework.server.analytics.host.query.DuckDbEngine;
import com.ash.drishtiplatform.framework.server.analytics.host.query.Layers;
import com.ash.drishtiplatform.framework.server.analytics.host.query.QueryProperties;
import com.ash.drishtiplatform.framework.server.analytics.host.query.QueryService;
import com.ash.drishtiplatform.framework.server.analytics.items.Tables;
import com.ash.drishtiplatform.framework.server.model.dataset.Dataset;
import com.ash.drishtiplatform.framework.server.model.mq.LoadedDataset;
import com.ash.drishtiplatform.framework.server.model.mq.ModelView;
import com.ash.drishtiplatform.framework.server.model.mq.MqBound;
import com.ash.drishtiplatform.framework.server.model.mq.MqHarness;
import com.ash.drishtiplatform.framework.server.model.mq.SampleLake;
import com.ash.drishtiplatform.rachana.el.BusinessCalendar;
import com.ash.drishtiplatform.rachana.model.Sutra;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/** A13 D, the probe on the real path: a fragment's panel on a table entry of a model is read through the model layer as the person, and drawn by the report page's own builder. */
class ModelRowsTest {

    @BeforeEach
    void resolve() {
        OfferFixture.resolve();
        new SutraAsk(null, null, null, BiReportProperties.defaults(), OfferFixture.offer(new OfferFixture.Fake()));
    }

    @AfterEach
    void back() {
        OfferFixture.unresolve();
    }

    @Test
    void aFragmentPanelOnAModelTableIsDrawnWithTheRowsOfTheModelAsThePerson() throws Exception {
        ModelView view = MqHarness.model(Tables.sampleModel("trades-basic"), k -> Optional.empty(), Tables.sampleTableTexts("trades-basic"));
        Dataset flat = view.flat();
        Path scratch = Path.of("target", "model-rows");
        Files.createDirectories(scratch);
        QueryProperties qp = com.ash.drishtiplatform.framework.server.analytics.host.query.RecordKnobs.props(scratch.toString());
        BiLiveProperties live = new BiLiveProperties(false, null, null, null, null, null, null, null, null, null, null, null);
        try (QueryService service = new QueryService(qp, live, new DuckDbEngine(qp), new SampleLake(List.of(flat)), java.time.Clock.systemUTC())) {
            String key = "rows:trades";
            new LoadedDataset(key, Layers.key(key), flat, "h");
            MqHarness h = new MqHarness(service, SampleLake.DAY2);
            MqService mq = new MqService(com.ash.drishtiplatform.framework.server.model.mq.MqProperties.defaults());
            MqBound bound = h.bind(view, new MqHarness.Reader("ada", true, "", List.of("admin")), key);
            LoweredHost.Time time = new LoweredHost.Time(() -> LocalDate.of(2026, 10, 9), BusinessCalendar.of("WEEKENDS"), d -> d.minusDays(1), null, null);
            ModelRows reader = new ModelRows(mq, bound, "trades", BiReportProperties.defaults(), time);
            assertThat(reader.schemas()).containsKey("trade");
            String column = reader.schemas().get("trade").names().get(0);
            String text = "rachana: 1.8\nsutra: frag\nversion: 1\nlibraries: [core@1]\nmodel: trades\ndata:\n  t: { table: trade }\npanels:\n"
                    + "  - use: core/data-table@1\n    with:\n      rows: $.t\n      columns: [ { label: First, bind: \"@." + column + "\" } ]\n";
            Sutra s = SutraAsk.compiler().parser().parse(text, "sutra.yaml", "host");
            FragmentRows.Result r = FragmentRows.panels(s, com.ash.drishtiplatform.rachana.analytic.Lowering.flatten(s.panels()), reader, 5);
            Map<String, Object> panel = r.panels().values().iterator().next();
            assertThat(panel).as(String.valueOf(panel)).doesNotContainKey("error");
            assertThat(String.valueOf(panel)).contains("rows=");
            assertThat(r.marks()).hasSize(1);
            assertThat((Integer) r.marks().get(0).get("rows")).isBetween(1, 5);
        }
    }
}
