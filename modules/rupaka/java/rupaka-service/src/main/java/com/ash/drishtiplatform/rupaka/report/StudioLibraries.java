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

import com.ash.drishtiplatform.api.kernel.security.Principal;
import com.ash.drishtiplatform.framework.server.api.LibraryOffer;
import com.ash.drishtiplatform.rachana.lib.LibraryBundle;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.concurrent.ConcurrentHashMap;

/**
 * The fragment libraries as the Studio's catalogue reads them ({@code GET /api/v1/bi/studio/libraries}): the libraries the person is offered ({@link LibraryOffer#names}), each with the files the
 * catalogue needs: its manifest, every fragment and every base golden view (never a {@code -full} golden, an example, a README or a licence). The text of a library is the same for every person, so it is
 * kept once per library version ({@link #CONTENT}); only the list of names is the person's. {@link #etag} is the identity of that list, so a browser asks again only when the offer changed.
 */
public final class StudioLibraries {

    /** The files of a library kept by {@code name@version#sha384}: immutable, shared by every person, never per person. */
    @com.ash.drishtiplatform.api.kernel.module.EngineWide("a library's text by name, version and sha384: immutable and the same for every person (only the list of names is the person's)")
    private static final Map<String, Map<String, String>> CONTENT = new ConcurrentHashMap<>();

    private final LibraryOffer offer;

    public StudioLibraries(LibraryOffer offer) {
        this.offer = offer;
    }

    /** {@code {libraries: [{name, version, source, files}], problems: [..], level}}, sorted by name, as the caller; {@code level} the highest language level the server reads. */
    public Map<String, Object> of(Principal who) {
        List<Object> libraries = new ArrayList<>();
        for (LibraryBundle b : bundles(who)) {
            Map<String, Object> one = new LinkedHashMap<>();
            one.put("name", b.name());
            one.put("version", String.valueOf(b.version()));
            one.put("source", String.valueOf(b.source()));
            one.put("files", files(b));
            libraries.add(one);
        }
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("libraries", libraries);
        out.put("problems", offer.problems());
        out.put("level", SutraAsk.HOST_LEVEL);                     // the highest language level the server's Rachana reads: an insert never raises a report above it
        return out;
    }

    /** The identity of what {@link #of} answers: SHA-256 hex of the listed {@code name@version:sha384} lines (and the problems), so the same offer gives the same tag. */
    public String etag(Principal who) {
        StringBuilder text = new StringBuilder();
        for (LibraryBundle b : bundles(who)) {
            text.append(b.name()).append('@').append(b.version()).append(':').append(b.sha384()).append('\n');
        }
        offer.problems().forEach(p -> text.append("problem:").append(p).append('\n'));
        text.append("level:").append(SutraAsk.HOST_LEVEL).append('\n');
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(text.toString().getBytes(StandardCharsets.UTF_8)));
        } catch (java.security.NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }

    private List<LibraryBundle> bundles(Principal who) {
        List<LibraryBundle> out = new ArrayList<>();
        for (String name : offer.names(who)) {
            offer.bundle(name).ifPresent(out::add);
        }
        return out;
    }

    private static Map<String, String> files(LibraryBundle b) {
        return CONTENT.computeIfAbsent(b.name() + "@" + b.version() + "#" + b.sha384(), k -> {
            Map<String, String> kept = new TreeMap<>();
            b.files().forEach((path, bytes) -> {
                boolean manifest = path.equals(b.manifestPath());
                boolean fragment = path.startsWith("fragments/") && path.endsWith(".fragment.yaml");
                boolean golden = path.startsWith("goldens/") && path.endsWith(".viewmodel.json") && !path.endsWith("-full.viewmodel.json");
                if (manifest || fragment || golden) {
                    kept.put(path, new String(bytes, StandardCharsets.UTF_8));
                }
            });
            return java.util.Collections.unmodifiableMap(kept);
        });
    }
}
