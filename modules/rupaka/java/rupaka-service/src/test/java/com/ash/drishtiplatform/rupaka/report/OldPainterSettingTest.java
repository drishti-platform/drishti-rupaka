// Copyright (c) 2026 Ashutosh Sinha. Proprietary. All rights reserved.
package com.ash.drishtiplatform.rupaka.report;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/**
 * The setting {@code drishti.bi.report.painter} (default {@code old}: a report page is drawn as in 0.9.0): with {@code old} every visual of a report is named
 * {@code old:<TYPE>}, the answerless ones (text, image, button, entity view, decomposition) on the report itself; with {@code sutra} the panel kinds are named {@code sutra}.
 * Exit condition (i11): see docs/admin/CONFIGURATION.md, the key's row.
 */
@Tag("kernel")
class OldPainterSettingTest {

    private static final String REPORT = """
            report: painters
            title: Painters
            model: trades-basic
            pages:
              - id: p
                title: P
                visuals:
                  - { id: t, type: text, text: Hello, at: { x: 0, y: 0, w: 3, h: 1 } }
                  - { id: e, type: entity-view, wells: { key: [trade.TRADE_ID] }, at: { x: 3, y: 0, w: 3, h: 1 } }
                  - { id: d, type: decomposition, at: { x: 6, y: 0, w: 3, h: 1 } }
                  - { id: i, type: image, src: /x.png, alt: x, at: { x: 0, y: 1, w: 2, h: 2 } }
                  - { id: b, type: button, text: Go, action: { navigate: p }, at: { x: 2, y: 1, w: 2, h: 1 } }
            """;

    @SuppressWarnings("unchecked")
    private static Map<String, Map<String, Object>> byId(Map<String, Object> m) {
        Map<String, Map<String, Object>> out = new java.util.LinkedHashMap<>();
        for (Object v : (List<Object>) ((Map<String, Object>) ((List<Object>) m.get("pages")).get(0)).get("visuals")) {
            out.put(String.valueOf(((Map<String, Object>) v).get("id")), (Map<String, Object>) v);
        }
        return out;
    }

    @Test
    void theDefaultIsTheOldPainterAndNamesEveryAnswerlessVisualOnTheReport() {
        assertThat(BiReportProperties.defaults().painter()).isEqualTo("old");
        assertThat(BiReportProperties.defaults().sutraPainter()).isFalse();
        Report r = ReportParser.parse(REPORT).report();
        assertThat(r).isNotNull();
        Map<String, Map<String, Object>> v = byId(BiReportService.withStaticViews(r, false));
        assertThat(v.get("t")).containsEntry("paintedBy", "old:TEXT").doesNotContainKey("view");
        assertThat(v.get("e")).containsEntry("paintedBy", "old:ENTITY_VIEW");
        assertThat(v.get("d")).containsEntry("paintedBy", "old:DECOMPOSITION");
        assertThat(v.get("i")).containsEntry("paintedBy", "old:IMAGE");
        assertThat(v.get("b")).containsEntry("paintedBy", "old:BUTTON");
    }

    @Test
    void withTheSutraPainterATextAndAHostVisualAreTheirViews() {
        Report r = ReportParser.parse(REPORT).report();
        Map<String, Map<String, Object>> v = byId(BiReportService.withStaticViews(r, true));
        assertThat(v.get("t")).containsEntry("paintedBy", "sutra").containsKey("view");
        assertThat(v.get("e")).containsEntry("paintedBy", "sutra").containsKey("view");          // a host visual (painter-keys): its host panel travels with the report
    }

    @Test
    void anAnswerIsNamedOldByTypeWhateverTheTypeAndTheSettingIsOldOrSutra() {
        Report r = ReportParser.parse(REPORT).report();
        Report.Visual card = r.pages().get(0).visuals().get(0);
        assertThat(SutraViews.paintedBy(card, null, false)).isEqualTo("old:TEXT");
        assertThat(OldPainter.wordOf("perspective-pivot")).isEqualTo("old:PERSPECTIVE_PIVOT");
    }

    @Test
    void theSettingIsOldOrSutraAndNothingElse() {
        assertThat(new BiReportProperties(null, null, null, null, null, null, null, null, null, null, null, null, " Sutra ").sutraPainter()).isTrue();
        assertThatThrownBy(() -> new BiReportProperties(null, null, null, null, null, null, null, null, null, null, null, null, "both")).isInstanceOf(IllegalArgumentException.class);
    }
}
