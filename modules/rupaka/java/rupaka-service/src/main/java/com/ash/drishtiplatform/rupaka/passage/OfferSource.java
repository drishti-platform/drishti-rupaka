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
package com.ash.drishtiplatform.rupaka.passage;

import com.ash.drishtiplatform.api.kernel.security.Principal;
import com.ash.drishtiplatform.rachana.brief.offer.Offer;
import com.ash.drishtiplatform.rachana.brief.offer.OfferIds;
import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * The Offer 2 of one person (C4 2.2): the models, fields, measures and themes that person may name, built from the model layer's {@code describe} as that
 * person (the server's own answer: what a role may not see is left out of it; a masked column or measure is marked) and from the themes the person may open.
 * A hidden or masked field and a hidden or masked measure are not offered, so they cannot be named in a passage; no row and no value is ever in it. Two people
 * of different roles get different Offers from the same models. Each field carries its {@code ref} (what a Sutra writes in a well: {@code alias.column}) and a measure shown under a display name its own name. The fragment catalogue of the canvas is {@code StudioLibraries} ({@code GET /studio/libraries}); the passage Offer holds tables and fields only, so its fragment list stays empty here.
 */
public final class OfferSource {

    /** The model layer as the caller sees it: the models listed and one described (the server's {@code ModelCatalog}). */
    public interface Models {
        List<Map<String, Object>> list(Principal p);

        Map<String, Object> describe(Principal p, String ref);
    }

    /** The themes the caller may open: maps with at least {@code name}. */
    public interface Themes {
        List<Map<String, Object>> list(Principal p);
    }

    /** At most this many models are offered when the caller names none. */
    public static final int MAX_MODELS = 30;

    private final Models models;
    private final Themes themes;

    public OfferSource(Models models, Themes themes) {
        this.models = models;
        this.themes = themes;
    }

    /**
     * The Offer of {@code p} over the models {@code refs} name ({@code name} or {@code name@major}); with none named, every model the person may read. A model
     * that cannot be described for the person is not in the Offer (so naming it is a question, never a guess).
     */
    public Offer of(Principal p, Collection<String> refs) {
        Set<String> ask = new LinkedHashSet<>();
        refs.stream().filter(r -> r != null && !r.isBlank()).map(String::strip).forEach(ask::add);
        if (ask.isEmpty()) {
            for (Map<String, Object> m : models.list(p)) {
                if ("model".equals(m.get("kind")) && m.get("name") != null && ask.size() < MAX_MODELS) {
                    ask.add(String.valueOf(m.get("name")) + "@" + major(m.get("version")));
                }
            }
        }
        List<Offer.ModelOffer> out = new ArrayList<>();
        Set<String> seen = new LinkedHashSet<>();
        for (String ref : ask) {
            Map<String, Object> d;
            try {
                d = models.describe(p, ref);
            } catch (RuntimeException notReadable) {
                continue;
            }
            Offer.ModelOffer m = model(d);
            if (m != null && seen.add(m.id())) {
                out.add(m);
            }
        }
        List<Offer.ThemeOffer> th = new ArrayList<>();
        for (Map<String, Object> t : themes == null ? List.<Map<String, Object>>of() : themes.list(p)) {
            String name = text(t.get("name"));
            if (name != null && th.stream().noneMatch(x -> x.name().equals(name))) {
                th.add(new Offer.ThemeOffer(OfferIds.theme(name), name));
            }
        }
        return new Offer(Offer.MAJOR, List.copyOf(out), List.of(), List.copyOf(th), null).sealed();
    }

    /** One model's describe as an Offer entry, or null when it names no model. Pure. */
    @SuppressWarnings("unchecked")
    public static Offer.ModelOffer model(Map<String, Object> d) {
        String name = text(d.get("name"));
        if (name == null) {
            return null;
        }
        String id = name + "@" + major(d.get("version"));
        List<Offer.OfferField> fields = new ArrayList<>();
        for (Object o : list(d.get("datasets"))) {
            for (Object f : list(((Map<String, Object>) o).get("fields"))) {
                Map<String, Object> fm = (Map<String, Object>) f;
                String full = text(fm.get("field"));
                if (full == null || flag(fm.get("masked")) || flag(fm.get("hidden"))) {
                    continue;
                }
                String column = full.substring(full.indexOf('.') + 1);
                String display = text(fm.get("display"));
                fields.add(new Offer.OfferField(OfferIds.field(id, full), display == null ? column : display, type(text(fm.get("type"))), text(fm.get("folder")), null, full));
            }
        }
        List<Offer.OfferMeasure> measures = new ArrayList<>();
        for (Object o : list(d.get("measures"))) {
            Map<String, Object> mm = (Map<String, Object>) o;
            String mname = text(mm.get("name"));
            if (mname == null || flag(mm.get("masked")) || flag(mm.get("hidden"))) {
                continue;
            }
            String display = text(mm.get("display"));
            measures.add(new Offer.OfferMeasure(OfferIds.measure(id, mname), display == null ? mname : display, text(mm.get("description")), text(mm.get("format")),
                    Boolean.TRUE.equals(mm.get("additive")), display == null ? null : mname));
        }
        List<Offer.Perspective> persp = new ArrayList<>();
        for (Object o : list(d.get("perspectives"))) {
            String pn = o instanceof Map<?, ?> pm ? text(pm.get("name")) : null;
            if (pn != null) {
                persp.add(new Offer.Perspective(OfferIds.perspective(id, pn), pn));
            }
        }
        return new Offer.ModelOffer(id, name, text(d.get("description")), List.copyOf(fields), List.copyOf(measures), List.copyOf(persp), List.of());
    }

    /** The value type of a model column ({@code Closed.VALUE_TYPE}). */
    static String type(String t) {
        if (t == null) {
            return "unknown";
        }
        String s = t.toLowerCase(Locale.ROOT);
        if (s.contains("bool")) {
            return "boolean";
        }
        if (s.contains("date") || s.contains("time")) {
            return "date";
        }
        if (s.contains("int") || s.contains("long") || s.contains("decimal") || s.contains("double") || s.contains("float") || s.contains("number")) {
            return "number";
        }
        if (s.contains("string") || s.contains("text") || s.contains("char")) {
            return "string";
        }
        return "unknown";
    }

    /** The major of a version ({@code 1.0.0} is 1; none is 1). */
    static String major(Object version) {
        String v = text(version);
        if (v == null) {
            return "1";
        }
        String m = v.split("[.]", 2)[0].replaceAll("[^0-9]", "");
        return m.isEmpty() ? "1" : m;
    }

    private static List<?> list(Object o) {
        return o instanceof List<?> l ? l : List.of();
    }

    private static boolean flag(Object o) {
        return Boolean.TRUE.equals(o);
    }

    private static String text(Object o) {
        if (o == null) {
            return null;
        }
        String s = String.valueOf(o).strip();
        return s.isEmpty() ? null : s;
    }
}
