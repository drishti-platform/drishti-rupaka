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

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.ash.drishtiplatform.framework.server.analytics.items.Tables;
import com.ash.drishtiplatform.framework.server.model.dataset.Dataset;
import com.ash.drishtiplatform.rachana.analytic.Lowering;
import com.ash.drishtiplatform.rachana.model.Panel;
import com.ash.drishtiplatform.rachana.model.Sutra;
import com.ash.drishtiplatform.rupaka.report.BiReportProperties;
import com.ash.drishtiplatform.rupaka.report.LoweredHost.Selection;
import com.ash.drishtiplatform.rupaka.report.LoweredHost.Slots;
import com.ash.drishtiplatform.rupaka.report.LoweredHost;
import java.io.IOException;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/** The production host function for a lowered Sutra query: order by word, page-scoped controls, selection slots, top with a measure filter, default limit by kind. */
@Tag("kernel")
class LoweredHostTest {

    private static final BiReportProperties PROPS = BiReportProperties.defaults();

    private static String sutra(String level, String controls, String panels) {
        return "rachana: " + level + "\nsutra: host\nversion: 1\nmodel: trades\ninteract: filter\n" + controls + "pages:\n" + panels;
    }

    private static final String TWO_PAGES = "  - id: one\n    panels:\n"
            + "      - { id: bar, kind: chart, type: bar, wells: { axis: [trade.DESK], values: [MTM] } }\n"
            + "      - { id: tab, kind: table, wells: { columns: [trade.DESK, Trades, MTM] } }\n"
            + "      - { id: line, kind: chart, type: line, wells: { axis: [trade.TRADE_DATE], values: [MTM] } }\n"
            + "      - { id: box, kind: chart, type: box, wells: { axis: [trade.DESK], values: [MTM] } }\n"
            + "  - id: two\n    panels:\n"
            + "      - { id: other, kind: chart, type: bar, wells: { axis: [trade.CURRENCY], values: [Notional] } }\n";

    private static Dataset ds() throws IOException {
        return Tables.sample("trades-basic").dataset();
    }

    private static Map<String, Object> lowered(Sutra s, String panel) {
        return Lowering.queries(s).stream().filter(q -> panel.equals(q.get("panel"))).findFirst().orElseThrow();
    }

    private static Panel panel(Sutra s, String id) {
        return Lowering.flatten(s.panels()).stream().filter(p -> p.id().equals(id)).findFirst().orElseThrow();
    }

    private static Map<String, Object> ask(Sutra s, String id, Slots slots) throws IOException {
        return LoweredHost.query(lowered(s, id), ds(), panel(s, id), slots, PROPS);
    }

    @SuppressWarnings("unchecked")
    private static List<String> sort(Map<String, Object> mq) {
        return ((List<Map<String, Object>>) mq.get("sort")).stream().map(m -> m.get("by") + (Boolean.TRUE.equals(m.get("desc")) ? " desc" : " asc")).toList();
    }

    @Test
    void orderRankAsksTheFirstMeasureDescendingAndOrderNoneAsksNone() throws IOException {
        Sutra s = SutraProbe.parse(sutra("1.7", "", TWO_PAGES));
        assertThat(lowered(s, "bar")).containsEntry("order", "rank");
        assertThat(sort(ask(s, "bar", Slots.NONE))).containsExactly("MTM desc");
        assertThat(lowered(s, "tab")).containsEntry("order", "none");
        assertThat(sort(ask(s, "tab", Slots.NONE))).isEmpty();
        assertThat(sort(ask(s, "box", Slots.NONE))).isEmpty();
        assertThat(sort(ask(s, "line", Slots.NONE))).as("a date axis is in date order whatever the word").containsExactly("trade.TRADE_DATE asc");
    }

    @Test
    void aDrillKeepsTheVisualsOrderAndTheModelLayerMovesItToTheLevelItCameTo() throws IOException {
        Dataset ladder = Tables.sample("trading-cashflows").dataset();
        List<String> levels = ladder.hierarchies().get("Pay date");
        String year = levels.get(0);
        Sutra s = SutraProbe.parse(sutra("1.7", "", "  - id: one\n    panels:\n      - { id: bar, kind: chart, type: bar, hierarchy: Pay date, wells: { axis: [" + year + "], values: [Cashflow amount] } }\n")
                .replace("model: trades", "model: trading-cashflows"));
        assertThat(sort(LoweredHost.query(lowered(s, "bar"), ladder, panel(s, "bar"), Slots.NONE, PROPS))).containsExactly(year + " asc");
        for (int steps = 1; steps < levels.size(); steps++) {
            List<String> path = java.util.Collections.nCopies(steps, "1");
            Slots down = new Slots(Map.of(), Map.of(), path, Map.of(), Map.of());
            Map<String, Object> mq = LoweredHost.query(lowered(s, "bar"), ladder, panel(s, "bar"), down, PROPS);
            assertThat(sort(mq)).as("after " + steps + " steps: the model layer turns the order with the drill (MqValidator)").containsExactly(year + " asc");
            assertThat(((Map<?, ?>) mq.get("drill")).get("path")).isEqualTo(path);
            assertThat(((Map<?, ?>) mq.get("select")).get("fields")).as("the model layer puts the level in place itself").isEqualTo(List.of(year));
        }
    }

    @Test
    void aSutraBelow17KeepsTheFirstMeasureDescendingRule() throws IOException {
        Sutra s = SutraProbe.parse(sutra("1.6", "", TWO_PAGES).replace("interact: filter\n", ""));
        assertThat(lowered(s, "tab")).doesNotContainKey("order");
        assertThat(sort(ask(s, "tab", Slots.NONE))).containsExactly("Trades desc");
    }

    @Test
    void aTablesColumnsAreSplitByTheModelsKindAndTheDefaultLimitIsTheKinds() throws IOException {
        Sutra s = SutraProbe.parse(sutra("1.7", "", TWO_PAGES));
        Map<String, Object> mq = ask(s, "tab", Slots.NONE);
        assertThat(((Map<?, ?>) mq.get("select")).get("fields")).isEqualTo(List.of("trade.DESK"));
        assertThat(((Map<?, ?>) mq.get("select")).get("measures")).isEqualTo(List.of("Trades", "MTM"));
        assertThat(mq.get("limit")).isEqualTo(PROPS.tableRows());
        assertThat(ask(s, "bar", Slots.NONE).get("limit")).isEqualTo(PROPS.chartRows());
        assertThat(ask(s, "box", Slots.NONE).get("limit")).isEqualTo(PROPS.distributionRows());
    }

    @Test
    void aRelativeDateControlWhoseChoiceTheServerHasWorkedOutIntoDatesIsABetweenFilterNeverARelativeOneWithNoWindow() throws IOException {
        String controls = "controls:\n  - { id: when, kind: relative-date, label: When, field: trade.TRADE_DATE, default: last-30-days }\n";
        Sutra s = SutraProbe.parse(sutra("1.7", controls, TWO_PAGES));
        Slots chosen = new Slots(Map.of("when", List.of("2026-06-08", "2026-07-07")), Map.of(), List.of(), Map.of(), Map.of());
        assertThat(ask(s, "bar", chosen).get("where")).isEqualTo(List.of(Map.of("field", "trade.TRADE_DATE", "op", "ge", "values", List.of("2026-06-08")),
                Map.of("field", "trade.TRADE_DATE", "op", "lt", "values", List.of("2026-07-08"))));              // the whole days of the window
    }

    @Test
    void aRangeControlWithOneEndOpenFiltersFromUpOrUpTo() throws IOException {
        String controls = "controls:\n  - { id: size, kind: number-range, label: Size, field: trade.NOTIONAL }\n";
        Sutra s = SutraProbe.parse(sutra("1.7", controls, TWO_PAGES));
        java.util.ArrayList<Object> from = new java.util.ArrayList<>(java.util.Arrays.asList("3000000", null));
        java.util.ArrayList<Object> to = new java.util.ArrayList<>(java.util.Arrays.asList(null, "5000000"));
        assertThat(ask(s, "bar", new Slots(Map.of("size", from), Map.of(), List.of(), Map.of(), Map.of())).get("where")).isEqualTo(List.of(Map.of("field", "trade.NOTIONAL", "op", "ge", "values", List.of("3000000"))));
        assertThat(ask(s, "bar", new Slots(Map.of("size", to), Map.of(), List.of(), Map.of(), Map.of())).get("where")).isEqualTo(List.of(Map.of("field", "trade.NOTIONAL", "op", "le", "values", List.of("5000000"))));
    }

    @Test
    void aControlOfOnePageIsASlotOfThatPageOnlyAndAValueForAnotherPagesControlIsNotApplied() throws IOException {
        String controls = "controls:\n  - { id: desk, kind: dropdown, label: Desk, field: trade.DESK, page: one }\n  - { id: ccy, kind: dropdown, label: Ccy, field: trade.CURRENCY, page: two }\n";
        Sutra s = SutraProbe.parse(sutra("1.7", controls, TWO_PAGES));
        Slots chosen = new Slots(Map.of("desk", List.of("RATES"), "ccy", List.of("USD")), Map.of(), List.of(), Map.of(), Map.of());
        assertThat(ask(s, "bar", chosen).get("where")).isEqualTo(List.of(Map.of("field", "trade.DESK", "op", "in", "values", List.of("RATES"))));
        assertThat(ask(s, "other", chosen).get("where")).isEqualTo(List.of(Map.of("field", "trade.CURRENCY", "op", "in", "values", List.of("USD"))));
        assertThat(ask(s, "bar", Slots.NONE).get("where")).isEqualTo(List.of());
    }

    @Test
    void aSelectionSlotInFilterModeIsAFilterAndAnUnfilledOneIsNone() throws IOException {
        Sutra s = SutraProbe.parse(sutra("1.7", "", TWO_PAGES));
        Slots mark = new Slots(Map.of(), Map.of("bar", new Selection("trade.DESK", List.of("FX", "RATES"))), List.of(), Map.of(), Map.of());
        assertThat(ask(s, "tab", mark).get("where")).isEqualTo(List.of(Map.of("field", "trade.DESK", "op", "in", "values", List.of("FX", "RATES"))));
        assertThat(ask(s, "tab", Slots.NONE).get("where")).isEqualTo(List.of());
        assertThat(ask(s, "other", mark).get("where")).as("a mark of another page's panel is no slot of this one").isEqualTo(List.of());
    }

    @Test
    @SuppressWarnings("unchecked")
    void aFilterOnAMeasureIsTheHavingAndATopFilterStaysInTheWhere() throws IOException {
        String page = "  - id: one\n    filters: [{ field: MTM, op: gt, values: [0] }, { field: trade.DESK, op: top, n: 3, by: MTM, dir: desc }]\n    panels:\n"
                + "      - { id: bar, kind: chart, type: bar, wells: { axis: [trade.DESK], values: [MTM] } }\n";
        Sutra s = SutraProbe.parse(sutra("1.7", "", page));
        Map<String, Object> mq = ask(s, "bar", Slots.NONE);
        assertThat((List<Map<String, Object>>) mq.get("having")).singleElement().satisfies(h -> assertThat(h).containsEntry("measure", "MTM").containsEntry("op", "gt"));
        assertThat((List<Map<String, Object>>) mq.get("where")).singleElement().satisfies(w -> assertThat(w).containsEntry("op", "top").containsEntry("field", "trade.DESK"));
        assertThat(lowered(s, "bar").get("steps")).isInstanceOf(List.class);
    }

    private static final Map<String, com.ash.drishtiplatform.framework.server.model.layer.ModelDef.Parameter> MODEL_PARAMS = Map.of(
            "breakdown", new com.ash.drishtiplatform.framework.server.model.layer.ModelDef.Parameter("breakdown", "field", "trade.PORTFOLIO", null, null, null, List.of(),
                    List.of("trade.DESK", "trade.PORTFOLIO"), "Break down by", null),
            "metric", new com.ash.drishtiplatform.framework.server.model.layer.ModelDef.Parameter("metric", "field", null, null, null, null, List.of(), List.of("MTM", "Notional"), "Show", null));

    @Test
    void aFieldParameterIsWorkedOutByTheOldPathsResolverAndFillsTheWellsOfItsControl() throws IOException {
        String controls = "controls:\n  - { id: by, kind: dropdown, label: By, scope: report, field-parameter: breakdown, options: [] }\n"
                + "  - { id: shown, kind: dropdown, label: Show, scope: report, field-parameter: metric, options: [] }\n";
        Sutra s = SutraProbe.parse(sutra("1.7", controls, "  - id: one\n    panels:\n      - { id: bar, kind: chart, type: bar, wells: { axis: [{ param: by }], values: [{ param: shown }] } }\n"));
        Map<String, String> byControl = LoweredHost.parameterControls(s);
        assertThat(byControl).isEqualTo(Map.of("by", "breakdown", "shown", "metric"));
        Map<String, String> defaults = LoweredHost.params(byControl, MODEL_PARAMS, Map.of());
        assertThat(defaults).as("the parameter's default, else its first choice (FieldParams.choice)").isEqualTo(Map.of("by", "trade.PORTFOLIO", "shown", "MTM"));
        assertThat(defaults.get("by")).isEqualTo(com.ash.drishtiplatform.rupaka.report.FieldParams.choice("param.breakdown", MODEL_PARAMS, Map.of()));
        Map<String, String> chosen = LoweredHost.params(byControl, MODEL_PARAMS, Map.of("breakdown", "trade.DESK", "metric", "Notional"));
        Map<String, Object> mq = ask(s, "bar", new Slots(Map.of(), Map.of(), List.of(), Map.of(), chosen));
        assertThat(((Map<?, ?>) mq.get("select")).get("fields")).isEqualTo(List.of("trade.DESK"));
        assertThat(((Map<?, ?>) mq.get("select")).get("measures")).isEqualTo(List.of("Notional"));
        assertThatThrownBy(() -> LoweredHost.params(byControl, MODEL_PARAMS, Map.of("breakdown", "trade.NOPE"))).hasMessageContaining("trade.NOPE");
        assertThatThrownBy(() -> LoweredHost.params(Map.of("by", "missing"), MODEL_PARAMS, Map.of())).hasMessageContaining("param.missing");
    }

    @Test
    @SuppressWarnings("unchecked")
    void theConditionsARunCarriesAreFiltersOfTheQueryAndAMeasureOneIsTheHaving() throws IOException {
        Sutra s = SutraProbe.parse(sutra("1.7", "", TWO_PAGES));
        Slots carried = Slots.NONE.carrying(List.of(new com.ash.drishtiplatform.rupaka.report.ReportState.Carry("trade.CURRENCY", "in", List.of("USD", "EUR")),
                new com.ash.drishtiplatform.rupaka.report.ReportState.Carry("MTM", "gt", List.of(0))));
        Map<String, Object> mq = ask(s, "bar", carried);
        assertThat(mq.get("where")).isEqualTo(List.of(Map.of("field", "trade.CURRENCY", "op", "in", "values", List.of("USD", "EUR"))));
        assertThat(((List<?>) mq.get("having"))).singleElement().satisfies(h -> assertThat((Map<Object, Object>) h).containsEntry("measure", "MTM").containsEntry("op", "gt"));
    }

    @Test
    void anUnfilledFieldParameterIsRefusedInWords() throws IOException {
        Map<String, Object> q = Map.of("mq", Map.of("select", Map.of("fields", List.of("@param.p"), "measures", List.of("MTM")), "where", List.of(), "having", List.of(), "sort", List.of()),
                "slots", List.of(Map.of("slot", "@param.p", "kind", "field-parameter", "control", "p")), "steps", List.of(), "classify", List.of());
        Sutra s = SutraProbe.parse(sutra("1.7", "", TWO_PAGES));
        assertThatThrownBy(() -> LoweredHost.query(q, ds(), panel(s, "bar"), Slots.NONE, PROPS)).hasMessageContaining("field parameter p is not filled");
        Map<String, Object> mq = LoweredHost.query(q, ds(), panel(s, "bar"), new Slots(Map.of(), Map.of(), List.of(), Map.of(), Map.of("p", "trade.DESK")), PROPS);
        assertThat(((Map<?, ?>) mq.get("select")).get("fields")).isEqualTo(List.of("trade.DESK"));
    }

    // ---- the time rules: worked out by AsOfRule.day, the resolver of the report path -------------------------------------------------------

    private static final String ONE_PAGE = "  - id: one\n    panels:\n      - { id: bar, kind: chart, type: bar, wells: { axis: [trade.DESK], values: [MTM] } }\n";

    /** The window the host asks for a Sutra that writes {@code time} (top-level lines) at the clock of {@link FoldTime}, the reader asking {@code from}..{@code to}. */
    @SuppressWarnings("unchecked")
    private static String window(String time, LoweredHost.Time clock) throws IOException {
        Sutra s = SutraProbe.parse(sutra("1.7", time, ONE_PAGE));
        Map<String, Object> t = (Map<String, Object>) LoweredHost.query(lowered(s, "bar"), ds(), panel(s, "bar"), Slots.NONE, PROPS, clock).get("time");
        if (t == null) {
            return "latest";
        }
        Map<String, Object> w = (Map<String, Object>) t.get("window");
        return w.get("from") + ".." + w.get("to");
    }

    private static String window(String time) throws IOException {
        return window(time, FoldTime.HOST);
    }

    @Test
    void noRuleAndNoDatesIsTheLatestDateOfEachTable() throws IOException {
        assertThat(window("")).isEqualTo("latest");
        assertThat(window("as-of: per-table\n")).isEqualTo("latest");
        assertThat(window("as-of: per-table\n", LoweredHost.Time.NONE)).as("no rule to work out: no clock needed").isEqualTo("latest");
    }

    @Test
    void aWindowOfDatesIsAskedAsItIsWithOrWithoutARule() throws IOException {
        String dates = "dates: { from: 2026-10-01, to: 2026-10-07 }\n";
        assertThat(window(dates)).isEqualTo("2026-10-01..2026-10-07");
        assertThat(window(dates, LoweredHost.Time.NONE)).isEqualTo("2026-10-01..2026-10-07");
        assertThat(window("as-of: aligned\n" + dates)).as("a window is read as it is, whatever the rule").isEqualTo("2026-10-01..2026-10-07");
        assertThat(window("as-of: previous-month\n" + dates)).isEqualTo("2026-10-01..2026-10-07");
        assertThat(window("as-of: 2026-09-30\n" + dates)).as("a literal as-of holds the query's time; the window still wins").isEqualTo("2026-10-01..2026-10-07");
    }

    @Test
    void aDateAsOfIsAlwaysThatDateAndAnAsOfRuleWorksOutFromTheAskedDate() throws IOException {
        assertThat(window("as-of: 2026-09-30\n")).isEqualTo("2026-09-30..2026-09-30");
        assertThat(window("as-of: 2026-09-30\ndates: { from: 2026-10-07, to: 2026-10-07 }\n")).as("one day asked: the date still").isEqualTo("2026-09-30..2026-09-30");
        assertThat(window("as-of: previous-month\n")).as("the clock's business date: Friday 2026-10-09").isEqualTo("2026-09-30..2026-09-30");
        assertThat(window("as-of: previous-month\ndates: { from: 2026-11-15, to: 2026-11-15 }\n")).as("the Sutra's own date").isEqualTo("2026-10-31..2026-10-31");
        assertThat(window("as-of: previous-month\n", FoldTime.HOST.asking("2026-12-02", "2026-12-02"))).as("the reader's date wins").isEqualTo("2026-11-30..2026-11-30");
    }

    @Test
    void everyRelativeNameThePathKnowsIsWorkedOutAtTheAskedDate() throws IOException {
        // asked Sunday 2026-10-11 (the weekend calendar): the end of each window, as AsOfRuleTest and RelativeDatesTest know them
        LoweredHost.Time sunday = FoldTime.HOST.asking("2026-10-11", "2026-10-11");
        String[][] expected = {{"last-business-day", "2026-10-09"}, {"last-5-business-days", "2026-10-09"}, {"last-30-days", "2026-10-11"}, {"last-2-weeks", "2026-10-11"},
                {"last-3-months", "2026-10-11"}, {"this-week", "2026-10-11"}, {"this-month", "2026-10-11"}, {"this-quarter", "2026-10-11"}, {"this-year", "2026-10-11"},
                {"previous-week", "2026-10-04"}, {"previous-month", "2026-09-30"}, {"previous-quarter", "2026-09-30"}, {"previous-year", "2025-12-31"}};
        for (String[] e : expected) {
            assertThat(window("as-of: " + e[0] + "\n", sunday)).as(e[0]).isEqualTo(e[1] + ".." + e[1]);
        }
    }

    @Test
    void alignedAsksTheClocksAlignedDateAndNothingWhenTheSourcesCannotSay() throws IOException {
        assertThat(window("as-of: aligned\n")).isEqualTo("2026-10-08..2026-10-08");
        LoweredHost.Time cannot = new LoweredHost.Time(() -> FoldTime.CURRENT, FoldTime.CALENDAR, null, null, null);
        assertThat(window("as-of: aligned\n", cannot)).isEqualTo("latest");
    }

    @Test
    void theHostAndTheReportPathAskTheSameDayForEveryRule() throws IOException {
        for (String rule : new String[] {"per-table", "aligned", "2026-09-30", "last-business-day", "previous-month", "last-5-business-days", "this-quarter", "previous-year"}) {
            for (String asked : new String[] {null, "2026-10-11", "2026-10-21"}) {
                String dates = asked == null ? "" : "dates: { from: " + asked + ", to: " + asked + " }\n";
                String report = "report: r\nmodel: trading-risk\nas-of: " + rule + "\n" + (asked == null ? "" : "dates: { from: " + asked + ", to: " + asked + " }\n")
                        + "pages:\n  - id: p\n    visuals:\n      - { id: c, type: card, at: { x: 0, y: 0, w: 3, h: 2 }, wells: { values: [MTM] } }\n";
                com.ash.drishtiplatform.rupaka.report.ReportState old = FoldTime.old(com.ash.drishtiplatform.rupaka.report.ReportParser.parse(report).report(),
                        com.ash.drishtiplatform.rupaka.report.ReportState.NONE);
                String oldWindow = old.from() == null ? "latest" : old.from() + ".." + old.to();
                String newWindow = window("as-of: " + rule + "\n" + dates);
                if ("latest".equals(oldWindow) && asked != null) {
                    oldWindow = asked + ".." + asked;                                       // the asked day stays the window of the query when the rule leaves it
                }
                assertThat(newWindow).as(rule + " asked " + asked).isEqualTo(oldWindow);
            }
        }
    }

    @Test
    void aRuleThatCannotBeWorkedOutIsRefusedInWords() throws IOException {
        assertThatThrownBy(() -> window("as-of: previous-month\n", LoweredHost.Time.NONE)).hasMessageContaining("needs the host's business date and calendar");
        for (String bad : new String[] {"previous-decade", "all", "latest", "2026-13-40"}) {
            assertThatThrownBy(() -> window("as-of: " + bad + "\n")).as(bad).isInstanceOf(IllegalArgumentException.class).hasMessageContaining("'" + bad + "'");
        }
        assertThatThrownBy(() -> window("dates: { from: 2026-10-01, to: month-end }\n")).hasMessageContaining("not a date yyyy-mm-dd");
        assertThatThrownBy(() -> window("dates: { from: 2026-10-01 }\n")).hasMessageContaining("needs both ends");
    }
}
