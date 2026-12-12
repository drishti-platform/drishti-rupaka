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
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * One visual served as a Sutra panel: the thin call of Rachana's {@link ViewBuilder} over the rows {@link LoweredHost} answered (Rachana SPEC 2.14.7: the lowered panel reads
 * {@code rows: $.<panel>}, the entry the host fills with the answer). The only thing done here is naming: {@link PanelWords} says, per visual type, which answer column is which
 * word of the panel kind (label, value, x, y ...); Rachana's {@link Binder} writes every figure ({@code Cell.text} through {@code Formats}, the tone, the series), and the
 * painter (Drishti Elements' views library) draws the ViewModel it gets. There is no second ViewModel producer and no number formatter here.
 *
 * <p>The types in {@link #PANEL_KINDS} are painted from the ViewModel of the migrated panel's kind. The chart kinds the ViewModel has no panel for yet travel as the host kind
 * {@code rupaka.report} (Rūpaka's bridge, {@code META-INF/drishti/host-kinds.yaml}; not a published Elements kind; {@link #BRIDGE_KINDS} shrinks with {@link OldPainter} and goes with
 * the old painter): the panel holds the server's answer unchanged. Stateless.
 */
public final class SutraViews {

    /** The visual types drawn from a ViewModel panel of their own kind. */
    public static final Set<String> PANEL_KINDS = Set.of("table", "multirow-card", "card", "kpi", "gauge", "histogram", "waterfall", "treemap", "scatter", "bubble", "sunburst", "icicle");

    /** The visual types served as the host kind {@code rupaka.report} (the bridge; shrink-only). */
    public static final Set<String> BRIDGE_KINDS = Set.of("bar", "column", "line", "area", "combo", "pie", "donut", "funnel", "calendar", "heatmap", "map");

    /** Every visual type the Sutra painter draws. */
    public static final Set<String> REPORT_KINDS = Set.of("table", "multirow-card", "card", "kpi", "gauge", "histogram", "waterfall", "treemap", "scatter", "bubble", "sunburst", "icicle", "bar", "column", "line",
            "area", "combo", "pie", "donut", "funnel", "calendar", "heatmap", "map");

    /** The bridge host kind: Rūpaka's own, drawn by the report page over the public report part. */
    public static final String HOST_KIND = "rupaka.report";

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

    /** The tone word nearest to a hex colour of a rule ({@code ToneWords.nearest}; owner-approved 2026-12-12), or null when the text is not a hex colour or the nearest has no ViewModel tone. */
    public static String toneOf(String hex) {
        return PanelWords.toneOf(hex);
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
        if (BRIDGE_KINDS.contains(visual.type())) {
            return new Painted(Map.of("panels", List.of(bridge(visual, answer, cols, rows, selected))), Map.of());
        }
        PanelWords.Source source = PanelWords.Source.of(visual, sutra, params);
        if (!PanelWords.uncarriedUsed(source, rows.size()).isEmpty()) {
            return null;                                      // a key the panel cannot carry yet: the old painter draws it (paintedBy old:<TYPE>), nothing is lost quietly
        }
        PanelWords.Mapped m = PanelWords.of(source, cols, rows, answer.get("levels") instanceof List<?> l ? l : List.of(), formats(source, cols, dataset),
                dataset == null || dataset.measures() == null ? Set.of() : dataset.measures().keySet(), totals(answer));
        if (m == null) {
            return null;
        }
        Map<String, Object> panel = new LinkedHashMap<>(m.panel());
        panel.put("id", visual.id());
        panel.put("title", visual.title() == null ? "" : visual.title());
        if (!ROWLESS.contains(String.valueOf(panel.get("kind")))) {
            panel.put("rows", "$.rows");                      // a metric and a gauge read their figure by an expression of the entry
        }
        Map<String, Object> doc = new LinkedHashMap<>();
        doc.put("rachana", Double.valueOf(ReportMigrator.LEVEL));
        doc.put("sutra", "visual");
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
        if (!m.totals().isEmpty()) {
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
        return new Painted(tree, m.fields());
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

    /** The bridge's host panel: the answer unchanged (every figure, bin and box value is the server's). */
    private static Map<String, Object> bridge(Report.Visual visual, Map<String, Object> answer, List<?> cols, List<?> rows, List<String> selected) {
        Map<String, Object> spec = new LinkedHashMap<>();
        spec.put("id", visual.id());
        spec.put("type", visual.type());
        spec.put("title", visual.title() == null ? "" : visual.title());
        spec.put("wells", visual.wells() == null ? Map.of() : visual.wells());
        spec.put("format", visual.format() == null ? Map.of() : visual.format());
        Map<String, Object> shown = new LinkedHashMap<>();
        shown.put("columns", cols);
        shown.put("rows", rows);
        shown.put("meta", answer.get("meta") == null ? Map.of() : answer.get("meta"));
        if (answer.get("highlight") != null) {
            shown.put("highlight", answer.get("highlight"));
        }
        Map<String, Object> options = new LinkedHashMap<>();
        options.put("visual", spec);
        options.put("answer", shown);
        options.put("marks", marks(visual, cols, rows));
        if (selected != null && !selected.isEmpty()) {
            options.put("selected", Map.of("visual", visual.id(), "values", selected));
        }
        Map<String, Object> data = new LinkedHashMap<>();
        data.put("kind", HOST_KIND);
        data.put("options", options);
        data.put("alt", (visual.title() == null || visual.title().isBlank() ? visual.id() : visual.title()) + ", a " + visual.type() + " chart");
        Map<String, Object> panel = new LinkedHashMap<>();
        panel.put("id", visual.id());
        panel.put("kind", "host");
        panel.put("title", visual.title() == null ? "" : visual.title());
        panel.put("data", data);
        return panel;
    }

    private static List<Map<String, Object>> marks(Report.Visual v, List<?> cols, List<?> rows) {
        Map<String, List<String>> wells = v.wells() == null ? Map.of() : v.wells();
        List<String> by = wells.getOrDefault("axis", wells.getOrDefault("details", wells.getOrDefault("location", List.of())));
        List<Map<String, Object>> out = new ArrayList<>();
        if (by.isEmpty()) {
            return out;
        }
        int at = -1;
        for (int i = 0; i < cols.size(); i++) {
            if (cols.get(i) instanceof Map<?, ?> c && by.get(0).equals(c.get("name"))) {
                at = i;
            }
        }
        if (at < 0) {
            return out;
        }
        Set<Object> seen = new LinkedHashSet<>();
        for (Object r : rows) {
            if (r instanceof List<?> row && at < row.size() && row.get(at) != null && seen.add(row.get(at))) {
                out.add(Map.of("value", row.get(at)));
            }
        }
        return out;
    }
}
