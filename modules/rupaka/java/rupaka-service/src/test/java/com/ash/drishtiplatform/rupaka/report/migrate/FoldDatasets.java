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

import com.ash.drishtiplatform.framework.server.analytics.items.Tables;
import com.ash.drishtiplatform.framework.server.model.dataset.Dataset;
import com.ash.drishtiplatform.framework.server.model.dataset.DatasetParser;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;

/**
 * The models and tables of the repositories of the corpus (read only), found by the name each file declares ({@code model:}, {@code table:},
 * {@code dataset:}), and a model flattened over its tables as the layer flattens it ({@link Tables#flatten}). A name found in several repositories is
 * taken from the report's own repository first, then in the order of the roots. A model whose tables are in no repository of the corpus is not resolved
 * (the proof then compares what needs no dataset and says so).
 */
final class FoldDatasets {

    /** A resolved dataset, or why there is none. */
    record Result(Dataset dataset, String why) {}

    private static final Pattern MODEL = Pattern.compile("(?m)^model:\\s*([^\\s#]+)");
    private static final Pattern TABLE = Pattern.compile("(?m)^(?:table|dataset):\\s*([^\\s#@]+)");
    private static final Pattern USES = Pattern.compile("(?:table|dataset):\\s*([A-Za-z0-9_.-]+)");
    private static final Pattern EXTENDS = Pattern.compile("(?m)^extends:\\s*([^\\s#@]+)");

    private final List<Path> roots;
    private final Map<String, List<Path>> models = new LinkedHashMap<>();
    private final Map<String, List<Path>> tables = new LinkedHashMap<>();

    FoldDatasets(List<Path> roots) throws IOException {
        this.roots = roots;
        for (Path root : roots) {
            try (Stream<Path> s = Files.walk(root)) {
                for (Path p : s.filter(Files::isRegularFile).sorted().toList()) {
                    String name = p.getFileName().toString();
                    String rel = root.relativize(p).toString().replace('\\', '/');
                    if (rel.startsWith("data/") || rel.contains("/target/") || rel.contains("/node_modules/") || rel.contains("/.venv/") || rel.startsWith(".")) {
                        continue;
                    }
                    if (name.endsWith(".model.yaml")) {
                        index(models, MODEL, p);
                    } else if (name.endsWith(".table.yaml") || name.endsWith(".dataset.yaml")) {
                        index(tables, TABLE, p);
                    }
                }
            }
        }
    }

    private static void index(Map<String, List<Path>> into, Pattern header, Path file) throws IOException {
        Matcher m = header.matcher(Files.readString(file, StandardCharsets.UTF_8));
        if (m.find()) {
            into.computeIfAbsent(m.group(1), k -> new ArrayList<>()).add(file);
        }
    }

    private Path pick(Map<String, List<Path>> index, String name, Path near) {
        List<Path> all = index.get(name);
        if (all == null || all.isEmpty()) {
            return null;
        }
        for (Path root : roots) {
            if (near.startsWith(root)) {
                for (Path p : all) {
                    if (p.startsWith(root)) {
                        return p;
                    }
                }
            }
        }
        return all.get(0);
    }

    /** A published table item of the given declared name, as the catalogue lists it. */
    static com.ash.drishtiplatform.framework.identity.items.ItemStore.Item item(String name) {
        java.time.Instant t = java.time.Instant.EPOCH;
        return new com.ash.drishtiplatform.framework.identity.items.ItemStore.Item("file:table:" + name, "w", "table", name, "", "o", List.of(), "", "published", 1, "", "", List.of(), List.of(), List.of(), "", t, t, t, "o", t, "o");
    }

    /** The implicit model of a table as the model layer makes it: the one-table dataset and the view a reader is bound to. */
    record Home(Dataset flat, com.ash.drishtiplatform.framework.server.model.mq.ModelView view) {}

    /**
     * The implicit model of the table {@code name} (a report's {@code dataset:}), for a report in {@code near}: as {@code ImplicitModels} makes it when read. Null when the table is not
     * in the corpus or does not parse (a table that extends another is not made here).
     */
    Home implicit(String name, Path near) {
        Path file = pick(tables, name, near);
        if (file == null) {
            return null;
        }
        try {
            var r = Tables.tableDef(Files.readString(file, StandardCharsets.UTF_8));
            if (!r.ok() || r.dataset().extendsRef() != null) {
                return null;
            }
            var im = com.ash.drishtiplatform.framework.server.model.layer.ImplicitModels.of(com.ash.drishtiplatform.framework.server.model.layer.ResolvedDataset.of(r.dataset()), k -> java.util.Optional.empty());
            var flat = com.ash.drishtiplatform.framework.server.model.layer.Flattener.flatten(im.model(), im.datasets());
            String key = "m:" + im.model().name();
            return new Home(flat.dataset(), new com.ash.drishtiplatform.framework.server.model.mq.ModelView(key, com.ash.drishtiplatform.framework.server.analytics.host.query.Layers.key(key), "h1", im.model(),
                    flat.dataset(), im.datasets(), flat.unbuilt(), false));
        } catch (IOException e) {
            throw new java.io.UncheckedIOException(e);
        }
    }

    /** The texts of a model and of the tables it reads (null model: not found, and why). */
    record Texts(String model, List<String> tables, String why) {}

    /** The text of the model {@code ref} ({@code name} or {@code name@version}) and of every table it reads, for a report in {@code near}. */
    Texts texts(String ref, Path near) {
        String name = ref.contains("@") ? ref.substring(0, ref.indexOf('@')) : ref;
        Path model = pick(models, name, near);
        if (model == null) {
            return new Texts(null, List.of(), "no model '" + name + "' in the repositories of the corpus");
        }
        try {
            String text = Files.readString(model, StandardCharsets.UTF_8);
            Set<String> wanted = new LinkedHashSet<>();
            List<String> tableTexts = new ArrayList<>();
            collect(text, near, wanted, tableTexts);
            return new Texts(text, tableTexts, "");
        } catch (IOException e) {
            throw new java.io.UncheckedIOException(e);
        }
    }

    /** The model {@code ref}, flattened, for a report in {@code near}; the report's own measures are added by the caller. */
    Result resolve(String ref, Path near) {
        Texts t = texts(ref, near);
        if (t.model() == null) {
            return new Result(null, t.why());
        }
        try {
            DatasetParser.Result r = Tables.flatten(t.model(), t.tables());
            if (r.dataset() == null) {
                return new Result(null, "the model '" + ref + "' does not flatten: " + r.problems().stream().filter(DatasetParser.Problem::error).findFirst().map(Object::toString).orElse("?"));
            }
            return new Result(r.dataset(), "");
        } catch (IllegalStateException e) {
            return new Result(null, e.getMessage());
        }
    }

    private void collect(String text, Path near, Set<String> wanted, List<String> texts) throws IOException {
        Set<String> names = new LinkedHashSet<>();
        Matcher m = USES.matcher(text);
        while (m.find()) {
            names.add(m.group(1));
        }
        Matcher e = EXTENDS.matcher(text);
        while (e.find()) {
            names.add(e.group(1));
        }
        for (String t : names) {
            if (!wanted.add(t)) {
                continue;
            }
            Path file = pick(tables, t, near);
            if (file == null) {
                continue;                                              // the flattening says which table is missing
            }
            String body = withSampleColumns(t, Files.readString(file, StandardCharsets.UTF_8));
            texts.add(body);
            collect(body, near, wanted, texts);                       // a table that reads (from:) or extends another
        }
    }

    /**
     * The harness lake's trade data carries a CURRENCY of its own: the tutorial's {@code bi.rates_trades} declares no such column, yet the statement
     * tutorial lays out {@code trade.CURRENCY}, so without it the report would be refused on both paths and never executed. Added to the text the
     * harness reads (the corpus file is untouched), after the last column of the table.
     */
    private static String withSampleColumns(String table, String body) {
        if (!"bi.rates_trades".equals(table) || body.contains("\n  CURRENCY:")) {
            return body;
        }
        return body.replaceFirst("(?m)^(  PNL_1D:[^\\n]*\\n)", "$1" + Matcher.quoteReplacement("  CURRENCY:     { path: \"$.CURRENCY\", type: string }\n"));
    }
}
