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
import com.ash.drishtiplatform.rachana.view.ViewJson;
import com.ash.drishtiplatform.api.error.DrishtiException;
import com.ash.drishtiplatform.api.error.ErrorCode;
import com.ash.drishtiplatform.rachana.view.ViewModel;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.BiFunction;
import java.util.function.Function;

/**
 * One page of a report as ONE ViewModel (A9b, the page host; K2-5 and K2-7): the panels of its visuals, each the panel the one answer builder ({@code BiReportService.answer})
 * wrote for it, their datasets in one map, the page's slicers as the view's controls row ({@link ViewModel.ControlView}, the painter's own controls), and the page's 12-column grid
 * as a picture of areas. Only assembly: every figure, every panel and every dataset is the answer's; nothing is formatted or computed here. Stateless.
 *
 * <p>A slicer is a control: {@code list} and {@code dropdown} are a {@code multi-select} of the slicer's values, {@code range} a {@code number-range} or {@code date-range} by the
 * field's type, {@code relative-date} a {@code dropdown} of the server's window names (the server lowers the window to a {@code between} of days, {@link ReportRelativeDates}). Its
 * id is the control id of the report's migrated Sutra; the slicers of one sync group share ONE control id, so one value reaches every page of the group. A page-scoped
 * slicer reaches its page's panels, a report-scoped one every page's ({@code controls.scope: page | report}; none = page).
 */
final class PageViews {

    private static final ObjectMapper JSON = new ObjectMapper();

    private PageViews() {}

    /**
     * The body's {@code panels} (A9b ruling 1): the ids of the page's visuals to answer; {@code []} answers the controls row only (the report page asks its visuals one by one
     * through runs). Null when absent: every visual is answered. The slicers are always answered (their lists are the controls' options), and a control's {@code reads} names
     * only the panels answered.
     */
    static Set<String> panels(JsonNode given, Report.Page page) {
        if (given == null || given.isNull() || given.isMissingNode()) {
            return null;
        }
        if (!given.isArray()) {
            throw new DrishtiException(ErrorCode.REPORT_STATE, "panels is a list of the page's visual ids ([] for the controls row only)");
        }
        Set<String> out = new LinkedHashSet<>();
        for (JsonNode x : given) {
            if (!x.isTextual() || page.visuals().stream().noneMatch(v -> v.id().equals(x.asText()))) {
                throw new DrishtiException(ErrorCode.REPORT_STATE, "the page '" + page.id() + "' has no visual " + x);
            }
            out.add(x.asText());
        }
        return out;
    }

    /** Whether the page view answers a visual under the body's {@link #panels}: a slicer always, any other when no list was given or it is listed. */
    static boolean answered(Report.Visual v, Set<String> only) {
        return only == null || "slicer".equals(v.type()) || only.contains(v.id());
    }

    /** One visual of the page as the page view got it: its answer (with {@code view}), or why it has none, in words. */
    record Asked(Report.Visual visual, Map<String, Object> answer, String error) {}

    /**
     * The control ids of the report's slicers: by slicer visual id, its control's id; by control id, the slicers it sets (more than one only for a sync group).
     */
    record Ids(Map<String, String> controlOf, Map<String, List<String>> slicersOf) {

        String control(String slicer) {
            return controlOf.get(slicer);
        }
    }

    /**
     * The control id of every slicer of the report: the migrated Sutra's ({@code controlOf(page, slicer)}), else one made of the slicer's id; the slicers of one {@code syncGroup}
     * take the id of the group's first slicer in the report's order.
     */
    static Ids ids(Report report, BiFunction<String, String, String> controlOf) {
        Map<String, String> byGroup = new LinkedHashMap<>();
        Map<String, String> of = new LinkedHashMap<>();
        Map<String, List<String>> slicers = new LinkedHashMap<>();
        for (Report.Page pg : report.pages()) {
            for (Report.Visual v : pg.visuals()) {
                if (!"slicer".equals(v.type())) {
                    continue;
                }
                String own = controlOf.apply(pg.id(), v.id());
                String base = own != null ? own : safe(v.id());
                Object group = v.format() == null ? null : v.format().get("syncGroup");
                String id = group == null || String.valueOf(group).isBlank() ? base : byGroup.computeIfAbsent(String.valueOf(group), g -> base);
                of.put(v.id(), id);
                slicers.computeIfAbsent(id, k -> new ArrayList<>()).add(v.id());
            }
        }
        return new Ids(Map.copyOf(of), Map.copyOf(slicers));
    }

    private static String safe(String id) {
        String s = id.replaceAll("[^A-Za-z0-9_]+", "_");
        return Character.isLetter(s.isEmpty() ? '_' : s.charAt(0)) ? s : "c_" + s;
    }

    /** The reader's control values as the painter's bind sends them ({@code {<id>: text}}, a {@code ctl.} prefix dropped); empty when none. */
    static Map<String, String> controlValues(JsonNode controls) {
        Map<String, String> out = new LinkedHashMap<>();
        if (controls == null || controls.isNull() || controls.isMissingNode()) {
            return out;
        }
        if (!controls.isObject()) {
            throw new com.ash.drishtiplatform.api.error.DrishtiException(com.ash.drishtiplatform.api.error.ErrorCode.REPORT_STATE,
                    "controls maps a control's id to its value as text: { region: 'EMEA,APAC', when: '2026-01-01..2026-03-31' }");
        }
        controls.fields().forEachRemaining(e -> out.put(e.getKey().startsWith("ctl.") ? e.getKey().substring(4) : e.getKey(), e.getValue().isNull() ? "" : e.getValue().asText()));
        return out;
    }

    /**
     * The slicers' choices of the state: those given ({@code state.slicers}), then the reader's control values over them: a control sets every slicer of its sync group; an
     * empty value clears the choice (the slicer's default then stands). A value is typed as the slicer lists it (a number stays a number).
     *
     * @param answers the slicers' answers (their values), by slicer id; empty on the first pass
     * @param columnType the type of a field ({@code integer}, {@code decimal}, {@code date} ...), or null when unknown
     */
    static Map<String, JsonNode> slicers(Report report, Ids ids, Map<String, String> ctl, JsonNode given, Map<String, Map<String, Object>> answers,
            Function<String, String> columnType) {
        Map<String, JsonNode> out = new LinkedHashMap<>();
        if (given != null && given.isObject()) {
            given.fields().forEachRemaining(e -> out.put(e.getKey(), e.getValue()));
        }
        ctl.forEach((control, text) -> {
            for (String slicer : ids.slicersOf().getOrDefault(control, List.of())) {
                Report.Visual v = visual(report, slicer);
                JsonNode value = v == null ? null : parse(v, text, answers.get(slicer), columnType);
                if (value == null) {
                    out.remove(slicer);
                } else {
                    out.put(slicer, value);
                }
            }
        });
        return out;
    }

    private static Report.Visual visual(Report report, String id) {
        return report.pages().stream().map(pg -> pg.visual(id)).filter(java.util.Objects::nonNull).findFirst().orElse(null);
    }

    /** A control's text as the slicer's state: a list of values, {@code {from, to}}, or {@code {relative}}; null for none. */
    static JsonNode parse(Report.Visual slicer, String text, Map<String, Object> answer, Function<String, String> columnType) {
        if (text == null || text.isBlank()) {
            return null;
        }
        String mode = mode(slicer);
        String type = typeOf(slicer, columnType);
        if ("relative-date".equals(mode)) {
            return JSON.createObjectNode().put("relative", text.trim());
        }
        if ("range".equals(mode)) {
            int at = text.indexOf("..");
            String from = at < 0 ? text.trim() : text.substring(0, at).trim();
            String to = at < 0 ? "" : text.substring(at + 2).trim();
            if (from.isEmpty() && to.isEmpty()) {
                return null;
            }
            ObjectNode r = JSON.createObjectNode();
            put(r, "from", from, type);
            put(r, "to", to, type);
            return r;
        }
        List<Object> known = values(answer);
        ArrayNode list = JSON.createArrayNode();
        for (String part : text.split(",")) {
            if (part.isEmpty()) {
                continue;
            }
            Object orig = known.stream().filter(k -> String.valueOf(k).equals(part)).findFirst().orElse(null);
            list.add(JSON.valueToTree(orig != null ? orig : typed(part, type)));
        }
        return list.isEmpty() ? null : list;
    }

    private static void put(ObjectNode r, String key, String text, String type) {
        if (text.isEmpty()) {
            r.putNull(key);
        } else {
            r.set(key, JSON.valueToTree(typed(text, type)));
        }
    }

    private static Object typed(String text, String type) {
        if ("integer".equals(type) || "decimal".equals(type) || "number".equals(type)) {
            try {
                java.math.BigDecimal d = new java.math.BigDecimal(text.trim());
                if (d.stripTrailingZeros().scale() <= 0 && d.abs().compareTo(java.math.BigDecimal.valueOf(Long.MAX_VALUE)) < 0) {
                    long n = d.longValueExact();
                    return n >= Integer.MIN_VALUE && n <= Integer.MAX_VALUE ? (Object) (int) n : (Object) n;     // as JSON reads a whole number
                }
                return d.doubleValue();
            } catch (NumberFormatException | ArithmeticException e) {
                return text;
            }
        }
        return text;
    }

    private static String mode(Report.Visual slicer) {
        Object m = slicer.format() == null ? null : slicer.format().get("mode");
        return m == null ? "list" : String.valueOf(m);
    }

    private static String field(Report.Visual slicer) {
        List<String> f = slicer.well("field");
        return f.isEmpty() ? null : f.get(0);
    }

    private static String typeOf(Report.Visual slicer, Function<String, String> columnType) {
        String f = field(slicer);
        return f == null || columnType == null ? null : columnType.apply(f);
    }

    /** The values a slicer's answer lists (its first column), nulls left out. */
    static List<Object> values(Map<String, Object> answer) {
        List<Object> out = new ArrayList<>();
        if (answer != null && answer.get("rows") instanceof List<?> rows) {
            for (Object r : rows) {
                if (r instanceof List<?> row && !row.isEmpty() && row.get(0) != null) {
                    out.add(row.get(0));
                }
            }
        }
        return out;
    }

    /** The type of a field ({@code table.column}) in a dataset, or null when the dataset does not hold it. */
    static String columnType(Dataset ds, String field) {
        int dot = field == null ? -1 : field.indexOf('.');
        if (dot <= 0 || ds == null || ds.tables() == null || ds.tables().get(field.substring(0, dot)) == null) {
            return null;
        }
        Dataset.Column c = ds.tables().get(field.substring(0, dot)).columns().get(field.substring(dot + 1));
        return c == null ? null : c.type();
    }

    /** The state one visual is asked under: the shared state, the slicers' choices, and the visual's own part ({@code drill}, {@code rows}, {@code limit}). */
    static JsonNode stateFor(ObjectNode common, Map<String, JsonNode> slicers, JsonNode own) {
        ObjectNode st = common.deepCopy();
        ObjectNode sl = JSON.createObjectNode();
        slicers.forEach(sl::set);
        st.set("slicers", sl);
        if (own != null && own.isObject()) {
            for (String k : List.of("drill", "rows", "limit")) {
                if (own.has(k)) {
                    st.set(k, own.get(k));
                }
            }
        }
        return st;
    }

    /** An error of one visual, in words: its first line. */
    static String words(RuntimeException e) {
        return String.valueOf(e.getMessage()).lines().findFirst().orElse(e.getClass().getSimpleName());
    }

    /**
     * The page's answer: {@code view} (the ONE ViewModel of the page: its panels in the page's order, their datasets, the controls row, the grid as areas), {@code answers} (each
     * visual's answer without its view: what the page's own chrome reads, such as the model query, the marks and the live state), {@code errors} by visual id, and {@code slicers}
     * (the slicers' choices the visuals were asked under).
     */
    static Map<String, Object> page(String reportId, Report report, Report.Page page, List<Asked> asked, Ids ids, Map<String, JsonNode> slicers, Function<String, String> columnType) {
        List<Object> panels = new ArrayList<>();
        Map<String, Object> datasets = new LinkedHashMap<>();
        Map<String, Object> answers = new LinkedHashMap<>();
        Map<String, String> errors = new LinkedHashMap<>();
        List<String> drawn = new ArrayList<>();
        String contract = ViewModel.CONTRACT;
        for (Asked a : asked) {
            if ("slicer".equals(a.visual().type())) {
                continue;
            }
            String vid = a.visual().id();
            drawn.add(vid);
            Map<String, Object> view = a.answer() == null ? null : view(a.answer());
            List<?> vp = view == null || !(view.get("panels") instanceof List<?> l) ? List.of() : l;
            if (a.error() != null || vp.isEmpty()) {
                String why = a.error() != null ? a.error() : a.answer() != null && a.answer().get("viewError") != null ? String.valueOf(a.answer().get("viewError"))
                        : "the visual '" + vid + "' has no view";
                errors.put(vid, why);
                Map<String, Object> err = new LinkedHashMap<>();
                err.put("id", vid);
                err.put("kind", "markdown");
                err.put("title", a.visual().title() == null ? "" : a.visual().title());
                err.put("error", why);
                panels.add(err);
            } else {
                for (Object p : vp) {
                    panels.add(p);
                }
                if (view.get("datasets") instanceof Map<?, ?> ds) {
                    ds.forEach((k, v) -> {
                        Object had = datasets.putIfAbsent(String.valueOf(k), v);
                        if (had != null && !had.equals(v)) {
                            throw new IllegalStateException("two visuals of the page '" + page.id() + "' name the dataset '" + k + "' with different rows");
                        }
                    });
                }
                if (view.get("contract") instanceof String c && newer(c, contract)) {
                    contract = c;
                }
            }
            if (a.answer() != null) {
                Map<String, Object> rest = new LinkedHashMap<>(a.answer());
                rest.remove("view");
                answers.put(vid, rest);
            }
        }
        List<Object> controls = new ArrayList<>();
        java.util.Set<String> seen = new java.util.HashSet<>();
        for (Asked a : asked) {
            if (!"slicer".equals(a.visual().type())) {
                continue;
            }
            String id = ids.control(a.visual().id());
            if (id == null || !seen.add(id)) {
                continue;                                            // a sync group's second slicer on the same page: one control
            }
            if (a.error() != null) {
                errors.put(a.visual().id(), a.error());
            }
            controls.add(control(a.visual(), id, a.answer(), slicers.get(a.visual().id()), drawn, page.id(), columnType));
        }
        Map<String, Object> view = new LinkedHashMap<>();
        view.put("ref", Map.of("kind", "report", "id", reportId + "/" + page.id()));
        view.put("title", Map.of("id", page.title() == null ? page.id() : page.title()));
        view.put("strip", List.of());
        view.put("panels", panels);
        view.put("keys", List.of());
        view.put("timings", Map.of());
        view.put("contract", contract);
        if (!datasets.isEmpty()) {
            view.put("datasets", datasets);
        }
        if (!controls.isEmpty()) {
            view.put("controls", controls);
        }
        Map<String, Object> layout = layout(page, drawn);
        if (layout != null) {
            view.put("layout", layout);
        }
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("report", reportId);
        out.put("page", page.id());
        out.put("view", view);
        out.put("answers", answers);
        out.put("errors", errors);
        Map<String, Object> chosen = new LinkedHashMap<>();
        slicers.forEach((k, v) -> chosen.put(k, JSON.convertValue(v, Object.class)));
        out.put("slicers", chosen);
        Map<String, String> controlIds = new LinkedHashMap<>();
        asked.stream().filter(a -> "slicer".equals(a.visual().type())).forEach(a -> controlIds.put(a.visual().id(), ids.control(a.visual().id())));
        out.put("controlIds", controlIds);
        return out;
    }

    @SuppressWarnings("unchecked")
    private static Map<String, Object> view(Map<String, Object> answer) {
        return answer.get("view") instanceof Map<?, ?> m ? (Map<String, Object>) m : null;
    }

    private static boolean newer(String a, String b) {
        String[] x = a.split("\\."), y = b.split("\\.");
        for (int i = 0; i < Math.max(x.length, y.length); i++) {
            int p = i < x.length ? Integer.parseInt(x[i]) : 0, q = i < y.length ? Integer.parseInt(y[i]) : 0;
            if (p != q) {
                return p > q;
            }
        }
        return false;
    }

    /**
     * A slicer as a control of the controls row, as the painter's {@link ViewModel.ControlView} (written by Rachana's own record, so the shape is the contract's).
     *
     * @param value the slicer's choice the visuals were asked under, or null
     * @param reads the panels its choice reaches on this page (every drawn panel: a slicer filters the page, or the report)
     */
    static Map<String, Object> control(Report.Visual slicer, String id, Map<String, Object> answer, JsonNode value, List<String> reads, String pageId,
            Function<String, String> columnType) {
        String mode = mode(slicer);
        String field = field(slicer);
        String label = slicer.title() != null && !slicer.title().isBlank() ? slicer.title() : field == null ? slicer.id() : field;
        Object scope = slicer.format() == null ? null : slicer.format().get("scope");
        String page = "report".equals(scope) ? null : pageId;
        List<ViewModel.Opt> options = new ArrayList<>();
        String text = "";
        List<String> multi = null;
        String kind;
        String min = null;
        String max = null;
        if ("relative-date".equals(mode)) {
            kind = "dropdown";
            Object listed = slicer.format().get("options");
            List<String> windows = listed instanceof List<?> l && !l.isEmpty() ? l.stream().map(String::valueOf).toList() : RELATIVE;
            windows.forEach(w -> options.add(new ViewModel.Opt(w, relativeLabel(w))));
            Object def = slicer.format().get("default");
            text = value != null && value.isObject() && value.path("relative").isTextual() ? value.path("relative").asText() : def == null ? "all" : String.valueOf(def);
        } else if ("range".equals(mode)) {
            String type = typeOf(slicer, columnType);
            kind = "date".equals(type) || "timestamp".equals(type) ? "date-range" : "number-range";
            List<Object> vs = values(answer);
            if (!vs.isEmpty()) {
                List<Object> sorted = new ArrayList<>(vs);
                sorted.sort((a, b) -> a instanceof Number na && b instanceof Number nb ? Double.compare(na.doubleValue(), nb.doubleValue()) : String.valueOf(a).compareTo(String.valueOf(b)));
                min = String.valueOf(sorted.get(0));
                max = String.valueOf(sorted.get(sorted.size() - 1));
            }
            if (value != null && value.isObject() && !value.has("relative")) {
                text = (value.path("from").isNull() || value.path("from").isMissingNode() ? "" : value.path("from").asText()) + ".."
                        + (value.path("to").isNull() || value.path("to").isMissingNode() ? "" : value.path("to").asText());
            }
        } else {
            kind = "multi-select";
            values(answer).forEach(v -> options.add(new ViewModel.Opt(String.valueOf(v), String.valueOf(v))));
            if (value != null && value.isArray() && !value.isEmpty()) {
                multi = new ArrayList<>();
                for (JsonNode x : value) {
                    multi.add(x.asText());
                }
            }
        }
        boolean truncated = answer != null && Boolean.TRUE.equals(answer.get("truncated"));
        ViewModel.ControlView cv = new ViewModel.ControlView(id, kind, label, "strip", null, null, options, text, multi, false, false, min, max, null, false, List.copyOf(reads),
                truncated, null, page);
        @SuppressWarnings("unchecked")
        Map<String, Object> tree = (Map<String, Object>) ViewJson.tree(cv);
        return tree;
    }

    /** The windows a relative-date slicer offers when it lists none (the same names the report page always offered; the server works each out, business-day aware). */
    static final List<String> RELATIVE = List.of("last-7-days", "last-30-days", "last-90-days", "last-5-business-days", "last-4-weeks", "last-3-months", "last-12-months", "this-week",
            "this-month", "this-quarter", "this-year", "previous-week", "previous-month", "previous-quarter", "previous-year", "all");

    /** A window's name in words ({@code last-7-days}: Last 7 days). */
    static String relativeLabel(String name) {
        if ("all".equals(name)) {
            return "All dates";
        }
        java.util.regex.Matcher m = java.util.regex.Pattern.compile("last-(\\d+)-(days|business-days|weeks|months)").matcher(name);
        if (m.matches()) {
            boolean one = "1".equals(m.group(1));
            String unit = m.group(2).replace('-', ' ');
            return "Last " + (one ? "" : m.group(1) + " ") + (one ? unit.substring(0, unit.length() - 1) : unit);
        }
        java.util.regex.Matcher p = java.util.regex.Pattern.compile("(this|previous)-(week|month|quarter|year)").matcher(name);
        return p.matches() ? ("this".equals(p.group(1)) ? "This " + p.group(2) + " to date" : "Previous " + p.group(2)) : name;
    }

    /**
     * The page's 12-column grid as the painter's picture of areas ({@code layout.areas}, one area per visual, {@code layout.place} naming each panel's): the rows the visuals span,
     * an empty cell {@code .}; null when the page has no visual on the grid. Slicers are not on it: they are the controls row.
     */
    static Map<String, Object> layout(Report.Page page, List<String> drawn) {
        List<Report.Visual> placed = page.visuals().stream().filter(v -> drawn.contains(v.id()) && v.at() != null).toList();
        if (placed.isEmpty()) {
            return null;
        }
        int rows = placed.stream().mapToInt(v -> v.at().y() + v.at().h()).max().orElse(0);
        String[][] cells = new String[rows][12];
        Map<String, Object> place = new LinkedHashMap<>();
        for (int i = 0; i < placed.size(); i++) {
            Report.Visual v = placed.get(i);
            String area = "v" + i;
            place.put(v.id(), Map.of("area", area));
            for (int y = v.at().y(); y < v.at().y() + v.at().h(); y++) {
                for (int x = v.at().x(); x < Math.min(12, v.at().x() + v.at().w()); x++) {
                    if (cells[y][x] == null) {
                        cells[y][x] = area;
                    }
                }
            }
        }
        List<String> areas = new ArrayList<>();
        for (String[] row : cells) {
            List<String> names = new ArrayList<>();
            for (String c : row) {
                names.add(c == null ? "." : c);
            }
            areas.add(String.join(" ", names));
        }
        Map<String, Object> layout = new LinkedHashMap<>();
        layout.put("areas", areas);
        layout.put("place", place);
        return layout;
    }
}
