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

import com.ash.drishtiplatform.framework.server.model.dataset.Dataset;
import com.ash.drishtiplatform.rachana.Rachana;
import com.ash.drishtiplatform.rachana.RachanaOptions;
import com.ash.drishtiplatform.rachana.api.Node;
import com.ash.drishtiplatform.rachana.bind.Binder;
import com.ash.drishtiplatform.rachana.bind.Entity;
import com.ash.drishtiplatform.rachana.bind.EntityRef;
import com.ash.drishtiplatform.rachana.bind.TableProvider;
import com.ash.drishtiplatform.rachana.bind.ViewBuilder;
import com.ash.drishtiplatform.rachana.control.BusinessDays;
import com.ash.drishtiplatform.rachana.el.BusinessCalendar;
import com.ash.drishtiplatform.rachana.model.Sutra;
import com.ash.drishtiplatform.rachana.profile.Profile;
import com.ash.drishtiplatform.rachana.view.ViewJson;
import com.ash.drishtiplatform.rachana.view.ViewModel;
import com.ash.drishtiplatform.rupaka.report.migrate.ReportMigrator;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.time.Duration;
import java.time.LocalDate;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * One visual served as a Sutra panel: the thin call of Rachana's {@link ViewBuilder} over the rows {@link LoweredHost} answered (Rachana SPEC 2.14.7: the lowered panel reads
 * {@code rows: $.<panel>}, the entry the host fills with the answer). The only thing done here is naming: {@link PanelWords} says, per visual type, which answer column is which
 * word of the panel kind (label, value, x, y ...); Rachana's {@link Binder} writes every figure ({@code Cell.text} through {@code Formats}, the tone, the series), and the
 * painter (Drishti Elements' views library) draws the ViewModel it gets. There is no second ViewModel producer and no number formatter here.
 *
 * <p>The types in {@link #PANEL_KINDS} are painted from the ViewModel of the migrated panel's kind (the chart visuals as {@code chart} panels, {@link ChartWords}). A visual whose
 * words the panel cannot carry yet is painted by the old painter, named in the answer ({@code old:<TYPE>}, {@link OldPainter}); there is no second route for it. Stateless.
 */
public final class SutraViews {

    /** The visual types drawn from a ViewModel panel of their own kind. */
    public static final Set<String> PANEL_KINDS = Set.of("matrix", "table", "multirow-card", "card", "kpi", "gauge", "histogram", "waterfall", "treemap", "scatter", "bubble", "sunburst", "icicle",
            "bar", "column", "line", "area", "combo", "pie", "donut", "funnel", "calendar", "heatmap", "box", "map", "live-chart");

    /**
     * The Perspective visuals (the streaming BI types of the 2.1 report): each is the explorer of Elements 4.0.0, a {@code grid} panel over the answer's rows with the key {@code pivot}
     * ({@link PanelWords#EXPLORER_TYPES}). The server's rows are the window it regroups, at most 5,000 rows, never the whole table.
     */
    public static final Set<String> EXPLORER_KINDS = Set.copyOf(PanelWords.EXPLORER_TYPES);

    /**
     * The visuals the Sutra painter draws as a HOST panel of the module's own host kinds ({@code host-kinds.yaml}): the page registers the painter of each kind
     * ({@code drishti_rupaka-hostkinds.js}), which draws it from the visual and, for a python or Vega-Lite visual, from the answer the page already holds. A button is the exception: it is
     * a {@code markdown} panel with one action (the host effects {@code goto-page} and {@code apply-bookmark}).
     */
    public static final Set<String> HOST_KINDS = Set.of("python", "vega-lite", "entity-view", "tile", "image", "button", "decomposition");

    /** The host kinds that ask no question of their own (the report's answer carries their view, as a text's; {@code vega-lite} is asked and its answer names the painter). */
    public static final Set<String> VISUAL_ALONE = Set.of("python", "entity-view", "tile", "image", "button", "decomposition");

    /** Every visual type the Sutra painter draws. */
    public static final Set<String> REPORT_KINDS = Set.copyOf(unite(Set.of("matrix", "table", "multirow-card", "card", "kpi", "gauge", "histogram", "waterfall", "treemap", "scatter", "bubble", "sunburst", "icicle", "bar", "column", "line",
            "area", "combo", "pie", "donut", "funnel", "calendar", "heatmap", "box", "map", "live-chart", "text"), PanelWords.EXPLORER_TYPES, HOST_KINDS));

    private static Set<String> unite(Set<String> a, Set<String> b, Set<String> c) {
        Set<String> out = new java.util.HashSet<>(a);
        out.addAll(b);
        out.addAll(c);
        return Set.copyOf(out);
    }

    /** The old page dragged a range on these (a scatter by its x: the points inside it); the panel says `brush: x`. */
    private static final Set<String> DRAGGED = Set.of("scatter", "bubble");

    private static final Set<String> ROWLESS = Set.of("metric", "gauge", "map");
    private static final ObjectMapper JSON = new ObjectMapper();
    private static final Rachana RACHANA = Rachana.at(ReportMigrator.LEVEL, RachanaOptions.DEFAULTS, Profile.core());
    private static final ViewBuilder BUILDER = new ViewBuilder(RACHANA.compiler(), RACHANA.formats(), new Binder(RACHANA.compiler(), RACHANA.formats()), TableProvider.NONE,
            BusinessDays.of(LocalDate.of(2000, 1, 3), BusinessCalendar.of("WEEKENDS")), Duration.ofSeconds(2));

    /** The language level a document is written at when a chart figure carries its own format (K8, SPEC 2.16.1); every other document stays at {@link ReportMigrator#LEVEL}. */
    private static final String HOST_LEVEL = SutraAsk.HOST_LEVEL;
    private static final Rachana RACHANA_HOST = Rachana.at(HOST_LEVEL, RachanaOptions.DEFAULTS, Profile.core());
    private static final ViewBuilder BUILDER_HOST = new ViewBuilder(RACHANA_HOST.compiler(), RACHANA_HOST.formats(), new Binder(RACHANA_HOST.compiler(), RACHANA_HOST.formats()), TableProvider.NONE,
            BusinessDays.of(LocalDate.of(2000, 1, 3), BusinessCalendar.of("WEEKENDS")), Duration.ofSeconds(2));

    private SutraViews() {}

    private static List<String> columnNames(List<?> cols) {
        return cols.stream().map(c -> c instanceof Map<?, ?> m ? String.valueOf(m.get("name")) : String.valueOf(c)).toList();
    }

    /** The ViewModel of a visual (what the painter is given) and the names its fields go by. */
    public record Painted(Map<String, Object> view, Map<String, String> fields, Map<String, String> places) {
        /** A view with no places (every visual but a world map that filters). */
        public Painted(Map<String, Object> view, Map<String, String> fields) {
            this(view, fields, Map.of());
        }
    }

    /**
     * Who draws the visual of an answer: {@code sutra} when it carries a ViewModel, else {@code old:<TYPE>} ({@link OldPainter}). A visual that is neither is an error in
     * words, never a quiet fall-back to the old painter.
     */
    public static String paintedBy(Report.Visual visual, Painted painted) {
        if (painted != null || VISUAL_ALONE.contains(visual.type())) {
            return OldPainter.SUTRA;                          // a host kind that asks no question is drawn from the visual alone: its view travels in the report's answer ({@link #hostView})
        }
        return OldPainter.of(visual.type()).map(OldPainter::painted).orElseThrow(() -> new IllegalStateException("The visual " + visual.id() + " (type " + visual.type()
                + ") has no ViewModel panel and is not on the list of types the old painter still draws (OldPainter); it cannot be painted."));
    }

    /** Whether a chart's figures have formats the panel cannot write: a figure with no format name beside others; the one thing of {@link ChartWords} that keeps a chart with whole wells old-painted. */
    static boolean figuresDifferInFormat(PanelWords.Source source, Map<String, Object> answer, Dataset dataset) {
        if (!ChartWords.TYPES.contains(source.type()) || !(answer.get("columns") instanceof List<?> cols)) {
            return false;
        }
        Map<String, String> formats = formats(source, cols, dataset);
        List<String> figures = new java.util.ArrayList<>(source.wells().getOrDefault("values", List.of()));
        List<String> secondary = source.wells().getOrDefault("secondary", List.of());
        figures.addAll(secondary);
        String first = figures.isEmpty() ? null : formats.get(figures.get(0));
        return figures.stream().anyMatch(f -> !java.util.Objects.equals(first, formats.get(f))
                && (formats.get(f) == null || first == null));
    }

    /** The tone word nearest to a hex colour of a rule ({@code ToneWords.nearest}; owner-approved 2026-12-12), or null when the text is not a hex colour or the nearest has no ViewModel tone. */
    public static String toneOf(String hex) {
        return PanelWords.toneOf(hex);
    }

    /** The field name of an answer column ({@code PanelWords.fieldName}): what a Sutra expression over the answer's rows calls it. */
    public static String fieldName(String column) {
        return PanelWords.fieldName(column);
    }

    /** {@link #panel(Report.Visual, com.ash.drishtiplatform.rachana.model.Panel, Map, Map, List, Dataset)} for a visual that has no Sutra (a statement's band): the panel is made from the visual's own words. */
    public static Painted panel(Report.Visual visual, Map<String, Object> answer, List<String> selected, Dataset dataset) {
        return panel(visual, null, Map.of(), answer, selected, dataset);
    }

    /**
     * The ViewModel of a visual, or null when the visual is not drawn by the painter yet.
     *
     * @param visual the visual as the report has it (its type, id and title)
     * @param sutra the visual's panel in the report's migrated Sutra (its wells and format are what the ViewModel's panel is made from), or null for a statement's band
     * @param params the field each field-parameter control names ({@code LoweredHost.params}), for the {@code { param }} entries of the panel's wells
     * @param answer the answer of the visual ({@code columns}, {@code rows}, {@code meta}, {@code highlight}, {@code totals}), as the page gets it
     * @param selected the values selected on this visual, or empty
     * @param dataset the dataset the visual reads: the formats of its measures and columns (named formats of {@code formats.yaml}), or null
     */
    public static Painted panel(Report.Visual visual, com.ash.drishtiplatform.rachana.model.Panel sutra, Map<String, String> params, Map<String, Object> answer, List<String> selected,
            Dataset dataset) {
        if (visual == null || !REPORT_KINDS.contains(visual.type())) {
            return null;
        }
        if (HOST_KINDS.contains(visual.type())) {
            return hostView(visual);                          // a host panel: the answer (a Vega-Lite visual's rows) is the page's own, the painter of the kind reads it from there
        }
        if (!(answer.get("columns") instanceof List<?> cols) || !(answer.get("rows") instanceof List<?> rows)) {
            return null;
        }
        PanelWords.Source source = PanelWords.Source.of(visual, sutra, params);
        List<String> axis = source.wells().getOrDefault("axis", List.of());
        if (visual.hierarchy() != null && ChartWords.TYPES.contains(visual.type()) && axis.size() == 1 && !cols.isEmpty()
                && !columnNames(cols).contains(axis.get(0))) {
            source = source.withAxis(columnNames(cols).get(0));      // a drilled hierarchy: the answer's first column is the level drilled to, the axis of the chart now
        }
        PanelWords.Mapped m = PanelWords.of(source, cols, rows, answer.get("levels") instanceof List<?> l ? l : List.of(), formats(source, cols, dataset),
                dataset == null || dataset.measures() == null ? Set.of() : dataset.measures().keySet(), totals(answer),
                new ChartWords.Extras(answer.get("highlight") instanceof Map<?, ?> h && h.get("rows") instanceof List<?> hr ? hr : List.of(), selected == null ? List.of() : selected), answer.get("totals") instanceof List<?> t ? t : List.of());
        if (m == null) {
            return null;
        }
        Map<String, Object> panel = new LinkedHashMap<>(m.panel());
        panel.put("id", visual.id());
        panel.put("title", visual.title() == null ? "" : visual.title());
        if (visual.interacts() && (ChartWords.TYPES.contains(visual.type()) || DRAGGED.contains(visual.type())) && panel.get("x") != null) {
            Map<String, Object> interact = new LinkedHashMap<>();       // the page links this chart: it listens to the other visuals' brushes and gives its own (a line and an area by a range of x)
            interact.put("as", "filter");
            interact.put("brush", DRAGGED.contains(visual.type()) || Set.of("line", "area").contains(visual.type()) ? "x" : "pick");
            interact.put("by", List.of(panel.get("x")));
            panel.put("interact", interact);
        }
        if (visual.interacts() && "table".equals(visual.type()) && panel.get("columns") instanceof List<?> tableColumns && !tableColumns.isEmpty()
                && tableColumns.get(0) instanceof Map<?, ?> first && first.get("bind") instanceof String bind && bind.startsWith("@.")) {
            String key = bind.substring(2);              // a row of a table is the report's selection by its first column (the old page's mark): the page's host action rupaka.select
            panel.put("on", Map.of("row-click", List.of(Map.of("host", "rupaka.select", "with", Map.of("field", "'" + key + "'", "value", bind)))));
        }
        Map<String, String> fields = m.fields();
        Map<String, Object> hostFill = "map".equals(visual.type()) ? MapWords.fill(source, fields, formats(source, cols, dataset), m.rows(), (f, x) -> RACHANA.formats().format(f, x)) : null;
        String binned = "histogram".equals(visual.type()) && visual.interacts() && !visual.well("values").isEmpty() && isRowField(visual.well("values").get(0), dataset) ? visual.well("values").get(0) : null;
        if (binned != null) {
            // a histogram of a numeric FIELD bins the rows: a drag over the bins is a from/to range of that field, which the report's filters take as a `between` of it; the view names the field by its
            // identifier and the page translates it back through the fields. A histogram of a measure takes no drag brush (a range on an aggregate is not a row filter): its click selection stays
            Map<String, Object> interact = new LinkedHashMap<>();
            interact.put("as", "filter");
            interact.put("brush", "x");
            interact.put("by", List.of(PanelWords.fieldName(binned)));
            panel.put("interact", interact);
            fields = new LinkedHashMap<>(fields);
            fields.put(binned, PanelWords.fieldName(binned));
        }
        Map<String, String> places = Map.of();
        List<String> location = source.wells().getOrDefault("location", List.of());
        if (visual.interacts() && "map".equals(visual.type()) && !location.isEmpty() && fields.containsKey(location.get(0)) && panel.get("region") == null) {
            Map<String, Object> interact = new LinkedHashMap<>();       // a click on a country is the report's selection by its location (the old page's mark): the painter's point event, the default brush of a map
            interact.put("as", "filter");
            interact.put("by", List.of(fields.get(location.get(0))));
            panel.put("interact", interact);
            places = MapWords.places(source, fields, m.rows());
        }
        if (!ROWLESS.contains(String.valueOf(panel.get("kind")))) {
            panel.put("rows", "$.rows");                      // a metric and a gauge read their figure by an expression of the entry
        }
        Map<?, ?> tones = panel.get("tones") instanceof Map<?, ?> t ? t : null;
        if (tones != null) {                                 // a tone's key is a figure's or a value's own name, which a Sutra cannot always write: it stands there by a number, and the view gets the names
            Map<String, Object> numbered = new LinkedHashMap<>();
            tones.values().forEach(tone -> numbered.put("t" + numbered.size(), tone));
            panel.put("tones", numbered);
        }
        boolean own = ChartWords.ownFormats(panel) || ChartWords.looks18(panel);               // a figure written { field, fmt } is language 1.8 (K8): only such a document is at 1.8
        Map<String, Object> doc = new LinkedHashMap<>();
        doc.put("rachana", Double.valueOf(own ? HOST_LEVEL : ReportMigrator.LEVEL));
        doc.put("sutra", "visual");
        if (panel.containsKey("interact")) {
            doc.put("interact", "filter");                    // the page links its panels (SPEC 2.15.1); the panel says how it takes part
        }
        doc.put("version", 1);
        doc.put("panels", List.of(panel));
        Sutra compiled;
        try {
            compiled = (own ? RACHANA_HOST : RACHANA).parser().parse(JSON.writeValueAsString(doc), "visual.sutra.yaml", "rupaka");
        } catch (com.ash.drishtiplatform.rachana.SutraException | com.fasterxml.jackson.core.JsonProcessingException e) {
            throw new IllegalStateException("the panel of the visual " + visual.id() + " (" + visual.type() + ") does not compile: " + e.getMessage(), e);
        }
        Map<String, Object> entry = new LinkedHashMap<>();
        entry.put("rows", m.rows());
        if (m.matrixTotals() != null) {
            entry.put("totals", m.matrixTotals());            // a matrix: every subtotal and total the engine worked out (totalsFrom: $.totals)
        } else if (!m.totals().isEmpty()) {
            entry.put("totals", m.totals());                  // the engine's own row of totals (table.totalFrom)
        }
        Entity data = new Entity(EntityRef.of("record", visual.id()), Node.of(entry));
        ViewModel built = (own ? BUILDER_HOST : BUILDER).build(ViewBuilder.Request.of(data, compiled));
        for (ViewModel.PanelView p : built.panels()) {
            if (p.error() != null) {
                throw new IllegalStateException("the panel of the visual " + visual.id() + " (" + visual.type() + ") could not be bound: " + p.error());
            }
        }
        @SuppressWarnings("unchecked")
        Map<String, Object> tree = (Map<String, Object>) ViewJson.tree(built);
        if (hostFill != null && !hostFill.isEmpty() && ((List<?>) tree.get("panels")).get(0) instanceof Map<?, ?> panelView && panelView.get("data") instanceof Map<?, ?> geoData) {
            ((Map<String, Object>) geoData).putAll(hostFill);        // the host's part of a map's data (SPEC 3.20): the shade or the points, from the answer's rows
        }
        return new Painted(tree, figuresByName(tree, fields, tones), places);
    }

    /**
     * The figures of a chart by their columns' own names: a Sutra binds them by identifiers ({@code Exposure__EE_peak_}), and the painter names a series in its legend and tooltip by the field it
     * reads. Only the figures ({@code y}, {@code secondary}) and their columns in the dataset change; the axis and every other field keep the identifier selections and filters go by. A figure whose
     * name another column of the dataset already has keeps its identifier.
     *
     * @return the field of each answer column after the change
     */
    @SuppressWarnings("unchecked")
    private static Map<String, String> figuresByName(Map<String, Object> tree, Map<String, String> fields, Map<?, ?> tones) {
        if (!(((List<?>) tree.get("panels")).get(0) instanceof Map<?, ?> panel) || !"chart".equals(panel.get("kind")) || !(panel.get("data") instanceof Map<?, ?> raw)) {
            return fields;
        }
        Map<String, Object> data = (Map<String, Object>) raw;
        if (tones != null) {
            data.put("tones", tones);
        }
        if (!(tree.get("datasets") instanceof Map<?, ?> sets) || !(sets.get(data.get("dataset")) instanceof Map<?, ?> set) || !(set.get("fields") instanceof List<?> columns)) {
            return fields;
        }
        Map<String, String> after = new LinkedHashMap<>(fields);
        for (Map.Entry<String, String> e : fields.entrySet()) {
            String name = e.getKey(), id = e.getValue();
            List<Map<String, Object>> figures = java.util.stream.Stream.of("y", "secondary").filter(k -> data.get(k) instanceof List<?>)
                    .flatMap(k -> ((List<Map<String, Object>>) data.get(k)).stream()).filter(m -> id.equals(m.get("field"))).toList();
            List<Map<String, Object>> all = (List<Map<String, Object>>) columns;
            if (!figures.isEmpty() && all.stream().noneMatch(c -> name.equals(c.get("name")))) {
                figures.forEach(m -> m.put("field", name));
                all.stream().filter(c -> id.equals(c.get("name"))).forEach(c -> c.put("name", name));
                after.put(name, name);
            }
        }
        return after;
    }

    /** Whether a well item is a field of a table (binned per row) and not a measure of the dataset; with no dataset a dotted name ({@code table.column}) is a field. */
    private static boolean isRowField(String item, Dataset dataset) {
        return dataset == null || dataset.measures() == null ? item.contains(".") : !dataset.measures().containsKey(item);
    }

    /** A text as the expression language writes it: a single-quoted string. */
    private static String literal(String text) {
        return "'" + text.replace("\\", "\\\\").replace("'", "\\'") + "'";
    }

    /** The host compiler ({@link SutraAsk#compiler}) and the view builder made over it, together. */
    private record HostViews(Rachana rachana, ViewBuilder builder) {}

    /** The host views of the compiler {@link SutraAsk#compiler} hands out now: made again when it hands out another (the framework re-resolved the libraries), never fixed at class load. */
    @com.ash.drishtiplatform.api.kernel.module.EngineWide("the view builder over the host compiler: the same for every person, made again when the host compiler changes; it holds no context")
    private static volatile HostViews hostViews;

    /** The host compiler a host visual is compiled with: the one {@link SutraAsk#compiler} hands out at this call. */
    static Rachana hostRachana() {
        return hostViews().rachana();
    }

    private static HostViews hostViews() {
        Rachana r = SutraAsk.compiler();
        HostViews h = hostViews;
        if (h == null || h.rachana() != r) {
            h = new HostViews(r, new ViewBuilder(r.compiler(), r.formats(), new Binder(r.compiler(), r.formats()), TableProvider.NONE,
                    BusinessDays.of(LocalDate.of(2000, 1, 3), BusinessCalendar.of("WEEKENDS")), Duration.ofSeconds(2)));
            hostViews = h;
        }
        return h;
    }

    /**
     * The ViewModel of a host visual ({@link #HOST_KINDS}), or null when the visual is not one: one panel of the module's own host kind ({@code rupaka.<type>}, {@code host-kinds.yaml}), bound
     * by the same {@link ViewBuilder}; the options the kind declares ({@code rupaka.tile}: report, page, visual, alert; {@code rupaka.image}: src) are the visual's own words. A button is
     * a {@code markdown} panel with one action, the two host actions {@code rupaka.goto-page} and {@code rupaka.apply-bookmark} the page runs ({@code options.host.run}). Nothing is drawn or computed here.
     */
    public static Painted hostView(Report.Visual visual) {
        if (visual == null || !HOST_KINDS.contains(visual.type())) {
            return null;
        }
        Map<String, Object> panel = new LinkedHashMap<>();
        panel.put("id", visual.id());
        String type = visual.type();
        if ("button".equals(type)) {
            String label = visual.text() == null || visual.text().isBlank() ? visual.title() == null || visual.title().isBlank() ? "Go" : visual.title() : visual.text();
            panel.put("kind", "markdown");
            panel.put("text", label);
            Map<String, Object> effect = new LinkedHashMap<>();
            Map<String, Object> act = visual.action() == null ? Map.of() : visual.action();
            if (act.get("navigate") != null) {                // the host's own actions (SPEC 2.8 item 6, `host:` with `with:`): the page owns them, the visual's Sutra holds no page of the report
                effect.put("host", "rupaka.goto-page");
                effect.put("with", Map.of("page", literal(String.valueOf(act.get("navigate")))));
            } else if (act.get("bookmark") != null) {
                effect.put("host", "rupaka.apply-bookmark");
                effect.put("with", Map.of("name", literal(String.valueOf(act.get("bookmark")))));
            }
            if (!effect.isEmpty()) {                          // a button that names no page and no bookmark is its words alone (the report validator says so)
                Map<String, Object> action = new LinkedHashMap<>();
                action.put("id", "go");
                action.put("label", label);
                action.put("do", List.of(effect));
                panel.put("actions", List.of(action));
            }
        } else {
            panel.put("kind", "rupaka." + type);
            if (visual.title() != null && !visual.title().isBlank()) {
                panel.put("title", visual.title());
            }
            if (visual.alt() != null && !visual.alt().isBlank()) {
                panel.put("alt", visual.alt());
            }
            if ("image".equals(type)) {
                panel.put("src", visual.src() == null ? "" : visual.src());
            } else if ("decomposition".equals(type)) {
                Map<String, Object> f = visual.format() == null ? Map.of() : visual.format();     // the pivot source, the measure and the splits of the tree; the painter's questions are the pivot engine's
                panel.put("pivot-source", f.get("source") == null ? "" : String.valueOf(f.get("source")));
                panel.put("measure", f.get("measure") == null ? "" : String.valueOf(f.get("measure")));
                try {
                    panel.put("splits", JSON.writeValueAsString(f.get("splits") instanceof List<?> l ? l : List.of()));
                    if (f.get("options") instanceof Map<?, ?> o && !o.isEmpty()) {
                        panel.put("options", JSON.writeValueAsString(o));
                    }
                } catch (com.fasterxml.jackson.core.JsonProcessingException e) {
                    throw new IllegalStateException("the splits of the decomposition " + visual.id() + " cannot be written: " + e.getMessage(), e);
                }
            } else if ("tile".equals(type)) {
                Report.TileRef from = visual.from();
                panel.put("report", from == null || from.report() == null ? "" : from.report());
                if (from != null && from.page() != null && !from.page().isBlank()) {
                    panel.put("page", from.page());
                }
                panel.put("visual", from == null || from.visual() == null ? "" : from.visual());
                if (visual.alert() != null && !visual.alert().isEmpty()) {
                    try {
                        panel.put("alert", JSON.writeValueAsString(visual.alert()));
                    } catch (com.fasterxml.jackson.core.JsonProcessingException e) {
                        throw new IllegalStateException("the alert of the tile " + visual.id() + " cannot be written: " + e.getMessage(), e);
                    }
                }
            }
        }
        Map<String, Object> doc = new LinkedHashMap<>();
        doc.put("rachana", Double.valueOf(ReportMigrator.LEVEL));
        doc.put("sutra", "visual");
        doc.put("version", 1);
        doc.put("panels", List.of(panel));
        HostViews host = hostViews();
        Sutra compiled;
        try {
            compiled = host.rachana().parser().parse(JSON.writeValueAsString(doc), "visual.sutra.yaml", "rupaka");
        } catch (com.ash.drishtiplatform.rachana.SutraException | com.fasterxml.jackson.core.JsonProcessingException e) {
            throw new IllegalStateException("the host panel of the visual " + visual.id() + " (" + type + ") does not compile: " + e.getMessage(), e);
        }
        ViewModel built = host.builder().build(ViewBuilder.Request.of(new Entity(EntityRef.of("record", visual.id()), Node.of(new LinkedHashMap<String, Object>())), compiled));
        for (ViewModel.PanelView p : built.panels()) {
            if (p.error() != null) {
                throw new IllegalStateException("the host panel of the visual " + visual.id() + " (" + type + ") could not be bound: " + p.error());
            }
        }
        @SuppressWarnings("unchecked")
        Map<String, Object> tree = (Map<String, Object>) ViewJson.tree(built);
        return new Painted(tree, Map.of());
    }

    /**
     * The ViewModel of a text visual (the static group: it asks no question, so it has no answer to be painted from): one {@code markdown} panel of its text, written into the page answer
     * (the report's {@code pages[].visuals[]}) as {@code view} with {@code paintedBy: sutra}. The visual's own head carries its title.
     */
    public static Painted textView(Report.Visual visual) {
        Map<String, Object> panel = new LinkedHashMap<>();
        panel.put("id", visual.id());
        panel.put("kind", "markdown");
        String words = visual.text() == null ? "" : visual.text();
        boolean heading = visual.format() != null && "heading".equals(visual.format().get("size"));
        panel.put("text", heading ? java.util.Arrays.stream(words.split("\\n+")).map(l -> "### " + l).collect(java.util.stream.Collectors.joining("\n\n")) : words);          // a text of size heading is a heading of its lines
        Map<String, Object> doc = new LinkedHashMap<>();
        doc.put("rachana", Double.valueOf(ReportMigrator.LEVEL));
        doc.put("sutra", "visual");
        doc.put("version", 1);
        doc.put("panels", List.of(panel));
        Sutra compiled;
        try {
            compiled = RACHANA.parser().parse(JSON.writeValueAsString(doc), "visual.sutra.yaml", "rupaka");
        } catch (com.ash.drishtiplatform.rachana.SutraException | com.fasterxml.jackson.core.JsonProcessingException e) {
            throw new IllegalStateException("the text of the visual " + visual.id() + " does not compile: " + e.getMessage(), e);
        }
        ViewModel built = BUILDER.build(ViewBuilder.Request.of(new Entity(EntityRef.of("record", visual.id()), Node.of(new LinkedHashMap<String, Object>())), compiled));
        for (ViewModel.PanelView p : built.panels()) {
            if (p.error() != null) {
                throw new IllegalStateException("the text of the visual " + visual.id() + " could not be bound: " + p.error());
            }
        }
        @SuppressWarnings("unchecked")
        Map<String, Object> tree = (Map<String, Object>) ViewJson.tree(built);
        return new Painted(tree, Map.of());
    }

    /** The engine's grand total of the answer ({@code totals} of the level over no field), by column name; a masked measure has none. */
    private static PanelWords.Totals totals(Map<String, Object> answer) {
        if (!(answer.get("totals") instanceof List<?> levels)) {
            return PanelWords.Totals.NONE;
        }
        for (Object o : levels) {
            if (o instanceof Map<?, ?> lv && lv.get("by") instanceof List<?> by && by.isEmpty() && lv.get("columns") instanceof List<?> cs && lv.get("rows") instanceof List<?> rs && !rs.isEmpty()
                    && rs.get(0) instanceof List<?> row) {
                List<?> masked = lv.get("masked") instanceof List<?> mk ? mk : List.of();
                Map<String, Object> out = new LinkedHashMap<>();
                for (int i = 0; i < cs.size() && i < row.size(); i++) {
                    if (!masked.contains(cs.get(i)) && row.get(i) != null) {
                        out.put(String.valueOf(cs.get(i)), row.get(i));
                    }
                }
                return new PanelWords.Totals(out);
            }
        }
        return PanelWords.Totals.NONE;
    }

    /** The format name of each answer column, from the dataset: the measure's, else the column's of its table; a name {@code formats.yaml} does not hold is none; a figure with none is a plain {@code amount}. */
    private static Map<String, String> formats(PanelWords.Source visual, List<?> cols, Dataset ds) {
        Map<String, String> out = new LinkedHashMap<>();
        Object numberFormat = visual.format().get("numberFormat");
        for (Object c : cols) {
            String name = c instanceof Map<?, ?> m ? String.valueOf(m.get("name")) : String.valueOf(c);
            boolean numeric = c instanceof Map<?, ?> t && ("integer".equals(t.get("type")) || "decimal".equals(t.get("type")));
            String f = numeric && numberFormat instanceof String s ? s : null;
            if (f == null && ds != null) {
                Dataset.Measure ms = ds.measures() == null ? null : ds.measures().get(name);
                if (ms != null) {
                    f = ms.format();
                } else if (name.indexOf('.') > 0 && ds.tables() != null && ds.tables().get(name.substring(0, name.indexOf('.'))) != null) {
                    Dataset.Column col = ds.tables().get(name.substring(0, name.indexOf('.'))).columns().get(name.substring(name.indexOf('.') + 1));
                    f = col == null ? null : col.format();
                }
            }
            if (f == null && numeric) {
                f = "amount";                                                                // the old page's plain number: grouped, up to two decimals only when the figure has them
            }
            if (f != null && RACHANA.formats().has(f)) {
                out.put(name, f);
            }
        }
        if ("box".equals(visual.type()) && !visual.wells().getOrDefault("values", List.of()).isEmpty()) {
            Dataset.Measure ms = ds == null || ds.measures() == null ? null : ds.measures().get(visual.wells().get("values").get(0));
            String f = ms != null && ms.format() != null && RACHANA.formats().has(ms.format()) ? ms.format() : "amount";
            ChartWords.BOX_FIGURES.forEach(n -> out.put(n, f));                                  // the five figures are in the measure's own format
        }
        return out;
    }
}
