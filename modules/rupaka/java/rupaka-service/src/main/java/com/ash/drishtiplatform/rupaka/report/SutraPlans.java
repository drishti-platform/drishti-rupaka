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

import com.ash.drishtiplatform.rachana.Rachana;
import com.ash.drishtiplatform.rachana.RachanaOptions;
import com.ash.drishtiplatform.rachana.SutraException;
import com.ash.drishtiplatform.rachana.analytic.AnalyticProfile;
import com.ash.drishtiplatform.rachana.analytic.Lowering;
import com.ash.drishtiplatform.rachana.model.HostKind;
import com.ash.drishtiplatform.rachana.model.Panel;
import com.ash.drishtiplatform.rachana.model.Sutra;
import com.ash.drishtiplatform.rachana.profile.Profile;
import com.ash.drishtiplatform.rupaka.report.migrate.Migration;
import com.ash.drishtiplatform.rupaka.report.migrate.ReportMigrator;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.dataformat.yaml.YAMLFactory;
import java.io.IOException;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * The Sutra a stored report serves as: the report file migrated ({@link ReportMigrator}), compiled by Rachana (Core, the {@code analytic} profile and the module's host kinds) and
 * lowered ({@link Lowering#queries}), with the ids the migration gave the report's pages, visuals and slicers. {@link #of} keeps the last plans by the report's text, so a page of
 * visuals migrates and compiles once. {@link #slots} turns what the reader did on a page ({@link ReportState}) into the slots {@link LoweredHost} fills: it is the only place the
 * old state meets the new query.
 */
public final class SutraPlans {

    private static final int KEPT = 128;
    private static final Rachana RACHANA = build();
    @com.ash.drishtiplatform.api.kernel.module.EngineWide("the plans of the reports this server serves: a pure function of the report's text (the migration and the compile hold nothing of a person), kept to migrate a page's visuals once")
    private static final Map<String, Optional<Plan>> PLANS = Collections.synchronizedMap(new LinkedHashMap<>(16, 0.75f, true) {
        @Override
        protected boolean removeEldestEntry(Map.Entry<String, Optional<Plan>> e) {
            return size() > KEPT;
        }
    });

    private SutraPlans() {}

    private static final ObjectMapper JSON_COPY = new ObjectMapper();

    /** One report as a Sutra: the compiled document, its lowered queries and its panels by panel id, the migration's ids, and the field-parameter controls. */
    public record Plan(Sutra sutra, Map<String, Map<String, Object>> queries, Map<String, Panel> panels, Migration.Ids ids, Map<String, String> paramControls) {

        /** The lowered query of a visual of the report (by its page's and its own report id), or null when it has none (a slicer, text, a hosted visual). */
        public Map<String, Object> queryOf(String page, String visual) {
            String id = panelOf(page, visual);
            return id == null ? null : queries.get(id);
        }

        /** The panel id of a visual of the report; null when it is not a panel (a slicer). */
        public String panelOf(String page, String visual) {
            Map<String, String> m = ids.panels().get(page);
            return m == null ? null : m.get(visual);
        }

        /**
         * The lowered query that lists the values of a slicer's control: the control's field, no measure, the document's and the page's filters, and every other control as a
         * slot (a control never narrows its own list). The time, the measures and the order word are those of the plan's queries (document level); {@code limit} is how many
         * values it lists. Null when the slicer is no control of the plan.
         */
        public Map<String, Object> valuesOf(String page, String slicer, int limit) {
            String id = controlOf(page, slicer);
            return valuesOfControl(sutra, queries, page == null ? null : ids.pages().get(page), id, id == null ? null : ids.slicerFilters().get(id), limit);
        }

        /**
         * The one query that lists a control's values, for a report (through {@link #valuesOf}) and for a Sutra asked as it stands ({@link SutraAsk#values}): the control's field,
         * no measure, the document's and the page's filters, the control's own filters (carried from an old report's slicer), and every other control as a slot.
         *
         * @param pageId the Sutra's page id whose filters apply (null: the document's only)
         * @param ownFilters the control's own filters (null: none)
         */
        @SuppressWarnings("unchecked")
        public static Map<String, Object> valuesOfControl(Sutra sutra, Map<String, Map<String, Object>> queries, String pageId, String id, Object ownFilters, int limit) {
            Object x = id == null || !(sutra.extension(com.ash.drishtiplatform.rachana.analytic.Analytic.CONTROLS) instanceof Map<?, ?> m) ? null : m.get(id);
            if (!(x instanceof Map<?, ?> control) || control.get("field") == null) {
                return null;
            }
            Map<String, Object> donor = queries.isEmpty() ? null : JSON_COPY.convertValue(queries.values().iterator().next(), Map.class);
            Map<String, Object> q = donor == null ? new LinkedHashMap<>() : donor;
            Map<String, Object> mq = donor == null ? new LinkedHashMap<>() : (Map<String, Object>) q.get("mq");
            mq.put("mq", 1);
            mq.put("model", sutra.extension("model"));
            Map<String, Object> select = new LinkedHashMap<>();
            select.put("fields", new ArrayList<>(List.of(String.valueOf(control.get("field")))));
            select.put("measures", new ArrayList<>());
            mq.put("select", select);
            List<Object> where = new ArrayList<>();
            List<Object> steps = new ArrayList<>();
            addFilters(where, steps, sutra.extension("filters"));
            if (pageId != null && sutra.extension(com.ash.drishtiplatform.rachana.analytic.AnalyticPages.KEY) instanceof com.ash.drishtiplatform.rachana.analytic.AnalyticPages ap
                    && ap.page(pageId) != null) {
                addFilters(where, steps, ap.page(pageId).filters());
            }
            addFilters(where, steps, ownFilters);                          // the slicer's own filters (old reports): they narrow its list, as they did
            mq.put("where", where);
            mq.put("having", new ArrayList<>());
            mq.put("sort", new ArrayList<>());
            mq.put("limit", limit);
            mq.remove("drill");
            List<Object> slots = new ArrayList<>();
            if (donor != null && donor.get("slots") instanceof List<?> l) {
                for (Object o : l) {
                    if (o instanceof Map<?, ?> s && "control".equals(s.get("kind")) && !id.equals(s.get("control"))) {
                        slots.add(s);
                    }
                }
            }
            q.put("panel", id);
            q.put("page", pageId);
            q.put("entry", id);
            q.put("rows", "$." + id);
            q.put("mq", mq);
            q.put("slots", slots);
            q.put("steps", steps);
            q.put("classify", new ArrayList<>());
            return q;
        }

        private static void addFilters(List<Object> where, List<Object> steps, Object filters) {
            if (filters instanceof List<?> l) {
                for (Object f : l) {
                    if ("top".equals(((Map<?, ?>) f).get("op"))) {
                        Map<String, Object> step = new LinkedHashMap<>();
                        step.put("resolve", "first");
                        step.put("where", where.size());
                        steps.add(step);
                    }
                    where.add(JSON_COPY.convertValue(f, Map.class));
                }
            }
        }

        /** The control id of a slicer of the report; the page's own first, else any page's. */
        public String controlOf(String page, String slicer) {
            Map<String, String> m = ids.controls().get(page);
            if (m != null && m.get(slicer) != null) {
                return m.get(slicer);
            }
            return ids.controls().values().stream().map(x -> x.get(slicer)).filter(java.util.Objects::nonNull).findFirst().orElse(null);
        }
    }

    /** Why a report's Sutra does not compile, in the compiler's words; null when it does (or the report does not migrate). */
    public static String compileError(String reportYaml) {
        Migration m = ReportMigrator.migrate(reportYaml);
        if (!m.ok() || m.ids() == Migration.Ids.NONE) {
            return null;
        }
        try {
            RACHANA.parser().parse(m.yaml(), "served.sutra.yaml", "rupaka");
            return null;
        } catch (SutraException e) {
            return e.getMessage();
        }
    }

    /** The plan of a report's text; empty when the report does not migrate or its Sutra does not compile (the caller then serves it as it always did). */
    public static Optional<Plan> of(String reportYaml) {
        if (reportYaml == null || reportYaml.isBlank()) {
            return Optional.empty();
        }
        synchronized (PLANS) {
            Optional<Plan> kept = PLANS.get(reportYaml);
            if (kept != null) {
                return kept;
            }
        }
        Optional<Plan> made = make(reportYaml);
        PLANS.put(reportYaml, made);
        return made;
    }

    /** What the migrator refuses in a report, in its words (the first refusal); null when it migrates, whatever the compile says. */
    public static String refusal(String reportYaml) {
        if (reportYaml == null || reportYaml.isBlank()) {
            return "the report has no text";
        }
        Migration m = ReportMigrator.migrate(reportYaml);
        return m.ok() ? null : m.refusals().isEmpty() ? "the report does not migrate" : m.refusals().get(0).toString();
    }

    private static Optional<Plan> make(String text) {
        Migration m = ReportMigrator.migrate(text);
        if (!m.ok() || m.ids() == Migration.Ids.NONE) {
            return Optional.empty();
        }
        Sutra sutra;
        try {
            sutra = RACHANA.parser().parse(m.yaml(), "served.sutra.yaml", "rupaka");
        } catch (SutraException e) {
            return Optional.empty();
        }
        Map<String, Map<String, Object>> queries = new LinkedHashMap<>();
        for (Map<String, Object> q : Lowering.queries(sutra)) {
            queries.put(String.valueOf(q.get("panel")), q);
        }
        Map<String, Panel> panels = new LinkedHashMap<>();
        Lowering.flatten(sutra.panels()).forEach(p -> panels.put(p.id(), p));
        return Optional.of(new Plan(sutra, queries, panels, m.ids(), LoweredHost.parameterControls(sutra)));
    }

    /**
     * The slots of a visual's query for what the reader did: the slicers' choices by control (a list as its values, a range as its two ends), the marks chosen on other panels of the
     * page, the drill-down path, the conditions carried by a drill-through, and the field each field parameter names.
     *
     * @param page the report id of the page of the visual
     * @param params the model's parameters (empty for a model without)
     */
    public static LoweredHost.Slots slots(Plan plan, String page, Report.Visual target, ReportState state,
            Map<String, com.ash.drishtiplatform.framework.server.bi.layer.ModelDef.Parameter> params) {
        String targetId = plan.panelOf(page, target.id());
        Map<String, List<Object>> controls = new LinkedHashMap<>();
        state.slicers().forEach((slicer, value) -> {
            String id = plan.controlOf(page, slicer);
            if (id != null) {
                controls.put(id, values(value));
            }
        });
        Map<String, LoweredHost.Selection> selections = new LinkedHashMap<>();
        for (ReportState.Selection s : state.selections()) {
            String from = plan.panelOf(page, s.visual());
            if (from != null && !s.values().isEmpty()) {
                boolean written = targetId != null && plan.panels().get(from) != null && plan.panels().get(from).options().get("interact") instanceof Map<?, ?> i && i.get("to") instanceof Map<?, ?> to
                        && to.containsKey(targetId);                       // a pair the page's matrix names keeps its mode: the matrix wins over the reader's Filter / Highlight choice
                Boolean highlight = !written && s.highlight() && VisualQueries.HIGHLIGHTS.contains(target.type()) ? Boolean.TRUE : null;
                selections.put(from, new LoweredHost.Selection(s.field(), s.values(), highlight, s.range()));
            }
        }
        List<String> drill = new ArrayList<>();
        state.drill().forEach(d -> drill.add(String.valueOf(d)));
        return new LoweredHost.Slots(controls, selections, drill, Map.of(), LoweredHost.params(plan.paramControls(), params, state.params())).carrying(state.carry());
    }

    /** The model query as the filled map says it, in the legacy form a report's totals, description and live state read (fields, measures, filters, dates, order, limit). */
    @SuppressWarnings("unchecked")
    public static com.ash.drishtiplatform.api.analytics.ModelQuery describing(Map<String, Object> mq) {
        Map<String, Object> select = (Map<String, Object>) mq.get("select");
        List<com.ash.drishtiplatform.api.analytics.ModelQuery.Filter> filters = new ArrayList<>();
        for (Object o : (List<Object>) mq.get("where")) {
            Map<String, Object> w = (Map<String, Object>) o;
            if (!"top".equals(w.get("op"))) {
                filters.add(new com.ash.drishtiplatform.api.analytics.ModelQuery.Filter(String.valueOf(w.get("field")), String.valueOf(w.get("op")), new ArrayList<>((List<Object>) w.get("values"))));
            }
        }
        java.time.LocalDate from = null;
        java.time.LocalDate to = null;
        if (mq.get("time") instanceof Map<?, ?> t && t.get("window") instanceof Map<?, ?> w) {
            from = java.time.LocalDate.parse(String.valueOf(w.get("from")));
            to = java.time.LocalDate.parse(String.valueOf(w.get("to")));
        }
        List<com.ash.drishtiplatform.api.analytics.ModelQuery.Sort> sorts = new ArrayList<>();
        for (Object o : (List<Object>) mq.get("sort")) {
            Map<String, Object> s = (Map<String, Object>) o;
            sorts.add(new com.ash.drishtiplatform.api.analytics.ModelQuery.Sort(String.valueOf(s.get("by")), Boolean.TRUE.equals(s.get("desc"))));
        }
        return new com.ash.drishtiplatform.api.analytics.ModelQuery(new ArrayList<>((List<String>) select.get("fields")), new ArrayList<>((List<String>) select.get("measures")), filters, from, to,
                sorts, mq.get("limit") instanceof Number n ? n.intValue() : null, "auto");
    }

    /** The model query with the reader's what-if values as its {@code params} (MQ v2); unchanged when there are none. */
    public static Map<String, Object> withWhatIf(Map<String, Object> mq, Map<String, Object> whatIf) {
        if (whatIf == null || whatIf.isEmpty()) {
            return mq;
        }
        Map<String, Object> out = new LinkedHashMap<>(mq);
        Map<String, Object> all = new LinkedHashMap<>();
        if (mq.get("params") instanceof Map<?, ?> m) {
            m.forEach((k, v) -> all.put(String.valueOf(k), v));
        }
        all.putAll(whatIf);
        out.put("mq", 2);
        out.put("params", all);
        return out;
    }

    private static List<Object> values(JsonNode n) {
        if (n.isObject()) {
            List<Object> out = new ArrayList<>();
            for (String end : List.of("from", "to")) {
                if (n.hasNonNull(end)) {
                    out.add(ReportState.scalar(n.get(end)));
                }
            }
            return out;
        }
        return ReportState.values(n);
    }

    private static Rachana build() {
        Profile.Builder host = Profile.named("rupaka");
        try (InputStream in = SutraPlans.class.getClassLoader().getResourceAsStream("META-INF/drishti/host-kinds.yaml")) {
            @SuppressWarnings("unchecked")
            Map<String, Object> doc = new ObjectMapper(new YAMLFactory()).readValue(in, Map.class);
            for (Object k : (List<?>) doc.get("kinds")) {
                @SuppressWarnings("unchecked")
                Map<String, Object> kind = (Map<String, Object>) k;
                host.hostKind(HostKind.of(kind));
            }
        } catch (IOException e) {
            throw new IllegalStateException(e);
        }
        return Rachana.at(ReportMigrator.LEVEL, RachanaOptions.DEFAULTS, Profile.core(), AnalyticProfile.profile(), host.build());
    }
}
