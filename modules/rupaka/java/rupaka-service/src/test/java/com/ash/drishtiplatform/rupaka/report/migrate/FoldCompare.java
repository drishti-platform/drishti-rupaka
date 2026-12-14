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

import com.ash.drishtiplatform.api.analytics.ModelQuery;
import com.ash.drishtiplatform.framework.server.model.dataset.Dataset;
import com.ash.drishtiplatform.framework.server.model.dataset.ExpectedValue;
import com.ash.drishtiplatform.rachana.analytic.Analytic;
import com.ash.drishtiplatform.rachana.analytic.AnalyticPages;
import com.ash.drishtiplatform.rachana.analytic.Lowering;
import com.ash.drishtiplatform.rachana.model.Panel;
import com.ash.drishtiplatform.rachana.model.Sutra;
import com.ash.drishtiplatform.rupaka.report.BiReportProperties;
import com.ash.drishtiplatform.rupaka.report.DatasetSet;
import com.ash.drishtiplatform.rupaka.report.FieldParams;
import com.ash.drishtiplatform.rupaka.report.LoweredHost;
import com.ash.drishtiplatform.rupaka.report.Report;
import com.ash.drishtiplatform.rupaka.report.ReportParser;
import com.ash.drishtiplatform.rupaka.report.ReportState;
import com.ash.drishtiplatform.rupaka.report.SutraPlans;
import com.ash.drishtiplatform.rupaka.report.VisualCatalogue;
import com.ash.drishtiplatform.rupaka.report.VisualQueries;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.SerializationFeature;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;

/**
 * The side-by-side proof of the fold (W8a step 2): one report file read by the old path (the report parser and {@link VisualQueries}, as the report
 * service builds each visual's query) and by the new path (the migrator, Rachana's compiler of the {@code analytic} profile and its lowering to model
 * queries, SPEC 2.14.7), compared after the decided renames. The comparison is at the level of what is asked of the server (the model, the fields,
 * measures, filters, order, limit and dates of each query, and the controls, marks and drill-downs that reach it at run time) and of the panels the
 * reader gets (their set, order, kind, title, place and carried options). Nothing here is pixels.
 *
 * <p>Codes: {@code D-*} are the documented differences (the owner's decisions of 2026-12-11), {@code F-*} are findings. The order of a query that
 * writes no sort is the host's by SPEC 2.14.7 ("a date axis in date order, else the first measure descending"): the proof applies exactly that rule
 * to the new plan, and the old plan's own rule is what it is compared with.
 */
final class FoldCompare {

    /** One difference: a code, where, and words. */
    record Diff(String code, String at, String text) {
        boolean documented() {
            return code.startsWith("D-");
        }
    }

    /** What one report gave. */
    record Outcome(List<Diff> diffs, int panels, int plans, int hosted, int controls, int runs, String note, Set<String> features) {}

    private static final ObjectMapper JSON = new ObjectMapper().configure(SerializationFeature.ORDER_MAP_ENTRIES_BY_KEYS, true);
    private static final Set<String> HOSTED_DOCUMENTED = Set.of("perspective-grid", "perspective-pivot", "perspective-chart", "live-chart");
    private static final Set<String> NO_RANK = Set.of("heatmap", "matrix", "table", "slicer", "histogram", "box", "map");
    private static final String TOP_MARK = "\u0001top:";

    private final List<Diff> diffs = new ArrayList<>();
    private final Report old;
    private final Sutra sutra;
    private final Migration migration;
    private final Dataset ds;
    private FoldExecute.Bound bound;
    private final Map<String, Map<String, Object>> queries = new LinkedHashMap<>();
    private int panels;
    private int plans;
    private int hosted;
    private int controls;
    private int runs;
    private String execNote = "";

    private final Map<String, com.ash.drishtiplatform.framework.server.model.layer.ModelDef.Parameter> params;
    private final Map<String, String> paramControls;

    private FoldCompare(Report old, Sutra sutra, Migration migration, Dataset ds, Map<String, com.ash.drishtiplatform.framework.server.model.layer.ModelDef.Parameter> params) {
        this.old = old;
        this.sutra = sutra;
        this.migration = migration;
        this.ds = ds;
        this.params = params;
        this.paramControls = LoweredHost.parameterControls(sutra);
    }

    /** The model's parameters (the field parameters a well may name), empty when the model does not read. */
    private static Map<String, com.ash.drishtiplatform.framework.server.model.layer.ModelDef.Parameter> parametersOf(FoldDatasets.Texts texts) {
        if (texts.model() == null) {
            return Map.of();
        }
        var r = com.ash.drishtiplatform.framework.server.model.layer.ModelDefParser.parse(texts.model());
        return r.model() == null || r.model().calculation() == null ? Map.of() : r.model().calculation().parameters();
    }

    /** A promoted run's {@code dataset:<name>} is written {@code table:<name>} in the Sutra (one reference to a table's implicit model). */
    private static String tableForm(String model) {
        return model.startsWith("dataset:") ? "table:" + model.substring("dataset:".length()).strip() : model;
    }

    /** Runs both paths on one report file and compares them. */
    static Outcome compare(String text, Path file, FoldDatasets catalogue) {
        return compare(text, file, catalogue, java.util.function.UnaryOperator.identity(), true);
    }

    /** As above, with {@code mutate} applied to the migrated Sutra's text before it is compiled (the proof's own controls: a changed Sutra must be seen). */
    static Outcome compare(String text, Path file, FoldDatasets catalogue, java.util.function.UnaryOperator<String> mutate, boolean execute) {
        ReportParser.Result parsed = ReportParser.parse(text);
        if (parsed.report() == null) {
            return new Outcome(List.of(new Diff("F-OLD-UNREADABLE", "", "the old path does not read the report: " + parsed.problems())), 0, 0, 0, 0, 0, "", Set.of());
        }
        Report old = parsed.report();
        Migration m = ReportMigrator.migrate(text);
        if (!m.ok()) {
            return new Outcome(List.of(new Diff("F-REFUSED", "", "the migrator refuses the report: " + m.refusals())), 0, 0, 0, 0, 0, "", Set.of());
        }
        Sutra sutra;
        try {
            sutra = SutraProbe.parse(mutate.apply(m.yaml()));
        } catch (RuntimeException e) {
            return new Outcome(List.of(new Diff("F-NEW-UNREADABLE", "", "the migrated Sutra does not compile: " + e.getMessage())), 0, 0, 0, 0, 0, "", Set.of());
        }
        Dataset ds = null;
        FoldExecute.Bound bound = null;
        String note = "";
        if (old.model() != null) {
            FoldDatasets.Result r = catalogue.resolve(old.model(), file);
            ds = r.dataset();
            if (ds != null && !old.measures().isEmpty()) {
                Map<String, Dataset.Measure> ms = new LinkedHashMap<>(ds.measures());
                old.measures().values().forEach(x -> ms.putIfAbsent(x.name(), new Dataset.Measure(x.name(), x.expr(), x.format(), x.description(), null)));
                ds = ds.withMeasures(ms);
            }
            note = ds == null ? old.model().startsWith("dataset:") ? "a promoted run: its rows are the run store's, run by the hosted test" : "no dataset: " + r.why() : "";
        } else if (!blank(old.dataset()).isBlank()) {                                          // a report on a table: the table's implicit model, as the host binds it
            Map<String, FoldDatasets.Home> homes = new LinkedHashMap<>();
            DatasetSet sets = new DatasetSet();
            Map<String, String> tables = new LinkedHashMap<>();
            List<String> refs = new ArrayList<>(List.of(old.dataset()));
            old.datasets().stream().filter(x -> !refs.contains(x)).forEach(refs::add);
            for (String ref : refs) {
                FoldDatasets.Home home = catalogue.implicit(ref, file);
                if (home == null) {
                    note = "no dataset: the table '" + ref + "' is in no repository of the corpus";
                    break;
                }
                homes.put(ref, home);
                tables.put(ref, ref);
                sets.put(ref, new DatasetSet.Entry(FoldDatasets.item(ref), home.flat()));
            }
            if (note.isEmpty()) {
                ds = homes.get(old.dataset()).flat();
                Optional<SutraPlans.Plan> plan = SutraPlans.of(text, tables);
                if (plan.isEmpty()) {
                    return new Outcome(List.of(new Diff("F-NEW-UNREADABLE", "", "the host cannot make a plan of the report: " + SutraPlans.compileError(text, tables))), 0, 0, 0, 0, 0, "", Set.of());
                }
                bound = new FoldExecute.Bound(plan.get(), sets, homes);
            }
        } else {
            note = "no model";
        }
        FoldDatasets.Texts texts = old.model() == null ? null : catalogue.texts(old.model(), file);
        FoldCompare c = new FoldCompare(old, sutra, m, ds, texts == null ? Map.of() : parametersOf(texts));
        c.bound = bound;
        c.run();
        if (execute && ds != null) {
            c.execute(texts, file);
        }
        return new Outcome(c.diffs, c.panels, c.plans, c.hosted, c.controls, c.runs, note.isEmpty() ? c.execNote : note, FoldFeatures.of(old, ds, c.queries.values()));
    }

    // ---- the run -----------------------------------------------------------------------------------------------------

    private void run() {
        for (Map<String, Object> q : Lowering.queries(sutra)) {
            queries.put(String.valueOf(q.get("panel")), q);
        }
        document();
        theme();
        bookmarks();
        pagesAndPanels();
    }

    private void diff(String code, String at, String text) {
        diffs.add(new Diff(code, at, text));
    }

    @SuppressWarnings("unchecked")
    private Map<String, Object> mapExt(String key) {
        return sutra.extension(key) instanceof Map<?, ?> m ? (Map<String, Object>) m : Map.of();
    }

    private static String json(Object o) {
        try {
            return JSON.writeValueAsString(o);
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }

    private static String norm(Object o) {
        if (o instanceof Number n && n.doubleValue() == Math.rint(n.doubleValue()) && !Double.isInfinite(n.doubleValue())) {
            return String.valueOf(n.longValue());
        }
        return String.valueOf(o);
    }

    private void same(String code, String at, String what, Object a, Object b) {
        if (!Objects.equals(a, b)) {
            diff(code, at, what + ": old " + a + ", new " + b);
        }
    }

    /** Runs both queries of every data panel on the engine, as seven readers, and compares the tables ({@link FoldExecute}). */
    private void execute(FoldDatasets.Texts texts, Path file) {
        try {
            FoldExecute.Done d = FoldExecute.run(old, ds, texts, queries, this::panelId, this::panelModel, this::controlId, new FoldExecute.Extras(params, paramControls, old.tests()), bound, (code, a) -> diff(code, a[0], a[1]), Path.of("target", "fold-exec", file.getFileName().toString().replace(".report.yaml", "")));
            runs = d.asked();
            execNote = d.note();
        } catch (Exception e) {
            diff("F-EXEC-ERROR", "", "the execution failed: " + e);
        }
    }

    // ---- the document ---------------------------------------------------------------------------------------------------

    private void document() {
        same("F-ITEM", "name", "the item keeps the report's name", old.name(), migration.item().get("name"));
        String model = old.model() != null ? tableForm(old.model()) : blank(old.dataset()).isBlank() ? "" : "table:" + old.dataset();
        same("F-MODEL", "model", "the model", model, Objects.toString(sutra.extension("model"), ""));
        same("F-TITLE", "title", "the title", blank(old.title()), sutra.page() == null ? "" : blank(sutra.page().title()));
        same("F-DESCRIPTION", "description", "the description", blank(old.description()).strip(), blank(sutra.description()).strip());
        Object dates = sutra.extension("dates");
        String oldDates = old.dates() == null ? "" : blank(old.dates().from()) + ".." + blank(old.dates().to());
        String newDates = dates instanceof Map<?, ?> d ? blank((String) d.get("from")) + ".." + blank((String) d.get("to")) : "";
        same("F-DATES", "dates", "the report's dates", oldDates, newDates);
        String asOf = "per-table".equals(old.asOf()) ? "" : blank(old.asOf());
        same("F-AS-OF", "as-of", "the as-of rule", asOf, "per-table".equals(sutra.extension("as-of")) ? "" : blank((String) sutra.extension("as-of")));   // per-table written is the default
        same("F-SELECTION", "selection", "the selection mode", blank(old.selection()).isBlank() ? "single" : blank(old.selection()), blank((String) sutra.extension("selection")));   // GL1: no word is the old default, written as single
        same("F-PERSPECTIVE", "perspective", "the perspective", blank(old.perspective()), blank((String) sutra.extension("perspective")));
        List<Object> oldLinks = new ArrayList<>();
        old.links().forEach(l -> oldLinks.add(l.fields()));
        same("F-LINKS", "links", "the links between datasets", json(oldLinks), json(sutra.extension("links") == null ? List.of() : sutra.extension("links")));
        Map<String, Object> oldMeasures = new LinkedHashMap<>();
        old.measures().forEach((k, v) -> oldMeasures.put(k, v.expr()));
        Map<String, Object> newMeasures = new LinkedHashMap<>();
        mapExt("measures").forEach((k, v) -> newMeasures.put(k, ((Map<?, ?>) v).get("expr")));
        same("F-MEASURES-OWN", "measures", "the report's own measures", json(oldMeasures), json(newMeasures));
        same("F-FILTERS-DOC", "filters", "the report's filters", filters(old.filters()), canonicalFilters(sutra.extension("filters")));
        if (old.board() != null && !old.board().isEmpty()) {
            same("F-BOARD", "board", "the board block", json(old.board()), json(sutra.extension("board")));
        }
        if (old.statement() != null && !old.statement().isEmpty()) {
            same("F-STATEMENT", "statement", "the statement block", json(old.statement()), json(sutra.extension("statement")));
        }
        same("F-TESTS", "tests", "the expected-value tests, as the Check runner reads them", old.tests(), testsOf(sutra.extension("tests")));
    }

    /** The tests of the Sutra as the Check runner's own parser reads them ({@link ExpectedValue#parse}): the same records as the old report's, or the tests differ. */
    private List<ExpectedValue> testsOf(Object tests) {
        if (!(tests instanceof List<?> l) || l.isEmpty()) {
            return List.of();
        }
        List<Object> asOld = new ArrayList<>();
        for (Object o : l) {                                            // the Sutra's word is panel; the old parser's is visual, so the panel is read back as the visual it came from
            if (o instanceof Map<?, ?> m && m.get("panel") != null) {
                Map<String, Object> t = new java.util.LinkedHashMap<>();
                m.forEach((k, v) -> t.put("panel".equals(k) ? "visual" : String.valueOf(k), "panel".equals(k) ? visualOf(String.valueOf(v)) : v));
                asOld.add(t);
            } else {
                asOld.add(o);
            }
        }
        List<ExpectedValue.Problem> problems = new ArrayList<>();
        List<ExpectedValue> out = ExpectedValue.parse(JSON.valueToTree(asOld), "tests", true, problems);
        return problems.isEmpty() ? out : List.of();
    }

    private static String blank(String s) {
        return s == null ? "" : s;
    }

    /** Decision 6: the palette names. */
    private void theme() {
        Map<String, String> t = old.theme() == null ? Map.of() : old.theme();
        Map<String, Object> n = mapExt("theme");
        String palette = blank(t.get("palette"));
        String use = blank(t.get("use"));
        same("F-THEME", "theme.background", "the theme background", blank(t.get("background")), blank((String) n.get("background")));
        if (palette.isEmpty() || !use.isEmpty()) {
            same("F-THEME", "theme.use", "the named theme", use, blank((String) n.get("use")));
            return;
        }
        switch (palette) {
            case "default" -> {
                diff("D-PALETTE-DEFAULT", "theme.palette", "the palette 'default' is not written (decision 6)");
                if (n.get("palette") != null || n.get("use") != null) {
                    diff("F-THEME", "theme", "the palette 'default' left something in the Sutra's theme: " + n);
                }
            }
            case "colour-blind" -> {
                diff("D-OKABE-ITO", "theme.palette", "the palette 'colour-blind' is the Okabe-Ito series colours (decision 6)");
                if (!(n.get("palette") instanceof List<?> l) || l.size() < 6) {
                    diff("F-THEME", "theme.palette", "the colour-blind palette is not carried as series colours: " + n);
                }
            }
            default -> {
                diff("D-PALETTE-NAME", "theme.palette", "the palette '" + palette + "' is a named theme of the host (decision 6)");
                same("F-THEME", "theme.use", "the palette's theme", palette, blank((String) n.get("use")));
            }
        }
    }

    private void bookmarks() {
        List<Map<String, Object>> oldB = new ArrayList<>();
        for (Report.Bookmark b : old.bookmarks()) {
            Map<String, Object> one = new LinkedHashMap<>();
            one.put("name", b.name());
            one.put("page", b.page() == null ? "" : kebab(b.page()));
            Map<String, Object> ctl = new TreeMap2();
            b.slicers().forEach((k, v) -> ctl.put(controlId(b.page(), k), v.stream().map(FoldCompare::norm).toList()));
            one.put("controls", ctl);
            one.put("filters", filters(b.filters()));
            oldB.add(one);
        }
        List<Map<String, Object>> newB = new ArrayList<>();
        if (sutra.extension("bookmarks") instanceof List<?> l) {
            for (Object o : l) {
                Map<?, ?> m = (Map<?, ?>) o;
                Map<String, Object> one = new LinkedHashMap<>();
                one.put("name", m.get("name"));
                one.put("page", blank((String) m.get("page")));
                Map<String, Object> ctl = new TreeMap2();
                if (m.get("controls") instanceof Map<?, ?> c) {
                    c.forEach((k, v) -> ctl.put(String.valueOf(k), ((List<?>) v).stream().map(FoldCompare::norm).toList()));
                }
                one.put("controls", ctl);
                one.put("filters", canonicalFilters(m.get("filters")));
                newB.add(one);
            }
        }
        same("F-BOOKMARKS", "bookmarks", "the bookmarks", json(oldB), json(newB));
    }

    /** A map that keeps its keys sorted (so two maps compare as text). */
    private static final class TreeMap2 extends java.util.TreeMap<String, Object> {
        private static final long serialVersionUID = 1L;
    }

    // ---- names -------------------------------------------------------------------------------------------------------

    private static String kebab(String s) {
        return ReportMigrator.kebab(s, "p-", 64);
    }

    private String pageId(String oldPage) {
        return kebab(oldPage);
    }

    private Panel panelModel(String id) {
        return Lowering.flatten(sutra.panels()).stream().filter(p -> p.id().equals(id)).findFirst().orElse(null);
    }

    private String visualOf(String panel) {
        for (Report.Page p : old.pages()) {
            for (Report.Visual v : p.visuals()) {
                if (panelId(p.id(), v.id()).equals(panel)) {
                    return v.id();
                }
            }
        }
        return panel;
    }

    private String panelId(String oldPage, String visual) {
        return kebab(oldPage) + "-" + ReportMigrator.kebab(visual, "v-", 40);
    }

    /** Decision 2: {@code <page>_<id>} for a page-scoped slicer, the id for a report-scoped one. */
    private String controlId(String oldPage, String slicer) {
        for (Report.Page p : old.pages()) {
            Report.Visual v = p.visual(slicer);
            if (v != null && "slicer".equals(v.type()) && (oldPage == null || p.id().equals(oldPage) || oldPage.isEmpty())) {
                boolean report = "report".equals(v.format().get("scope"));
                return (report ? "" : kebab(p.id()).replace('-', '_') + "_") + slicer.replaceAll("[^A-Za-z0-9_]+", "_");
            }
        }
        for (Report.Page p : old.pages()) {                                   // a bookmark names a slicer of another page too
            Report.Visual v = p.visual(slicer);
            if (v != null && "slicer".equals(v.type())) {
                return controlId(p.id(), slicer);
            }
        }
        return slicer;
    }

    // ---- pages, panels, controls ---------------------------------------------------------------------------------------

    private void pagesAndPanels() {
        AnalyticPages pages = sutra.extension(AnalyticPages.KEY) instanceof AnalyticPages p ? p : null;
        List<String> oldIds = old.pages().stream().map(p -> pageId(p.id())).toList();
        List<String> newIds = pages == null ? List.of() : pages.pages().stream().map(AnalyticPages.Page::id).toList();
        same("F-PAGES", "pages", "the pages in order", oldIds, newIds);
        if (pages == null) {
            return;
        }
        Map<String, Panel> byId = new LinkedHashMap<>();
        for (Panel p : Lowering.flatten(sutra.panels())) {
            byId.put(p.id(), p);
        }
        for (Report.Page op : old.pages()) {
            AnalyticPages.Page np = pages.page(pageId(op.id()));
            if (np == null) {
                continue;
            }
            String at = "pages[" + op.id() + "]";
            same("F-PAGE-TITLE", at, "the page title", blank(op.title()), blank(np.title()));
            same("F-PAGE-FILTERS", at, "the page's filters", filters(op.filters()), canonicalFilters(np.filters()));
            same("F-PAGE-TOOLTIP", at, "the tooltip page", op.tooltip(), np.tooltip());
            same("F-PAGE-DRILL", at, "the drill-through fields", op.drillThrough() == null ? List.of() : op.drillThrough().fields(), np.drillTarget());
            layout(op, np, at);
            List<String> oldPanels = new ArrayList<>();
            for (Report.Visual v : op.visuals()) {
                if (!"slicer".equals(v.type())) {
                    oldPanels.add(panelId(op.id(), v.id()));
                }
            }
            same("F-PANELS", at, "the panels in order (slicers are controls)", oldPanels, np.panels());
            interactions(op, np, at);
            tiers(op, np, at);
            for (Report.Visual v : op.visuals()) {
                if ("slicer".equals(v.type())) {
                    control(op, v, at + ".visuals[" + v.id() + "]");
                } else if (byId.containsKey(panelId(op.id(), v.id()))) {
                    panel(op, v, byId.get(panelId(op.id(), v.id())), at + ".visuals[" + v.id() + "]");
                }
            }
        }
    }

    private void layout(Report.Page op, AnalyticPages.Page np, String at) {
        String kind = np.layout() instanceof Map<?, ?> m ? (m.get("kind") == null ? "grid" : String.valueOf(m.get("kind"))) : String.valueOf(np.layout() == null ? "grid" : np.layout());
        same("F-PAGE-LAYOUT", at, "the page layout", op.layout(), kind);
    }

    private void interactions(Report.Page op, AnalyticPages.Page np, String at) {
        Map<String, Map<String, String>> expect = new TreeMap<>();
        op.interactions().forEach((src, row) -> {
            Report.Visual sv = op.visual(src);
            if (sv == null || "slicer".equals(sv.type()) || !sv.interacts()) {       // GL1: a visual that does not interact is interact: none, which carries no pairs
                return;
            }
            Map<String, String> r = new TreeMap<>();
            row.forEach((t, how) -> {
                Report.Visual tv = op.visual(t);
                if (tv != null && !"slicer".equals(tv.type())) {
                    r.put(panelId(op.id(), t), how.toLowerCase(Locale.ROOT));
                }
            });
            if (!r.isEmpty()) {
                expect.put(panelId(op.id(), src), r);
            }
        });
        Map<String, Map<String, String>> got = new TreeMap<>();
        for (Panel q : Lowering.flatten(sutra.panels())) {                       // GL1: the matrix is interact.to of each source panel
            if (np.panels().contains(q.id()) && q.options().get("interact") instanceof Map<?, ?> m && m.get("to") instanceof Map<?, ?> to) {
                Map<String, String> r = new TreeMap<>();
                to.forEach((t, how) -> r.put(String.valueOf(t), String.valueOf(how)));
                got.put(q.id(), r);
            }
        }
        same("F-INTERACTIONS", at, "the interactions matrix (between panels)", expect, got);
    }

    private void tiers(Report.Page op, AnalyticPages.Page np, String at) {
        for (String dev : List.of("phone", "tablet")) {
            Report.PhonePage o = old.layouts().getOrDefault(dev, Map.of()).get(op.id());
            Map<String, Object> n = "phone".equals(dev) ? np.phone() : np.tablet();
            if (o == null) {
                if (n != null && !n.isEmpty()) {
                    diff("F-TIER", at + "." + dev, "the new page has a " + dev + " tier the report did not: " + n);
                }
                continue;
            }
            List<String> order = o.order().stream().filter(x -> op.visual(x) != null && !"slicer".equals(op.visual(x).type())).map(x -> panelId(op.id(), x)).toList();
            List<String> hide = o.hide().stream().filter(x -> op.visual(x) != null && !"slicer".equals(op.visual(x).type())).map(x -> panelId(op.id(), x)).toList();
            List<String> wide = o.wide().stream().filter(x -> op.visual(x) != null && !"slicer".equals(op.visual(x).type())).map(x -> panelId(op.id(), x)).toList();
            same("F-TIER-ORDER", at + "." + dev, "the " + dev + " order", order, strings(n, "order"));
            same("F-TIER-HIDE", at + "." + dev, "the " + dev + " hidden panels", hide, strings(n, "hide"));
            same("F-TIER-WIDE", at + "." + dev, "the " + dev + " wide panels", wide, strings(n, "wide"));
            Map<?, ?> span = n != null && n.get("span") instanceof Map<?, ?> m ? m : Map.of();
            for (Map.Entry<String, Integer> e : o.span().entrySet()) {
                Report.Visual v = op.visual(e.getKey());
                if (v == null || "slicer".equals(v.type())) {
                    continue;
                }
                Object got = span.get(panelId(op.id(), e.getKey()));
                if ("phone".equals(dev)) {
                    diff("D-PHONE-SPAN", at + ".phone.span." + e.getKey(), "the phone span (a height of " + e.getValue() + " rows) is the full width (decision 3)");
                    if (!Objects.equals(norm(got), "12")) {
                        diff("F-TIER-SPAN", at + ".phone.span." + e.getKey(), "the phone span is " + got + ", not the full width 12");
                    }
                } else if (!Objects.equals(norm(got), norm(e.getValue()))) {
                    diff("F-TIER-SPAN", at + "." + dev + ".span." + e.getKey(), "the tablet span: old " + e.getValue() + " (grid rows, a height), new " + got + " (a Sutra's span is columns)");
                }
            }
        }
    }

    private static List<String> strings(Map<String, Object> m, String key) {
        List<String> out = new ArrayList<>();
        if (m != null && m.get(key) instanceof List<?> l) {
            l.forEach(x -> out.add(String.valueOf(x)));
        }
        return out;
    }

    // ---- controls ----------------------------------------------------------------------------------------------------

    private void control(Report.Page op, Report.Visual v, String at) {
        controls++;
        String id = controlId(op.id(), v.id());
        Map<String, Object> got = mapExt(Analytic.CONTROLS);
        com.ash.drishtiplatform.rachana.model.Control c = sutra.controls().stream().filter(x -> x.id().equals(id)).findFirst().orElse(null);
        if (c == null) {
            diff("F-CONTROL", at, "the slicer is not a control '" + id + "' of the Sutra");
            return;
        }
        Map<?, ?> x = got.get(id) instanceof Map<?, ?> m ? m : Map.of();
        String mode = String.valueOf(v.format().getOrDefault("mode", "list"));
        String field = v.well("field").isEmpty() ? "" : v.well("field").get(0);
        same("F-CONTROL", at, "the control's field", field, blank((String) x.get("field")));
        same("F-CONTROL", at, "the control's scope", "report".equals(v.format().get("scope")) ? "report" : "page", String.valueOf(x.get("scope") == null ? "page" : x.get("scope")));
        Object sync = v.format().get("syncGroup");
        same("F-CONTROL", at, "the control's sync group", sync == null ? "" : ReportMigrator.kebab(String.valueOf(sync), "g-", 40), blank((String) x.get("sync")));
        same("F-CONTROL", at, "the control's label", v.title() == null || v.title().isBlank() ? field : v.title(), blank(c.label()));
        String kind = String.valueOf(x.get("kind"));
        switch (mode) {
            case "range" -> {
                diff("D-RANGE-CONTROL", at, "a range slicer is a " + kind + " control: lowest and highest value, style, default and options not carried (decision 7)");
                if (!kind.endsWith("-range")) {
                    diff("F-CONTROL", at, "a range slicer is the control kind " + kind);
                }
            }
            case "relative-date" -> same("F-CONTROL", at, "the control's kind", "relative-date", kind);
            case "dropdown" -> {
                same("F-CONTROL", at, "the control's kind", "multi-select", kind);
                same("F-CONTROL", at, "the control's style", "dropdown", blank((String) x.get("style")));
            }
            default -> {
                same("F-CONTROL", at, "the control's kind", "multi-select", kind);
                same("F-CONTROL", at, "the control's style", String.valueOf(v.format().getOrDefault("style", "list")), blank((String) x.get("style")));
            }
        }
        if (!"range".equals(mode) && v.format().get("default") != null) {
            same("F-CONTROL", at, "the control's default", norm(v.format().get("default")), c.defaultValue() == null ? norm(x.get("default")) : c.defaultValue());
        }
        if (!"range".equals(mode) && v.format().get("options") != null) {
            diff("F-SLICER-OPTIONS", at, "the slicer's own list of choices (format.options) is not carried: a control reads its values from the model's field");
        }
        for (String k : v.format().keySet()) {
            if (!Set.of("mode", "style", "scope", "syncGroup", "default", "options").contains(k)) {
                diff("F-SLICER-FORMAT", at, "the slicer format key '" + k + "' is not carried");
            }
        }
    }

    // ---- panels ------------------------------------------------------------------------------------------------------

    private void panel(Report.Page op, Report.Visual v, Panel p, String at) {
        panels++;
        Kinds k = Kinds.of(v.type());
        boolean host = k == null;
        String type = v.type();
        String expectKind = host ? "rupaka." + type : k.kind();
        String gotKind = host && p.options().get(com.ash.drishtiplatform.rachana.model.Effects.HOST_KIND) instanceof com.ash.drishtiplatform.rachana.model.HostKind hk ? hk.kind() : p.kind().id();
        same("F-KIND", at, "the panel kind", expectKind, gotKind);
        if (!host && k.type() != null) {
            same("F-KIND", at, "the chart type", k.type(), String.valueOf(p.options().get("type")));
        }
        if (!host) {
            k.extra().forEach((key, val) -> same("F-KIND", at, "the option " + key, String.valueOf(val), String.valueOf(p.options().get(key))));
        }
        if (!"button".equals(type)) {
            same("F-TITLE-PANEL", at, "the panel title", blank(v.title()), blank(p.title()));
        }
        Map<String, Object> place = new LinkedHashMap<>();
        place.put("x", v.at().x());
        place.put("y", v.at().y());
        place.put("w", v.at().w());
        place.put("h", v.at().h());
        if (!json(place).equals(json(p.options().get("at")))) {
            if (!fits(place)) {
                diff("D-SNAP", at, "the place " + json(place) + " does not fit the 12-column grid and snaps to " + json(p.options().get("at")) + " (decision 4)");
            } else {
                diff("F-PLACE", at, "the place: old " + json(place) + ", new " + json(p.options().get("at")));
            }
        }
        if (!blank(v.alt()).isEmpty() || !host) {                       // a host kind's manifest gives a panel with no alt its own default words
            same("F-ALT", at, "the text alternative", blank(v.alt()), blank((String) p.options().get("alt")));
        }
        same("F-HIERARCHY", at, "the hierarchy", blank(v.hierarchy()), blank((String) p.options().get("hierarchy")));
        same("F-INTERACTS", at, "interacts", v.interacts(), !(p.options().get("interact") instanceof Map<?, ?> in && "none".equals(in.get("as"))) && !"none".equals(p.options().get("interact")));   // GL1: interact: none
        if (v.drillThrough() != null) {
            Map<String, Object> to = new LinkedHashMap<>();
            to.put("page", pageId(v.drillThrough().page()));
            if (v.drillThrough().field() != null && !v.drillThrough().field().isBlank()) {
                to.put("field", v.drillThrough().field());
            }
            same("F-DRILL-TO", at, "the drill-through", json(to), json(p.options().get("drill-to")));
        }
        same("F-TOOLTIP", at, "the tooltip page", v.tooltip() == null ? "" : pageId(v.tooltip()), blank((String) p.options().get("tooltip")));
        if (!v.format().isEmpty() || p.options().get("format") != null) {
            same("F-FORMAT", at, "the format", json(v.format()), json(p.options().get("format") == null ? Map.of() : p.options().get("format")));
        }
        if ("text".equals(type)) {
            same("F-TEXT", at, "the text", blank(v.text()), blank((String) p.options().get("text")));
        }
        if (host) {
            hosted(op, v, p, at);
        } else if (queries.containsKey(p.id())) {
            plan(op, v, p, at);
        }
    }

    private static boolean fits(Map<String, Object> g) {
        int x = (Integer) g.get("x"), y = (Integer) g.get("y"), w = (Integer) g.get("w"), h = (Integer) g.get("h");
        return x >= 0 && x <= 11 && w >= 1 && w <= 12 && x + w <= 12 && y >= 0 && h >= 1 && h <= 40;
    }

    /** A hosted panel is carried as written; its query is the host kind's own (SPEC 2.14.6), so the carried options are what is compared. */
    private void hosted(Report.Page op, Report.Visual v, Panel p, String at) {
        hosted++;
        if (HOSTED_DOCUMENTED.contains(v.type())) {
            diff("D-HOSTED", at, "the " + v.type() + " stays a hosted panel; its query is the host's (decision 9)");
        }
        Map<String, Object> wells = new LinkedHashMap<>();
        v.wells().forEach((w, l) -> {
            if (!l.isEmpty() && !"field".equals(w)) {
                wells.put(w, l);
            }
        });
        Object got = p.options().get("wells");
        if (!wells.isEmpty() || got != null) {
            same("F-HOSTED-WELLS", at, "the carried wells", json(wells), json(got == null ? Map.of() : got));
        }
        same("F-HOSTED-FILTERS", at, "the carried filters", filters(v.filters()), canonicalFilters(p.options().get("filters")));
        String sort = v.sort() == null ? "" : v.sort().by() + (v.sort().desc() ? " desc" : " asc");
        List<?> ns = p.options().get(com.ash.drishtiplatform.rachana.analytic.PanelKeys.QUERY_SORT) instanceof List<?> l ? l : List.of();
        same("F-HOSTED-SORT", at, "the carried sort", sort, ns.isEmpty() ? "" : ((Map<?, ?>) ns.get(0)).get("by") + (Boolean.TRUE.equals(((Map<?, ?>) ns.get(0)).get("desc")) ? " desc" : " asc"));
        same("F-HOSTED-LIMIT", at, "the carried limit", v.limit() == null ? "" : norm(v.limit()), p.options().get(com.ash.drishtiplatform.rachana.analytic.PanelKeys.QUERY_LIMIT) == null ? ""
                : norm(p.options().get(com.ash.drishtiplatform.rachana.analytic.PanelKeys.QUERY_LIMIT)));
    }

    // ---- filters, sort -------------------------------------------------------------------------------------------------

    private static String filters(List<Report.Filter> list) {
        List<String> out = new ArrayList<>();
        for (Report.Filter f : list) {
            out.add(canonical(f.field(), f.op(), f.values(), f.n(), f.by(), f.dir()));
        }
        return String.join(" & ", out);
    }

    private static String canonical(String field, String op, List<?> values, Object n, String by, String dir) {
        if ("top".equals(op)) {
            return field + " top " + norm(n) + " by " + by + " " + (dir == null || dir.isBlank() ? "desc" : dir);
        }
        return field + " " + op + " " + (values == null ? List.of() : values.stream().map(FoldCompare::norm).toList());
    }

    private static String canonicalFilters(Object o) {
        List<String> out = new ArrayList<>();
        if (o instanceof List<?> l) {
            for (Object f : l) {
                Map<?, ?> m = (Map<?, ?>) f;
                out.add(canonical(String.valueOf(m.get("field")), String.valueOf(m.get("op")), m.get("values") instanceof List<?> v ? v : List.of(), m.get("n"), (String) m.get("by"),
                        (String) m.get("dir")));
            }
        }
        return String.join(" & ", out);
    }

    // ---- the query plan -------------------------------------------------------------------------------------------------

    @SuppressWarnings("unchecked")
    private void plan(Report.Page op, Report.Visual v, Panel p, String at) {
        Map<String, Object> q = queries.get(p.id());
        Map<String, Object> mq = (Map<String, Object>) q.get("mq");
        Map<String, Object> select = (Map<String, Object>) mq.get("select");
        VisualQueries.Built built = null;
        Dataset own = bound == null ? ds : bound.homes().get(old.datasetOf(v)).flat();                // a visual with a dataset of its own reads that table
        if (ds != null) {
            try {
                VisualQueries.TopValues top = (field, n, by, desc, ctx, from, to) -> List.of(TOP_MARK + field + "|" + n + "|" + by + "|" + (desc ? "desc" : "asc"));
                built = bound == null ? VisualQueries.build(old, op, FieldParams.resolve(v, params, Map.of()), FoldTime.old(old, ReportState.of(JSON.createObjectNode())), ds, BiReportProperties.defaults(), top)
                        : VisualQueries.build(old, op, FieldParams.resolve(v, params, Map.of()), FoldTime.old(old, ReportState.of(JSON.createObjectNode())), own, BiReportProperties.defaults(), top, bound.sets());
            } catch (RuntimeException e) {
                diff("F-OLD-QUERY", at, "the old path cannot build the query: " + e.getMessage());
                return;
            }
        }
        plans++;
        if (built != null) {                                                                // the new side is what the production host asks for the lowered query (G4-6)
            Map<String, Object> host;
            try {
                LoweredHost.Slots chosen = new LoweredHost.Slots(Map.of(), Map.of(), List.of(), Map.of(), LoweredHost.params(paramControls, params, Map.of()));         // the defaults of the parameters
                host = LoweredHost.query(q, own, p, chosen, BiReportProperties.defaults(), FoldTime.HOST);
            } catch (RuntimeException e) {
                diff("F-NEW-QUERY", at, "the host function refuses the lowered query: " + e.getMessage());
                return;
            }
            newSide(host, (Map<String, Object>) q.get("mq"), built, v, at);
        }
        slots(op, v, p, q, at);
    }

    @SuppressWarnings("unchecked")
    private void newSide(Map<String, Object> host, Map<String, Object> mq, VisualQueries.Built built, Report.Visual v, String at) {
        Map<String, Object> hostSelect = (Map<String, Object>) host.get("select");
        List<String> fields = (List<String>) hostSelect.get("fields");
        List<String> measures = (List<String>) hostSelect.get("measures");
        // dates: what the host asks after it has worked out the time rules, against what the old path asks after the report's as-of rule (both end in AsOfRule.day)
        Map<String, Object> time = host.get("time") instanceof Map<?, ?> t ? (Map<String, Object>) t : Map.of();
        ModelQuery old = built.query();
        List<String> shortFields = fields;
        same("F-QUERY-FIELDS", at, "the query's fields", old.fields(), shortFields);
        if (!old.measures().equals(measures)) {
            List<String> extra = new ArrayList<>(old.measures());
            extra.removeAll(measures);
            if (!extra.isEmpty() && measures.equals(old.measures().subList(0, Math.min(measures.size(), old.measures().size()))) && ruleOnly(v, extra)) {
                diff("F-QUERY-RULE-MEASURES", at, "the old query also asks for " + extra + ", the measures its conditional rules test; the lowered query does not");
            } else {
                diff("F-QUERY-MEASURES", at, "the query's measures: old " + old.measures() + ", new " + measures);
            }
        }
        // filters: the order of a conjunction is not a difference; a top filter is the host's first step
        List<String> oldF = new ArrayList<>();
        List<String> oldTop = new ArrayList<>();
        for (ModelQuery.Filter f : old.filters()) {
            if ("in".equals(f.op()) && f.values().size() == 1 && String.valueOf(f.values().get(0)).startsWith(TOP_MARK)) {
                oldTop.add(String.valueOf(f.values().get(0)).substring(TOP_MARK.length()));
            } else {
                oldF.add(canonical(f.field(), f.op(), f.values(), null, null, null));
            }
        }
        List<String> newF = new ArrayList<>();
        List<String> newTop = new ArrayList<>();
        for (Object o : (List<Object>) host.get("where")) {
            Map<?, ?> m = (Map<?, ?>) o;
            if ("top".equals(m.get("op"))) {
                newTop.add(m.get("field") + "|" + m.get("n") + "|" + m.get("by") + "|" + m.get("dir"));
            } else {
                newF.add(canonical(String.valueOf(m.get("field")), String.valueOf(m.get("op")), m.get("values") instanceof List<?> l ? l : List.of(), null, null, null));
            }
        }
        for (Object o : (List<Object>) host.get("having")) {                                 // the host moved a filter on a measure to having: the old path keeps it a filter
            Map<?, ?> m = (Map<?, ?>) o;
            newF.add(canonical(String.valueOf(m.get("measure")), String.valueOf(m.get("op")), m.get("values") instanceof List<?> l ? l : List.of(), null, null, null));
        }
        same("F-QUERY-FILTERS", at, "the query's filters", new TreeSet<>(oldF).toString() + oldF.size(), new TreeSet<>(newF).toString() + newF.size());
        same("F-QUERY-TOP", at, "the top-N filters", new TreeSet<>(oldTop).toString(), new TreeSet<>(newTop).toString());
        // order: the host's (the query's own sort, else SPEC 2.14.7's rule) against the old path's
        List<String> oldSort = old.orderBy().stream().map(x -> x.by() + (x.desc() ? " desc" : " asc")).toList();
        List<String> newSort = new ArrayList<>();
        for (Object o : (List<Object>) host.get("sort")) {
            Map<?, ?> m = (Map<?, ?>) o;
            newSort.add(m.get("by") + (Boolean.TRUE.equals(m.get("desc")) ? " desc" : " asc"));
        }
        if (((List<?>) mq.get("sort")).isEmpty() && v.sort() == null) {
            if (!oldSort.equals(newSort)) {
                diff("F-QUERY-ORDER", at, "no sort is written: the host's rule of SPEC 2.14.7 gives " + newSort + ", the old path gave " + oldSort + " (" + v.type() + ")");
            }
        } else {
            same("F-QUERY-ORDER", at, "the query's explicit order", oldSort, newSort);
        }
        // limit: explicit on both sides, else the host's default by kind (G4-1: 500 / 1,000 / 20,000 and the rest)
        Object nl = mq.get("limit");
        if (v.limit() != null || nl != null) {
            same("F-QUERY-LIMIT", at, "the query's limit", v.limit() == null ? "" : norm(v.limit()), nl == null ? "" : norm(nl));
        } else {
            same("F-QUERY-LIMIT-DEFAULT", at, "the query's default limit", old.limit(), host.get("limit"));
        }
        String oldFrom = old.from() == null ? "" : old.from().toString();
        String oldTo = old.to() == null ? "" : old.to().toString();
        Object window = time.get("window");
        String nf = window instanceof Map<?, ?> w ? blank((String) w.get("from")) : "";
        String nt = window instanceof Map<?, ?> w ? blank((String) w.get("to")) : "";
        same("F-QUERY-DATES", at, "the query's dates", oldFrom + ".." + oldTo, nf + ".." + nt);
        same("F-QUERY-MODEL", at, "the query's model", this.old.model() != null ? tableForm(blank(this.old.model())) : bound != null ? "table:" + this.old.datasetOf(v) : "", blank((String) mq.get("model")));
    }

    private boolean ruleOnly(Report.Visual v, List<String> extra) {
        if (!(v.format().get("rules") instanceof List<?> rules)) {
            return false;
        }
        Set<String> on = new LinkedHashSet<>();
        rules.forEach(r -> {
            if (r instanceof Map<?, ?> m && m.get("on") != null) {
                on.add(String.valueOf(m.get("on")));
            }
        });
        return on.containsAll(extra);
    }

    // ---- what reaches a query at run time -------------------------------------------------------------------------------

    @SuppressWarnings("unchecked")
    private void slots(Report.Page op, Report.Visual v, Panel p, Map<String, Object> q, String at) {
        // controls: the slicers that reach this visual in the old path, against the control slots of the lowered query
        Set<String> oldCtl = new TreeSet<>();
        Set<String> noneCtl = new TreeSet<>();
        for (Report.Page sp : old.pages()) {
            for (Report.Visual s : sp.visuals()) {
                if (!"slicer".equals(s.type()) || s.well("field").isEmpty()) {
                    continue;
                }
                boolean onThisPage = sp.id().equals(op.id());
                boolean sync = s.format().get("syncGroup") != null && op.visuals().stream().anyMatch(x -> "slicer".equals(x.type()) && s.format().get("syncGroup").equals(x.format().get("syncGroup")) && !x.id().equals(s.id()));
                if (!(onThisPage || "report".equals(s.format().get("scope")) || sync)) {
                    continue;
                }
                if (onThisPage && "none".equals(op.interaction(s.id(), v.id()))) {
                    noneCtl.add(controlId(sp.id(), s.id()));
                    continue;
                }
                oldCtl.add(controlId(sp.id(), s.id()));
            }
        }
        Set<String> newCtl = new TreeSet<>();
        for (Object o : (List<Object>) q.get("slots")) {
            Map<?, ?> s = (Map<?, ?>) o;
            if ("control".equals(s.get("kind"))) {
                newCtl.add(String.valueOf(s.get("control")));
            }
        }
        Set<String> extra = new TreeSet<>(newCtl);
        extra.removeAll(oldCtl);
        Set<String> missing = new TreeSet<>(oldCtl);
        missing.removeAll(newCtl);
        Set<String> otherPage = new TreeSet<>(extra);
        otherPage.removeAll(noneCtl);
        if (!missing.isEmpty()) {
            diff("F-SLOT-CONTROL-MISSING", at, "the controls " + missing + " reach this visual in the old path, not in the lowered query");
        }
        Set<String> ofOtherPage = new TreeSet<>();
        for (String c : otherPage) {
            ofOtherPage.add(c);
        }
        if (!ofOtherPage.isEmpty()) {
            diff("F-SLOT-CONTROL-SCOPE", at, "the controls " + ofOtherPage + " (page-scoped, of another page) are slots of this query, but did not reach this visual in the old path");
        }
        Set<String> dropped = new TreeSet<>(extra);
        dropped.retainAll(noneCtl);
        if (!dropped.isEmpty()) {
            diff("F-SLOT-CONTROL-INTERACTION", at, "the page's interaction 'none' from the slicers " + dropped + " to this visual is gone: the control still filters it");
        }
        // marks selected on other visuals of the page
        Set<String> oldSel = new TreeSet<>();
        if (v.interacts()) {
            for (Report.Visual s : op.visuals()) {
                VisualCatalogue.Type t = VisualCatalogue.type(s.type());
                if (s == v || "slicer".equals(s.type()) || !s.interacts() || t == null || Set.of("static", "entity", "board").contains(t.group()) || s.wells().isEmpty()
                        || ReportMigrator.HOST_TYPES.contains(s.type())) {   // the old painter gave a selection from no host kind (Perspective: V.dataTable all=true; Vega-Lite: no onMark; Python: none)
                    continue;
                }
                String how = op.interaction(s.id(), v.id());
                if (!"none".equals(how)) {
                    oldSel.add(panelId(op.id(), s.id()) + ":" + (how == null ? "filter" : how));
                }
            }
        }
        Set<String> newSel = new TreeSet<>();
        for (Object o : (List<Object>) q.get("slots")) {
            Map<?, ?> s = (Map<?, ?>) o;
            if ("selection".equals(s.get("kind"))) {
                newSel.add(s.get("from") + ":" + s.get("mode"));
            }
        }
        same("F-SLOT-SELECTION", at, "the marks of other panels that reach this one", oldSel, newSel);
        // drill-down and drill-through
        boolean oldDrill = v.hierarchy() != null && !v.hierarchy().isBlank();
        boolean newDrill = ((List<Object>) q.get("slots")).stream().anyMatch(o -> "drill-down".equals(((Map<?, ?>) o).get("kind")));
        same("F-SLOT-DRILL", at, "the drill-down path", oldDrill, newDrill);
        List<String> oldArgs = op.drillThrough() == null ? List.of() : op.drillThrough().fields();
        List<String> newArgs = new ArrayList<>();
        for (Object o : (List<Object>) q.get("slots")) {
            if ("drill-through".equals(((Map<?, ?>) o).get("kind"))) {
                newArgs.add(String.valueOf(((Map<?, ?>) o).get("field")));
            }
        }
        same("F-SLOT-DRILL-THROUGH", at, "the drill-through values that reach this visual", oldArgs, newArgs);
    }
}
