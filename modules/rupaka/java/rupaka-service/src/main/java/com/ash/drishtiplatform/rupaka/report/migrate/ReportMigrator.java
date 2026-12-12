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

import com.ash.drishtiplatform.rupaka.report.ReportParser;
import com.ash.drishtiplatform.rupaka.report.migrate.Migration.Finding;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.dataformat.yaml.YAMLFactory;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import java.util.regex.Pattern;

/**
 * The BI report file to Sutra migrator (C3 section 4, W8a step 1): turns the YAML of a report ({@code report:}, {@code pages:}, {@code visuals:}) into a
 * Sutra of language level 1.6 that uses the {@code analytic} profile. A pure function of the text: deterministic, the same input gives the same bytes
 * (canonical block YAML, fixed key order), and a Sutra given back is returned unchanged.
 *
 * <p>Rules (C3 M1 to M9, as built):
 * <ul>
 *   <li>M1 names: {@code report:} becomes {@code sutra:} (kebab; the old name goes to the item record), page ids are kebab, a visual's id is
 *       qualified by its page ({@code <page>-<visual>}) because a Sutra's panel ids are unique across its pages.</li>
 *   <li>M2 keys: every key of the report is renamed or moved as C3 section 2 lists; a key the report grammar does not know is dropped with the
 *       note {@code MIG-001}.</li>
 *   <li>M3 order (owner decision 5): panels are written in the report file's order, which is the keyboard order the report already had.</li>
 *   <li>M4 formats: {@code format:} is copied as written; its schema check belongs to the compiler.</li>
 *   <li>M5 slicers become controls ({@code <page>_<id>} when page-scoped), a bookmark's {@code slicers} become {@code controls}.</li>
 *   <li>Owner decisions 3 and 4: a phone span is the full width (12 columns) on the phone, and a place that does not fit the 12-column grid snaps to
 *       the nearest grid cell, each with the note {@code MIG-003}. Decision 6: a palette name is the nearest series tokens (the host's own for
 *       {@code default}, the Okabe-Ito colours for {@code colour-blind}), else a named theme. Decision 7: a range slicer is a range control, with a
 *       note of what differs. Decision 8: the options of the host kinds that are typed ({@code rupaka.tile}, {@code rupaka.image}) are checked,
 *       {@code MIG-106} in words.</li>
 *   <li>M6 statements, boards, Python, Vega-Lite, entity views, tiles, Perspective and live charts are host kinds ({@code rupaka.<type>}), carried
 *       with no change of meaning.</li>
 *   <li>M7 refusals: {@code MIG-101} a visual type the profile does not carry, {@code MIG-102} a {@code dataset:} that is not a table,
 *       {@code MIG-103} a reserved type; {@code MIG-104} a report that does not read; {@code MIG-105} a well the target kind cannot take, {@code MIG-106} a typed
 *       option of a host kind that is missing or of the wrong type ({@code MIG-107} is retired: a sort's {@code by} and the wells of a host kind take {@code { param }}). A
 *       refused report gives no Sutra and is not served; nothing is dropped silently.</li>
 *   <li>M8 idempotence: migrating twice, or migrating a Sutra, gives the same bytes. (The lowered-plan equality is the side-by-side proof's.)</li>
 *   <li>M9 workspace items are migrated by an admin command that calls this class per draft and version; not part of this class.</li>
 * </ul>
 *
 * <p>Notes ({@code MIG-00x}) never refuse: {@code 001} a key dropped, {@code 002} a name rewritten, {@code 003} a value adjusted, {@code 004} a visual
 * migrated as another kind, {@code 005} slicer place or format not carried, {@code 006} a kind guessed, {@code 007} a reference to a slicer left
 * out where the slicer is now a control, {@code 008} a format value the format schema refuses, carried as written, {@code 009} a field parameter of the wells
 * made a control.
 */
public final class ReportMigrator {

    /** The language level the migrator writes. */
    public static final String LEVEL = "1.7";

    private static final ObjectMapper YAML = new ObjectMapper(new YAMLFactory());
    private static final Set<String> TOP = Set.of("rachana", "report", "version", "title", "description", "sample", "dataset", "model", "perspective", "measures",
            "theme", "dates", "filters", "bookmarks", "layouts", "links", "tests", "pages", "owner", "tags", "endorsement", "endorsedBy", "audience", "board",
            "statement", "as-of", "selection");
    private static final Set<String> PAGE = Set.of("id", "title", "filters", "drillthrough", "visuals", "layout", "tooltip", "interactions");
    private static final Set<String> VISUAL = Set.of("id", "type", "title", "at", "wells", "filters", "sort", "limit", "hierarchy", "drillthrough", "format", "text",
            "src", "alt", "interacts", "action", "dataset", "tooltip", "from", "alert");
    /** The series colours of the report palette {@code colour-blind} (Okabe-Ito), as the console draws them. */
    private static final List<String> OKABE_ITO = List.of("#0072b2", "#e69f00", "#009e73", "#cc79a7", "#56b4e9", "#d55e00", "#f0e442", "#666666");
    private static final Set<String> RESERVED = Set.of("shape");
    /** The report visual type a Sutra panel kind stands for: {@link Kinds} read in reverse (the canvas draws a panel as the visual the published path draws). */
    public static String visualType(String kind, Map<String, Object> options) {
        return Kinds.typeOf(kind, options);
    }

    /** The panel a report visual type is written as: {@code kind}, then the options beside it ({@code type}, {@code horizontal}, {@code mode}); null for a type that is not a panel kind. */
    public static Map<String, Object> panelOf(String type) {
        Kinds k = Kinds.of(type);
        if (k == null) {
            return null;
        }
        Map<String, Object> out = new java.util.LinkedHashMap<>();
        out.put("kind", k.kind());
        if (k.type() != null) {
            out.put("type", k.type());
        }
        out.putAll(k.extra());
        return out;
    }

    /**
     * The visuals the canvas's picker offers (the host half of {@code StudioHost.visuals}): each report type that is a panel kind in its own right (a row of the table with no
     * migration note: a kpi, a multi-row card and a button are other types that land on the same kinds), in table order, with the panel words it is written as ({@link #panelOf})
     * and the wells the kind takes. One table, read both ways: the migrator and the picker never disagree about which panel is which visual.
     */
    public static List<Map<String, Object>> visuals() {
        List<Map<String, Object>> out = new java.util.ArrayList<>();
        for (String type : Kinds.types()) {
            Kinds k = Kinds.of(type);
            if (k.note() != null || "text".equals(type) || out.stream().anyMatch(o -> o.get("panel").equals(panelOf(type)))) {
                continue;                                   // a bubble is a scatter's panel: the first type of the words is the visual
            }
            Map<String, Object> v = new java.util.LinkedHashMap<>();
            v.put("id", type);
            String words = type.replace('-', ' ');
            v.put("label", Character.toUpperCase(words.charAt(0)) + words.substring(1));
            v.put("panel", panelOf(type));
            v.put("wells", k.wells());
            out.add(v);
        }
        return out;
    }

    /** Every report visual type the migrator maps to a panel kind. */
    public static Set<String> reportTypes() {
        return Kinds.types();
    }

    /** The report visual types that stay host kinds of the module (C3 section 2.4, class H). */
    static final Set<String> HOST_TYPES = Set.of("tile", "python", "vega-lite", "entity-view", "decomposition", "perspective-grid", "perspective-pivot",
            "perspective-chart", "live-chart", "image");
    private static final Set<String> SLICER_FORMAT = Set.of("mode", "style", "scope", "syncGroup", "default", "options");
    private static final Pattern DATEISH = Pattern.compile("(?i).*(date|_dt|time|day|maturity|expiry|tenor|month|year).*");
    private static final Pattern TABLE = Pattern.compile("[a-z][a-z0-9-]*\\.[A-Za-z][A-Za-z0-9_-]*");
    private static final String HEADER = "Project Drishti · Any data. Any domain. One grammar.\n\nCopyright (c) 2026 Ashutosh Sinha <ajsinha@gmail.com>.\nAll rights reserved.\n\n"
            + "PROPRIETARY AND CONFIDENTIAL.\n\nThis file is the confidential and proprietary property of Ashutosh Sinha.\nUnauthorised copying, use, modification, distribution or disclosure of this\n"
            + "file, via any medium, is strictly prohibited except with the express prior\nwritten permission of the copyright holder.\n\nSee the LICENSE file in the root of this repository for the full terms.";

    /**
     * What the migrator may ask of its host.
     *
     * @param tableName the declared name of the table a v1 report's {@code dataset:} (a catalogue id, a file name, a title or the name itself) names, so that
     *     {@code model: table:<name>} reads it; null when it names no table. The default takes {@code <domain>.<name>} as the name.
     */
    public record Options(Function<String, String> tableName) {
        /** The defaults. */
        public static Options defaults() {
            return new Options(d -> TABLE.matcher(d).matches() ? d : null);
        }
    }

    private final Options options;
    private final List<Finding> notes = new ArrayList<>();
    private final List<Finding> refusals = new ArrayList<>();
    private final Map<String, String> pageIds = new LinkedHashMap<>();
    /** page (report id) to visual (report id) to the panel's id; a slicer's value is its control's id. */
    private final Map<String, Map<String, String>> panelIds = new LinkedHashMap<>();
    private final Map<String, Map<String, String>> controlIds = new LinkedHashMap<>();
    /** A slicer's own filters by control id: the host narrows that control's list of values with them (a Sutra control has no filter key). */
    private final Map<String, List<Object>> slicerFilters = new LinkedHashMap<>();
    /** A slicer's own dataset by control id, as {@code table:<name>}: the model that lists the control's values. */
    private final Map<String, String> slicerModels = new LinkedHashMap<>();
    private final Set<String> usedControls = new LinkedHashSet<>();
    /** The model's field parameters the report's wells name ({@code param.<name>}) to the id of the control that stands for each. */
    private final Map<String, String> paramControls = new LinkedHashMap<>();

    private ReportMigrator(Options options) {
        this.options = options;
    }

    /** Migrates one report file with the default options. */
    public static Migration migrate(String text) {
        return migrate(text, Options.defaults());
    }

    /** Migrates one report file. Never throws for a bad document: a report that cannot migrate is refused in words. */
    public static Migration migrate(String text, Options options) {
        return new ReportMigrator(options).run(text);
    }

    // ---- the run -----------------------------------------------------------------------------------------------------

    private Migration run(String text) {
        Object tree;
        try {
            tree = text == null || text.isBlank() ? null : YAML.readValue(text, Object.class);
        } catch (JsonProcessingException e) {
            refuse("MIG-104", "", "the YAML does not read: " + e.getOriginalMessage());
            return result(null, null, Map.of());
        }
        if (!(tree instanceof Map<?, ?> rawRoot)) {
            refuse("MIG-104", "", "a report is a YAML mapping with at least report:, pages: and model: or dataset:");
            return result(null, null, Map.of());
        }
        Map<String, Object> root = cast(rawRoot);
        if (root.containsKey("sutra") && !root.containsKey("report")) {                       // M8: a Sutra is already migrated
            return new Migration(String.valueOf(root.get("sutra")), text, Map.of(), List.of(), List.of());
        }
        root.keySet().stream().filter(k -> !TOP.contains(k)).forEach(k -> note("MIG-001", k, "the key '" + k + "' is not part of the report grammar and is dropped"));
        Object rachana = root.getOrDefault("rachana", 1);
        if (!(rachana instanceof Integer r) || r != 1 && r != 2) {
            refuse("MIG-104", "rachana", "a report is rachana: 1 or 2, not " + rachana);
        }
        String name = str(root.get("report"));
        if (name.isBlank()) {
            refuse("MIG-104", "report", "report: names the report");
        }
        List<Object> pages = list(root.get("pages"));
        if (pages.isEmpty()) {
            refuse("MIG-104", "pages", "a report needs pages: with at least one page");
        }
        String model = modelOf(str(root.get("model")), str(root.get("dataset")), "dataset");
        prescan(pages);
        if (!refusals.isEmpty()) {
            return result(null, null, Map.of());
        }
        ReportParser.Result parsed = ReportParser.parse(snapPlaces(pages) ? writeBack(root) : text);
        for (ReportParser.Problem p : parsed.problems()) {
            if (!p.error()) {
                continue;
            }
            if (p.path().contains(".format.") || p.path().endsWith(".format")) {                 // M4: a format value the schema refuses is carried as written and reported
                note("MIG-008", p.path(), "the format is carried as written, though the format schema refuses it (" + p.code() + "): " + p.message());
            } else {
                refuse("MIG-104", p.path(), "the report does not read (" + p.code() + "): " + p.message());
            }
        }
        if (!refusals.isEmpty()) {
            return result(null, null, Map.of());
        }
        String sutra = sutraName(name);
        Map<String, Object> item = item(root, name);
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("rachana", Double.valueOf(LEVEL));
        out.put("sutra", sutra);
        out.put("version", root.get("version") instanceof Integer v && v >= 1 ? v : 1);
        put(out, "description", str(root.get("description")).strip());
        String title = str(root.get("title"));
        if (!title.isBlank()) {
            out.put("page", map("title", title));
        }
        int notesAt = out.size();
        put(out, "model", model);
        links(root.get("links"), out);
        put(out, "perspective", str(root.get("perspective")));
        measures(root.get("measures"), out);
        theme(root.get("theme"), out);
        dates(root.get("dates"), out);
        put(out, "as-of", str(root.get("as-of")));
        put(out, "selection", str(root.get("selection")).isBlank() ? "single" : str(root.get("selection")));   // GL1: an old report with no word is the old default, one brush at a time
        out.put("interact", "filter");                                  // GL1: linking is opt-in at 1.7; the old report linked its visuals, so the page says so (dropped below when nothing links)
        linked = false;
        List<Object> filters = filters(root.get("filters"), "filters");
        if (!filters.isEmpty()) {
            out.put("filters", filters);
        }
        assignIds(pages);
        List<Object> controls = new ArrayList<>();
        List<Object> outPages = new ArrayList<>();
        for (Object p : pages) {
            outPages.add(page(cast(p), root, controls));
        }
        paramControls.forEach((param, ctl) -> controls.add(paramControlOf(param, ctl)));
        if (!controls.isEmpty()) {
            out.put("controls", controls);
        }
        bookmarks(root.get("bookmarks"), out);
        if (root.get("tests") instanceof List<?> t && !t.isEmpty()) {
            out.put("tests", tests(t));
        }
        if (root.get("board") instanceof Map<?, ?> b && !b.isEmpty()) {
            out.put("board", b);
        }
        if (root.get("statement") instanceof Map<?, ?> s && !s.isEmpty()) {
            out.put("statement", s);
        }
        out.put("pages", outPages);
        if (!linked) {
            out.remove("interact");                                     // no page has two panels that read the model, and none has a pair: nothing to link
        }
        if (!refusals.isEmpty()) {
            return result(null, null, Map.of());
        }
        Map<String, Object> ordered = new LinkedHashMap<>();
        int i = 0;
        for (Map.Entry<String, Object> e : out.entrySet()) {
            if (i++ == notesAt) {
                putNotes(ordered, text, name);
            }
            ordered.put(e.getKey(), e.getValue());
        }
        String yaml = header(text) + MigrationYaml.write(ordered);
        return new Migration(sutra, yaml, item, List.copyOf(notes), List.of(), new Migration.Ids(Map.copyOf(pageIds), copy(panelIds), copy(controlIds), Map.copyOf(slicerFilters), Map.copyOf(slicerModels)));
    }

    /** The report as YAML again, when a place was snapped (the report parser checks what the migrator will write). */
    private static String writeBack(Map<String, Object> root) {
        try {
            return YAML.writeValueAsString(root);
        } catch (JsonProcessingException e) {
            throw new IllegalStateException(e);
        }
    }

    /**
     * Owner decision 4: a place that does not fit the 12-column grid (x 0 to 11, w 1 to 12, x + w at most 12, y 0 or more, h 1 to 40) snaps to the nearest
     * grid cell, with the note {@code MIG-003}. A visual with no {@code w} and {@code h} has no place to snap and is the report parser's to refuse.
     */
    private boolean snapPlaces(List<Object> pages) {
        boolean any = false;
        int pi = 0;
        for (Object p : pages) {
            int vi = 0;
            for (Object v : list(map(p).get("visuals"))) {
                String at = "pages[" + pi + "].visuals[" + vi++ + "].at";
                Map<String, Object> g = map(v).get("at") instanceof Map<?, ?> m ? cast(m) : null;
                if (g == null || !g.containsKey("w") || !g.containsKey("h") || !(g.get("w") instanceof Number) || !(g.get("h") instanceof Number)) {
                    continue;
                }
                double dx = g.get("x") instanceof Number n ? n.doubleValue() : 0, dy = g.get("y") instanceof Number n ? n.doubleValue() : 0;
                double dw = ((Number) g.get("w")).doubleValue(), dh = ((Number) g.get("h")).doubleValue();
                int sw = (int) Math.max(1, Math.min(12, Math.round(dw)));
                int sx = (int) Math.max(0, Math.min(11, Math.round(dx)));
                if (sx + sw > 12) {
                    sx = 12 - sw;
                }
                int sy = (int) Math.max(0, Math.min(1000, Math.round(dy)));
                int sh = (int) Math.max(1, Math.min(40, Math.round(dh)));
                if (sx != dx || sy != dy || sw != dw || sh != dh) {
                    note("MIG-003", at, "the place {x: " + g.get("x") + ", y: " + g.get("y") + ", w: " + g.get("w") + ", h: " + g.get("h") + "} does not fit the 12-column grid and snaps to the nearest"
                            + " grid cell {x: " + sx + ", y: " + sy + ", w: " + sw + ", h: " + sh + "}");
                    g.put("x", sx);
                    g.put("y", sy);
                    g.put("w", sw);
                    g.put("h", sh);
                    any = true;
                }
            }
            pi++;
        }
        return any;
    }

    private static Map<String, Map<String, String>> copy(Map<String, Map<String, String>> in) {
        Map<String, Map<String, String>> out = new LinkedHashMap<>();
        in.forEach((k, v) -> out.put(k, Map.copyOf(v)));
        return java.util.Collections.unmodifiableMap(out);
    }

    private Migration result(String name, String yaml, Map<String, Object> item) {
        return new Migration(name, yaml, item, List.copyOf(notes), List.copyOf(refusals));
    }

    private void note(String code, String path, String message) {
        notes.add(new Finding(code, path, message));
    }

    private void refuse(String code, String path, String message) {
        refusals.add(new Finding(code, path, message));
    }

    // ---- refusals before anything is built ----------------------------------------------------------------------------

    private void prescan(List<Object> pages) {
        int pi = 0;
        for (Object p : pages) {
            Map<String, Object> page = p instanceof Map<?, ?> m ? cast(m) : Map.of();
            int vi = 0;
            for (Object v : list(page.get("visuals"))) {
                String at = "pages[" + pi + "].visuals[" + vi++ + "]";
                if (!(v instanceof Map<?, ?> vm)) {
                    continue;
                }
                String type = str(vm.get("type"));
                if (RESERVED.contains(type)) {
                    refuse("MIG-103", at + ".type", "the visual type '" + type + "' is reserved and was never built; the report cannot be migrated until it is replaced");
                } else if (!Kinds.known(type) && !type.isBlank()) {
                    refuse("MIG-101", at + ".type", "the visual type '" + type + "' is not carried by the analytic profile or the module's host kinds");
                }
                String ds = str(vm.get("dataset"));
                if (!ds.isBlank() && options.tableName().apply(ds) == null) {
                    refuse("MIG-102", at + ".dataset", "the dataset '" + ds + "' is not a table: make a model of it first, then name the model");
                }
            }
            pi++;
        }
    }

    /** {@code model:} as written ({@code dataset:<name>}, the form a promoted run is stored in, as {@code table:<name>}), or a table dataset as {@code table:<name>}; a dataset that is no table is {@code MIG-102}. */
    private String modelOf(String model, String dataset, String path) {
        if (!model.isBlank()) {
            return model.startsWith("dataset:") ? "table:" + model.substring("dataset:".length()).strip() : model;       // a promoted run's "dataset:<name>" is the written form "table:<name>"
        }
        if (dataset.isBlank()) {
            return "";
        }
        String name = options.tableName().apply(dataset);
        if (name == null) {
            refuse("MIG-102", path, "the dataset '" + dataset + "' is not a table: make a model of it first, then name the model");
            return "";
        }
        return "table:" + name;
    }

    // ---- names -------------------------------------------------------------------------------------------------------

    static String kebab(String s, String prefix, int max) {
        String k = s.toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9-]+", "-").replaceAll("-{2,}", "-").replaceAll("^-+|-+$", "");
        if (k.isEmpty() || !Character.isLetter(k.charAt(0))) {
            k = prefix + k;
        }
        return k.length() > max ? k.substring(0, max).replaceAll("-+$", "") : k;
    }

    /** The id the report parser makes up for a page that has none (its title as a slug, else {@code page<n>}). */
    private static String slug(String title, String fallback) {
        String s = title.toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9]+", "-").replaceAll("^-+|-+$", "");
        return s.isEmpty() ? fallback : s.length() > 40 ? s.substring(0, 40) : s;
    }

    private String sutraName(String report) {
        String k = kebab(report, "r-", 64);
        if (k.length() < 2) {
            k = k + "-r";
        }
        if (!k.equals(report)) {
            note("MIG-002", "report", "the name '" + report + "' became '" + k + "' (a Sutra's name is lower-case kebab); the old name is kept in the item record");
        }
        return k;
    }

    private void assignIds(List<Object> pages) {
        Set<String> seen = new LinkedHashSet<>();
        int i = 0;
        for (Object p : pages) {
            Map<String, Object> page = cast(p);
            i++;
            String orig = str(page.get("id"));
            if (orig.isBlank()) {
                orig = slug(str(page.get("title")), "page" + i);
                page.put("id", orig);
            }
            String k = kebab(orig, "p-", 64);
            String unique = k;
            for (int n = 2; !seen.add(unique); n++) {
                unique = k + "-" + n;
            }
            if (!unique.equals(orig)) {
                note("MIG-002", "pages[" + (i - 1) + "].id", "the page id '" + orig + "' became '" + unique + "' (lower-case kebab)");
            }
            pageIds.put(orig, unique);
            Map<String, String> panels = new LinkedHashMap<>();
            Map<String, String> ctl = new LinkedHashMap<>();
            panelIds.put(orig, panels);
            controlIds.put(orig, ctl);
            int v = 0;
            for (Object o : list(page.get("visuals"))) {
                Map<String, Object> vis = cast(o);
                v++;
                String vid = str(vis.get("id"));
                if (vid.isBlank()) {
                    vid = "v" + v;
                    vis.put("id", vid);
                }
                if ("slicer".equals(str(vis.get("type")))) {
                    ctl.put(vid, controlId(unique, orig, vid, vis));
                } else {
                    panels.put(vid, unique + "-" + kebab(vid, "v-", 40));
                }
            }
        }
        Set<String> all = new LinkedHashSet<>();
        panelIds.values().forEach(m -> m.values().forEach(id -> {
            if (!all.add(id)) {
                refuse("MIG-104", "pages", "two visuals are both called '" + id + "' after the page's id is put in front: rename one of them");
            }
        }));
    }

    private String controlId(String sutraPage, String origPage, String vid, Map<String, Object> slicer) {
        String scope = str(map(slicer.get("format")).get("scope"));
        String base = ("report".equals(scope) ? "" : sutraPage.replace('-', '_') + "_") + vid.replaceAll("[^A-Za-z0-9_]+", "_");
        if (!Character.isLetter(base.charAt(0))) {
            base = "c_" + base;
        }
        String id = base;
        if (id.length() > 32) {
            id = base.substring(0, 25) + "_" + String.format("%06x", base.hashCode() & 0xffffff);
        }
        for (int n = 2; !usedControls.add(id); n++) {
            id = (base.length() > 28 ? base.substring(0, 28) : base) + "_" + n;
        }
        if (!id.equals(vid)) {
            note("MIG-002", "pages[" + origPage + "].visuals[" + vid + "].id", "the slicer '" + vid + "' is the control '" + id + "' (a control's id has letters, digits and _ only, 32 at most"
                    + ("report".equals(scope) ? ")" : "; the page's id is put in front because a page-scoped control belongs to its page)"));
        }
        return id;
    }

    // ---- document keys -----------------------------------------------------------------------------------------------

    private Map<String, Object> item(Map<String, Object> root, String name) {
        Map<String, Object> item = new LinkedHashMap<>();
        item.put("name", name);
        for (String k : List.of("sample", "endorsement", "endorsedBy", "tags", "owner", "audience")) {
            if (root.get(k) != null) {
                item.put(k, root.get(k));
            }
        }
        return item;
    }

    private void links(Object v, Map<String, Object> out) {
        List<Object> links = new ArrayList<>();
        for (Object l : list(v)) {
            Object fields = l instanceof Map<?, ?> m ? m.get("fields") : l;
            links.add(new ArrayList<>(list(fields)));
        }
        if (!links.isEmpty()) {
            out.put("links", links);
        }
    }

    private void measures(Object v, Map<String, Object> out) {
        if (!(v instanceof Map<?, ?> m) || m.isEmpty()) {
            return;
        }
        Map<String, Object> ms = new LinkedHashMap<>();
        for (Map.Entry<?, ?> e : m.entrySet()) {
            if (e.getValue() instanceof Map<?, ?> d) {
                Map<String, Object> one = new LinkedHashMap<>();
                for (String k : List.of("expr", "format", "description")) {
                    put(one, k, str(d.get(k)));
                }
                d.keySet().stream().filter(k -> !List.of("expr", "format", "description").contains(String.valueOf(k)))
                        .forEach(k -> note("MIG-001", "measures." + e.getKey() + "." + k, "the key '" + k + "' of a measure is dropped (a measure takes expr, format, description)"));
                ms.put(String.valueOf(e.getKey()), one);
            } else {
                ms.put(String.valueOf(e.getKey()), e.getValue());
            }
        }
        out.put("measures", ms);
    }

    private void theme(Object v, Map<String, Object> out) {
        if (v == null) {
            return;
        }
        Map<String, Object> in = v instanceof Map<?, ?> m ? cast(m) : null;
        String use = in == null ? "" : str(in.get("use"));
        String palette = in == null ? str(v) : str(in.get("palette"));
        if (in == null && !palette.isBlank() && !com.ash.drishtiplatform.rupaka.report.Report.PALETTES.contains(palette)) {
            use = palette;                                           // a bare name that is no palette names a theme item
            palette = "";
        }
        Map<String, Object> theme = new LinkedHashMap<>();
        if (use.isBlank() && !palette.isBlank()) {                         // owner decision 6: the nearest series tokens, else a named theme
            switch (palette) {
                case "default" -> {
                    palette = "";
                    note("MIG-003", "theme.palette", "the palette 'default' is not written: the Elements series tokens of the host's theme are the default colours");
                }
                case "colour-blind" -> {
                    theme.put("palette", new ArrayList<>(OKABE_ITO));
                    note("MIG-003", "theme.palette", "the palette 'colour-blind' is the list of the Okabe-Ito series colours " + OKABE_ITO);
                    palette = "";
                }
                default -> {
                    use = palette;
                    note("MIG-003", "theme.palette", "the palette '" + palette + "' has no series colours of its own: it is written as theme use: " + palette + " (a named theme of the host)");
                }
            }
        } else if (!palette.isBlank()) {
            note("MIG-003", "theme.palette", "the palette '" + palette + "' is dropped: the theme is the named theme '" + use + "' (a theme names its colours or uses a palette, not both)");
        }
        put(theme, "use", use);
        if (in != null) {
            put(theme, "background", str(in.get("background")));
            in.keySet().stream().filter(k -> !List.of("use", "palette", "background").contains(k))
                    .forEach(k -> note("MIG-001", "theme." + k, "the theme key '" + k + "' is dropped"));
        }
        if (!theme.isEmpty()) {
            out.put("theme", theme);
        }
    }

    private void dates(Object v, Map<String, Object> out) {
        if (v instanceof Map<?, ?> m) {
            Map<String, Object> d = new LinkedHashMap<>();
            put(d, "from", str(m.get("from")));
            put(d, "to", str(m.get("to")));
            if (!d.isEmpty()) {
                out.put("dates", d);
            }
        }
    }

    private void bookmarks(Object v, Map<String, Object> out) {
        List<Object> bs = new ArrayList<>();
        int i = 0;
        for (Object o : list(v)) {
            Map<String, Object> b = cast(o);
            String at = "bookmarks[" + i++ + "]";
            Map<String, Object> one = new LinkedHashMap<>();
            one.put("name", str(b.get("name")));
            String page = str(b.get("page"));
            put(one, "page", pageIds.get(page));
            Map<String, Object> controls = new LinkedHashMap<>();
            for (Map.Entry<String, Object> e : map(b.get("slicers")).entrySet()) {
                String id = controlIds.getOrDefault(page, Map.of()).get(e.getKey());
                if (id == null) {
                    id = controlIds.values().stream().map(m -> m.get(e.getKey())).filter(java.util.Objects::nonNull).findFirst().orElse(null);
                }
                if (id == null) {
                    refuse("MIG-104", at + ".slicers." + e.getKey(), "the bookmark sets the slicer '" + e.getKey() + "', which no page of the report has");
                } else {
                    controls.put(id, e.getValue() instanceof List<?> ? e.getValue() : new ArrayList<>(java.util.Arrays.asList(e.getValue())));
                }
            }
            if (!controls.isEmpty()) {
                one.put("controls", controls);
            }
            List<Object> f = filters(b.get("filters"), at + ".filters");
            if (!f.isEmpty()) {
                one.put("filters", f);
            }
            b.keySet().stream().filter(k -> !List.of("name", "page", "slicers", "filters").contains(k))
                    .forEach(k -> note("MIG-001", at + "." + k, "the bookmark key '" + k + "' is dropped"));
            bs.add(one);
        }
        if (!bs.isEmpty()) {
            out.put("bookmarks", bs);
        }
    }

    private List<Object> filters(Object v, String path) {
        List<Object> out = new ArrayList<>();
        int i = 0;
        for (Object o : list(v)) {
            Map<String, Object> f = cast(o);
            String at = path + "[" + i++ + "]";
            Map<String, Object> one = new LinkedHashMap<>();
            String op = str(f.getOrDefault("op", "in")).toLowerCase(Locale.ROOT);
            one.put("field", str(f.get("field")));
            one.put("op", op);
            if ("top".equals(op)) {
                one.put("n", f.get("n"));
                one.put("by", str(f.get("by")));
                one.put("dir", str(f.getOrDefault("dir", "desc")).toLowerCase(Locale.ROOT));
            } else {
                Object vs = f.containsKey("values") ? f.get("values") : f.get("value");
                List<Object> values = vs == null ? new ArrayList<>() : vs instanceof List<?> l ? new ArrayList<>(l) : new ArrayList<>(java.util.Arrays.asList(vs));
                one.put("values", values);
            }
            f.keySet().stream().filter(k -> !List.of("field", "op", "values", "value", "n", "by", "dir").contains(k))
                    .forEach(k -> note("MIG-001", at + "." + k, "the filter key '" + k + "' is dropped"));
            out.add(one);
        }
        return out;
    }

    // ---- notes ---------------------------------------------------------------------------------------------------------

    /** The leading comment block of the report, minus the licence header: it becomes the Sutra's {@code notes:}, with what the migration changed. */
    private void putNotes(Map<String, Object> out, String text, String name) {
        StringBuilder sb = new StringBuilder();
        String lead = leadingComments(text);
        if (!lead.isBlank()) {
            sb.append(lead.strip()).append("\n\n");
        }
        sb.append("Migrated from the report file '").append(name).append("' by the Rūpaka report migrator (analytic profile, level ").append(LEVEL).append(").");
        for (Finding f : notes) {
            sb.append("\n").append(f);
        }
        out.put("notes", sb.toString());
    }

    static String leadingComments(String text) {
        List<String> lines = new ArrayList<>();
        for (String raw : text.split("\n", -1)) {
            String l = raw.stripTrailing();
            if (l.startsWith("#")) {
                lines.add(l.length() > 1 && l.charAt(1) == ' ' ? l.substring(2) : l.substring(1));
            } else if (l.isBlank()) {
                lines.add("");
            } else {
                break;
            }
        }
        String joined = String.join("\n", lines);
        String licence = joined.contains("Project Drishti") ? joined.substring(0, Math.max(0, joined.indexOf("full terms.") < 0 ? 0 : joined.indexOf("full terms.") + "full terms.".length())) : "";
        return joined.substring(licence.length()).strip();
    }

    private static String header(String text) {
        StringBuilder sb = new StringBuilder();
        for (String l : HEADER.split("\n", -1)) {
            sb.append(l.isEmpty() ? "#" : "# " + l).append('\n');
        }
        return sb.append('\n').toString();
    }

    // ---- pages -------------------------------------------------------------------------------------------------------

    private Map<String, Object> page(Map<String, Object> page, Map<String, Object> root, List<Object> controls) {
        String orig = str(page.get("id"));
        int pi = new ArrayList<>(pageIds.keySet()).indexOf(orig);
        String at = "pages[" + pi + "]";
        page.keySet().stream().filter(k -> !PAGE.contains(k)).forEach(k -> note("MIG-001", at + "." + k, "the key '" + k + "' is not part of the report grammar and is dropped"));
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("id", pageIds.get(orig));
        put(out, "title", str(page.get("title")));
        List<Object> filters = filters(page.get("filters"), at + ".filters");
        if (!filters.isEmpty()) {
            out.put("filters", filters);
        }
        if (page.get("drillthrough") instanceof Map<?, ?> d) {
            out.put("drill-target", new ArrayList<>(list(d.get("fields"))));
        }
        if (Boolean.TRUE.equals(page.get("tooltip"))) {
            out.put("tooltip", true);
        }
        String layout = str(page.getOrDefault("layout", "grid"));
        Map<String, Object> lay = new LinkedHashMap<>();
        if (!"grid".equals(layout)) {
            lay.put("kind", layout);
        }
        lay.put("grid", "placed");
        out.put("layout", lay);
        Map<String, String> slicerIds = controlIds.get(orig);
        Map<String, Object> pairs = interactions(page.get("interactions"), orig, at);
        for (String dev : List.of("phone", "tablet")) {
            tier(map(map(root.get("layouts")).get(dev)).get(orig), dev, orig, out);
        }
        List<Object> panels = new ArrayList<>();
        List<Map<String, Object>> visuals = new ArrayList<>();
        List<Object> raw = list(page.get("visuals"));
        for (int i = 0; i < raw.size(); i++) {
            Map<String, Object> v = cast(raw.get(i));
            v.put("$index", i);
            visuals.add(v);
        }
        List<String> slicerNotes = new ArrayList<>();
        for (Map<String, Object> v : visuals) {
            String vat = at + ".visuals[" + v.get("$index") + "]";
            v.remove("$index");
            if ("slicer".equals(str(v.get("type")))) {
                controls.add(control(v, orig, slicerIds.get(str(v.get("id"))), vat));
                slicerNotes.add(str(v.get("id")));
            } else {
                panels.add(Panels.build(this, v, orig, vat));
            }
        }
        if (!slicerNotes.isEmpty()) {
            note("MIG-005", at, "the slicers " + slicerNotes + " are controls of the Sutra now; the places they had on the grid are not carried (controls sit in the strip)");
        }
        linking(panels, pairs);
        out.put("panels", panels);
        return out;
    }

    /** GL1 (SPEC 2.15.5): the 1.6 matrix of a page is {@code interact.to} on each source panel; a panel that took no part is {@code interact: none} (set by the panel). */
    private void linking(List<Object> panels, Map<String, Object> pairs) {
        int reading = 0;
        for (Object o : panels) {
            Map<String, Object> panel = cast(o);
            if (panel.get("wells") != null) {
                reading++;
            }
            if ("none".equals(panel.get("interact"))) {
                linked = true;                                              // the word is kept: it says something only on a page that links (the view then carries { as: none })
            }
            if (pairs.get(panel.get("id")) != null && !"none".equals(panel.get("interact"))) {
                Map<String, Object> mapping = new LinkedHashMap<>(panel.get("interact") instanceof Map<?, ?> have ? cast(have) : Map.of());
                mapping.put("to", pairs.get(panel.get("id")));
                panel.put("interact", mapping);
                linked = true;
            }
        }
        if (reading >= 2) {
            linked = true;
        }
    }

    /** Whether any page of the report being migrated links its panels (a pair, or two panels that read the model): the Sutra then says {@code interact: filter}. */
    private boolean linked;

    private static int num(Object o) {
        return o instanceof Number n ? n.intValue() : 0;
    }

    private Map<String, Object> interactions(Object v, String orig, String at) {
        Map<String, Object> in = map(v);
        if (in.isEmpty()) {
            return Map.of();
        }
        Map<String, Object> rows = new LinkedHashMap<>();
        for (Map.Entry<String, Object> src : in.entrySet()) {
            String s = panelIds.get(orig).get(src.getKey());
            if (s == null) {
                note("MIG-007", at + ".interactions." + src.getKey(), "the interactions of the slicer '" + src.getKey() + "' are left out: it is a control now and filters by its scope");
                continue;
            }
            Map<String, Object> row = new LinkedHashMap<>();
            for (Map.Entry<String, Object> t : map(src.getValue()).entrySet()) {
                String target = panelIds.get(orig).get(t.getKey());
                if (target == null) {
                    note("MIG-007", at + ".interactions." + src.getKey() + "." + t.getKey(), "the interaction towards the slicer '" + t.getKey() + "' is left out: it is a control now");
                } else {
                    row.put(target, str(t.getValue()).toLowerCase(Locale.ROOT));
                }
            }
            if (!row.isEmpty()) {
                rows.put(s, row);
            }
        }
        return rows;
    }

    /** A page's {@code layouts.<device>} entry: {@code order}, {@code hide}, {@code span}, {@code wide} over panel ids. */
    private void tier(Object v, String dev, String orig, Map<String, Object> out) {
        if (!(v instanceof Map<?, ?>)) {
            return;
        }
        Map<String, Object> in = cast(v);
        String at = "layouts." + dev + "." + orig;
        Map<String, Object> t = new LinkedHashMap<>();
        for (String k : List.of("order", "hide", "span", "wide")) {
            if (!in.containsKey(k)) {
                continue;
            }
            if ("span".equals(k)) {
                Map<String, Object> span = new LinkedHashMap<>();
                for (Map.Entry<String, Object> e : map(in.get(k)).entrySet()) {
                    String id = panelId(orig, e.getKey(), at + ".span");
                    if (id != null) {
                        int rows = num(e.getValue());
                        if ("phone".equals(dev)) {                                       // owner decision 3: on a phone the width is always the whole screen
                            span.put(id, 12);
                            note("MIG-003", at + ".span." + e.getKey(), "the phone span of '" + e.getKey() + "' was " + rows + " grid rows (a height) and is the full width, 12 columns, now: a phone"
                                    + " panel always takes the whole screen width");
                        } else {
                            span.put(id, Math.min(rows, 12));
                            note("MIG-003", at + ".span." + e.getKey(), "the " + dev + " span of '" + e.getKey() + "' was " + rows + " grid rows and is the column count " + Math.min(rows, 12)
                                    + " now (a Sutra's span is columns, 1 to 12): check the result");
                        }
                    }
                }
                if (!span.isEmpty()) {
                    t.put(k, span);
                }
            } else {
                List<Object> ids = new ArrayList<>();
                for (Object o : list(in.get(k))) {
                    String id = panelId(orig, str(o), at + "." + k);
                    if (id != null) {
                        ids.add(id);
                    }
                }
                if (!ids.isEmpty()) {
                    t.put(k, ids);
                }
            }
        }
        in.keySet().stream().filter(k -> !List.of("order", "hide", "span", "wide").contains(k)).forEach(k -> note("MIG-001", at + "." + k, "the key '" + k + "' is dropped"));
        if (!t.isEmpty()) {
            out.put(dev, t);
        }
    }

    /** The panel id of a visual named in a layout; null (with a note) when it is a slicer or unknown. */
    private String panelId(String page, String visual, String at) {
        String id = panelIds.getOrDefault(page, Map.of()).get(visual);
        if (id == null) {
            note("MIG-007", at, "'" + visual + "' is left out: it is " + (controlIds.getOrDefault(page, Map.of()).containsKey(visual) ? "a slicer, a control now" : "not a visual of the page"));
        }
        return id;
    }

    // ---- slicers -----------------------------------------------------------------------------------------------------

    private Map<String, Object> control(Map<String, Object> v, String page, String id, String at) {
        v.keySet().stream().filter(k -> !VISUAL.contains(k)).forEach(k -> note("MIG-001", at + "." + k, "the key '" + k + "' is not part of the report grammar and is dropped"));
        Map<String, Object> f = map(v.get("format"));
        String field = list(map(v.get("wells")).get("field")).stream().findFirst().map(String::valueOf).orElse("");
        String mode = str(f.getOrDefault("mode", "list"));
        String style = str(f.get("style"));
        Map<String, Object> c = new LinkedHashMap<>();
        c.put("id", id);
        switch (mode) {
            case "dropdown" -> {
                c.put("kind", "multi-select");
                style = "dropdown";
            }
            case "range" -> {
                boolean date = DATEISH.matcher(field.substring(field.lastIndexOf('.') + 1)).matches();
                c.put("kind", date ? "date-range" : "number-range");
                note("MIG-006", at, "the range slicer on '" + field + "' is a " + c.get("kind") + " control: the kind is guessed from the field's name, check it; a range control takes a"
                        + " lowest and a highest value, and the slicer's own style, default and options are not carried");
                style = "";
            }
            case "relative-date" -> {
                c.put("kind", "relative-date");
                style = "";
            }
            default -> c.put("kind", "multi-select");
        }
        put(c, "label", str(v.get("title")).isBlank() ? field : str(v.get("title")));
        c.put("field", field);
        List<Object> own = filters(v.get("filters"), at + ".filters");
        if (!own.isEmpty()) {
            slicerFilters.put(id, own);
        }
        if (!str(v.get("dataset")).isBlank()) {
            slicerModels.put(id, "table:" + tableName(str(v.get("dataset"))));
        }
        if (!"relative-date".equals(mode) && !"range".equals(mode)) {
            put(c, "style", style.isBlank() ? "list" : style);
        }
        c.put("scope", "report".equals(str(f.get("scope"))) ? "report" : "page");
        if (!"report".equals(str(f.get("scope")))) {
            c.put("page", pageIds.get(page));                              // G4-2 (SPEC 2.14.5): a page-scoped slicer is a control of its page
        }
        String sync = str(f.get("syncGroup"));
        if (!sync.isBlank()) {
            put(c, "sync", kebab(sync, "g-", 40));
        }
        if ("relative-date".equals(mode)) {
            put(c, "default", str(f.get("default")));
            if (f.get("options") instanceof List<?> l && !l.isEmpty()) {
                c.put("windows", new ArrayList<>(l));
            }
        } else {
            if (f.get("default") != null) {
                c.put("default", f.get("default"));
            }
            if (f.get("options") != null) {
                note("MIG-005", at + ".format.options", "options of a " + mode + " slicer are not carried: a control reads its values from the model's field");
            }
        }
        List<String> extra = f.keySet().stream().filter(k -> !SLICER_FORMAT.contains(k)).toList();
        if (!extra.isEmpty()) {
            note("MIG-005", at + ".format", "the slicer format keys " + extra + " are not carried (a control has no format: block)");
        }
        for (String k : List.of("sort", "limit", "hierarchy", "drillthrough", "text", "src", "alt", "interacts", "action", "dataset", "tooltip", "from", "alert")) {
            if (v.get(k) != null) {
                note("MIG-005", at + "." + k, "the slicer key '" + k + "' is not carried (a control takes none)");
            }
        }
        return c;
    }

    // ---- field parameters ----------------------------------------------------------------------------------------------

    /**
     * The control of a field parameter (G4-5, Rachana SPEC 2.14.5): a well's {@code param.<name>} is {@code { param: <control id> }}, and the control of that id is
     * {@code field-parameter: <name>} (the model's parameter the reader's choice sets), for every page (the old report's parameter values are the report's). The id is
     * the parameter's name, a letter first and 32 characters at most, and never a slicer's.
     */
    String paramControl(String name) {
        String known = paramControls.get(name);
        if (known != null) {
            return known;
        }
        String base = name.replaceAll("[^A-Za-z0-9_]+", "_");
        if (base.isEmpty() || !Character.isLetter(base.charAt(0))) {
            base = "p_" + base;
        }
        base = base.length() > 32 ? base.substring(0, 25) + "_" + String.format("%06x", base.hashCode() & 0xffffff) : base;
        String id = base;
        for (int n = 2; !usedControls.add(id); n++) {
            id = (base.length() > 28 ? base.substring(0, 28) : base) + "_" + n;
        }
        paramControls.put(name, id);
        note("MIG-009", "controls." + id, "the field parameter 'param." + name + "' of the wells is the control '" + id + "' (field-parameter: " + name + ", for every page); a well names it as { param: " + id
                + " }, and the reader's choice is one of the model's parameter's choices");
        return id;
    }

    private static Map<String, Object> paramControlOf(String name, String id) {
        Map<String, Object> c = new LinkedHashMap<>();
        c.put("id", id);
        c.put("kind", "dropdown");
        c.put("label", name);
        c.put("scope", "report");
        c.put("field-parameter", name);
        c.put("options", new ArrayList<>());                         // the choices are the model parameter's: the host fills them (as the analytic profile does for a control of a field)
        return c;
    }

    // ---- shared with Panels --------------------------------------------------------------------------------------------

    String pageId(String report) {
        return pageIds.get(report);
    }

    /**
     * The report's tests as the Sutra holds them: the old words, but a test that names a {@code visual} names the {@code panel} that visual became (the id the migrator gave it;
     * the first page that holds the visual, as the old runner found it). A visual no page holds keeps its id under {@code panel}, so the Sutra's own check names it.
     */
    private List<Object> tests(List<?> old) {
        List<Object> out = new ArrayList<>();
        for (Object o : old) {
            if (!(o instanceof Map<?, ?> m) || !m.containsKey("visual")) {
                out.add(o);
                continue;
            }
            Map<String, Object> t = new LinkedHashMap<>();
            for (Map.Entry<?, ?> e : m.entrySet()) {
                if ("visual".equals(e.getKey())) {
                    String visual = str(e.getValue());
                    String panel = panelIds.values().stream().map(x -> x.get(visual)).filter(java.util.Objects::nonNull).findFirst().orElse(visual);
                    t.put("panel", panel);
                } else {
                    t.put(String.valueOf(e.getKey()), e.getValue());
                }
            }
            out.add(t);
        }
        return out;
    }

    String panelOf(String page, String visual) {
        return panelIds.get(page).get(visual);
    }

    /** The declared name of the table a {@code dataset:} names; null when it names none. */
    String tableName(String dataset) {
        return options.tableName().apply(dataset);
    }

    void addNote(String code, String path, String message) {
        note(code, path, message);
    }

    void addRefusal(String code, String path, String message) {
        refuse(code, path, message);
    }

    List<Object> filtersOf(Object v, String path) {
        return filters(v, path);
    }

    static void put(Map<String, Object> m, String k, String v) {
        if (v != null && !v.isBlank()) {
            m.put(k, v);
        }
    }

    static String str(Object o) {
        return o == null ? "" : String.valueOf(o);
    }

    @SuppressWarnings("unchecked")
    static Map<String, Object> cast(Object o) {
        return (Map<String, Object>) o;
    }

    static Map<String, Object> map(Object o) {
        return o instanceof Map<?, ?> m ? cast(m) : new LinkedHashMap<>();
    }

    static List<Object> list(Object o) {
        return o instanceof List<?> l ? new ArrayList<>(l) : o == null ? new ArrayList<>() : new ArrayList<>(List.of(o));
    }

    private static Map<String, Object> map(String k, Object v) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put(k, v);
        return m;
    }
}
