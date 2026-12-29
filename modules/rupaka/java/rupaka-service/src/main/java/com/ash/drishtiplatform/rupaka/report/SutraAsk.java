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
import com.ash.drishtiplatform.framework.server.api.LibraryOffer;
import com.ash.drishtiplatform.framework.server.model.dataset.Dataset;
import com.ash.drishtiplatform.framework.server.model.layer.ModelDef;
import com.ash.drishtiplatform.framework.server.model.mq.ModelCatalog;
import com.ash.drishtiplatform.framework.server.model.mq.MqBound;
import com.ash.drishtiplatform.rachana.Rachana;
import com.ash.drishtiplatform.rachana.RachanaOptions;
import com.ash.drishtiplatform.rachana.SutraException;
import com.ash.drishtiplatform.rachana.analytic.AnalyticProfile;
import com.ash.drishtiplatform.rachana.analytic.Lowering;
import com.ash.drishtiplatform.rachana.lib.LibrarySet;
import com.ash.drishtiplatform.rachana.model.HostKind;
import com.ash.drishtiplatform.rachana.model.Panel;
import com.ash.drishtiplatform.rachana.model.Sutra;
import com.ash.drishtiplatform.rachana.profile.Profile;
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
public final class SutraAsk implements AutoCloseable {

    private final ModelCatalog catalog;
    private final MqService mq;
    private final DatasetService datasets;
    private final BiReportProperties props;
    private final LibraryOffer offer;

    /** The language level every Sutra the host compiles is read at: Studio drafts, fragments of the libraries and the views the host builds (the one constant; {@code SutraViews.HOST_LEVEL} is this; the libraries are written for 1.9, and a Sutra uses fragments of its own level or below). */
    public static final String HOST_LEVEL = "1.9";

    /**
     * The offers of the contexts that are open, the newest last: the compiler reads its library set from the newest (the framework re-resolves the set when a module is
     * installed or removed); empty where no offer is wired (the host kinds only). A context's offer leaves when the context closes ({@link #close}): the offer reaches the
     * context's beans, so a static that kept it would pin the closed context.
     */
    @com.ash.drishtiplatform.api.kernel.module.EngineWide("the framework's one library offer per open context, added when the module's bean is made and removed when it closes: the same for every person (what a person sees is decided per call)")
    private static final java.util.Deque<LibraryOffer> SHARED = new java.util.concurrent.ConcurrentLinkedDeque<>();
    /** The compiler for the library set it was built with: rebuilt when the framework hands out a new set. */
    @com.ash.drishtiplatform.api.kernel.module.EngineWide("the host compiler for the framework's current library set: the same for every person, rebuilt when the framework resolves a new set")
    private static volatile Built built;

    private record Built(LibrarySet set, Rachana rachana) {}

    public SutraAsk(ModelCatalog catalog, MqService mq, DatasetService datasets, BiReportProperties props) {
        this(catalog, mq, datasets, props, null);
    }

    /** @param offer the libraries a person is offered (the Studio's fragment catalogue and the gate of {@link #check}); null: no libraries, no gate */
    public SutraAsk(ModelCatalog catalog, MqService mq, DatasetService datasets, BiReportProperties props, LibraryOffer offer) {
        this.catalog = catalog;
        this.mq = mq;
        this.datasets = datasets;
        this.props = props;
        this.offer = offer;
        if (offer != null) {
            SHARED.addLast(offer);
        }
    }

    /** The context that made this bean is closing: its offer leaves (another open context's stays), and the compiler is rebuilt at its next use. */
    @Override
    public void close() {
        if (offer != null && SHARED.removeLastOccurrence(offer)) {
            built = null;
        }
    }

    private static Rachana rachana() {
        return compiler();
    }

    /** The one compiler a draft is checked and asked with: the server's (Core, the analytic profile, this module's host kinds) at {@link #HOST_LEVEL}, with the libraries the framework resolves now. */
    static Rachana compiler() {
        LibraryOffer o = SHARED.peekLast();
        LibrarySet set = o == null ? LibrarySet.none() : o.set();
        Built b = built;
        if (b == null || b.set() != set) {
            b = new Built(set, host(set));
            built = b;
        }
        return b.rachana();
    }

    /** The host's compiler over a library set: the same profiles for every set (what a library resolves to is the only difference). */
    static Rachana host(LibrarySet set) {
        return Rachana.at(HOST_LEVEL, RachanaOptions.DEFAULTS, Profile.core(), AnalyticProfile.profile(), HostProfile.PROFILE).libraries(set);
    }

    /** The module's own host kinds, read once from this module's jar. */
    private static final class HostProfile {
        static final Profile PROFILE = hostProfile();
    }

    @SuppressWarnings("unchecked")
    private static Profile hostProfile() {
        Profile.Builder host = Profile.named("rupaka");
        try (InputStream in = SutraAsk.class.getClassLoader().getResourceAsStream("META-INF/drishti/host-kinds.yaml")) {
            Map<String, Object> doc = new ObjectMapper(new YAMLFactory()).readValue(in, Map.class);
            for (Object k : (List<Object>) doc.get("kinds")) {
                host.hostKind(HostKind.of((Map<String, Object>) k));
            }
        } catch (IOException e) {
            throw new IllegalStateException(e);
        }
        return host.build();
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

    /** What a test of a panel reads: the table the panel answers and the measures it asks. */
    public record Tested(com.ash.drishtiplatform.framework.server.model.mq.QueryResult result, List<String> measures) {}

    /** Whether a body is a Sutra (a report item the canvas saved), not an old report. */
    public static boolean isSutra(String body) {
        return StudioOpen.isSutra(body);
    }

    /** The {@code tests:} of a Sutra's text as the compiler reads them (a list of mappings), or null when it holds none or does not compile. */
    public static Object testsOf(String sutra) {
        try {
            return rachana().parser().parse(sutra, "sutra.yaml", "host").extension("tests");
        } catch (SutraException e) {
            throw new DrishtiException(ErrorCode.REPORT_STATE, "the Sutra does not compile, so its tests cannot be run: " + e.problems().stream().map(x -> x.code() + " " + x.message()).findFirst().orElse(e.getMessage()));
        }
    }

    /** The model a Sutra reads ({@code model:}, e.g. {@code sales@2}), or null when it names none: what a test of a measure asks. */
    public String modelOf(String sutra) {
        Object m = compile(sutra).extension("model");
        return m == null ? null : String.valueOf(m);
    }

    /** The ids of the panels of a Sutra (the ids a test's {@code panel:} may name). */
    public Set<String> panelIds(String sutra) {
        Set<String> out = new java.util.LinkedHashSet<>();
        Lowering.flatten(compile(sutra).panels()).forEach(p -> out.add(p.id()));
        return out;
    }

    /**
     * One panel of a Sutra answered for a test (Check): as {@code who} (their row rules and masks), under the test's conditions ({@code carry}, as the reader's own filters) and its date.
     * The one function {@link #ask} runs, so a test reads the figure the reader sees. A panel that is not there, or that asks no query, is an error in words.
     */
    @SuppressWarnings("unchecked")
    public Tested test(Principal who, String sutra, String panelId, List<com.ash.drishtiplatform.rupaka.report.ReportState.Carry> carry, String date) {
        Sutra s = compile(sutra);
        Panel panel = Lowering.flatten(s.panels()).stream().filter(p -> p.id().equals(panelId)).findFirst().orElseThrow(
                () -> new DrishtiException(ErrorCode.REPORT_STATE, "the Sutra has no panel '" + panelId + "'"));
        Map<String, Object> lowered = Lowering.queries(s).stream().filter(q -> panelId.equals(String.valueOf(q.get("panel")))).findFirst().orElseThrow(
                () -> new DrishtiException(ErrorCode.REPORT_VISUAL, "the panel '" + panelId + "' asks no question of the model, so it shows no number"));
        Map<String, Object> mqBody = (Map<String, Object>) lowered.get("mq");
        MqBound bound = catalog.bind(who, String.valueOf(mqBody.get("model")));
        Dataset ds = bound.view().flat();
        Map<String, ModelDef.Parameter> parameters = bound.view().def().calculation() == null ? Map.of() : bound.view().def().calculation().parameters();
        LoweredHost.Slots slots = new LoweredHost.Slots(Map.of(), Map.of(), List.of(), Map.of(),
                LoweredHost.params(LoweredHost.parameterControls(s), parameters == null ? Map.of() : parameters, Map.of()), carry);
        LoweredHost.Time time = new LoweredHost.Time(datasets::currentDate, datasets.calendar(), d -> datasets.alignedDate(ds, d), null, null);
        if (date != null && !date.isBlank()) {
            time = time.asking(date, date);
        }
        LoweredHost.Answered a = LoweredHost.ask(mq, bound, ds, lowered, panel, slots, props, time);
        Object ms = a.mq().get("select") instanceof Map<?, ?> sel ? sel.get("measures") : null;
        List<String> measures = ms instanceof List<?> l ? l.stream().map(String::valueOf).toList() : List.of();
        return new Tested(a.result(), measures);
    }

    private Map<String, Object> answer(Principal who, Sutra s, Map<String, Object> lowered, Panel panel, Map<String, List<Object>> controls, String date) {
        return asked(who, s, lowered, panel, controls, date).answer();
    }

    /** An answer with the dataset it was read from (the formats of its measures, for the painter's words). */
    record Asked(Map<String, Object> answer, Dataset dataset, Map<String, String> params) {}

    @SuppressWarnings("unchecked")
    private Asked asked(Principal who, Sutra s, Map<String, Object> lowered, Panel panel, Map<String, List<Object>> controls, String date) {
        Map<String, Object> mqBody = (Map<String, Object>) lowered.get("mq");
        MqBound bound = catalog.bind(who, String.valueOf(mqBody.get("model")));
        Dataset ds = bound.view().flat();
        Map<String, ModelDef.Parameter> parameters = bound.view().def().calculation() == null ? Map.of() : bound.view().def().calculation().parameters();
        Map<String, String> fieldParams = LoweredHost.params(LoweredHost.parameterControls(s), parameters == null ? Map.of() : parameters, Map.of());   // the parameters' defaults: the canvas has no reader's pick
        LoweredHost.Slots slots = new LoweredHost.Slots(controls, Map.of(), List.of(), Map.of(), fieldParams);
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
        return new Asked(out, ds, fieldParams);
    }

    /**
     * The Page of the canvas for a draft: the posted text compiled by the server's compiler, every panel with wells asked as the caller by the same function that
     * answers a published Sutra ({@link LoweredHost#ask}) and painted by the same words ({@link SutraViews#panel}); nothing is stored. {@code {viewModel: {panels}, marks: [..]}}:
     * each panel carries {@link StudioPreview#SOURCE_LINE} (the compiler's line of the item that made it in the posted text), and a panel that cannot be asked or drawn is a panel with an
     * {@code error} in words, never a missing one.
     */
    public Map<String, Object> preview(Principal who, String sutra, Map<String, List<Object>> controls, String date) {
        Sutra s = compile(sutra);
        List<Map<String, Object>> refused = notOffered(who, s, sutra);
        if (!refused.isEmpty()) {
            throw new DrishtiException(ErrorCode.REPORT_STATE, "the Sutra does not compile: " + refused.get(0).get("code") + " " + refused.get(0).get("message"));
        }
        Map<String, Map<String, Object>> queries = new LinkedHashMap<>();
        for (Map<String, Object> q : Lowering.queries(s)) {
            queries.put(String.valueOf(q.get("panel")), q);
        }
        List<Object> panels = new ArrayList<>();
        List<Object> marks = new ArrayList<>();
        Map<String, Object> frame = new LinkedHashMap<>();
        FragmentRows.Result fragments = fragmentRows(who, s, queries.keySet());
        marks.addAll(fragments.marks());
        for (Panel panel : Lowering.flatten(s.panels())) {
            Map<String, Object> q = queries.get(panel.id());
            Map<String, Object> shown = new LinkedHashMap<>();
            try {
                if (q == null) {
                    shown = fragments.panels().containsKey(panel.id()) ? fragments.panels().get(panel.id())
                            : StudioPreview.undrawn(panel, "a panel of kind " + panel.kind().id() + " has no wells: the canvas draws panels with wells for now");
                } else {
                    long started = System.nanoTime();
                    Asked a = asked(who, s, q, panel, controls, date);
                    long ms = (System.nanoTime() - started) / 1_000_000L;     // the time of the question: the canvas shows it beside the rows, and says PERF over a second
                    shown = StudioPreview.drawn(panel, a.answer(), a.dataset(), a.params(), frame);
                    Map<String, Object> mark = StudioPreview.timed(StudioPreview.marks(panel.id(), a.answer()), a.answer(), ms);
                    marks.add(mark);
                }
            } catch (RuntimeException e) {
                shown = StudioPreview.undrawn(panel, String.valueOf(e.getMessage()).lines().findFirst().orElse(e.getClass().getSimpleName()));
            }
            if (panel.srcLine() > 0) {
                shown.put(StudioPreview.SOURCE_LINE, panel.srcLine());          // the compiler's line of the item that made the panel; absent when unknown, never 0
            }
            panels.add(shown);
        }
        Map<String, Object> view = new LinkedHashMap<>(frame);
        view.put("panels", panels);
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("viewModel", view);
        body.put("marks", marks);
        return body;
    }

    /**
     * The panels without wells that read a {@code table} entry of the Sutra's {@code data:} (the panels a fragment brings): their rows are read once per entry as the person and the panels painted by the
     * report page's own builder ({@link FragmentRows}). Nothing when the Sutra has no such panel; when the model cannot be bound the panels say why.
     */
    private FragmentRows.Result fragmentRows(Principal who, Sutra s, Set<String> withWells) {
        List<String> entries = s.data().stream().filter(e -> e.form() == com.ash.drishtiplatform.rachana.model.DataEntry.Form.TABLE).map(com.ash.drishtiplatform.rachana.model.DataEntry::name).toList();
        List<Panel> wanted = Lowering.flatten(s.panels()).stream().filter(p -> !withWells.contains(p.id()) && entries.stream().anyMatch(e -> FragmentRows.reads(p, e))).toList();
        if (wanted.isEmpty()) {
            return new FragmentRows.Result(Map.of(), List.of());
        }
        try {
            Object m = s.extension("model");
            if (m == null) {
                throw new DrishtiException(ErrorCode.REPORT_STATE, "the Sutra names no model: the rows of a fragment are read from the model's tables");
            }
            MqBound bound = catalog.bind(who, String.valueOf(m));
            Dataset ds = bound.view().flat();
            LoweredHost.Time time = new LoweredHost.Time(datasets::currentDate, datasets.calendar(), d -> datasets.alignedDate(ds, d), null, null);
            return FragmentRows.panels(s, wanted, new ModelRows(mq, bound, String.valueOf(m), props, time), props.distributionRows());
        } catch (RuntimeException e) {
            String why = String.valueOf(e.getMessage()).lines().findFirst().orElse(e.getClass().getSimpleName());
            Map<String, Map<String, Object>> undrawn = new LinkedHashMap<>();
            wanted.forEach(p -> undrawn.put(p.id(), StudioPreview.undrawn(p, why)));
            return new FragmentRows.Result(undrawn, List.of());
        }
    }

    /** The problems of a draft text for the Problems dock: what the server's compiler says, in the shape the compiler bundle's check has ({@code {problems: [{code, severity, message, range}]}}). */
    public Map<String, Object> check(String sutra) {
        return check(null, sutra);
    }

    /** As {@link #check(String)}, and a library the person is not offered is one {@code RCH-2110} problem at the {@code libraries:} line (the person gate; none when there is no offer or no person). */
    public Map<String, Object> check(Principal who, String sutra) {
        List<Object> out = new ArrayList<>();
        try {
            Sutra s = compiler().parser().parse(sutra, "studio.sutra.yaml", "host");
            out.addAll(notOffered(who, s, sutra));
        } catch (SutraException e) {
            for (var p : e.problems()) {
                Map<String, Object> m = new LinkedHashMap<>();
                m.put("code", p.code());
                m.put("severity", p.severity());
                m.put("message", p.message());
                int line = p.range() != null ? p.range().line() : p.location() != null ? p.location().line() : 1;
                int col = p.range() != null ? p.range().column() : p.location() != null ? p.location().column() : 1;
                m.put("range", Map.of("start", Map.of("line", Math.max(1, line), "column", Math.max(1, col))));
                out.add(m);
            }
        }
        return Map.of("problems", out);
    }

    /**
     * The libraries a draft uses that the person is not offered, as problems (D6): {@code RCH-2110}, an error, at the first {@code libraries:} line (else line 1). Only {@link #check} and {@link #preview} ask:
     * a saved report is read whatever the reader's offer.
     */
    private List<Map<String, Object>> notOffered(Principal who, Sutra s, String text) {
        List<Map<String, Object>> out = new ArrayList<>();
        if (who == null || offer == null) {
            return out;
        }
        int line = 1;
        String[] lines = text.split("\\R", -1);
        for (int i = 0; i < lines.length; i++) {
            if (lines[i].startsWith("libraries:")) {
                line = i + 1;
                break;
            }
        }
        for (var used : s.libraries()) {
            if (!offer.sees(who, used.name())) {
                Map<String, Object> m = new LinkedHashMap<>();
                m.put("code", "RCH-2110");
                m.put("severity", "error");
                m.put("message", "the library " + used.name() + " is not offered to you: no module of yours names it");
                m.put("range", Map.of("start", Map.of("line", line, "column", 1)));
                out.add(m);
            }
        }
        return out;
    }
}
