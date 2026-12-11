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

import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;

/**
 * The canonical YAML writer of the migrator: block style, two-space indent, LF, keys in the order given (maps are ordered), a string plain
 * only when it is safe and cannot be read back as another type, otherwise double-quoted; multi-line text as a literal block. Pure and
 * deterministic: the same value gives the same bytes.
 */
final class MigrationYaml {

    private static final Pattern PLAIN = Pattern.compile("[A-Za-z][A-Za-z0-9 _./()+%&,-]*");
    private static final Pattern PLAIN_KEY = Pattern.compile("[A-Za-z_][A-Za-z0-9_.-]*");
    private static final Set<String> RESERVED = Set.of("true", "false", "yes", "no", "on", "off", "y", "n", "null", "nil", "none", "~");

    private MigrationYaml() {}

    /** The document: a mapping, as block YAML ending with one newline. */
    static String write(Map<String, Object> root) {
        StringBuilder sb = new StringBuilder();
        map(sb, root, 0);
        return sb.toString();
    }

    private static void indent(StringBuilder sb, int n) {
        sb.append("  ".repeat(n));
    }

    private static void map(StringBuilder sb, Map<?, ?> m, int depth) {
        for (Map.Entry<?, ?> e : m.entrySet()) {
            indent(sb, depth);
            sb.append(key(String.valueOf(e.getKey()))).append(':');
            value(sb, e.getValue(), depth);
        }
    }

    /** After {@code key:} (or {@code -}), the value: inline for a scalar and an empty collection, nested below otherwise. */
    private static void value(StringBuilder sb, Object v, int depth) {
        if (v instanceof Map<?, ?> m) {
            if (m.isEmpty()) {
                sb.append(" {}\n");
            } else {
                sb.append('\n');
                map(sb, m, depth + 1);
            }
        } else if (v instanceof List<?> l) {
            if (l.isEmpty()) {
                sb.append(" []\n");
            } else {
                sb.append('\n');
                list(sb, l, depth + 1);
            }
        } else if (v instanceof String s && s.indexOf('\n') >= 0 && literalOk(s)) {
            sb.append(s.endsWith("\n") ? " |" : " |-").append('\n');
            String body = s.endsWith("\n") ? s.substring(0, s.length() - 1) : s;
            for (String line : body.split("\n", -1)) {
                if (!line.isEmpty()) {
                    indent(sb, depth + 1);
                    sb.append(line);
                }
                sb.append('\n');
            }
        } else {
            sb.append(' ').append(scalar(v)).append('\n');
        }
    }

    private static void list(StringBuilder sb, List<?> l, int depth) {
        for (Object item : l) {
            indent(sb, depth);
            sb.append('-');
            if (item instanceof Map<?, ?> m && !m.isEmpty()) {
                boolean first = true;
                for (Map.Entry<?, ?> e : m.entrySet()) {
                    if (first) {
                        sb.append(' ');
                        first = false;
                    } else {
                        indent(sb, depth + 1);
                    }
                    sb.append(key(String.valueOf(e.getKey()))).append(':');
                    value(sb, e.getValue(), depth + 1);
                }
            } else if (item instanceof List<?> inner && !inner.isEmpty()) {
                sb.append('\n');
                list(sb, inner, depth + 1);
            } else {
                value(sb, item, depth);
            }
        }
    }

    /** A literal block cannot hold a first line that starts with a space, a tab, a control character or trailing spaces on a line. */
    private static boolean literalOk(String s) {
        if (s.startsWith(" ") || s.startsWith("\n") || s.contains("\t") || s.contains("\r")) {
            return false;
        }
        for (String line : s.split("\n", -1)) {
            if (line.endsWith(" ")) {
                return false;
            }
        }
        return s.chars().noneMatch(c -> c < 0x20 && c != '\n' || c == 0x7f);
    }

    private static String key(String k) {
        return PLAIN_KEY.matcher(k).matches() && !RESERVED.contains(k.toLowerCase(java.util.Locale.ROOT)) ? k : quote(k);
    }

    static String scalar(Object v) {
        if (v == null) {
            return "null";
        }
        if (v instanceof Boolean || v instanceof Integer || v instanceof Long) {
            return v.toString();
        }
        if (v instanceof Double d) {
            return d == Math.rint(d) && Math.abs(d) < 1e15 ? String.valueOf(d.longValue()) + ".0" : d.toString();
        }
        if (v instanceof Number n) {
            return n.toString();
        }
        String s = String.valueOf(v);
        return PLAIN.matcher(s).matches() && !s.endsWith(" ") && !RESERVED.contains(s.toLowerCase(java.util.Locale.ROOT)) && !s.contains(" #") ? s : quote(s);
    }

    private static String quote(String s) {
        StringBuilder sb = new StringBuilder("\"");
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            switch (c) {
                case '"' -> sb.append("\\\"");
                case '\\' -> sb.append("\\\\");
                case '\n' -> sb.append("\\n");
                case '\r' -> sb.append("\\r");
                case '\t' -> sb.append("\\t");
                default -> {
                    if (c < 0x20 || c == 0x7f) {
                        sb.append(String.format("\\u%04x", (int) c));
                    } else {
                        sb.append(c);
                    }
                }
            }
        }
        return sb.append('"').toString();
    }
}
