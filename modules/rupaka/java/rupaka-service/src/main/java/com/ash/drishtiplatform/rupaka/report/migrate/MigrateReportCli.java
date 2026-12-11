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

import java.io.IOException;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;

/**
 * {@code migrate-report}: turns report files into Sutras of the analytic profile ({@link ReportMigrator}).
 *
 * <pre>
 * java -cp ... com.ash.drishtiplatform.rupaka.report.migrate.MigrateReportCli [--out DIR] [--check] FILE...
 * </pre>
 *
 * With {@code --out}, writes {@code <sutra-name>.sutra.yaml} and {@code <sutra-name>.item.yaml} (the governance fields of the item) into DIR;
 * without it, prints the Sutra to standard output (one file only). {@code --check} writes nothing and only reports. Each file's result
 * ({@code clean}, {@code notes} or {@code refused}) and its notes or refusals go to standard error. Exit code 0 when every file migrated
 * (notes allowed), 1 when a file was refused, 2 for a usage or I/O error. Never overwrites a file with other content: an existing target
 * with different bytes is an I/O error.
 */
public final class MigrateReportCli {

    private MigrateReportCli() {}

    /** Entry point. */
    public static void main(String[] args) {
        System.exit(run(args, System.out, System.err));
    }

    /** The command, testable: returns the exit code. */
    public static int run(String[] args, PrintStream out, PrintStream err) {
        Path outDir = null;
        boolean check = false;
        List<Path> files = new ArrayList<>();
        for (int i = 0; i < args.length; i++) {
            switch (args[i]) {
                case "--out" -> {
                    if (++i >= args.length) {
                        err.println("usage: migrate-report [--out DIR] [--check] FILE...");
                        return 2;
                    }
                    outDir = Path.of(args[i]);
                }
                case "--check" -> check = true;
                default -> files.add(Path.of(args[i]));
            }
        }
        if (files.isEmpty() || outDir == null && !check && files.size() > 1) {
            err.println("usage: migrate-report [--out DIR] [--check] FILE...   (without --out only one file, printed)");
            return 2;
        }
        int code = 0;
        for (Path f : files) {
            try {
                Migration m = ReportMigrator.migrate(Files.readString(f, StandardCharsets.UTF_8));
                err.println(f + ": " + m.result());
                m.notes().forEach(n -> err.println("  " + n));
                m.refusals().forEach(n -> err.println("  " + n));
                if (!m.ok()) {
                    code = Math.max(code, 1);
                } else if (!check && outDir == null) {
                    out.print(m.yaml());
                } else if (!check) {
                    Files.createDirectories(outDir);
                    write(outDir.resolve(m.sutraName() + ".sutra.yaml"), m.yaml());
                    write(outDir.resolve(m.sutraName() + ".item.yaml"), MigrationYaml.write(new LinkedHashMap<String, Object>(m.item())));
                }
            } catch (IOException e) {
                err.println(f + ": " + e.getMessage());
                return 2;
            }
        }
        return code;
    }

    private static void write(Path target, String text) throws IOException {
        if (Files.exists(target) && !Files.readString(target, StandardCharsets.UTF_8).equals(text)) {
            throw new IOException(target + " exists with other content; remove it first");
        }
        Files.writeString(target, text, StandardCharsets.UTF_8);
    }
}
