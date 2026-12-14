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

import com.ash.drishtiplatform.framework.server.model.dataset.Dataset;
import com.ash.drishtiplatform.rupaka.report.Report;
import java.util.Collection;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;

/**
 * The features of a report's plan, by name: what the old report asks of the server (the kinds of its visuals, the controls and their modes, the filters by
 * operator, a top-N, a filter on a measure, a drill-down, a drill-through, field parameters, the order and the limit it writes, the page's interactions, the report's
 * dates and as-of rule ...) and what its lowered queries hold (slot kinds, steps, the order word, time rules, split columns). The coverage check of the fold proof
 * ({@link ReportFoldEquivalenceTest}) asks that every feature of a report whose tables were not run was exercised by a report whose tables were.
 */
final class FoldFeatures {

    private FoldFeatures() {}

    /**
     * @param ds the model's flat dataset, or null when it does not load (a filter on a measure is then a filter on a name without a dot, as the models write them)
     * @param lowered the lowered queries of the migrated Sutra
     */
    @SuppressWarnings("unchecked")
    static Set<String> of(Report r, Dataset ds, Collection<Map<String, Object>> lowered) {
        Set<String> f = new TreeSet<>();
        if (r.dates() != null) {
            f.add("report:dates");
        }
        if (r.asOf() != null && !"per-table".equals(r.asOf())) {
            f.add("report:as-of:" + (r.asOf().matches("\\d{4}-\\d{2}-\\d{2}") ? "date" : r.asOf().equals("aligned") ? "aligned" : "relative"));
        }
        if (r.selection() != null) {
            f.add("report:selection:" + r.selection());
        }
        put(f, "report:links", !r.links().isEmpty());
        put(f, "report:own-measures", !r.measures().isEmpty());
        put(f, "report:perspective", r.perspective() != null);
        put(f, "report:statement", !r.statement().isEmpty());
        put(f, "report:tests", !r.tests().isEmpty());
        put(f, "report:bookmarks", !r.bookmarks().isEmpty());
        r.layouts().values().forEach(m -> m.keySet().forEach(d -> f.add("report:layout:" + d)));
        filters(f, r.filters(), r, ds, "report");
        for (Report.Page p : r.pages()) {
            f.add("page:layout:" + p.layout());
            put(f, "page:tooltip", p.tooltip());
            put(f, "page:drill-through-target", p.drillThrough() != null);
            filters(f, p.filters(), r, ds, "page");
            p.interactions().values().forEach(m -> m.values().forEach(how -> f.add("page:interaction:" + how)));
            for (Report.Visual v : p.visuals()) {
                f.add("kind:" + v.type());
                v.wells().forEach((well, names) -> {
                    if (!names.isEmpty()) {
                        f.add("well:" + v.type() + "." + well);
                    }
                    put(f, "field-parameter", names.stream().anyMatch(n -> n.startsWith("param.")));
                });
                if ("slicer".equals(v.type())) {
                    f.add("control:" + v.format().getOrDefault("mode", "list"));
                    put(f, "control:scope-report", "report".equals(v.format().get("scope")));
                    put(f, "control:sync-group", v.format().get("syncGroup") != null);
                }
                put(f, "visual:sort", v.sort() != null);
                put(f, "visual:sort-desc", v.sort() != null && v.sort().desc());
                put(f, "visual:limit", v.limit() != null);
                put(f, "visual:drill-down", v.hierarchy() != null && !v.hierarchy().isBlank());
                put(f, "visual:drill-through", v.drillThrough() != null);
                put(f, "visual:rules", v.format().get("rules") != null);
                put(f, "visual:no-interaction", !v.interacts());
                put(f, "visual:own-dataset", v.dataset() != null && !v.dataset().isBlank());
                put(f, "visual:tooltip-page", v.tooltip() != null);
                put(f, "visual:group-by", v.format().get("groupBy") != null);
                put(f, "visual:page-break", v.format().get("pageBreak") != null);
                filters(f, v.filters(), r, ds, "visual");
            }
        }
        for (Map<String, Object> q : lowered) {
            ((Iterable<Object>) q.get("slots")).forEach(s -> f.add("slot:" + ((Map<?, ?>) s).get("kind") + (((Map<?, ?>) s).get("mode") == null ? "" : ":" + ((Map<?, ?>) s).get("mode"))));
            put(f, "plan:step-top", !((Collection<?>) q.get("steps")).isEmpty());
            put(f, "plan:split-columns", !((Collection<?>) q.get("classify")).isEmpty());
            if (q.get("order") != null) {
                f.add("plan:order:" + q.get("order"));
            }
            if (q.get("time-rules") instanceof Map<?, ?> t) {
                t.keySet().forEach(k -> f.add("plan:time-rule:" + k));
            }
            Map<String, Object> mq = (Map<String, Object>) q.get("mq");
            put(f, "plan:explicit-sort", !((Collection<?>) mq.get("sort")).isEmpty());
            put(f, "plan:explicit-limit", mq.get("limit") != null);
            put(f, "plan:drill-path", mq.get("drill") != null);
            put(f, "plan:define", mq.get("define") != null);
        }
        put(f, "filter:top-with-measure-filter", f.contains("filter:top") && f.contains("filter:on-measure"));      // the model query ranks a top inside the having (G4-4)
        return f;
    }

    private static void put(Set<String> f, String name, boolean on) {
        if (on) {
            f.add(name);
        }
    }

    private static void filters(Set<String> f, java.util.List<Report.Filter> filters, Report r, Dataset ds, String level) {
        for (Report.Filter x : filters) {
            f.add("filter:" + x.op());
            if ("top".equals(x.op())) {
                f.add("filter:top-n@" + level);
            }
            boolean measure = ds != null ? ds.measures().containsKey(x.field()) : r.measures().containsKey(x.field()) || !x.field().contains(".");
            put(f, "filter:on-measure", measure);
        }
    }
}
