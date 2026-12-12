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

import com.ash.drishtiplatform.framework.server.bi.dataset.Dataset;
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
            "bar", "column", "line", "area", "combo", "pie", "donut", "funnel", "calendar", "heatmap");

    /** Every visual type the Sutra painter draws. */
    public static final Set<String> REPORT_KINDS = Set.of("matrix", "table", "multirow-card", "card", "kpi", "gauge", "histogram", "waterfall", "treemap", "scatter", "bubble", "sunburst", "icicle", "bar", "column", "line",
            "area", "combo", "pie", "donut", "funnel", "calendar", "heatmap", "text");

    /** The old page dragged a range on these (a scatter by its x: the points inside it); the panel says `brush: x`. */
    private static final Set<String> DRAGGED = Set.of("scatter", "bubble");

    private static final Set<String> ROWLESS = Set.of("metric", "gauge");
    private static final ObjectMapper JSON = new ObjectMapper();
    private static final Rachana RACHANA = Rachana.at(ReportMigrator.LEVEL, RachanaOptions.DEFAULTS, Profile.core());
    static {
        // Rachana.at(level) builds the parser over the base level's format names, so a name of level 1.7 (amount, pct, share) is "unknown" to it: the parser checks the names this instance's level holds
        RACHANA.parser().formats(RACHANA.formats()::has, RACHANA.formats()::names);
    }
    private static final ViewBuilder BUILDER = new ViewBuilder(RACHANA.compiler(), RACHANA.formats(), new Binder(RACHANA.compiler(), RACHANA.formats()), TableProvider.NONE,
            BusinessDays.of(LocalDate.of(2000, 1, 3), BusinessCalendar.of("WEEKENDS")), Duration.ofSeconds(2));

    private SutraViews() {}

    /** The ViewModel of a visual (what the painter is given) and the names its fields go by. */
    public record Painted(Map<String, Object> view, Map<String, String> fields) {}

    /**
     * Who draws the visual of an answer: {@code sutra} when it carries a ViewModel, else {@code old:<TYPE>} ({@link OldPainter}). A visual that is neither is an error in
     * words, never a quiet fall-back to the old painter.
     */
    public static String paintedBy(Report.Visual visual, Painted painted) {
        if (painted != null) {
            return OldPainter.SUTRA;
        }
        return OldPainter.of(visual.type()).map(OldPainter::painted).orElseThrow(() -> new IllegalStateException("The visual " + visual.id() + " (type " + visual.type()
                + ") has no ViewModel panel and is not on the list of types the old painter still draws (OldPainter); it cannot be painted."));
    }

    /** The format keys (and wells) that made the visual old-painted though its type is a panel kind (empty when the panel carries it whole): the answer's {@code oldBecause}. */
    public static List<String> oldBecause(Report.Visual visual, Map<String, Object> answer) {
        return visual == null || !(answer.get("rows") instanceof List<?> rows) ? List.of() : PanelWords.uncarriedUsed(PanelWords.Source.of(visual), rows.size());
    }

    /** Whether a chart's figures have different formats: the one thing of {@link ChartWords} that keeps a chart with whole wells old-painted (the panel has one format for its figures). */
    static boolean figuresDifferInFormat(PanelWords.Source source, Map<String, Object> answer, Dataset dataset) {
        if (!ChartWords.TYPES.contains(source.type()) || !(answer.get("columns") instanceof List<?> cols)) {
            return false;
        }
        Map<String, String> formats = formats(source, cols, dataset);
        List<String> figures = new java.util.ArrayList<>(source.wells().getOrDefault("values", List.of()));
        figures.addAll(source.wells().getOrDefault("secondary", List.of()));
        return figures.stream().map(f -> formats.get(f)).distinct().count() > 1;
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
        if (visual == null || !REPORT_KINDS.contains(visual.type()) || !(answer.get("columns") instanceof List<?> cols) || !(answer.get("rows") instanceof List<?> rows)) {
            return null;
        }
        PanelWords.Source source = PanelWords.Source.of(visual, sutra, params);
        if (!PanelWords.uncarriedUsed(source, rows.size()).isEmpty()) {
            return null;                                      // a key the panel cannot carry yet: the old painter draws it (paintedBy old:<TYPE>), nothing is lost quietly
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
        Map<String, String> fields = m.fields();
        String binned = "histogram".equals(visual.type()) && visual.interacts() && !visual.well("values").isEmpty() ? visual.well("values").get(0) : null;
        if (binned != null) {
            // a histogram's rows are bins (from, to, count): a drag over them is a from/to range of the field the bins cover (the measure the server binned), which the report's filters take as
            // a `between` of that field; the view names it by its identifier and the page translates it back through the fields
            Map<String, Object> interact = new LinkedHashMap<>();
            interact.put("as", "filter");
            interact.put("brush", "x");
            interact.put("by", List.of(PanelWords.fieldName(binned)));
            panel.put("interact", interact);
            fields = new LinkedHashMap<>(fields);
            fields.put(binned, PanelWords.fieldName(binned));
        }
        if (!ROWLESS.contains(String.valueOf(panel.get("kind")))) {
            panel.put("rows", "$.rows");                      // a metric and a gauge read their figure by an expression of the entry
        }
        Map<String, Object> doc = new LinkedHashMap<>();
        doc.put("rachana", Double.valueOf(ReportMigrator.LEVEL));
        doc.put("sutra", "visual");
        if (panel.containsKey("interact")) {
            doc.put("interact", "filter");                    // the page links its panels (SPEC 2.15.1); the panel says how it takes part
        }
        doc.put("version", 1);
        doc.put("panels", List.of(panel));
        Sutra compiled;
        try {
            compiled = RACHANA.parser().parse(JSON.writeValueAsString(doc), "visual.sutra.yaml", "rupaka");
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
        ViewModel built = BUILDER.build(ViewBuilder.Request.of(data, compiled));
        for (ViewModel.PanelView p : built.panels()) {
            if (p.error() != null) {
                throw new IllegalStateException("the panel of the visual " + visual.id() + " (" + visual.type() + ") could not be bound: " + p.error());
            }
        }
        @SuppressWarnings("unchecked")
        Map<String, Object> tree = (Map<String, Object>) ViewJson.tree(built);
        return new Painted(tree, fields);
    }

    /**
     * The ViewModel of a text visual (the static group: it asks no question, so it has no answer to be painted from): one {@code markdown} panel of its text, written into the page answer
     * (the report's {@code pages[].visuals[]}) as {@code view} with {@code paintedBy: sutra}. The visual's own head carries its title.
     */
    public static Painted textView(Report.Visual visual) {
        Map<String, Object> panel = new LinkedHashMap<>();
        panel.put("id", visual.id());
        panel.put("kind", "markdown");
        panel.put("text", visual.text() == null ? "" : visual.text());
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
        return out;
    }
}
