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

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.BiFunction;

/**
 * The words of the {@code map} panel a map visual is (Rachana SPEC 3.20, 2.16.2), and what the host fills into the view: Rūpaka is the host of the map, so it writes {@code GeoMap.shade}
 * (the figure of each place, as {@code { code, value, text }}) or {@code GeoMap.points} (a latitude and longitude with a figure) from the answer's rows, and the painter draws what it is given
 * and works out nothing. The panel itself carries only {@code drill: true} (a click on a shaded country zooms to its regions; the old page drilled unless the format said {@code drill: false})
 * or {@code region} (the map opens on the country the format's {@code level} names, which has nothing to zoom to). A country with only regional rows shows their sum, as the old page did;
 * the places the shapes do not know ({@link GeoCodes}) are counted in the shade's note. Stateless.
 */
final class MapWords {

    /** The most unmatched places a note names. */
    private static final int NAMED = 5;

    private MapWords() {}

    /** The country the format's {@code level} opens the map on, or null for the world. */
    private static GeoCodes.Place level(Map<String, Object> format) {
        Object l = format.get("level");
        return l == null || "world".equalsIgnoreCase(String.valueOf(l).trim()) ? null : GeoCodes.find(l);
    }

    /** The panel words, or null when the visual names neither a location nor a latitude and a longitude. */
    static Map<String, Object> panel(PanelWords.Source v, Map<String, String> field) {
        Map<String, List<String>> w = v.wells();
        boolean place = !w.getOrDefault("location", List.of()).isEmpty() && field.containsKey(w.get("location").get(0));
        boolean points = !w.getOrDefault("latitude", List.of()).isEmpty() && !w.getOrDefault("longitude", List.of()).isEmpty() && field.containsKey(w.get("latitude").get(0))
                && field.containsKey(w.get("longitude").get(0));
        if (!place && !points) {
            return null;
        }
        Map<String, Object> p = new LinkedHashMap<>();
        p.put("kind", "map");
        GeoCodes.Place country = place ? level(v.format()) : null;
        if (country != null) {
            p.put("region", "'" + country.iso3() + "'");
        } else if (place && !Boolean.FALSE.equals(v.format().get("drill"))) {
            p.put("drill", true);
        }
        return p;
    }

    /**
     * The raw location value of each country (ISO alpha-3 to the value the rows hold): the first row of the country that is not a region's. A click on a country filters by it (the page
     * translates the code the painter reports, as it does for a binned histogram); a country with only regional rows has none, so a click on it only zooms. Carried beside the view in the
     * answer's envelope, never in the ViewModel.
     */
    static Map<String, String> places(PanelWords.Source v, Map<String, String> field, List<Map<String, Object>> objects) {
        Map<String, String> out = new LinkedHashMap<>();
        List<String> location = v.wells().getOrDefault("location", List.of());
        String loc = location.isEmpty() ? null : field.get(location.get(0));
        if (loc == null) {
            return out;
        }
        for (Map<String, Object> row : objects) {
            Object raw = row.get(loc);
            GeoCodes.Found f = raw == null ? null : GeoCodes.place(raw);
            if (f != null && f.region() == null) {
                out.putIfAbsent(f.country().iso3(), String.valueOf(raw));
            }
        }
        return out;
    }

    /**
     * What the host writes into the map's data: {@code shade} for a map of places, {@code points} for a map of latitudes and longitudes.
     *
     * @param field column name to field name
     * @param formats the format name of each column
     * @param objects the answer's rows by field name
     * @param text a figure as its format names it
     */
    static Map<String, Object> fill(PanelWords.Source v, Map<String, String> field, Map<String, String> formats, List<Map<String, Object>> objects, BiFunction<String, Object, String> text) {
        Map<String, List<String>> w = v.wells();
        List<String> values = w.getOrDefault("values", List.of());
        String measure = values.isEmpty() ? null : values.get(0);
        String valueField = measure == null ? null : field.get(measure);
        String fmt = measure == null || formats.get(measure) == null ? "amount" : formats.get(measure);
        Map<String, Object> out = new LinkedHashMap<>();
        if (!w.getOrDefault("location", List.of()).isEmpty()) {
            String loc = field.get(w.get("location").get(0));
            GeoCodes.Place country = level(v.format());
            Map<String, Double> sums = new LinkedHashMap<>();
            Map<String, Double> regions = new LinkedHashMap<>();                            // a world map that drills: the regions' own figures too, by ISO 3166-2 code (SPEC 2.16.2)
            boolean drill = country == null && !Boolean.FALSE.equals(v.format().get("drill"));
            Set<String> unmatched = new LinkedHashSet<>();
            for (Map<String, Object> row : objects) {
                Object raw = row.get(loc);
                if (raw == null) {
                    continue;
                }
                GeoCodes.Found f = GeoCodes.place(raw);
                if (f == null) {
                    unmatched.add(String.valueOf(raw));
                    continue;
                }
                String code;
                if (country != null) {
                    if (f.region() == null || !f.country().equals(country)) {
                        continue;                                  // the map is open on one country: only its regions have a place
                    }
                    code = f.region();
                } else {
                    code = f.country().iso3();
                }
                Object x = valueField == null ? null : row.get(valueField);
                sums.merge(code, x instanceof Number n ? n.doubleValue() : null, (a, b) -> a == null ? b : b == null ? a : a + b);
                if (drill && f.region() != null) {
                    regions.merge(f.region(), x instanceof Number n ? n.doubleValue() : null, (a, b) -> a == null ? b : b == null ? a : a + b);
                }
            }
            List<Object> items = new ArrayList<>();
            sums.forEach((code, sum) -> {
                if (sum != null) {
                    Map<String, Object> i = new LinkedHashMap<>();
                    i.put("code", code);
                    i.put("value", sum);
                    i.put("text", text.apply(fmt, sum));
                    items.add(i);
                }
            });
            regions.forEach((code, sum) -> {                                                  // the painter draws them only when the map is zoomed to their country; it adds nothing up
                if (sum != null) {
                    Map<String, Object> i = new LinkedHashMap<>();
                    i.put("code", code);
                    i.put("value", sum);
                    i.put("text", text.apply(fmt, sum));
                    items.add(i);
                }
            });
            Map<String, Object> shade = new LinkedHashMap<>();
            shade.put("label", measure == null ? "" : measure.substring(measure.lastIndexOf('.') + 1));
            shade.put("items", items);
            if (!unmatched.isEmpty()) {
                List<String> named = unmatched.stream().limit(NAMED).toList();
                shade.put("note", unmatched.size() + (unmatched.size() == 1 ? " place is" : " places are") + " not on the map: " + String.join(", ", named) + (unmatched.size() > NAMED ? ", ..." : ""));
            }
            out.put("shade", shade);
        } else if (!w.getOrDefault("latitude", List.of()).isEmpty() && !w.getOrDefault("longitude", List.of()).isEmpty()) {
            String lat = field.get(w.get("latitude").get(0)), lon = field.get(w.get("longitude").get(0));
            String label = w.getOrDefault("details", List.of()).isEmpty() ? null : field.get(w.get("details").get(0));
            List<Object> points = new ArrayList<>();
            for (Map<String, Object> row : objects) {
                if (!(row.get(lat) instanceof Number a) || !(row.get(lon) instanceof Number b)) {
                    continue;
                }
                Map<String, Object> p = new LinkedHashMap<>();
                p.put("label", label != null && row.get(label) != null ? String.valueOf(row.get(label)) : a + ", " + b);
                p.put("lat", a.doubleValue());
                p.put("lon", b.doubleValue());
                if (valueField != null && row.get(valueField) instanceof Number n) {
                    p.put("value", Math.abs(n.doubleValue()));
                    p.put("text", text.apply(fmt, n));
                }
                points.add(p);
            }
            out.put("points", points);
        }
        return out;
    }
}
