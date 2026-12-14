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

import com.ash.drishtiplatform.api.error.DrishtiException;
import com.ash.drishtiplatform.api.error.ErrorCode;
import com.ash.drishtiplatform.api.kernel.security.Principal;
import com.ash.drishtiplatform.framework.identity.items.ItemStore;
import com.ash.drishtiplatform.framework.server.items.ItemHooks;
import com.ash.drishtiplatform.rupaka.board.BoardConverter;
import com.ash.drishtiplatform.rupaka.board.BoardParser;
import com.ash.drishtiplatform.rupaka.board.ReportBoards;
import com.ash.drishtiplatform.rupaka.gov.ImpactAnalyzer;
import com.ash.drishtiplatform.rupaka.report.ReportParser;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Predicate;

/**
 * What the BI item store asks of the product ({@link ItemHooks}): a report or board is parsed before it is published, a board is a report with board
 * pages, and publishing a dataset is weighed against the reports that read it (breaking changes, certified reports, renames). The rules are the ones the
 * item store applied itself before the product left the kernel; none is changed.
 */
public final class RupakaItemHooks implements ItemHooks {

    private final ImpactAnalyzer impact;
    private final BiRenames renames;

    public RupakaItemHooks(ImpactAnalyzer impact, BiRenames renames) {
        this.impact = impact;
        this.renames = renames;
    }

    @Override
    public void checkOnPublish(ItemStore.Item i) {
        if ("report".equals(i.kind()) && !i.body().isBlank() && !com.ash.drishtiplatform.rupaka.report.SutraAsk.isSutra(i.body())) {       // a Sutra the canvas saved is checked by the compiler (BiReportService.errors, the draw check)
            ReportParser.Result r = ReportParser.parse(i.body());
            if (!r.ok()) {
                throw new DrishtiException(ErrorCode.REPORT_INVALID, "'" + i.title() + "' cannot be published: " + r.firstError() + " (check it in the designer)");
            }
        }
        if ("board".equals(i.kind()) && !i.body().isBlank()) {
            BoardParser.Result r = BoardParser.parse(i.body());
            if (!r.ok()) {
                throw new DrishtiException(ErrorCode.BOARD_INVALID, "'" + i.title() + "' cannot be published: " + r.firstError());
            }
        }
    }

    @Override
    public String boardFileToReport(String text, String file) {
        return BoardConverter.toReport(text, file);
    }

    @Override
    public List<BodyProblem> problems(String kind, String text) {
        return switch (kind) {
            case "report" -> ReportParser.parse(text).problems().stream().map(p -> new BodyProblem(p.path(), p.message(), p.error())).toList();
            case "board" -> BoardParser.parse(text).problems().stream().map(p -> new BodyProblem(p.path(), p.message(), p.error())).toList();
            default -> List.of();
        };
    }

    @Override
    public boolean isBoard(String kind, String body) {
        return ReportBoards.isBoard(kind, body);
    }

    @Override
    public String boardOnCreate(String content, String title) {
        return BoardConverter.onCreate(content, title);
    }

    @Override
    public void requirePublishedReports(ItemStore.Item board, String verb) {
        impact.requirePublishedReports(board, verb);
    }

    @Override
    public PublishImpact publishImpact(ItemStore.Item dataset, boolean applyRenames) {
        if (!BiGovernance.isTable(dataset.kind())) {
            return null;
        }
        ImpactAnalyzer.Result damage = impact.impact(dataset, impact.publishedBody(dataset), dataset.body());
        ImpactAnalyzer.Result renaming = null;
        if (applyRenames && !damage.change().renames().isEmpty()) {                       // the renames are applied to the reports after the checks pass
            renaming = damage;
            damage = withoutRenamed(damage);
        }
        return new Impact(damage, renaming);
    }

    /** The damage left once the reports that only lose renamed names are counted as repaired. */
    private ImpactAnalyzer.Result withoutRenamed(ImpactAnalyzer.Result res) {
        List<ItemStore.Item> fixed = renames.renamable(res);
        List<ImpactAnalyzer.Hit> published = res.published().stream().filter(h -> fixed.stream().noneMatch(f -> f.id().equals(h.report().id()))).toList();
        List<ImpactAnalyzer.Hit> drafts = res.drafts().stream().filter(h -> fixed.stream().noneMatch(f -> f.id().equals(h.report().id()))).toList();
        return new ImpactAnalyzer.Result(res.change(), published, drafts, res.altered());
    }

    private final class Impact implements PublishImpact {
        private final ImpactAnalyzer.Result damage;
        private final ImpactAnalyzer.Result renaming;

        Impact(ImpactAnalyzer.Result damage, ImpactAnalyzer.Result renaming) {
            this.damage = damage;
            this.renaming = renaming;
        }

        @Override
        public boolean breaking() {
            return damage.change().breaking();
        }

        @Override
        public boolean breaksPublished() {
            return damage.breaksPublished();
        }

        @Override
        public int publishedCount() {
            return damage.published().size();
        }

        @Override
        public List<ItemStore.Item> publishedReports() {
            return damage.published().stream().map(ImpactAnalyzer.Hit::report).toList();
        }

        /** The refusal text of a publish that would break published reports: the reports the caller may see by name, the rest counted. */
        @Override
        public String refusal(String datasetTitle, Predicate<ItemStore.Item> canRead) {
            List<String> seen = new ArrayList<>();
            int hidden = 0;
            for (ImpactAnalyzer.Hit h : damage.published()) {
                if (canRead.test(h.report())) {
                    seen.add("'" + h.report().title() + "' (" + String.join("; ", h.uses().subList(0, Math.min(3, h.uses().size()))) + (h.uses().size() > 3 ? "; and " + (h.uses().size() - 3) + " more" : "") + ")");
                } else {
                    hidden++;
                }
            }
            return "publishing '" + datasetTitle + "' would break " + damage.published().size() + " published report" + (damage.published().size() == 1 ? "" : "s") + " by removing or renaming "
                    + String.join(", ", damage.change().removed()) + ": " + String.join(", ", seen) + (hidden > 0 ? (seen.isEmpty() ? "" : "; and ") + hidden + " you cannot see" : "") + ".";
        }

        @Override
        public List<String> warnings() {
            List<String> out = new ArrayList<>();
            out.add("This version removes or renames " + String.join(", ", damage.change().removed()) + ".");
            damage.published().forEach(h -> out.add("Published report '" + h.report().title() + "' uses " + String.join("; ", h.uses()) + " and is broken."));
            return out;
        }

        @Override
        public List<String> applyRenames(Principal p, int version, String datasetTitle) {
            return renaming == null ? List.of() : renames.apply(p, impact, renaming, version, datasetTitle);
        }
    }
}
