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
import com.ash.drishtiplatform.rachana.model.Panel;
import com.fasterxml.jackson.core.JsonParser;
import com.fasterxml.jackson.core.JsonToken;
import com.fasterxml.jackson.dataformat.yaml.YAMLFactory;
import java.io.IOException;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.regex.Pattern;

/**
 * The pure parts of the canvas's Page for a draft Sutra ({@link SutraAsk#preview}): a Sutra panel as the visual the published path draws ({@link SutraViews#panel}, so a draft
 * and a published report are painted by the same words), the answer's marks per panel, and the source line each painted panel carries ({@link #SOURCE_LINE}).
 */
final class StudioPreview {

    /**
     * The key every painted panel of a draft carries: the 1-based line, in the posted text, of the item of {@code panels:} (or of a page's {@code panels:}) that made it. It is
     * not painted; the canvas selects the item by it (its {@code pathAt(line)}) instead of guessing from the panel's id.
     */
    static final String SOURCE_LINE = "srcLine";

    private static final Pattern PANEL_ITEM = Pattern.compile("(pages\\[\\d+\\]\\.)?panels\\[\\d+\\]");

    private StudioPreview() {}

    /** The first lines of the items of the panel lists of a text: {@link #of} answers the line of the item that holds a line. */
    record Lines(TreeMap<Integer, String> starts) {

        /** The start line of the panel item that holds {@code line} (1-based), or 0 when no item does. */
        int of(int line) {
            var e = starts.floorEntry(line);
            return line <= 0 || e == null ? 0 : e.getKey();
        }
    }

    /** The start lines of every item of a top-level {@code panels:} list and of each page's {@code panels:} list, by path ({@code pages[1].panels[0]}). */
    static Lines lines(String text) {
        TreeMap<Integer, String> starts = new TreeMap<>();
        try (JsonParser p = new YAMLFactory().createParser(text)) {
            if (p.nextToken() == JsonToken.START_OBJECT) {
                walk(p, "", starts);
            }
        } catch (IOException | RuntimeException e) {
            return new Lines(new TreeMap<>());                                   // a text that does not read has no lines (the check says why)
        }
        return new Lines(starts);
    }

    /** Reads the object whose START_OBJECT was just consumed; records the items of {@code panels} arrays that sit at the top or in a page. */
    private static void walk(JsonParser p, String path, TreeMap<Integer, String> starts) throws IOException {
        while (p.nextToken() == JsonToken.FIELD_NAME) {
            String key = p.currentName();
            JsonToken t = p.nextToken();
            String here = path.isEmpty() ? key : path + "." + key;
            if (t == JsonToken.START_OBJECT) {
                walk(p, here, starts);
            } else if (t == JsonToken.START_ARRAY) {
                int i = 0;
                while (p.nextToken() != JsonToken.END_ARRAY) {
                    String item = here + "[" + i++ + "]";
                    boolean panelItem = PANEL_ITEM.matcher(item).matches();
                    if (panelItem) {
                        starts.putIfAbsent(p.currentTokenLocation().getLineNr(), item);
                    }
                    if (p.currentToken() == JsonToken.START_OBJECT) {
                        walk(p, item, starts);
                    } else if (p.currentToken() == JsonToken.START_ARRAY) {
                        p.skipChildren();
                    }
                }
            }
        }
    }

    /** A panel of the Sutra as the visual the published path draws: its wells, title, format and type ({@code kind: chart} reads its {@code type}). Null when it has no wells. */
    static Report.Visual visualOf(Panel panel) {
        if (!(panel.options().get("wells") instanceof Map<?, ?> wells)) {
            return null;
        }
        Map<String, List<String>> w = new LinkedHashMap<>();
        wells.forEach((k, v) -> {
            List<String> names = new ArrayList<>();
            if (v instanceof List<?> l) {
                l.forEach(x -> names.add(String.valueOf(x)));
            } else if (v != null) {
                names.add(String.valueOf(v));
            }
            w.put(String.valueOf(k), names);
        });
        String type = visualType(panel);
        @SuppressWarnings("unchecked")
        Map<String, Object> format = panel.options().get("format") instanceof Map<?, ?> f ? (Map<String, Object>) f : Map.of();
        return new Report.Visual(panel.id(), type, panel.title() == null ? "" : panel.title(), null, w, List.of(), null, null, null, null, format, null, null, null, true, Map.of(), null);
    }

    /** The report visual type a panel kind stands for: the reverse of the migrator's table ({@code Kinds}): a chart's {@code type} ({@code bar} is a {@code column} unless it is {@code horizontal}), a metric a {@code card}, a pivot a {@code matrix}, a tree its {@code mode}. */
    static String visualType(Panel panel) {
        String kind = panel.kind().id();
        return switch (kind) {
            case "chart" -> {
                String type = String.valueOf(panel.options().getOrDefault("type", "bar"));
                yield "bar".equals(type) && !Boolean.TRUE.equals(panel.options().get("horizontal")) ? "column" : type;
            }
            case "metric" -> "card";
            case "pivot" -> "matrix";
            case "tree" -> String.valueOf(panel.options().getOrDefault("mode", "sunburst"));
            default -> kind;
        };
    }

    /** One painted panel of an answered panel: the ViewModel panel {@link SutraViews#panel} builds, or a panel with an {@code error} in words when the type is not drawn here. */
    static Map<String, Object> drawn(Panel panel, Map<String, Object> answer, Dataset dataset, Map<String, Object> frame) {
        Report.Visual visual = visualOf(panel);
        SutraViews.Painted painted = visual == null ? null : SutraViews.panel(visual, answer, List.of(), dataset);
        if (painted == null || !(painted.view().get("panels") instanceof List<?> l) || l.isEmpty() || !(l.get(0) instanceof Map<?, ?> m)) {
            return undrawn(panel, "the canvas does not draw " + (visual == null ? panel.kind().id() : visual.type()) + " panels here yet");
        }
        painted.view().forEach((k, v) -> {
            if (!"panels".equals(k)) {
                frame.putIfAbsent(k, v);                      // the page's own words (ref, title, strip, provenance ...) are those the painter built
            }
        });
        Map<String, Object> out = new LinkedHashMap<>();
        m.forEach((k, v) -> out.put(String.valueOf(k), v));
        return out;
    }

    /** A panel that is not drawn, in words: its id, kind and title, and why. */
    static Map<String, Object> undrawn(Panel panel, String why) {
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("id", panel.id());
        out.put("kind", panel.kind().id());
        out.put("title", panel.title() == null ? "" : panel.title());
        out.put("error", why);
        return out;
    }

    /** The marks of one panel's answer, as the painter's mark pills read them: masked, warnings, noAccess, dataAsOf, cut, notes. */
    static Map<String, Object> marks(String panel, Map<String, Object> answer) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("panel", panel);
        if (answer.get("marks") instanceof Map<?, ?> marks) {
            marks.forEach((k, v) -> m.put(String.valueOf(k), v));
        }
        return m;
    }
}
