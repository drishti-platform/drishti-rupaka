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

import com.ash.drishtiplatform.api.error.DrishtiException;
import com.ash.drishtiplatform.api.error.ErrorCode;
import com.ash.drishtiplatform.api.kernel.security.Principal;
import com.ash.drishtiplatform.framework.server.analytics.host.mq.MqService;
import com.ash.drishtiplatform.framework.server.analytics.host.query.DatasetService;
import com.ash.drishtiplatform.framework.server.bi.dataset.Dataset;
import com.ash.drishtiplatform.framework.server.bi.layer.ModelDef;
import com.ash.drishtiplatform.framework.server.bi.mq.ModelCatalog;
import com.ash.drishtiplatform.framework.server.bi.mq.MqBound;
import com.ash.drishtiplatform.rachana.Rachana;
import com.ash.drishtiplatform.rachana.RachanaOptions;
import com.ash.drishtiplatform.rachana.SutraException;
import com.ash.drishtiplatform.rachana.analytic.AnalyticProfile;
import com.ash.drishtiplatform.rachana.analytic.Lowering;
import com.ash.drishtiplatform.rachana.model.HostKind;
import com.ash.drishtiplatform.rachana.model.Panel;
import com.ash.drishtiplatform.rachana.model.Sutra;
import com.ash.drishtiplatform.rachana.profile.Profile;
import com.ash.drishtiplatform.rupaka.report.migrate.ReportMigrator;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.dataformat.yaml.YAMLFactory;
import java.io.IOException;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Asks the panels of a Sutra of the analytic profile as the caller: the Sutra's text is compiled (Core, the analytic profile and the module's host kinds), each
 * panel with wells is lowered by the compiler, and {@link LoweredHost#ask} fills the query and asks the model layer as the bound reader, so the rows are the
 * caller's own (row rules and masks) and the figures are the server's. This is the one path a standalone Rupaka host takes ({@code POST /api/v1/bi/sutra/ask});
 * it is the same function the fold proof runs, never a second query path. One panel that cannot be asked gives an {@code error} entry; the others are answered.
 */
public final class SutraAsk {

    private final ModelCatalog catalog;
    private final MqService mq;
    private final DatasetService datasets;
    private final BiReportProperties props;

    public SutraAsk(ModelCatalog catalog, MqService mq, DatasetService datasets, BiReportProperties props) {
        this.catalog = catalog;
        this.mq = mq;
        this.datasets = datasets;
        this.props = props;
    }

    /** The compiler, built on first use (the host kinds are read from this module's jar). */
    private static final class Compiler {
        static final Rachana RACHANA = build();
    }

    private static Rachana rachana() {
        return Compiler.RACHANA;
    }

    @SuppressWarnings("unchecked")
    private static Rachana build() {
        Profile.Builder host = Profile.named("rupaka");
        try (InputStream in = SutraAsk.class.getClassLoader().getResourceAsStream("META-INF/drishti/host-kinds.yaml")) {
            Map<String, Object> doc = new ObjectMapper(new YAMLFactory()).readValue(in, Map.class);
            for (Object k : (List<Object>) doc.get("kinds")) {
                host.hostKind(HostKind.of((Map<String, Object>) k));
            }
        } catch (IOException e) {
            throw new IllegalStateException(e);
        }
        return Rachana.at(ReportMigrator.LEVEL, RachanaOptions.DEFAULTS, Profile.core(), AnalyticProfile.profile(), host.build());
    }

    /**
     * @param sutra the Sutra's text
     * @param only the ids of the panels to ask (empty: every panel with wells)
     * @param controls the reader's values by control id (empty: none)
     * @param date the date the reader asked (null: the Sutra's own rule, else the current business date)
     * @return {@code {sutra, panels: [{id, kind, type, title, page, columns, rows, marks, mq} | {id, error}]}}
     */
    public Map<String, Object> ask(Principal who, String sutra, Set<String> only, Map<String, List<Object>> controls, String date) {
        Sutra s = compile(sutra);
        Map<String, Panel> panels = new LinkedHashMap<>();
        Lowering.flatten(s.panels()).forEach(p -> panels.put(p.id(), p));
        List<Object> out = new ArrayList<>();
        for (Map<String, Object> lowered : Lowering.queries(s)) {
            String id = String.valueOf(lowered.get("panel"));
            if (!only.isEmpty() && !only.contains(id)) {
                continue;
            }
            Map<String, Object> one = new LinkedHashMap<>();
            one.put("id", id);
            Panel panel = panels.get(id);
            one.put("kind", String.valueOf(panel.kind()));
            try {
                one.putAll(answer(who, s, lowered, panel, controls, date));
            } catch (RuntimeException e) {
                one.put("error", String.valueOf(e.getMessage()).lines().findFirst().orElse(e.getClass().getSimpleName()));
            }
            out.add(one);
        }
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("sutra", s.name());
        body.put("panels", out);
        return body;
    }

    /**
     * The values a control of a Sutra lists, as the caller sees them: the one query {@link SutraPlans.Plan#valuesOfControl} writes (the control's field, the document's filters, every
     * other control as a slot, so a control never narrows its own list), asked through {@link LoweredHost#ask} like a panel. The same function lists a slicer of a report for the console.
     *
     * @param controls the reader's choices of the other controls (that of {@code control} itself is ignored)
     * @return {@code {control, values: [..], cut}}, sorted; a value that is null is not listed
     */
    public Map<String, Object> values(Principal who, String sutra, String control, Map<String, List<Object>> controls, String date, int limit) {
        Sutra s = compile(sutra);
        Map<String, Map<String, Object>> queries = new LinkedHashMap<>();
        for (Map<String, Object> q : Lowering.queries(s)) {
            queries.put(String.valueOf(q.get("panel")), q);
        }
        Map<String, Object> lowered = SutraPlans.Plan.valuesOfControl(s, queries, null, control, null, null, limit);
        if (lowered == null) {
            throw new DrishtiException(ErrorCode.REPORT_STATE, "the Sutra has no control '" + control + "' on a field");
        }
        Map<String, List<Object>> others = new LinkedHashMap<>(controls);
        others.remove(control);
        Map<String, Object> a = answer(who, s, lowered, null, others, date);
        java.util.TreeSet<Object> sorted = new java.util.TreeSet<>((x, y) -> x instanceof Number nx && y instanceof Number ny ? Double.compare(nx.doubleValue(), ny.doubleValue()) : String.valueOf(x).compareTo(String.valueOf(y)));
        for (Object row : (List<?>) a.get("rows")) {
            if (row instanceof List<?> r && !r.isEmpty() && r.get(0) != null) {
                sorted.add(r.get(0));
            }
        }
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("control", control);
        out.put("values", new ArrayList<>(sorted));
        return out;
    }

    private Sutra compile(String sutra) {
        try {
            return rachana().parser().parse(sutra, "sutra.yaml", "host");
        } catch (SutraException e) {
            throw new DrishtiException(ErrorCode.REPORT_STATE, "the Sutra does not compile: " + e.problems().stream().map(p -> p.code() + " " + p.message()).findFirst().orElse(e.getMessage()));
        }
    }

    @SuppressWarnings("unchecked")
    private Map<String, Object> answer(Principal who, Sutra s, Map<String, Object> lowered, Panel panel, Map<String, List<Object>> controls, String date) {
        Map<String, Object> mqBody = (Map<String, Object>) lowered.get("mq");
        MqBound bound = catalog.bind(who, String.valueOf(mqBody.get("model")));
        Dataset ds = bound.view().flat();
        Map<String, ModelDef.Parameter> parameters = bound.view().def().calculation() == null ? Map.of() : bound.view().def().calculation().parameters();
        LoweredHost.Slots slots = new LoweredHost.Slots(controls, Map.of(), List.of(), Map.of(),
                LoweredHost.params(LoweredHost.parameterControls(s), parameters == null ? Map.of() : parameters, Map.of()));
        LoweredHost.Time time = new LoweredHost.Time(datasets::currentDate, datasets.calendar(), d -> datasets.alignedDate(ds, d), null, null);
        if (date != null && !date.isBlank()) {
            time = time.asking(date, date);
        }
        LoweredHost.Answered a = LoweredHost.ask(mq, bound, ds, lowered, panel, slots, props, time);
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("columns", a.body().get("columns"));
        out.put("rows", a.rows());
        Map<String, Object> marks = new LinkedHashMap<>();
        marks.put("masked", a.marks().masked());
        marks.put("warnings", a.marks().warnings());
        marks.put("noAccess", a.marks().noAccess());
        marks.put("dataAsOf", a.marks().dataAsOf());
        marks.put("cut", a.marks().cut());
        marks.put("notes", a.marks().notes());
        out.put("marks", marks);
        out.put("mq", LoweredHost.query(lowered, ds, panel, slots, props, time));
        return out;
    }
}
