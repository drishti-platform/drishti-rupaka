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
package com.ash.drishtiplatform.rupaka;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.junit.jupiter.api.Test;

/**
 * The module carries what the framework does not: every compile-scope dependency of rupaka-service, other than the framework's own groups (the server jar
 * holds those), is named in module.yaml's java.lib, at the version the pom pins, so the .dmod holds it and the hosted module starts. (W8c P4 added
 * rachana-brief to the pom only; the module was refused at boot.)
 */
class RupakaLibGuardTest {

    /** Groups the framework's server jar (or its SDK on the host's class path) provides to a module; nothing else is assumed. */
    private static final Set<String> FRAMEWORK_GROUPS = Set.of("com.ash.drishtiplatform.api", "com.ash.drishtiplatform.framework");
    /** Rachana artifacts the framework's server jar holds. */
    private static final Set<String> FRAMEWORK_RACHANA = Set.of("rachana-api", "rachana-core");

    private static final Pattern DEP = Pattern.compile("<dependency>(.*?)</dependency>", Pattern.DOTALL);

    private static String tag(String block, String name) {
        Matcher m = Pattern.compile("<" + name + ">([^<]*)</" + name + ">").matcher(block);
        return m.find() ? m.group(1).trim() : "";
    }

    @Test
    void everyDependencyTheFrameworkDoesNotProvideIsInTheDmodLib() throws Exception {
        Path base = Path.of(System.getProperty("basedir", ".")).toAbsolutePath();
        String pom = Files.readString(base.resolve("pom.xml")).replaceAll("(?s)<!--.*?-->", "");
        String yaml = Files.readString(base.resolve("../../module.yaml"));
        String rachana = System.getProperty("drishti.rachana.version", "");
        assertTrue(!rachana.isEmpty() && !rachana.contains("${"), "surefire passes drishti.rachana.version: " + rachana);

        List<String> needed = new ArrayList<>();
        Matcher m = DEP.matcher(pom);
        while (m.find()) {
            String d = m.group(1);
            String scope = tag(d, "scope");
            if (scope.equals("test") || scope.equals("provided") || tag(d, "type").equals("test-jar")) {
                continue;
            }
            String group = tag(d, "groupId");
            String artifact = tag(d, "artifactId");
            if (FRAMEWORK_GROUPS.contains(group) || FRAMEWORK_RACHANA.contains(artifact) && group.equals("com.ash.drishtiplatform.rachana")) {
                continue;
            }
            String version = tag(d, "version");
            assertTrue(!version.isEmpty(), artifact + " needs an explicit version in the pom to be named in java.lib");
            needed.add(artifact + "-" + version.replace("${drishti.rachana.version}", rachana) + ".jar");
        }

        Set<String> lib = new LinkedHashSet<>();
        Matcher l = Pattern.compile("(?m)^\\s*lib:\\s*\\n((?:\\s*-\\s*\\S+[^\\n]*\\n)+)").matcher(yaml);
        assertTrue(l.find(), "module.yaml java.lib is a list");
        for (String line : l.group(1).split("\n")) {
            lib.add(line.replaceFirst("^\\s*-\\s*", "").replaceFirst("\\s*#.*$", "").trim());
        }
        assertTrue(lib.containsAll(needed), "module.yaml java.lib " + lib + " must hold every dependency the framework does not provide: " + needed);
        assertEquals(new LinkedHashSet<>(needed), lib, "java.lib names no jar the service does not need");
    }
}
