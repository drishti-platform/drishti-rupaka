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
package com.ash.drishtiplatform.rupaka.net;

import static org.assertj.core.api.Assertions.assertThat;

import com.ash.drishtiplatform.framework.server.net.DigestService;
import com.ash.drishtiplatform.framework.server.net.NetNodes;
import com.ash.drishtiplatform.framework.server.net.NetRouting;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/**
 * Phase N6 on two real servers in one JVM: A holds the ticking trades and the lake a BI report reads; B has the same packs and BI
 * folder but no data. A ticking entity held on A streams to a viewer on B (the live relay), and the report asked of B answers what A
 * answers (routed to the node that holds the model's data).
 */
@Tag("kernel")
class NetLiveBiTest {

    static NetNodes cluster;
    static final ObjectMapper JSON = new ObjectMapper();
    static final String REPORT = "file:report:lake-report";

    static void bi(Path folder, Path lake) throws Exception {
        Files.createDirectories(folder.resolve("datasets"));
        Files.createDirectories(folder.resolve("reports"));
        Files.writeString(folder.resolve("reports/lake-report.report.yaml"), """
                report: lake-report
                title: Lake report
                model: lake-report@1
                pages:
                  - id: main
                    title: Main
                    visuals:
                      - { id: total, type: card, title: Notional, at: { x: 0, y: 0, w: 3, h: 2 }, wells: { values: [Notional] } }
                      - { id: by-desk, type: bar, title: Notional by desk, at: { x: 0, y: 2, w: 6, h: 4 }, wells: { axis: [trades.DESK], values: [Notional] } }
                """);
        Files.createDirectories(folder.resolve("models"));
        List<String> lines = new ArrayList<>();
        for (int i = 0; i < 30; i++) {
            lines.add("{\"TRADE_ID\":\"LK-" + i + "\",\"DESK\":\"DESK-" + (i % 3) + "\",\"NOTIONAL\":" + 1000.0 * (i + 1) + ",\"LEGAL_ENTITY\":\"LE-NORTH\"}");
        }
        Path day = lake.resolve("2026-10-08").resolve("trade.jsonl");
        Files.createDirectories(day.getParent());
        Files.write(day, lines, StandardCharsets.UTF_8);
    }

    @BeforeAll
    static void start() throws Exception {
        Path root = com.ash.drishtiplatform.framework.server.TestRun.root().resolve(Path.of("net-it", "livebi-" + System.nanoTime()));
        int[] p = NetNodes.PORTS;
        bi(root.resolve("bi"), root.resolve("lake"));
        com.ash.drishtiplatform.framework.server.analytics.items.TablesFolder.place(root.resolve("bi"), "NetLiveBiTest");
        NetNodes.folder(root.resolve("a/net"), p[0], List.of(), List.of(), List.of());
        NetNodes.folder(root.resolve("b/net"), p[1], List.of(), List.of(), List.of(p[0]));
        cluster = new NetNodes(root);
        List<String> common = List.of("--drishti.items.dir=" + root.resolve("bi"), "--drishti.tables.root=" + root.resolve("bi").resolve("tables"), "--drishti.sources.plugins.file.enabled=false");
        for (String n : List.of("a", "b")) {
            cluster.off(n, "finance-lake");
        }
        for (String n : List.of("a", "b")) {                          // B has the connector too, switched off: it serves none
            cluster.connector(n, "rep-lake", "plugin: file", "enabled: " + n.equals("a"), "kinds:", "  - trade", "settings:", "  root: " + NetNodes.yaml(root.resolve("lake")),
                    "  id-field: TRADE_ID", "  rescan-seconds: \"3600\"");
        }
        // A's trades for a viewer are the ticking samples (bound to the demo explicitly: beside the lake connector nothing else would serve
        // them); the BI dataset reads the lake connector by name
        Path aBindings = root.resolve("a/bindings.yaml");
        Files.createDirectories(aBindings.getParent());
        Files.writeString(aBindings, "format: 1\nbindings:\n  trade:\n    demo: true\n");
        List<String> a = new ArrayList<>(common);
        a.addAll(List.of("--drishti.sources.plugins.demo.settings.ticking=true", "--drishti.analytics.query.store-dir=" + root.resolve("a/bi-store"),
                "--drishti.bindings.file=" + aBindings));
        List<String> b = new ArrayList<>(common);
        b.addAll(List.of("--drishti.sources.plugins.demo.enabled=false", "--drishti.analytics.query.store-dir=" + root.resolve("b/bi-store")));
        cluster.start("a", p[0], a.toArray(String[]::new));
        cluster.start("b", p[1], b.toArray(String[]::new));
        assertThat(NetNodes.await(15_000, () -> List.of("a", "b").stream().allMatch(n -> cluster.node(n).bean(DigestService.class).table().nodes().size() == 2)))
                .isTrue();
    }

    @AfterAll
    static void stop() {
        if (cluster != null) {
            cluster.close();
        }
    }

    @Test
    void aBiReportOnBOverAsModelAnswers() throws Exception {
        String body = "{\"page\":\"main\",\"visual\":\"total\",\"state\":{\"dates\":{\"from\":\"2026-10-08\",\"to\":\"2026-10-08\"}}}";
        var onA = cluster.call("POST", cluster.node("a").url() + "/api/v1/bi/reports/" + REPORT + "/query", body);
        assertThat(onA.statusCode()).as(onA.body()).isEqualTo(200);
        var onB = cluster.call("POST", cluster.node("b").url() + "/api/v1/bi/reports/" + REPORT + "/query", body);
        assertThat(onB.statusCode()).as(onB.body()).isEqualTo(200);
        JsonNode a = JSON.readTree(onA.body());
        JsonNode b = JSON.readTree(onB.body());
        assertThat(b.path("rows")).isEqualTo(a.path("rows"));
        assertThat(a.path("rows").toString()).contains("465000");          // 1000 + 2000 + ... + 30000
        var route = cluster.node("b").bean(NetRouting.class).report(REPORT, java.util.Set.of("trade"), com.ash.drishtiplatform.api.kernel.security.Principal.anonymous("x"));
        assertThat(route.route()).isEqualTo(NetRouting.Route.VIEW);
    }
}
