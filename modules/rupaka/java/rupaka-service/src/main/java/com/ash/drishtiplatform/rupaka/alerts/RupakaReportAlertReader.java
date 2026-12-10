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
package com.ash.drishtiplatform.rupaka.alerts;

import com.ash.drishtiplatform.framework.server.alerts.AlertLogic;
import com.ash.drishtiplatform.api.error.DrishtiException;
import com.ash.drishtiplatform.api.error.ErrorCode;
import com.ash.drishtiplatform.api.kernel.security.Principal;
import com.ash.drishtiplatform.framework.server.alerts.AlertLogic.Reading;
import com.ash.drishtiplatform.framework.server.alerts.AlertSpec;
import com.ash.drishtiplatform.framework.server.alerts.BiValueReader;
import com.ash.drishtiplatform.framework.server.alerts.ReportAlertReader;
import com.ash.drishtiplatform.framework.server.alerts.TileAlert;
import com.ash.drishtiplatform.framework.server.analytics.host.query.DatasetService;
import com.ash.drishtiplatform.rupaka.board.BiBoardService;
import com.ash.drishtiplatform.rupaka.board.Board;
import com.ash.drishtiplatform.rupaka.report.BiReportService;
import com.ash.drishtiplatform.rupaka.report.Report;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Supplier;

/**
 * The report-bound sources of an alert (the port {@link ReportAlertReader}): the number of a visual, the level of a board tile and a dataset's Python
 * measure, each read as the person through the same services as the screen. The rules are the ones the alert service applied itself before the product
 * left the kernel; none is changed.
 */
public final class RupakaReportAlertReader implements ReportAlertReader {

    private static final ObjectMapper JSON = new ObjectMapper();
    private static final Duration WATCH_TTL = Duration.ofMinutes(5);

    private record Cached(Supplier<Map<String, Object>> watch, Instant at) {}

    private final BiReportService reports;
    private final BiBoardService boards;
    private final PythonAlertReader python;
    private final DatasetService datasets;
    private final Map<String, Cached> watches = new ConcurrentHashMap<>();

    public RupakaReportAlertReader(BiReportService reports, BiBoardService boards, PythonAlertReader python, DatasetService datasets) {
        this.reports = reports;
        this.boards = boards;
        this.python = python;
        this.datasets = datasets;
    }

    @Override
    public Reading visual(AlertSpec.Source s, Principal who, LocalDate date) {
        String page = s.page().isBlank() ? pageOf(who, s.report(), s.visual()) : s.page();
        if (python != null && "python".equals(typeOf(who, s.report(), page, s.visual()))) {
            return python.ofVisual(who, s.report(), page, s.visual(), stateOf(s.state(), date), s.reduce(), date);
        }
        Map<String, Object> answer = reports.query(who, s.report(), null, page, s.visual(), stateOf(s.state(), date), false);
        return BiValueReader.reduce(answer, s.measure(), s.reduce());
    }

    @Override
    public Reading tile(AlertSpec.Source s, Principal who, LocalDate date) {
        Board.Tile t = new Board.Tile("t", s.report(), s.page(), s.visual(), "", new Report.Grid(0, 0, 1, 1), s.tile());
        Optional<BiBoardService.TileTarget> target = boards.target(who, t);
        if (target.isEmpty()) {
            return Reading.error("the tile's report or visual is not available to you");
        }
        Map<String, Object> answer = reports.query(who, target.get().report(), null, target.get().page(), s.visual(), stateOf(null, date), false);
        return BiValueReader.level(answer, s.tile());
    }

    @Override
    public Reading pythonMeasure(AlertSpec.Source s, Principal who, LocalDate date) {
        if (python == null) {
            return null;
        }
        com.ash.drishtiplatform.framework.server.bi.dataset.Dataset.Measure pm = python.pythonMeasure(who, s.dataset(), s.measure());
        return pm == null ? null : python.ofDataset(who, s.dataset(), pm, s.filters(), date);
    }

    @Override
    public void checkVisual(AlertSpec.Source s, Principal who) {
        Report r = reports.open(who, s.report()).report();
        boolean found = false;
        for (Report.Page p : r.pages()) {
            found |= (s.page().isBlank() || p.id().equals(s.page())) && p.visual(s.visual()) != null;
        }
        if (!found) {
            throw new DrishtiException(ErrorCode.REPORT_STATE, "the report has no visual '" + s.visual() + "'" + (s.page().isBlank() ? "" : " on page '" + s.page() + "'"));
        }
    }

    @Override
    public long generation(AlertSpec spec, Principal who, boolean tile) {
        AlertSpec.Source s = spec.source();
        if (tile) {
            Optional<BiBoardService.TileTarget> t = boards.target(who, new Board.Tile("t", s.report(), s.page(), s.visual(), "", new Report.Grid(0, 0, 1, 1), s.tile()));
            return t.isEmpty() ? -1 : generationOf(spec.key() + "|" + who.user(), () -> reports.liveWatch(who, t.get().report()));
        }
        return generationOf(spec.key() + "|" + who.user(), () -> reports.liveWatch(who, s.report()));
    }

    private long generationOf(String key, Supplier<Supplier<Map<String, Object>>> open) {
        Cached c = watches.get(key);
        if (c == null || Duration.between(c.at(), Instant.now()).compareTo(WATCH_TTL) > 0) {
            Supplier<Map<String, Object>> w = open.get();
            if (w == null) {
                watches.remove(key);
                return -1;
            }
            c = new Cached(w, Instant.now());
            watches.put(key, c);
        }
        try {
            Map<String, Object> tick = c.watch().get();
            if ("none".equals(tick.get("state"))) {
                return -1;
            }
            return tick.get("generation") instanceof Number n ? n.longValue() : -1;
        } catch (RuntimeException e) {
            watches.remove(key);
            return -1;
        }
    }

    private String typeOf(Principal who, String report, String page, String visual) {
        Report.Page p = reports.open(who, report).report().page(page);
        Report.Visual v = p == null ? null : p.visual(visual);
        return v == null ? "" : v.type();
    }

    private String pageOf(Principal who, String report, String visual) {
        Report r = reports.open(who, report).report();
        for (Report.Page p : r.pages()) {
            if (p.visual(visual) != null) {
                return p.id();
            }
        }
        throw new DrishtiException(ErrorCode.REPORT_STATE, "the report has no visual '" + visual + "'");
    }

    private static JsonNode stateOf(JsonNode state, LocalDate date) {
        ObjectNode st = state != null && state.isObject() ? ((ObjectNode) state).deepCopy() : JSON.createObjectNode();
        if (date != null) {
            st.set("dates", JSON.createObjectNode().put("from", date.toString()).put("to", date.toString()));
        }
        return st;
    }
}
