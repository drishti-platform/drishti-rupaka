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

import com.ash.drishtiplatform.api.analytics.ModelQuery;
import com.ash.drishtiplatform.api.error.DrishtiException;
import com.ash.drishtiplatform.api.error.ErrorCode;
import com.ash.drishtiplatform.api.kernel.security.Principal;
import com.ash.drishtiplatform.framework.identity.items.ItemStore;
import com.ash.drishtiplatform.framework.server.analytics.host.query.DatasetService;
import com.ash.drishtiplatform.framework.server.analytics.host.runs.RunQuestionSource;
import com.ash.drishtiplatform.framework.server.items.ItemService;
import com.ash.drishtiplatform.framework.server.model.dataset.Dataset;
import com.ash.drishtiplatform.framework.server.model.dataset.DatasetParser;
import com.ash.drishtiplatform.framework.server.model.layer.ImplicitModels;
import com.ash.drishtiplatform.framework.server.model.mq.QueryMeta;
import com.ash.drishtiplatform.framework.server.model.mq.QueryResult;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Reports for the people who use them (ARCHITECTURE.md §28 › Rūpaka: the original design and every phase as built, section 8): finds the report item the caller may read, parses and checks it against its dataset, and
 * answers one visual's query at a time, under the page's interaction state, through the dataset query engine as that caller: their row rules, their
 * masks. A report is read with the grants of whoever published it: a reader needs the report, not the dataset's catalogue entry (the engine still
 * applies the reader's own rows and masks).
 */
public final class BiReportService implements RunQuestionSource {

    private static final ObjectMapper JSON = new ObjectMapper();

    /** A report with what is needed to use it. */
    private record Loaded(ItemStore.Item item, ReportParser.Result parsed, ItemStore.Item datasetItem, Dataset dataset, List<ReportParser.Problem> problems, DatasetSet sets,
            Map<String, com.ash.drishtiplatform.framework.server.model.layer.ModelDef.Parameter> params, String text, Map<String, String> tables) {

        /** The dataset one visual reads: its own when it names one, else the report's. */
        DatasetSet.Entry of(Report.Visual v) {
            return sets.of(parsed.report().datasetOf(v));
        }
    }

    private final ItemService bi;
    private final DatasetService datasets;
    private final BiReportProperties props;
    @com.ash.drishtiplatform.api.kernel.module.EngineWide("how many answers each way of serving has given since start: a counter of the service, never of a person")
    private final Map<String, java.util.concurrent.atomic.LongAdder> servedCount = new java.util.concurrent.ConcurrentHashMap<>();
    private volatile com.ash.drishtiplatform.framework.server.model.mq.ModelCatalog catalog;
    private volatile com.ash.drishtiplatform.framework.server.analytics.host.mq.MqService mq;

    /**
     * Wired once at start: the model layer a report is served from. A report on a model is served as the Sutra it migrates to ({@link SutraPlans}), its queries asked by
     * {@link LoweredHost} of the model layer as the reader; without it (a unit test of one service) the report is served as it was.
     */
    public void serving(com.ash.drishtiplatform.framework.server.model.mq.ModelCatalog catalog, com.ash.drishtiplatform.framework.server.analytics.host.mq.MqService mq) {
        this.catalog = catalog;
        this.mq = mq;
    }

    private volatile java.util.function.Function<String, java.util.Optional<java.time.Instant>> staleSince = kind -> java.util.Optional.empty();

    /** Where the {@code staleSince} mark comes from: the kernel API's (preview) {@code Freshness}, wired by the configuration; none wired, no mark. */
    public void staleSince(java.util.function.Function<String, java.util.Optional<java.time.Instant>> staleSince) {
        this.staleSince = staleSince;
    }

    /**
     * The marks the server gives an answer (the names the linked and live UI reads from {@code marks}): {@code asOf} (the date the figures are as of, ISO), {@code count} (the rows
     * in all) and, when a source behind the visual's tables is past its {@code stale-after}, {@code staleSince} (epoch milliseconds: the oldest last update among them).
     */
    private Map<String, Object> marksOf(Prepared pre, int rows, Integer total) {
        return LoweredHost.marks(pre.lowered().time(), pre.dataset().tables().values().stream().map(Dataset.Table::kind).toList(), staleSince, rows, total);
    }

    /**
     * The marks an answer carries when the engine cut it, under the names of the engine's {@code ScaleMarks.Names} (a test holds them equal; the module does not reach the engine's package):
     * {@code partial} (with {@code cap}, {@code rowsSeen}, {@code cut}, {@code reason}, {@code why}) when the visual's row limit left rows out, and {@code thinned} (false: this path
     * draws every row it returns, it thins none). The server computes them; the page only shows them.
     */
    static Map<String, Object> scaleMarked(Map<String, Object> marks, LoweredHost.Fit fit) {
        Map<String, Object> out = new LinkedHashMap<>(marks);
        boolean cut = fit.total() != null && fit.limit() != null && fit.total() > fit.limit();
        out.put("partial", cut);
        if (cut) {
            out.put("cap", (long) fit.limit());
            out.put("rowsSeen", (long) fit.total());
            out.put("cut", "only the first " + fit.limit() + " of " + fit.total() + " rows are shown");
            out.put("reason", "row-cap");
            out.put("why", "a request returns at most " + fit.limit() + " rows (the row cap)");
        }
        out.put("thinned", false);
        return out;
    }

    /** How many answers each way of serving has given since start: {@code sutra}, {@code statement} and one count per {@code old:<reason>} ({@link OldBuilder}, none left). */
    public Map<String, Long> servedCounts() {
        Map<String, Long> out = new java.util.TreeMap<>();
        servedCount.forEach((k, v) -> out.put(k, v.sum()));
        return out;
    }

    public BiReportService(ItemService bi, DatasetService datasets, BiReportProperties props) {
        this.bi = bi;
        this.datasets = datasets;
        this.props = props;
    }

    // ---- resolving ---------------------------------------------------------------------------------------------------

    private ItemStore.Item reportItem(Principal p, String id) {
        ItemStore.Item i = bi.readableItem(p, id);
        if (!"report".equals(i.kind())) {
            throw new DrishtiException(ErrorCode.BI_NOT_FOUND, "'" + id + "' is not a report");
        }
        return i;
    }

    /**
     * The dataset a report names: by catalogue id, shipped file name, the dataset's own name or its title. A report someone published reads its dataset with its
     * publisher's grants ({@code viaPublished}: any published dataset); a draft, and the designer's lookups, find only the datasets the caller may read themselves, so
     * a report cannot be used to reach a dataset the catalogue hides from its author.
     */
    ItemStore.Item datasetFor(Principal p, String ref, boolean viaPublished) {
        if (ref == null || ref.isBlank()) {
            throw new DrishtiException(ErrorCode.REPORT_DATASET, "the report names no dataset");
        }
        List<ItemStore.Item> pool = viaPublished ? bi.allDatasets() : bi.datasetItems(p);
        for (ItemStore.Item i : pool) {
            if (i.id().equals(ref) || i.id().equals("file:dataset:" + ref)) {
                return i;
            }
        }
        for (ItemStore.Item i : pool) {
            if (i.title().equalsIgnoreCase(ref) || ref.equals(declaredName(p, i))) {
                return i;
            }
        }
        try {
            ItemStore.Item mine = bi.readableItem(p, ref);
            if ("dataset".equals(mine.kind()) || "table".equals(mine.kind())) {
                return mine;
            }
        } catch (DrishtiException e) {
            // not an item the caller can read: the refusal below
        }
        throw new DrishtiException(ErrorCode.REPORT_DATASET, "no dataset '" + ref + "' (a catalogue id, a file name such as trades-basic, or the dataset's name)");
    }

    private String declaredName(Principal p, ItemStore.Item i) {
        DatasetParser.Result r = DatasetParser.parse(bi.bodyFor(p, i));
        return r.dataset() == null ? "" : r.dataset().name();
    }

    /**
     * The declared name of the table a report's {@code dataset:} names (a catalogue id, a file name, the name or the title), remembered in {@code tables} as the report writes it:
     * the migrator writes {@code model: table:<name>}, the one reference the model layer binds the table's implicit model by.
     */
    private String tableNamed(Principal p, String ref, boolean viaPublished, Map<String, String> tables) {
        String name = declaredName(p, datasetFor(p, ref, viaPublished));
        if (name.isBlank()) {
            throw new DrishtiException(ErrorCode.REPORT_DATASET, "'" + ref + "' is not a table");
        }
        tables.put(ref, name);
        return name;
    }

    private Loaded load(Principal p, ItemStore.Item item, String yaml, boolean viaPublished) {
        ReportParser.Result parsed = ReportParser.parse(yaml);
        List<ReportParser.Problem> problems = new ArrayList<>(parsed.problems());
        ItemStore.Item dsItem = null;
        Dataset ds = null;
        DatasetSet sets = new DatasetSet();
        Map<String, String> tables = new LinkedHashMap<>();
        Report report = parsed.report();
        String model = report == null ? null : report.model();
        boolean onTable = report != null && model == null && !report.dataset().isBlank();      // "dataset:" is a table: the report reads the table's implicit model
        if (onTable) {
            try {
                model = ImplicitModels.TABLE_PREFIX + tableNamed(p, report.dataset(), viaPublished, tables);
            } catch (DrishtiException e) {
                problems.add(ReportParser.error(e.errorCode().code(), "dataset", e.getMessage()));
                return new Loaded(item, parsed, null, null, problems, sets, Map.of(), yaml, tables);
            }
        }
        if (model == null) {
            return new Loaded(item, parsed, null, null, problems, sets, Map.of(), yaml, tables);
        }
        String consumer = viaPublished && item != null ? item.id() : null;      // the published text: a reader without read on the model asks within its envelope
        Map<String, com.ash.drishtiplatform.framework.server.model.layer.ModelDef.Parameter> params = Map.of();
        try {
            ds = consumer == null ? datasets.modelDataset(p, model) : datasets.modelDataset(p, model, consumer);
            params = datasets.modelParameters(p, model, consumer);             // field parameters a well may name (param.<name>, 2.6.0)
            Map<String, String> define = new LinkedHashMap<>();
            for (Report.LocalMeasure lm : report.measures().values()) {
                if (ds.measures().containsKey(lm.name())) {
                    problems.add(ReportParser.error("DRS-9154", "measures." + lm.name(), "'" + lm.name() + "' is a measure of the model: a report's own measure takes another name"));
                } else {
                    define.put(lm.name(), lm.expr());
                }
            }
            ds = withLocal(ds, report.measures().values().stream().filter(x -> define.containsKey(x.name())).toList());
            dsItem = DatasetService.modelRef(model, consumer, define, report.perspective());
            sets.put(report.dataset(), new DatasetSet.Entry(dsItem, ds));
        } catch (DrishtiException e) {
            problems.add(ReportParser.error(e.errorCode().code(), onTable ? "dataset" : "model", e.getMessage()));
        }
        if (ds != null) {
            for (String ref : report.datasets()) {
                if (sets.of(ref) != null) {
                    continue;
                }
                if (!onTable) {
                    problems.add(ReportParser.error("DRS-9141", "dataset", "a visual of a report on a model reads that model; '" + ref + "' is another dataset (add it to the model)"));
                    continue;
                }
                try {                                                           // a visual's own table: its implicit model, bound for that panel alone
                    String own = ImplicitModels.TABLE_PREFIX + tableNamed(p, ref, viaPublished, tables);
                    sets.put(ref, new DatasetSet.Entry(DatasetService.modelRef(own, consumer), consumer == null ? datasets.modelDataset(p, own) : datasets.modelDataset(p, own, consumer)));
                } catch (DrishtiException e) {
                    problems.add(ReportParser.error(e.errorCode().code(), "dataset", "visual dataset '" + ref + "': " + e.getMessage()));
                }
            }
            problems.addAll(ReportValidator.validate(report, ds, sets));
            problems.addAll(FieldParams.check(report, ds, params));
            problems.addAll(StatementSpec.checkParams(report, params.keySet()));      // {param.nope} in a statement (QA2-02)
        }
        return new Loaded(item, parsed, dsItem, ds, problems, sets, params, yaml, tables);
    }

    /**
     * The kinds the report's datasets read, for Drishti*net's routing of a report to the node that holds them (CLUSTER_GUIDE.md › Drishti*net: many servers, one Drishti, section 8);
     * empty when the report is not here or cannot be read.
     */
    public java.util.Set<String> kinds(Principal p, String id) {
        try {
            Loaded l = loadItem(p, id);
            java.util.Set<String> out = new java.util.TreeSet<>();
            java.util.List<Dataset> sets = new ArrayList<>();
            if (l.dataset() != null) {
                sets.add(l.dataset());
            }
            if (l.sets() != null) {
                l.sets().all().values().forEach(e -> {
                    if (e.dataset() != null) {
                        sets.add(e.dataset());
                    }
                });
            }
            sets.forEach(d -> d.tables().values().forEach(t -> {
                if (t.kind() != null && !t.kind().isBlank()) {
                    out.add(t.kind());
                }
            }));
            return out;
        } catch (RuntimeException e) {
            return java.util.Set.of();
        }
    }

    private Loaded loadItem(Principal p, String id) {
        ItemStore.Item item = reportItem(p, id);
        String body = bi.bodyFor(p, item);
        return load(p, item, body, body.equals(bi.publishedBody(item)));            // the published text reads with its publisher's grants; a draft only with the caller's own
    }

    private static boolean ok(List<ReportParser.Problem> problems) {
        return problems.stream().noneMatch(ReportParser.Problem::error);
    }

    // ---- the API -----------------------------------------------------------------------------------------------------

    /**
     * The report as the page gets it: its model, and for each visual of the static group the painter draws from the visual alone (a text) its view and {@code paintedBy: sutra}
     * (the page asks no question for such a visual, so the answer to the report is where its view travels).
     */
    @SuppressWarnings("unchecked")
    static Map<String, Object> withStaticViews(Report report) {
        Map<String, Object> m = report.toMap();
        if (!(m.get("pages") instanceof List<?> pages)) {
            return m;
        }
        for (int i = 0; i < pages.size() && i < report.pages().size(); i++) {
            if (!(pages.get(i) instanceof Map<?, ?> page) || !(page.get("visuals") instanceof List<?> vs)) {
                continue;
            }
            for (int j = 0; j < vs.size() && j < report.pages().get(i).visuals().size(); j++) {
                Report.Visual v = report.pages().get(i).visuals().get(j);
                if (!(vs.get(j) instanceof Map<?, ?> vm)) {
                    continue;
                }
                Map<String, Object> visual = (Map<String, Object>) vm;
                visual.putAll(staticView(v));
            }
        }
        return m;
    }

    /**
     * What the painter draws a visual of the static group from, with no question: {@code view} and {@code paintedBy: sutra} for a text and a host visual that asks none (image, button,
     * entity view, tile, python, decomposition); {@code viewError} in words for one whose host panel cannot be made; {@code paintedBy: old:<TYPE>} for a static visual still old-painted;
     * empty for a visual that asks a question.
     */
    static Map<String, Object> staticView(Report.Visual v) {
        Map<String, Object> out = new LinkedHashMap<>();
        if ("text".equals(v.type())) {
            out.put("view", SutraViews.textView(v).view());
            out.put("paintedBy", OldPainter.SUTRA);
        } else if (SutraViews.VISUAL_ALONE.contains(v.type())) {
            try {
                out.put("view", SutraViews.hostView(v).view());
                out.put("paintedBy", OldPainter.SUTRA);
            } catch (IllegalStateException e) {
                out.put("viewError", e.getMessage());                    // said in words on the visual by the page; one bad visual never blanks the report
            }
        } else if (OldPainter.of(v.type()).isPresent() && VisualCatalogue.type(v.type()) != null && "static".equals(VisualCatalogue.type(v.type()).group())) {
            out.put("paintedBy", OldPainter.of(v.type()).get().painted());   // a static visual still old-painted: the server names the painter, the page obeys
        }
        return out;
    }

    /** The answer of a draft's or a stored report's visual that asks no question: its view (see {@link #staticView}), or null when the visual asks one. */
    private Map<String, Object> staticAnswer(Principal p, String id, String yaml, String pageId, String visualId) {
        Loaded l;
        if (yaml != null) {
            bi.requirePower(p, com.ash.drishtiplatform.rupaka.RupakaPermissions.AUTHOR);
            l = load(p, null, yaml, false);
        } else {
            l = loadItem(p, id);
        }
        Report report = l.parsed().report();
        Report.Page page = report == null ? null : report.page(pageId);
        Report.Visual v = page == null ? null : page.visual(visualId);
        Map<String, Object> view = v == null ? Map.of() : staticView(v);
        if (view.isEmpty()) {
            return null;
        }
        Map<String, Object> out = new LinkedHashMap<>(view);
        out.put("visual", v.id());
        return out;
    }

    /** One report: its model, its problems and its dataset's model (tables, columns, measures, hierarchies) as this caller sees them. */
    public Map<String, Object> get(Principal p, String id) {
        Loaded l = loadItem(p, id);
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("id", l.item().id());
        m.put("title", l.item().title());
        m.put("description", l.item().description());
        m.put("status", l.item().status());
        m.put("shipped", com.ash.drishtiplatform.framework.server.items.ItemFolder.isShipped(l.item().id()));
        m.put("sample", l.item().tags().contains(com.ash.drishtiplatform.framework.server.items.ItemFolder.SAMPLE_TAG));
        List<ReportParser.Problem> all = new ArrayList<>(l.problems());
        TileCheck tc = tiles == null || l.parsed().report() == null || !l.parsed().report().hasBoard() ? null : tiles.apply(p, l.parsed().report());
        if (tc != null) {
            all.addAll(tc.problems());                                       // board pages (R7): what each tile names, checked for this caller
        }
        if (themes != null && l.parsed().report() != null) {
            all.addAll(themes.problems(p, l.parsed().report()));
        }
        m.put("valid", ok(all));
        m.put("problems", all.stream().map(ReportParser.Problem::toMap).toList());
        if (l.parsed().report() != null) {
            m.put("report", withStaticViews(l.parsed().report()));
        }
        if (l.datasetItem() != null && l.dataset() != null) {
            m.put("dataset", datasetSummary(p, l.datasetItem()));
            if (l.sets().all().size() > 1) {                                    // a report of several datasets: the Fields pane needs each one's model
                Map<String, Object> others = new LinkedHashMap<>();
                l.sets().all().forEach((ref, e) -> {
                    if (!ref.equals(l.parsed().report().dataset()) && !l.sets().same(ref, l.parsed().report().dataset())) {
                        others.put(ref, datasetSummary(p, e.item()));
                    }
                });
                m.put("datasets", others);
            }
        }
        if (tc != null && !tc.resolved().isEmpty()) {
            m.put("tiles", tc.resolved());                                       // by page/tile: the report item and page each tile's visual is on, its type, live
        }
        m.put("theme", themes == null ? null : themes.resolve(p, l.parsed().report() == null ? Map.of() : l.parsed().report().theme()));
        m.put("mayEdit", bi.mayAuthor(p));
        return m;
    }

    /** What the tiles of a report's board pages name, for one caller: by {@code <page>/<tile>} the report and page they resolve to, and the problems (report paths). */
    public record TileCheck(Map<String, Object> resolved, List<ReportParser.Problem> problems) {}

    /** Resolves the tiles of a report's board pages for a caller ({@link com.ash.drishtiplatform.rupaka.board.BiBoardService} registers it). */
    private java.util.function.BiFunction<Principal, Report, TileCheck> tiles;
    private com.ash.drishtiplatform.rupaka.theme.ThemeService themes;

    public void tileResolver(java.util.function.BiFunction<Principal, Report, TileCheck> resolver) {
        this.tiles = resolver;
    }

    public void themes(com.ash.drishtiplatform.rupaka.theme.ThemeService themes) {
        this.themes = themes;
    }

    /** A report the caller may read, parsed, for the export and subscription code that asks each visual itself; refused as {@code DRS-9031} when it cannot be read. */
    public record Opened(String id, String title, Report report) {}

    public Opened open(Principal p, String id) {
        Loaded l = loadItem(p, id);
        if (l.parsed().report() == null || !ok(l.problems())) {
            String why = l.problems().stream().filter(ReportParser.Problem::error).findFirst().map(x -> x.code() + " " + x.path() + ": " + x.message()).orElse("the report cannot be read");
            throw new DrishtiException(ErrorCode.REPORT_DATASET, "the report has errors, so it cannot be exported: " + why);
        }
        String t = l.parsed().report().title();
        return new Opened(l.item().id(), t == null || t.isBlank() ? l.item().title() : t, l.parsed().report());
    }

    /** A report as a statement reads it (2.6.0): its id (null for draft YAML), title, parsed form and its model's parameters (empty on a dataset). */
    /** A report ready for its statement: its parameters, and the engine datasets it reads (their measures and tables, for counts and the dates held). */
    public record Statement(String id, String title, Report report, Map<String, com.ash.drishtiplatform.framework.server.model.layer.ModelDef.Parameter> params, List<Dataset> datasets) {

        public Statement {
            datasets = datasets == null ? List.of() : List.copyOf(datasets);
        }

        public Statement(String id, String title, Report report, Map<String, com.ash.drishtiplatform.framework.server.model.layer.ModelDef.Parameter> params) {
            this(id, title, report, params, List.of());
        }
    }

    /** The business dates the statement's datasets hold, from what their connectors keep (no data read; QA3B-02). */
    public DatasetService.HeldDates heldDates(Statement st) {
        return datasets.heldDates(st.datasets());
    }

    /**
     * The stored report {@code id} the caller may read, or (an author's preview) the draft {@code yaml}, for a statement; refused with its first error when it
     * cannot be drawn, as an export is.
     */
    public Statement statement(Principal p, String id, String yaml) {
        Loaded l;
        if (yaml != null) {
            bi.requirePower(p, com.ash.drishtiplatform.rupaka.RupakaPermissions.AUTHOR);
            l = load(p, null, yaml, false);
        } else {
            l = loadItem(p, id);
        }
        if (l.parsed().report() == null || !ok(l.problems())) {
            String why = l.problems().stream().filter(ReportParser.Problem::error).findFirst().map(x -> x.code() + " " + x.path() + ": " + x.message()).orElse("the report cannot be read");
            throw new DrishtiException(ErrorCode.REPORT_DATASET, "the report has errors, so its statement cannot be made: " + why);
        }
        String t = l.parsed().report().title();
        return new Statement(l.item() == null ? null : l.item().id(), t == null || t.isBlank() ? (l.item() == null ? l.parsed().report().name() : l.item().title()) : t,
                l.parsed().report(), l.params(), datasetsOf(l));
    }

    private static List<Dataset> datasetsOf(Loaded l) {
        List<Dataset> out = new ArrayList<>();
        if (l.dataset() != null) {
            out.add(l.dataset());
        }
        if (l.sets() != null) {
            l.sets().all().values().forEach(e -> {
                if (e.dataset() != null && !out.contains(e.dataset())) {
                    out.add(e.dataset());
                }
            });
        }
        return out;
    }

    /** The model's engine dataset with the report's own measures added (what the visuals are checked and drawn against). */
    private static Dataset withLocal(Dataset ds, List<Report.LocalMeasure> local) {
        if (local.isEmpty()) {
            return ds;
        }
        Map<String, Dataset.Measure> measures = new LinkedHashMap<>(ds.measures());
        local.forEach(x -> measures.put(x.name(), new Dataset.Measure(x.name(), x.expr(), x.format(), x.description() == null ? "the report's own measure" : x.description(), null)));
        return ds.withMeasures(measures);
    }

    private Map<String, Object> datasetSummary(Principal p, ItemStore.Item dsItem) {
        if (DatasetService.isModelRef(dsItem)) {
            return datasets.describeModel(p, dsItem.id(), DatasetService.consumerOf(dsItem), DatasetService.perspectiveOf(dsItem));
        }
        Map<String, Object> d = new LinkedHashMap<>(datasets.modelOf(p, dsItem));
        d.remove("layers");
        d.remove("security");
        d.remove("rollups");
        return d;
    }

    /**
     * The dataset a report names, as the designer's Fields pane and the authoring hooks need it (authors). A model of the model layer ({@code name@major}, its
     * item id, or {@code dataset:<name>}) answers its describe, as the caller reads it (masked fields marked, hidden ones absent); a {@code rachana: 2}
     * dataset answers its implicit model's.
     */
    public Map<String, Object> datasetModel(Principal p, String ref) {
        bi.requirePower(p, com.ash.drishtiplatform.rupaka.RupakaPermissions.AUTHOR);
        String model = layerRef(p, ref);
        if (model != null) {
            return datasets.describeModel(p, model);
        }
        ItemStore.Item found;
        try {
            found = datasetFor(p, ref, false);
        } catch (DrishtiException e) {
            try {
                return datasets.describeModel(p, ref);                         // a model's name without a major: its latest version
            } catch (DrishtiException notModel) {
                throw e;
            }
        }
        String body = bi.bodyFor(p, found);
        if (com.ash.drishtiplatform.framework.server.model.layer.DatasetDefParser.isTable(body)) {
            com.ash.drishtiplatform.framework.server.model.layer.DatasetDef d = com.ash.drishtiplatform.framework.server.model.layer.DatasetDefParser.parse(body).dataset();
            if (d != null) {
                return datasets.describeModel(p, com.ash.drishtiplatform.framework.server.model.layer.ImplicitModels.TABLE_PREFIX + d.name());
            }
        }
        return datasetSummary(p, found);
    }

    /** The model reference {@code ref} is, when it is one: {@code name@range}, {@code table:<name>} ({@code dataset:<name>} read), or the id of a model item the caller reads; else null. */
    public String layerRef(Principal p, String ref) {
        if (ref == null || ref.isBlank()) {
            return null;
        }
        if (com.ash.drishtiplatform.framework.server.model.layer.ImplicitModels.isImplicitRef(ref) || ref.contains("@")) {
            return ref;
        }
        try {
            ItemStore.Item i = bi.readableItem(p, ref);
            return "model".equals(i.kind()) ? i.id() : null;
        } catch (DrishtiException e) {
            return null;
        }
    }

    /** Checks report YAML without storing it: the problems with their codes, the model, and (when {@code quality}) the accessibility and layout warnings. */
    public Map<String, Object> validate(Principal p, String yaml, boolean quality) {
        bi.requirePower(p, com.ash.drishtiplatform.rupaka.RupakaPermissions.AUTHOR);
        Loaded l = load(p, null, yaml, false);
        List<ReportParser.Problem> problems = new ArrayList<>(l.problems());
        if (quality && l.parsed().report() != null) {
            problems.addAll(ReportValidator.accessibility(l.parsed().report()));
        }
        if (tiles != null && l.parsed().report() != null && l.parsed().report().hasBoard()) {
            problems.addAll(tiles.apply(p, l.parsed().report()).problems());
        }
        if (themes != null && l.parsed().report() != null) {
            problems.addAll(themes.problems(p, l.parsed().report()));
        }
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("valid", ok(problems));
        m.put("problems", problems.stream().map(ReportParser.Problem::toMap).toList());
        if (l.parsed().report() != null) {
            m.put("report", withStaticViews(l.parsed().report()));
        }
        return m;
    }

    /** The messages of the errors that stop a stored report being drawn (its dataset is missing, a visual names a field that is gone); empty when it draws. */
    public List<String> errors(Principal p, ItemStore.Item item) {
        if (SutraAsk.isSutra(item.body())) {
            return sutraErrors(p, item.body());                                   // a report the canvas saved: a Sutra, checked by the compiler, never by the old report parser
        }
        Loaded l = load(p, item, item.body(), false);
        List<String> out = new ArrayList<>(l.problems().stream().filter(ReportParser.Problem::error).map(ReportParser.Problem::message).toList());
        if (l.parsed().report() != null && l.parsed().report().model() != null && out.isEmpty()) {
            out.addAll(datasets.modelPublishProblems(p, l.parsed().report().model()));          // readers reach a published model only, which passed its safeguard
        }
        return out;
    }

    /** What stops a Sutra item being published: its compile errors, else the safeguard of the (non-table) model it reads. */
    private List<String> sutraErrors(Principal p, String text) {
        try {
            Object model = SutraAsk.compiler().parser().parse(text, "sutra.yaml", "host").extension("model");
            String name = model == null ? "" : String.valueOf(model);
            return name.isBlank() || name.startsWith(com.ash.drishtiplatform.framework.server.model.layer.ImplicitModels.TABLE_PREFIX) ? List.of() : datasets.modelPublishProblems(p, name);
        } catch (com.ash.drishtiplatform.rachana.SutraException e) {
            return e.problems().stream().map(x -> x.code() + " " + x.message()).toList();
        }
    }

    /** Writes a report model (the structure {@link Report#toMap} has) as YAML. */
    public Map<String, Object> format(Principal p, JsonNode model) {
        bi.requirePower(p, com.ash.drishtiplatform.rupaka.RupakaPermissions.OPEN);
        if (model == null || !model.isObject()) {
            throw new DrishtiException(ErrorCode.REPORT_INVALID, "send the report as an object");
        }
        @SuppressWarnings("unchecked")
        Map<String, Object> m = JSON.convertValue(model, LinkedHashMap.class);
        return Map.of("yaml", ReportYaml.write(m));
    }

    /** The format schemas per visual family (FormatSchemas): types, families, their sections and properties. */
    public Map<String, Object> formatSchemas(Principal p) {
        bi.requirePower(p, com.ash.drishtiplatform.rupaka.RupakaPermissions.OPEN);
        return FormatSchemas.get().toMap();
    }

    /** The visual catalogue: types, their groups and wells. */
    public Map<String, Object> catalogue(Principal p) {
        bi.requirePower(p, com.ash.drishtiplatform.rupaka.RupakaPermissions.OPEN);
        return Map.of("visuals", VisualCatalogue.toMap(), "reserved", VisualCatalogue.RESERVED.stream().sorted().toList(), "slicerModes", VisualCatalogue.SLICER_MODES.stream().sorted().toList(),
                "families", FormatSchemas.get().families());                    // a type's format family: what a theme's visual defaults are keyed by
    }

    /**
     * Runs one visual of a stored report ({@code yaml} null) or of draft YAML ({@code yaml} given; authors only) under the page's state.
     *
     * @return the engine's JSON answer plus {@code highlight} (the same query under the highlighted marks, or null), {@code query} (what was asked of the
     *     dataset), {@code mq} (the model query it ran as, canonical) and {@code visual}
     */
    @Override
    public String kind() {
        return "report";
    }

    /** One visual's answer as the caller, from the stored report (the run source's way in). */
    @Override
    public Map<String, Object> query(Principal p, String id, String pageId, String visualId, JsonNode stateJson) {
        return query(p, id, null, pageId, visualId, stateJson, false);
    }

    public Map<String, Object> query(Principal p, String id, String yaml, String pageId, String visualId, JsonNode stateJson, boolean explain) {
        return answer(p, id, yaml, pageId, visualId, stateJson, explain, Route.SUTRA);
    }

    /**
     * One visual of a statement's band, asked by the old query builder: a statement stays on its own runner (owner decision 9). The only caller that asks the old builder by
     * choice; every other way in is served as the Sutra.
     */
    public Map<String, Object> queryStatementBand(Principal p, String id, String yaml, String pageId, String visualId, JsonNode stateJson) {
        return answer(p, id, yaml, pageId, visualId, stateJson, false, Route.STATEMENT);
    }

    /**
     * One page of a stored report as ONE ViewModel (A9b, the page host): every visual of the page answered by {@link #answer} (the one answer builder; the per-visual
     * {@code /query} route calls it too), its panel put into the page's view, and the page's slicers as the view's controls row ({@link PageViews}). Body {@code {state, controls,
     * visuals, panels}}: {@code state} is the report state every visual shares, {@code panels} the visuals to answer ({@code []}: the controls row only, {@link PageViews#panels}), {@code controls} the reader's control values by control id as the painter's bind sends them
     * ({@code ctl.<id>} text), {@code visuals} the per-visual part of the state by visual id ({@code drill}, {@code rows}, {@code limit}). A visual that cannot be answered is said in
     * words in {@code errors} and its panel says so; it never blanks the page. Nothing is kept between calls: the state is the request's (session isolation).
     */
    public Map<String, Object> pageView(Principal p, String id, String pageId, JsonNode body) {
        Loaded l = loadItem(p, id);
        Report report = l.parsed().report();
        if (report == null) {
            String why = l.problems().stream().filter(ReportParser.Problem::error).findFirst().map(x -> x.code() + " " + x.path() + ": " + x.message()).orElse("the report cannot be read");
            throw new DrishtiException(ErrorCode.REPORT_DATASET, "the report has errors, so it cannot be drawn: " + why);
        }
        Report.Page page = report.page(pageId);
        if (page == null) {
            throw new DrishtiException(ErrorCode.REPORT_STATE, "the report has no page '" + pageId + "'");
        }
        JsonNode given = body == null ? null : body.get("state");
        if (given != null && !given.isNull() && !given.isObject()) {
            throw new DrishtiException(ErrorCode.REPORT_STATE, "the state is an object: { slicers, selections, drill, carry, dates, rows, limit }");
        }
        java.util.Optional<SutraPlans.Plan> plan = l.text() == null ? java.util.Optional.empty() : SutraPlans.of(l.text(), l.tables());
        java.util.function.BiFunction<String, String, String> controlOf = (pg, slicer) -> plan.map(x -> x.controlOf(pg, slicer)).orElse(null);
        java.util.Set<String> only = PageViews.panels(body == null ? null : body.get("panels"), page);
        Map<String, String> ctl = PageViews.controlValues(body == null ? null : body.get("controls"));
        PageViews.Ids ids = PageViews.ids(report, controlOf);
        Dataset ds = l.dataset();
        java.util.function.Function<String, String> types = ds == null ? null : column -> PageViews.columnType(ds, column);
        Map<String, Map<String, Object>> slicerAnswers = new LinkedHashMap<>();
        Map<String, String> errors = new LinkedHashMap<>();
        com.fasterxml.jackson.databind.node.ObjectNode common = given != null && given.isObject() ? ((com.fasterxml.jackson.databind.node.ObjectNode) given).deepCopy() : JSON.createObjectNode();
        common.remove(List.of("drill", "rows", "limit", "since"));                       // the per-visual part comes from `visuals`
        for (Report.Visual v : page.visuals()) {
            if ("slicer".equals(v.type())) {                                          // the list a slicer's control offers: its values under the other choices, never its own
                try {
                    slicerAnswers.put(v.id(), answer(p, id, null, pageId, v.id(), PageViews.stateFor(common, PageViews.slicers(report, ids, ctl, common.path("slicers"), Map.of(), types), null), false, Route.SUTRA));
                } catch (RuntimeException e) {
                    errors.put(v.id(), PageViews.words(e));
                }
            }
        }
        Map<String, JsonNode> slicers = PageViews.slicers(report, ids, ctl, common.path("slicers"), slicerAnswers, types);
        List<PageViews.Asked> asked = new ArrayList<>();
        for (Report.Visual v : page.visuals()) {
            if (!PageViews.answered(v, only)) {
                continue;                                                             // not asked for (panels: [] is the controls row only): no answer, and no control reads it
            }
            if ("slicer".equals(v.type())) {
                asked.add(new PageViews.Asked(v, slicerAnswers.get(v.id()), errors.get(v.id())));
                continue;
            }
            Map<String, Object> alone = staticView(v);
            if (!alone.isEmpty()) {
                asked.add(new PageViews.Asked(v, alone, null));                       // a text, an image, a button: drawn from the visual alone
                continue;
            }
            try {
                JsonNode own = body == null ? null : body.path("visuals").get(v.id());
                asked.add(new PageViews.Asked(v, answer(p, id, null, pageId, v.id(), PageViews.stateFor(common, slicers, own), false, Route.SUTRA), null));
            } catch (RuntimeException e) {
                asked.add(new PageViews.Asked(v, null, PageViews.words(e)));
            }
        }
        return PageViews.page(l.item().id(), report, page, asked, ids, slicers, types);
    }

    /**
     * The one answer builder of a visual (A9b: the per-visual {@code /query} route, the page view, runs, exports and subscriptions all ask through it): the visual served as its
     * Sutra's panel (or, for a statement's band, by the old builder), with the view the painter draws.
     */
    private Map<String, Object> answer(Principal p, String id, String yaml, String pageId, String visualId, JsonNode stateJson, boolean explain, Route route) {
        if (yaml != null && !route.statement()) {
            Map<String, Object> alone = staticAnswer(p, id, yaml, pageId, visualId);          // the designer asks a draft's text or host visual for its view: it asks no question
            if (alone != null) {
                return alone;
            }
        }
        Prepared pre = prepare(p, id, yaml, pageId, visualId, stateJson, route);
        servedCount.computeIfAbsent(pre.servedBy(), k -> new java.util.concurrent.atomic.LongAdder()).increment();
        boolean author = bi.mayAuthor(p);
        Map<String, Object> live = liveOf(p, pre);                  // read before the query: rows that change meanwhile are above its seq, so a client asking "since" misses none
        if (pre.lowered() != null) {
            ReportState asked = ReportState.of(stateJson);
            return asked.rows() != null ? servedRows(p, pre, live, asked) : served(p, pre, live, explain && author, asked.limit());
        }
        VisualFit.Fitted fitted = VisualCatalogue.DISTRIBUTIONS.contains(pre.visual().type()) || pre.visual().type().startsWith("perspective-")
                ? new VisualFit.Fitted(datasets.asked(p, pre.dsItem(), pre.built().query(), explain && author), pre.built().query(), null, null, null, false)
                : VisualFit.fit(pre.visual(), pre.dataset(), pre.built().query(), q -> datasets.asked(p, pre.dsItem(), q, explain && author));
        DatasetService.Asked asked = fitted.asked();               // never cut silently: a time series by period, any other with its count in all
        QueryResult r = shortNames(pre, asked.result());
        Map<String, Object> out = new LinkedHashMap<>(VisualCatalogue.DISTRIBUTIONS.contains(pre.visual().type()) ? distribution(pre, r) : datasets.json(r));
        if (pre.built().highlight() != null && fitted.period() == null) {
            out.put("highlight", datasets.json(datasets.ask(p, pre.dsItem(), pre.built().highlight(), false)));
        } else {
            out.put("highlight", null);
        }
        if (!pre.built().levels().isEmpty()) {
            List<Map<String, Object>> levels = new ArrayList<>();
            for (var lq : pre.built().levels()) {
                levels.add(new LinkedHashMap<>(datasets.json(shortNames(pre, datasets.asked(p, pre.dsItem(), lq, false).result()))));
            }
            out.put("levels", levels);
        }
        out.put("visual", pre.visual().id());
        out.put("servedBy", pre.servedBy());
        if (pre.resolved()) {
            out.put("wells", pre.visual().wells());                 // a field parameter's choice in place of param.<name>: what the client draws (2.6.0)
        }
        out.put("query", describe(fitted.query()));
        VisualFit.describe(fitted, out);
        out.put("mq", asked.query());                                // the model query the visual ran (docs/architecture/ARCHITECTURE.md §28 › The model layer: the specification of wave W1, section 5.9)
        List<Map<String, Object>> totals = totals(p, pre);
        if (!totals.isEmpty()) {
            out.put("totals", totals);
        }
        if (live != null) {
            out.put("live", live);
        }
        SutraViews.Painted view = SutraViews.panel(pre.visual(), out, pre.selected(), pre.dataset());   // the old builder computes the figures; the painter of the type is the same either way
        if (view != null) {
            out.put("view", view.view());
            out.put("viewFields", view.fields());
            if (!view.places().isEmpty()) {
                out.put("viewPlaces", view.places());     // a world map that filters: ISO alpha-3 to the raw location value (not in the ViewModel)
            }
        }
        out.put("paintedBy", SutraViews.paintedBy(pre.visual(), view));
        return out;
    }

    /**
     * What one visual of a stored report would read under the page's state, from metadata only (BI runs' planner, ARCHITECTURE.md §28 › BI runs: every BI query as a bounded, visible job (built in 2.6.7), sections 4 to 6; BIR-06): the
     * visual's main question as {@link #query} asks it. Empty when it cannot be sized without reading (a staged table, a top filter, a version-1 dataset) or
     * the visual does not prepare (the run then fails with the reason, as the synchronous call would).
     */
    @Override
    public java.util.Optional<com.ash.drishtiplatform.framework.server.analytics.host.query.Footprints.Footprint> footprint(Principal p, String id, String pageId, String visualId, JsonNode stateJson) {
        try {
            Prepared pre = prepare(p, id, null, pageId, visualId, stateJson, Route.SUTRA);
            return datasets.footprint(p, pre.dsItem(), pre.lowered() == null ? pre.built().query() : LoweredHost.asAsked(pre.built().query(), pre.dataset(), pre.lowered().panel()));
        } catch (RuntimeException e) {
            return java.util.Optional.empty();
        }
    }

    /**
     * The access profile one visual's answer may be shared under (docs/architecture/ARCHITECTURE.md §28 › BI runs: every BI query as a bounded, visible job (built in 2.6.7), section 18.2b): the reader's security signature on the model
     * the visual reads (row part and mask part), and the definition the answer is made from (the report as parsed, the dataset item with its parameter values,
     * the model view's hash). Empty, so the answer stays the viewer's own, when the visual depends on who views it ({@link ViewerIdentity}: a filter,
     * parameter, measure or value naming the viewer), the model reads answers asked as the viewer, the dataset is version 1 or live, the visual is a python
     * one, or anything cannot be told.
     */
        @Override
    public java.util.Optional<Shared> accessProfile(Principal p, String id, String pageId, String visualId, JsonNode stateJson) {
        try {
            Prepared pre = prepare(p, id, null, pageId, visualId, stateJson, Route.SUTRA);
            if (pre.visual().type().startsWith("python") || liveOf(p, pre) != null || ViewerIdentity.dependent(pre.report().toMap(), pre.visual().wells(),
                    stateJson, String.valueOf(pre.built().query()), pre.built().highlight() == null ? null : String.valueOf(pre.built().highlight()))) {
                return java.util.Optional.empty();
            }
            ItemStore.Item ds = pre.dsItem();
            return datasets.accessProfile(p, ds).filter(a -> !a.personal()).map(a -> new Shared(a.signature(), com.ash.drishtiplatform.framework.server.model.mq.SecuritySignature.sha(
                    String.join("|", String.valueOf(pre.report().toMap()), ds.id(), String.valueOf(ds.tags()), ds.body() == null ? "" : ds.body(), a.view())).substring(0, 16)));
        } catch (RuntimeException e) {
            return java.util.Optional.empty();
        }
    }

    /** A report's title and one visual's (BIR-10: a run's title and {@code source.title}); either null when it has none or cannot be read. */
        @Override
    public Titles titles(Principal p, String id, String pageId, String visualId) {
        try {
            Report report = loadItem(p, id).parsed().report();
            if (report == null) {
                return new Titles(null, null);
            }
            Report.Page page = report.page(pageId);
            String visual = page == null ? null : page.visuals().stream().filter(v -> v.id().equals(visualId)).map(Report.Visual::title)
                    .filter(t -> t != null && !t.isBlank()).findFirst().orElse(null);
            return new Titles(report.title() == null || report.title().isBlank() ? null : report.title(), visual);
        } catch (RuntimeException e) {
            return new Titles(null, null);
        }
    }

    /**
     * Every row of one table-like visual (a table, a matrix, a multi-row card) up to {@code maxRows} + 1, for a statement's band and an export's table: the
     * visual's query asked with that limit and answered past {@code drishti.analytics.query.json-max-rows}, so nothing is cut at what one screen shows (QA2-01). The
     * row past {@code maxRows} tells the caller the table goes on, so it says so.
     */
    public Map<String, Object> queryRows(Principal p, String id, String yaml, String pageId, String visualId, JsonNode stateJson, int maxRows, boolean statement) {
        Prepared pre = prepare(p, id, yaml, pageId, visualId, stateJson, statement ? Route.STATEMENT : Route.SUTRA);
        if (pre.lowered() != null) {
            int limit = Math.min(Math.max(1, maxRows) + 1, datasets.maxRows());
            LoweredHost.Rows r = rowsOf(p, pre, LoweredHost.Want.whole(limit));
            Map<String, Object> out = new LinkedHashMap<>(datasets.json(shortNames(pre, r.result()), limit));
            if (r.unsorted() != null) {
                out.put("unsorted", r.unsorted());
            }
            out.put("visual", pre.visual().id());
            out.put("servedBy", pre.servedBy());
            out.put("query", describe(SutraPlans.describing(r.mq())));
            out.put("mq", r.mq());
            out.put("limit", limit);
            return out;
        }
        ModelQuery q0 = pre.built().query();
        int limit = Math.min(Math.max(1, maxRows) + 1, datasets.maxRows());
        ModelQuery q = new ModelQuery(q0.fields(), q0.measures(), q0.filters(), q0.from(), q0.to(), q0.orderBy(), limit, q0.layer(), q0.detail());
        DatasetService.Asked asked;
        String unsorted = null;
        try {
            asked = datasets.asked(p, pre.dsItem(), q, false);
        } catch (DrishtiException e) {
            if (q.orderBy() == null || q.orderBy().isEmpty() || e.getMessage() == null || !e.getMessage().contains("cannot be sorted on")) {
                throw e;
            }
            // sorted by a measure masked for this reader (a statement burst to an analyst, QA2-18): its order would tell the masked figures, so the rows are
            // drawn in the query's own order and the answer says so, rather than no rows at all
            q = new ModelQuery(q0.fields(), q0.measures(), q0.filters(), q0.from(), q0.to(), List.of(), limit, q0.layer(), q0.detail());
            asked = datasets.asked(p, pre.dsItem(), q, false);
            String why = e.getMessage().replaceFirst("^DRS-\\d+ ", "");
            unsorted = "Not sorted: " + why.replace(": it cannot be sorted on", "") + ", and its order would tell the masked figures.";
        }
        Map<String, Object> out = new LinkedHashMap<>(datasets.json(shortNames(pre, asked.result()), limit));
        if (unsorted != null) {
            out.put("unsorted", unsorted);
        }
        out.put("visual", pre.visual().id());
        out.put("query", describe(q));
        out.put("mq", asked.query());
        out.put("limit", limit);
        return out;
    }

    /** A histogram's bins or a box plot's boxes, worked out from the members the query returned; the answer has the shape of any other. */
    private Map<String, Object> distribution(Prepared pre, QueryResult r) {
        Report.Visual v = pre.visual();
        String measure = v.well("values").get(0);
        Distributions.Shape shape;
        if ("histogram".equals(v.type())) {
            Object bins = v.format().get("bins");
            shape = Distributions.histogram(r, measure, bins instanceof Number n ? n.intValue() : Distributions.DEFAULT_BINS);
        } else {
            shape = Distributions.box(r, v.well("axis").isEmpty() ? null : v.well("axis").get(0), measure);
        }
        Map<String, Object> meta = new LinkedHashMap<>(datasets.meta(r));
        meta.put("masked", r.meta().masked());
        meta.put("rows", shape.rows().size());
        meta.put("members", r.rows());
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("columns", shape.columns());
        out.put("rows", shape.rows());
        out.put("rowCount", shape.rows().size());
        out.put("meta", meta);
        return out;
    }

    /**
     * The true totals of a matrix with subtotals and of a table with {@code totals}: every level in one statement of the pivot engine
     * ({@link com.ash.drishtiplatform.framework.server.analytics.host.query.BiAggregate}) over the model's rows as the reader may see them, under the same
     * filters. A level the engine refuses is left out and the client shows {@code –} for it.
     */
    private List<Map<String, Object>> totals(Principal p, Prepared pre) {
        Report.Visual v = pre.visual();
        List<List<String>> levels;
        List<String> measures;
        if ("matrix".equals(v.type())) {                            // every total and subtotal row a matrix may show: the engine's figures
            levels = com.ash.drishtiplatform.framework.server.analytics.host.query.BiAggregate.matrixLevels(v.well("rows"), v.well("columns"));
            measures = v.well("values");
        } else if ("table".equals(v.type()) && Boolean.TRUE.equals(v.format().get("totals"))) {
            levels = List.of(List.of());
            measures = v.well("columns").stream().filter(pre.dataset().measures()::containsKey).toList();
        } else {
            return List.of();
        }
        if (measures.isEmpty()) {
            return List.of();
        }
        try {
            com.ash.drishtiplatform.framework.server.analytics.host.query.BiAggregate.Totals t = com.ash.drishtiplatform.framework.server.analytics.host.query.BiAggregate.totals(pre.dataset(), levels, measures,
                    pre.built().query(), props.totalsMaxRows() * levels.size(), q -> datasets.detail(p, pre.dsItem(), q));
            return t.levels().stream().map(com.ash.drishtiplatform.framework.server.analytics.host.query.BiAggregate.Level::toReport).toList();
        } catch (DrishtiException e) {                               // refused (too many groups, a direct dataset): the totals stay dashes
            return List.of();                                         // on the screen; the visual's own answer is unaffected
        }
    }

    /** The rows of one visual as an Arrow IPC stream (for Perspective), with the live state in the headers' place: {@code meta} and {@code live}. */
    public record ArrowAnswer(byte[] bytes, Map<String, Object> meta, Map<String, Object> live) {}

    public ArrowAnswer queryArrow(Principal p, String id, String pageId, String visualId, JsonNode stateJson) {
        Prepared pre = prepare(p, id, null, pageId, visualId, stateJson, Route.SUTRA);
        Map<String, Object> live = liveOf(p, pre);
        QueryResult r = shortNames(pre, pre.lowered() != null ? rowsOf(p, pre, LoweredHost.Want.AS_IS).result() : datasets.ask(p, pre.dsItem(), pre.built().query(), false));
        return new ArrowAnswer(datasets.arrow(r), datasets.meta(r), live);
    }

    /** The state of the live tables behind a report (for the indicator and for a client that keeps rows), or null when the dataset has none. */
    private Map<String, Object> liveOf(Principal p, Prepared pre) {
        if (pre.dataset().tables().values().stream().noneMatch(Dataset.Table::isLive)) {
            return null;
        }
        return datasets.liveTick(p, pre.dsItem());                     // a model over live tables too (the live samples are models since the table layer)
    }

    /**
     * A Perspective visual shows the rows of one table, so its columns are named as the table names them ({@code trader}, not {@code trade.trader}): the names
     * Perspective shows as headers and an update's rows are keyed by.
     */
    private static QueryResult shortNames(Prepared pre, QueryResult r) {
        if (!(pre.visual().type().startsWith("perspective-") || "python".equals(pre.visual().type())) || pre.built().query().fields().isEmpty()) {
            return r;
        }
        String first = pre.built().query().fields().get(0);
        String prefix = first.substring(0, Math.max(0, first.indexOf('.') + 1));
        if (prefix.isEmpty()) {
            return r;
        }
        List<com.ash.drishtiplatform.framework.server.data.ArrowIpcWriter.Column> cols = r.columns().stream()
                .map(c -> c.name().startsWith(prefix) ? new com.ash.drishtiplatform.framework.server.data.ArrowIpcWriter.Column(c.name().substring(prefix.length()), c.kind(), c.values()) : c).toList();
        QueryMeta m = r.meta();
        List<String> masked = m.masked().stream().map(x -> x.startsWith(prefix) ? x.substring(prefix.length()) : x).toList();
        return new QueryResult(cols, r.rows(), new QueryMeta(m.layer(), m.rollup(), m.rows(), m.millis(), m.cached(), m.dates(), m.tables(), masked, m.warnings(), m.sql(),
                m.generation(), m.tableDates()));
    }

    /** A visual's query, built and ready to run. */
    /** What the AI hooks need of one visual: its dataset (item, model and the reader's summary of it), the visual and the query it asks under the page's state. */
    public record Base(ItemStore.Item dsItem, Dataset dataset, Map<String, Object> model, Report.Visual visual, ModelQuery query) {}

    public Base base(Principal p, String id, String pageId, String visualId, JsonNode stateJson) {
        return base(p, id, null, pageId, visualId, stateJson);
    }

    /** As above for a draft held as text ({@code yaml}, an author's), else the stored report. */
    public Base base(Principal p, String id, String yaml, String pageId, String visualId, JsonNode stateJson) {
        Prepared pre = prepare(p, id, yaml, pageId, visualId, stateJson, Route.SUTRA);
        return new Base(pre.dsItem(), pre.dataset(), datasetSummary(p, pre.dsItem()), pre.visual(), pre.built().query());
    }

    /** The dataset a stored report reads, for "ask the data" (read with the report's grants, queried as the caller). */
    public Base target(Principal p, String id) {
        return target(p, id, null);
    }

    /** As above for a draft held as text ({@code yaml}, an author's), else the stored report. */
    public Base target(Principal p, String id, String yaml) {
        if (yaml != null) {
            bi.requirePower(p, com.ash.drishtiplatform.rupaka.RupakaPermissions.AUTHOR);
        }
        Loaded l = yaml != null ? load(p, null, yaml, false) : loadItem(p, id);
        if (l.dataset() == null || !ok(l.problems())) {
            throw new DrishtiException(ErrorCode.REPORT_DATASET, "the report has errors, so its dataset cannot be asked");
        }
        return new Base(l.datasetItem(), l.dataset(), datasetSummary(p, l.datasetItem()), null, null);
    }

    /** One visual ready to ask: {@code visual} with any field parameter's choice in place ({@code resolved} when one was), and the dataset item it asks. */

    private record Prepared(Report report, Report.Visual visual, ItemStore.Item dsItem, Dataset dataset, VisualQueries.Built built, boolean resolved, Lowered lowered, String servedBy, boolean tooltipPage, List<String> selected) {}

    /** The values the reader selected on this visual's own marks ({@code selections} of the state that name it): what the painter dims the other marks by (the chart's {@code selected} field). */
    static List<String> selectedOf(ReportState state, String visualId) {
        List<String> out = new ArrayList<>();
        for (ReportState.Selection sel : state.selections()) {
            if (visualId.equals(sel.visual())) {
                for (Object v : sel.values()) {
                    String text = String.valueOf(v);
                    if (!out.contains(text)) {
                        out.add(text);
                    }
                }
            }
        }
        return List.copyOf(out);
    }

    /** How one visual is to be served: as its Sutra's panel, or as a statement's band by the old builder (the one way left that asks it). */
    private record Route(boolean statement) {

        static final Route SUTRA = new Route(false);
        static final Route STATEMENT = new Route(true);
    }

    /** A visual served as the panel of its Sutra: the lowered query, the panel, what the reader did as slots, the host's time, and the reader's what-if values. */
    private record Lowered(Map<String, Object> query, com.ash.drishtiplatform.rachana.model.Panel panel, LoweredHost.Slots slots, LoweredHost.Time time, Map<String, Object> whatIf, String model, ReportState.Mark rows, Long since) {}

    private Prepared prepare(Principal p, String id, String yaml, String pageId, String visualId, JsonNode stateJson, Route route) {
        Loaded l;
        if (yaml != null) {
            bi.requirePower(p, com.ash.drishtiplatform.rupaka.RupakaPermissions.AUTHOR);
            l = load(p, null, yaml, false);
        } else {
            l = loadItem(p, id);
        }
        Report report = l.parsed().report();
        if (report == null || l.dataset() == null) {
            String why = l.problems().stream().filter(ReportParser.Problem::error).findFirst().map(x -> x.code() + " " + x.path() + ": " + x.message()).orElse("the report cannot be read");
            throw new DrishtiException(ErrorCode.REPORT_DATASET, "the report has errors, so it cannot be drawn: " + why);
        }
        Report.Page page = report.page(pageId);
        if (page == null) {
            throw new DrishtiException(ErrorCode.REPORT_STATE, "the report has no page '" + pageId + "'");
        }
        Report.Visual visual = page.visual(visualId);
        if (visual == null) {
            throw new DrishtiException(ErrorCode.REPORT_STATE, "page '" + pageId + "' has no visual '" + visualId + "'");
        }
        String blocked = blocking(l, report, page, visual);
        if (blocked != null) {
            throw new DrishtiException(ErrorCode.REPORT_DATASET, "this visual has errors, so it cannot be drawn (the others are not affected): " + blocked);
        }
        DatasetSet.Entry own = l.of(visual) == null ? new DatasetSet.Entry(l.datasetItem(), l.dataset()) : l.of(visual);       // the visual's own dataset, else the report's
        ReportState asked = relative(report, ReportState.of(stateJson));
        ReportState state = AsOfRule.apply(report, asked, datasets::currentDate, datasets.calendar(),
                d -> datasets.alignedDate(own.dataset(), d));                  // the report's as-of rule (2.6.7 patch): per-table, aligned, a date or a name
        Report.Visual drawn = FieldParams.resolve(visual, l.params(), state.params());     // the reader's field-parameter choices (2.6.0)
        ItemStore.Item dsItem = DatasetService.withParams(own.item(), state.params());        // and their what-if values, as MQ v2 params
        if (!route.statement()) {
            return lowered(l, report, page, drawn, visual, asked, own, dsItem);
        }
        VisualQueries.Built built = VisualQueries.build(report, page, drawn, state, own.dataset(), props, (field, n, by, desc, context, from, to) -> top(p, dsItem, field, n, by, desc, context, from, to),
                l.sets());
        return new Prepared(report, drawn, dsItem, own.dataset(), built, drawn != visual, null, OldBuilder.STATEMENT, page.tooltip(), selectedOf(asked, visual.id()));
    }

    /**
     * The visual as the panel of the report's Sutra. Any cause that stops it is an error in words, never a fall-back to the old builder: a report the migrator refuses, one that does not
     * compile, a service whose model layer was never wired, a visual with no lowered query. {@code asked} is the reader's state before the report's as-of rule: the
     * host works that rule out itself.
     */
    private Prepared lowered(Loaded l, Report report, Report.Page page, Report.Visual drawn, Report.Visual visual, ReportState asked, DatasetSet.Entry own, ItemStore.Item dsItem) {
        if (catalog == null || mq == null) {
            throw new IllegalStateException("the report service serves no Sutra: BiReportService.serving(catalog, mq) was never called");
        }
        java.util.Optional<SutraPlans.Plan> plan = l.text() == null ? java.util.Optional.empty() : SutraPlans.of(l.text(), l.tables());
        if (plan.isEmpty()) {
            String refused = l.text() == null ? null : SutraPlans.refusal(l.text(), l.tables());
            if (refused != null) {
                throw new DrishtiException(ErrorCode.REPORT_DATASET, "the report cannot be served: the migrator refuses it (" + refused + ")");   // in the migrator's words
            }
            throw new DrishtiException(ErrorCode.REPORT_DATASET, "the report migrates to a Sutra that does not compile, so it cannot be served: " + SutraPlans.compileError(l.text(), l.tables()));
        }
        boolean isSlicer = "slicer".equals(visual.type());                                  // a control: its list of values is one model query on the control's field, no panel
        Map<String, Object> query = isSlicer ? plan.get().valuesOf(page.id(), visual.id(), visual.limit() != null ? visual.limit() : props.slicerValues()) : plan.get().queryOf(page.id(), visual.id());
        com.ash.drishtiplatform.rachana.model.Panel panel = query == null || isSlicer ? null : plan.get().panels().get(plan.get().panelOf(page.id(), visual.id()));
        if (query == null || panel == null && !isSlicer) {
            throw new DrishtiException(ErrorCode.REPORT_STATE, "the visual '" + visual.id() + "' (" + visual.type() + ") has no lowered query to ask");
        }
        for (String slicer : asked.slicers().keySet()) {
            if (report.pages().stream().noneMatch(pg -> pg.visual(slicer) != null && "slicer".equals(pg.visual(slicer).type()))) {
                throw new DrishtiException(ErrorCode.REPORT_STATE, "the report has no slicer '" + slicer + "'");
            }
        }
        for (ReportState.Selection sel : asked.selections()) {
            if (page.visual(sel.visual()) == null) {
                throw new DrishtiException(ErrorCode.REPORT_STATE, "the page has no visual '" + sel.visual() + "' to take a selection from");
            }
        }
        if (!asked.drill().isEmpty() && query.get("slots") instanceof List<?> sl && sl.stream().noneMatch(x -> x instanceof Map<?, ?> m && "drill-down".equals(m.get("kind")))) {
            throw new DrishtiException(ErrorCode.REPORT_STATE, "the visual '" + visual.id() + "' has no hierarchy to drill down");
        }
        LoweredHost.Slots slots = SutraPlans.slots(plan.get(), page.id(), visual, asked, l.params(), report, l.sets());
        String from = asked.from() != null ? asked.from() : asked.to();                       // one date is the day asked, as a report has always read it
        String to = asked.to() != null ? asked.to() : asked.from();
        LoweredHost.Time time = new LoweredHost.Time(datasets::currentDate, datasets.calendar(), d -> datasets.alignedDate(own.dataset(), d), from, to);
        Map<String, Object> filled;
        try {
            filled = LoweredHost.query(query, own.dataset(), panel, slots, props, time);
        } catch (IllegalArgumentException e) {
            throw new DrishtiException(ErrorCode.REPORT_STATE, e.getMessage());
        }
        Lowered lw = new Lowered(query, panel, slots, time, DatasetService.paramsOf(dsItem), dsItem.id(), asked.rows(), asked.since());
        return new Prepared(report, drawn, dsItem, own.dataset(), new VisualQueries.Built(SutraPlans.describing(filled), null, List.of()), drawn != visual, lw, OldBuilder.SUTRA, page.tooltip(), selectedOf(asked, visual.id()));
    }

    /** The host's answer for a visual served as a Sutra's panel, as {@code who} (their row rules, their masks). */
    private LoweredHost.Answered answered(Principal who, Prepared pre, LoweredHost.Options options) {
        Lowered lw = pre.lowered();
        String consumer = DatasetService.consumerOf(pre.dsItem());
        try {
            com.ash.drishtiplatform.framework.server.model.mq.MqBound bound = consumer == null ? catalog.bind(who, lw.model()) : catalog.bindVia(who, lw.model(), consumer);
            return LoweredHost.ask(mq, bound, pre.dataset(), lw.query(), lw.panel(), lw.slots(), props, lw.time(), m -> LoweredHost.since(SutraPlans.withWhatIf(m, lw.whatIf()), pre.dataset(), lw.panel(), lw.since()), options);
        } catch (com.ash.drishtiplatform.framework.server.model.mq.MqException e) {
            throw e.legacy();
        } catch (IllegalArgumentException e) {
            throw new DrishtiException(ErrorCode.REPORT_STATE, e.getMessage());
        }
    }

    /** The rows of a visual served as a Sutra's panel, as {@code who} (their row rules, their masks): {@link LoweredHost#rows}, the one way rows are read. */
    private LoweredHost.Rows rowsOf(Principal who, Prepared pre, LoweredHost.Want want) {
        Lowered lw = pre.lowered();
        String consumer = DatasetService.consumerOf(pre.dsItem());
        try {
            com.ash.drishtiplatform.framework.server.model.mq.MqBound bound = consumer == null ? catalog.bind(who, lw.model()) : catalog.bindVia(who, lw.model(), consumer);
            return LoweredHost.rows(mq, bound, pre.dataset(), lw.query(), lw.panel(), lw.slots(), props, lw.time(), m -> want.table() ? SutraPlans.withWhatIf(m, lw.whatIf()) : LoweredHost.since(SutraPlans.withWhatIf(m, lw.whatIf()), pre.dataset(), lw.panel(), lw.since()), want);
        } catch (com.ash.drishtiplatform.framework.server.model.mq.MqException e) {
            throw e.legacy();
        } catch (IllegalArgumentException e) {
            throw new DrishtiException(ErrorCode.REPORT_STATE, e.getMessage());
        }
    }

    /** "Show the rows" of a visual served as a Sutra's panel: the rows of the table behind it (the mark's, when the reader chose one), shaped as every visual's answer is. */
    private Map<String, Object> servedRows(Principal p, Prepared pre, Map<String, Object> live, ReportState asked) {
        LoweredHost.Rows r = rowsOf(p, pre, LoweredHost.Want.behind(asked.rows(), asked.limit()));
        Map<String, Object> out = new LinkedHashMap<>(datasets.json(r.result()));
        out.put("highlight", null);
        out.put("visual", pre.visual().id());
        out.put("servedBy", pre.servedBy());
        if (pre.resolved()) {
            out.put("wells", pre.visual().wells());
        }
        out.put("query", describe(SutraPlans.describing(r.mq())));
        out.put("limit", r.mq().get("limit"));
        out.put("mq", r.mq());
        if (live != null) {
            out.put("live", live);
        }
        return out;
    }

    /** What a report test of a visual reads: the table the visual's panel answers and the measures it asks. */
    public record Tested(QueryResult result, List<String> measures) {}

    /**
     * The table of a visual for a report test (Check): the visual as the panel of the report's Sutra, asked as {@code as} with the test's conditions and date in
     * {@code stateJson}; empty when the Sutra does not serve the visual (the test is then run as it always was).
     */
    public java.util.Optional<Tested> tested(Principal p, Principal as, String id, String yaml, String pageId, String visualId, JsonNode stateJson) {
        Prepared pre = prepare(p, id, yaml, pageId, visualId, stateJson, Route.SUTRA);
        if (pre.lowered() == null) {
            return java.util.Optional.empty();
        }
        return java.util.Optional.of(new Tested(answered(as, pre, LoweredHost.Options.NONE).result(), pre.built().query().measures()));
    }

    /** One visual answered as {@link LoweredHost} asks the model layer, as the caller (their row rules, their masks), and shaped as every visual's answer is. */
    private Map<String, Object> served(Principal p, Prepared pre, Map<String, Object> live, boolean explain, Integer readerLimit) {
        LoweredHost.Answered a = answered(p, pre, new LoweredHost.Options(explain, readerLimit, true));
        QueryResult r = shortNames(pre, a.result());
        Map<String, Object> out = new LinkedHashMap<>(VisualCatalogue.DISTRIBUTIONS.contains(pre.visual().type()) ? distribution(pre, r) : datasets.json(r));
        out.put("highlight", a.marked() == null ? null : datasets.json(a.marked()));
        LoweredHost.Fit fit = a.fit();
        if (!fit.levels().isEmpty()) {
            out.put("levels", fit.levels().stream().map(l -> (Object) new LinkedHashMap<>(datasets.json(shortNames(pre, l)))).toList());
        }
        out.put("visual", pre.visual().id());
        out.put("servedBy", pre.servedBy());
        if (pre.resolved()) {
            out.put("wells", pre.visual().wells());
        }
        out.put("query", describe(SutraPlans.describing(a.mq())));
        out.put("limit", fit.limit());
        if (fit.period() != null) {
            out.put("period", fit.period());
        }
        if (fit.total() != null) {
            out.put("total", fit.total());
            out.put("totalMore", fit.totalMore());
            out.put("truncated", true);
        }
        out.put("mq", a.mq());
        out.put("marks", scaleMarked(marksOf(pre, r.rows(), fit.total()), fit));
        List<Map<String, Object>> totals = totals(p, pre);
        if (!totals.isEmpty()) {
            out.put("totals", totals);
        }
        if (live != null) {
            out.put("live", live);
        }
        SutraViews.Painted view = SutraViews.panel(pre.visual(), pre.lowered().panel(), pre.lowered().slots().params(), out, pre.selected(), pre.dataset());
        if (view != null) {
            out.put("view", view.view());           // the ViewModel Rachana's ViewBuilder bound over the rows above (SutraViews); the answer above is unchanged
            out.put("viewFields", view.fields());   // the field of the view's rows by the answer's column name
            if (!view.places().isEmpty()) {
                out.put("viewPlaces", view.places());     // a world map that filters: ISO alpha-3 to the raw location value (not in the ViewModel)
            }
        }
        out.put("paintedBy", SutraViews.paintedBy(pre.visual(), view));
        return out;
    }

    /**
     * The first error that stops this one visual being drawn, else null: an error in the report as a whole, or in this visual (or its page's filters). An error in
     * another visual never blanks this one - one bad visual is one error card.
     */
    private static String blocking(Loaded l, Report report, Report.Page page, Report.Visual visual) {
        int pi = report.pages().indexOf(page);
        int vi = page.visuals().indexOf(visual);
        String mine = "pages[" + pi + "].visuals[" + vi + "]";
        String ofPage = "pages[" + pi + "]";
        String own = report.datasetOf(visual);
        return l.problems().stream().filter(ReportParser.Problem::error).filter(x -> {
            String path = x.path() == null ? "" : x.path();
            if (path.startsWith("pages[")) {
                return path.equals(mine) || path.startsWith(mine + ".") || path.startsWith(mine + "[") || path.startsWith(ofPage + ".filters");
            }
            return !x.message().startsWith("visual dataset '") || x.message().startsWith("visual dataset '" + own + "'");
        }).findFirst().map(x -> x.code() + " " + x.path() + ": " + x.message()).orElse(null);
    }

    /** Works out the relative-date slicers of the report under the state ({@link ReportRelativeDates#apply}). */
    ReportState relative(Report report, ReportState state) {
        return ReportRelativeDates.apply(report, state, datasets::currentDate, datasets.calendar());
    }

    private volatile com.ash.drishtiplatform.rupaka.python.PythonItems pythonItems;

    /** Wired once at start: where a python visual finds its item. */
    public void pythonItems(com.ash.drishtiplatform.rupaka.python.PythonItems items) {
        this.pythonItems = items;
    }

    /**
     * What the compute pool python needs to run one python visual (ARCHITECTURE.md §28 › Rūpaka: the original design and every phase as built, section 20.8): the Python item (manifest and source, as the caller reads it),
     * the Python measure it shows (its name and the columns it reads and groups by, as the table names them) or null, the visual's parameters, and where it
     * may run. The rows come from the same visual query as any other (as an Arrow stream, masked for this caller).
     */
    public Map<String, Object> pythonOf(Principal p, String id, String yaml, String pageId, String visualId) {
        Loaded l;
        if (yaml != null) {
            bi.requirePower(p, com.ash.drishtiplatform.rupaka.RupakaPermissions.AUTHOR);
            l = load(p, null, yaml, false);
        } else {
            l = loadItem(p, id);
        }
        Report report = l.parsed().report();
        Report.Page page = report == null ? null : report.page(pageId);
        Report.Visual visual = page == null ? null : page.visual(visualId);
        if (visual == null || !"python".equals(visual.type()) || l.dataset() == null) {
            throw new DrishtiException(ErrorCode.REPORT_STATE, "page '" + pageId + "' has no python visual '" + visualId + "'");
        }
        Dataset visualDataset = l.of(visual) == null ? l.dataset() : l.of(visual).dataset();
        if (!ok(l.problems())) {
            throw new DrishtiException(ErrorCode.REPORT_INVALID, "the report has errors: " + l.problems().stream().filter(ReportParser.Problem::error).findFirst().map(ReportParser.Problem::message).orElse(""));
        }
        List<String> values = visual.well("values");
        Dataset.Measure pm = values.isEmpty() ? null : visualDataset.measures().get(values.get(0));
        String ref = pm != null && pm.python() != null ? pm.python() : String.valueOf(visual.format().get("python"));
        Map<String, Object> out = new LinkedHashMap<>(pythonItems.describe(p, ref, true));
        if (pm != null) {
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("name", pm.name());
            m.put("inputs", pm.inputs());
            m.put("by", pm.by());
            out.put("measure", m);
        } else {
            out.put("measure", null);
        }
        Object params = visual.format().get("params");
        out.put("params", params instanceof Map<?, ?> ? params : Map.of());
        Object run = visual.format().get("run");
        out.put("run", run == null ? "auto" : String.valueOf(run));
        out.put("visual", visual.id());
        out.put("title", visual.title());
        return out;
    }

    /** True when the report's dataset has a live table (its visuals update in place); nothing is started. */
    public boolean isLive(Principal p, String id) {
        Loaded l = loadItem(p, id);
        return l.dataset() != null && l.dataset().tables().values().stream().anyMatch(Dataset.Table::isLive);
    }

    /**
     * Opens what a stream of a report needs: the dataset's live tables are started when they are not running, and the returned supplier reads their state (cheap:
     * it does not read the report again). {@code null} for a report whose dataset has no live table. The caller's right to read the report is checked here, once.
     */
    public java.util.function.Supplier<Map<String, Object>> liveWatch(Principal p, String id) {
        Loaded l = loadItem(p, id);
        if (l.datasetItem() == null || l.dataset() == null) {
            throw new DrishtiException(ErrorCode.REPORT_DATASET, "the report's dataset cannot be found, so it has no live state");
        }
        if (l.dataset().tables().values().stream().noneMatch(Dataset.Table::isLive)) {
            return null;
        }
        return datasets.liveWatch(p, l.datasetItem());
    }

    private List<Object> top(Principal p, ItemStore.Item dsItem, String field, int n, String by, boolean desc, List<ModelQuery.Filter> context, LocalDate from, LocalDate to) {
        ModelQuery q = new ModelQuery(List.of(field), List.of(by), context, from, to, List.of(new ModelQuery.Sort(by, desc)), Math.min(n, props.topCandidates()), "auto");
        QueryResult r = datasets.ask(p, dsItem, q, false);
        List<Object> values = new ArrayList<>();
        for (int i = 0; i < r.rows(); i++) {
            values.add(r.columns().get(0).values()[i]);
        }
        return values;
    }

    /** The query in words, for the designer's preview and for people checking what a visual asked. */
    static Map<String, Object> describe(ModelQuery q) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("fields", q.fields());
        m.put("measures", q.measures());
        m.put("filters", q.filters().stream().map(f -> f.field() + " " + f.op().toUpperCase(Locale.ROOT) + " " + f.values()).toList());
        m.put("orderBy", q.orderBy().stream().map(s -> s.by() + (s.desc() ? " desc" : "")).toList());
        m.put("limit", q.limit());
        return m;
    }
}
