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

import com.ash.drishtiplatform.framework.server.analytics.host.mq.MqService;
import com.ash.drishtiplatform.framework.server.model.dataset.Dataset;
import com.ash.drishtiplatform.framework.server.model.mq.MqBound;
import com.ash.drishtiplatform.rachana.analytic.Lowering;
import com.ash.drishtiplatform.rachana.model.Panel;
import com.ash.drishtiplatform.rachana.model.Sutra;
import com.ash.drishtiplatform.rachana.table.DataRecord;
import com.ash.drishtiplatform.rachana.table.TableSchema;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;

/**
 * The model a Sutra names, read as the person it is bound to: the tables they are offered, and one table's rows asked through the one model path ({@link LoweredHost#ask}) as a plain table of fields,
 * so the person's own row rules and masks apply and the figures are the server's. The question is a one-panel Sutra the host writes and the same compiler lowers: no second query path.
 */
final class ModelRows implements FragmentRows.Reader {

    private static final ObjectMapper JSON = new ObjectMapper();

    private final MqService mq;
    private final MqBound bound;
    private final Dataset ds;
    private final String model;
    private final BiReportProperties props;
    private final LoweredHost.Time time;
    private final Map<String, TableSchema> schemas = new LinkedHashMap<>();

    ModelRows(MqService mq, MqBound bound, String model, BiReportProperties props, LoweredHost.Time time) {
        this.mq = mq;
        this.bound = bound;
        this.ds = bound.view().flat();
        this.model = model;
        this.props = props;
        this.time = time;
        ds.tables().forEach((name, t) -> {
            List<TableSchema.Column> cols = new ArrayList<>();
            t.columns().forEach((c, def) -> cols.add(new TableSchema.Column(c, def.type(), true, false)));
            schemas.put(name, new TableSchema(name, cols, List.of(), Set.of("filter"), Map.of("name", name)));
        });
    }

    @Override
    public Map<String, TableSchema> schemas() {
        return schemas;
    }

    @Override
    public FragmentRows.Read read(String table, List<String> columns, Map<String, Object> filter, int limit) {
        TableSchema schema = schemas.get(table);
        List<String> names = columns == null || columns.isEmpty() ? schema.names() : columns;
        Map<String, Object> panel = new LinkedHashMap<>();
        panel.put("id", "rows");
        panel.put("kind", "table");
        panel.put("wells", Map.of("columns", names.stream().map(c -> table + "." + c).toList()));
        panel.put("limit", limit);
        List<Object> pushed = FragmentRows.pushed(filter, table);
        if (pushed != null && !pushed.isEmpty()) {
            panel.put("filters", pushed);
        }
        Map<String, Object> doc = new LinkedHashMap<>();
        doc.put("rachana", Double.valueOf(SutraAsk.HOST_LEVEL));
        doc.put("sutra", "fragment-read");
        doc.put("version", 1);
        doc.put("model", model);
        doc.put("pages", List.of(Map.of("id", "p", "panels", List.of(panel))));
        Sutra reading;
        try {
            reading = SutraAsk.compiler().parser().parse(JSON.writeValueAsString(doc), "fragment-read.sutra.yaml", "host");
        } catch (com.fasterxml.jackson.core.JsonProcessingException e) {
            throw new IllegalStateException(e);
        }
        Map<String, Object> lowered = Lowering.queries(reading).get(0);
        Panel asked = Lowering.flatten(reading.panels()).get(0);
        LoweredHost.Slots slots = new LoweredHost.Slots(Map.of(), Map.of(), List.of(), Map.of(), Map.of());
        LoweredHost.Answered a = LoweredHost.ask(mq, bound, ds, lowered, asked, slots, props, time);
        List<String> got = ((List<?>) a.body().get("columns")).stream().map(c -> String.valueOf(c).replaceFirst("^" + Pattern.quote(table) + "\\.", "")).toList();
        List<Map<String, Object>> rows = new ArrayList<>();
        for (List<Object> r : a.rows()) {
            Map<String, Object> row = new LinkedHashMap<>();
            for (int i = 0; i < got.size() && i < r.size(); i++) {
                row.put(got.get(i), r.get(i));
            }
            rows.add(row);
        }
        List<String> masked = a.marks().masked() == null ? List.of() : a.marks().masked();
        return new FragmentRows.Read(new DataRecord.Rows(schema, rows), a.fit() == null ? null : a.fit().total(), masked);
    }
}
