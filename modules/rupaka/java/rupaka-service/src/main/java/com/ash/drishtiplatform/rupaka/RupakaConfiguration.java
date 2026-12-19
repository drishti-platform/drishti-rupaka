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

import com.ash.drishtiplatform.framework.identity.AuditLog;
import com.ash.drishtiplatform.framework.identity.UserService;
import com.ash.drishtiplatform.framework.identity.items.ItemStore;
import com.ash.drishtiplatform.framework.packs.PackRegistry;
import com.ash.drishtiplatform.framework.server.analytics.host.query.BiLiveProperties;
import com.ash.drishtiplatform.framework.server.analytics.host.query.ConnectorSource;
import com.ash.drishtiplatform.framework.server.analytics.host.query.DatasetService;
import com.ash.drishtiplatform.framework.server.items.ItemAccess;
import com.ash.drishtiplatform.framework.server.items.ItemFolder;
import com.ash.drishtiplatform.framework.server.items.ItemGovProperties;
import com.ash.drishtiplatform.framework.server.items.ItemProperties;
import com.ash.drishtiplatform.framework.server.items.ItemService;
import com.ash.drishtiplatform.framework.server.model.mq.ModelCatalog;
import com.ash.drishtiplatform.framework.server.security.PackAccess;
import com.ash.drishtiplatform.framework.server.security.RoleCatalog;
import com.ash.drishtiplatform.rupaka.ai.BiAiProperties;
import com.ash.drishtiplatform.rupaka.ai.BiAiService;
import com.ash.drishtiplatform.rupaka.board.BiBoardService;
import com.ash.drishtiplatform.rupaka.dist.AiNarrator;
import com.ash.drishtiplatform.rupaka.dist.BiExporter;
import com.ash.drishtiplatform.rupaka.dist.RupakaReportExports;
import com.ash.drishtiplatform.rupaka.dist.StatementController;
import com.ash.drishtiplatform.rupaka.dist.StatementService;
import com.ash.drishtiplatform.rupaka.gov.ImpactAnalyzer;
import com.ash.drishtiplatform.rupaka.mq.ReportModelsImpl;
import com.ash.drishtiplatform.rupaka.python.PythonFrames;
import com.ash.drishtiplatform.rupaka.python.PythonItems;
import com.ash.drishtiplatform.rupaka.python.PythonRuns;
import com.ash.drishtiplatform.rupaka.report.BiReportController;
import com.ash.drishtiplatform.rupaka.report.BiReportProperties;
import com.ash.drishtiplatform.rupaka.report.BiReportService;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * The beans of the rupaka module: reports, boards, Python visuals, themes, BI AI, governance and the pack part, and the product's side of the platform's
 * ports ({@code ProductPorts} in the framework: the item store's hooks, Python items, the Transform runner, the report run source, the report models).
 * The module host makes the objects of those types visible to the platform while the module is on; off, none of this exists.
 */
@Configuration
@EnableConfigurationProperties({BiReportProperties.class, BiAiProperties.class})
public class RupakaConfiguration {

    @Bean
    public ImpactAnalyzer biImpact(ItemStore store, ItemFolder folder, ItemService bi,
            com.ash.drishtiplatform.framework.server.analytics.host.transform.TransformService transforms) {
        ImpactAnalyzer impact = new ImpactAnalyzer(store, folder, bi);
        impact.learnedColumns(transforms::learned);                      // the columns a derived dataset's Transform last returned
        return impact;
    }

    @Bean
    public BiRenames biRenames(ItemStore store, AuditLog audit, ItemProperties props, ItemGovProperties gov) {
        return new BiRenames(store, audit, props, gov);
    }

    /** The product's side of the item store's port: report and board bodies, boards, and what a dataset publish does to the reports that read it. */
    @Bean
    public RupakaItemHooks rupakaItemHooks(ImpactAnalyzer impact, BiRenames renames) {
        return new RupakaItemHooks(impact, renames);
    }

    /** The report grammar as the model layer reads it (the port {@code ReportModels}). */
    @Bean
    public ReportModelsImpl rupakaReportModels() {
        return new ReportModelsImpl();
    }

    /** The BI items a pack carries, in the upload check of Admin -> Packs. */
    @Bean
    public com.ash.drishtiplatform.framework.server.deploy.PackPart biPackPart() {
        return new com.ash.drishtiplatform.framework.server.deploy.PackPart() {
            @Override
            public String key() {
                return "bi";
            }

            @Override
            public Object summary(java.nio.file.Path root, String pack) {
                return PackBi.summary(root, pack);
            }
        };
    }

    @Bean
    public PackBi packBi(BiBundles bundles, ItemStore store, ItemGovProperties gov, AuditLog audit) {
        return new PackBi(bundles, store, gov, audit);
    }

    @Bean
    public ImportLog importLog(ItemGovProperties gov, org.springframework.core.env.Environment env) {
        String dir = gov.importsDir().isBlank() ? java.nio.file.Path.of(env.getProperty("drishti.data.dir", com.ash.drishtiplatform.api.pluginkit.Roots.data()), "bi", "imports").toString() : gov.importsDir();
        return new ImportLog(java.nio.file.Path.of(dir), gov.importsKeep());
    }

    @Bean
    public BiBundles biBundles(ItemService bi, ItemStore store, ItemAccess access, ImpactAnalyzer impact, ItemGovProperties gov, ItemProperties props, AuditLog audit, UserService users,
            RoleCatalog roles, PackAccess packs, ImportLog importLog) {
        return new BiBundles(bi, store, access, impact, gov, props, audit, users, roles, packs, importLog);
    }

    @Bean
    public com.ash.drishtiplatform.rupaka.python.PythonRuns pythonRuns(com.ash.drishtiplatform.framework.compute.ComputeService compute, BiReportProperties report,
            com.ash.drishtiplatform.framework.server.analytics.host.transform.TransformProperties props, org.springframework.beans.factory.ObjectProvider<com.ash.drishtiplatform.framework.identity.AuditLog> audit) {
        return new com.ash.drishtiplatform.rupaka.python.PythonRuns(compute, report, props, audit.getIfAvailable());
    }

    @Bean
    public BiReportService biReportService(ItemService bi, DatasetService datasets, BiReportProperties props, com.ash.drishtiplatform.rupaka.python.PythonItems pythonItems,
            ModelCatalog catalog, com.ash.drishtiplatform.framework.server.analytics.host.mq.MqService mq,
            org.springframework.beans.factory.ObjectProvider<com.ash.drishtiplatform.api.kernel.services.Kernel> kernel) {
        BiReportService reports = new BiReportService(bi, datasets, props);
        reports.pythonItems(pythonItems);
        reports.staleSince(kind -> {                                    // the kernel API's (preview) freshness: since when the data of a kind has been behind
            com.ash.drishtiplatform.api.kernel.services.Kernel k = kernel.getIfAvailable();
            return k == null ? java.util.Optional.empty() : com.ash.drishtiplatform.api.kernel.preview.Freshness.of(k).staleSince(kind);
        });
        reports.serving(catalog, mq);                                   // a report on a model is served as its Sutra, asked by LoweredHost
        return reports;
    }

    @Bean
    public com.ash.drishtiplatform.rupaka.python.PythonItems pythonItems(ItemService bi, BiReportProperties props) {
        return new com.ash.drishtiplatform.rupaka.python.PythonItems(bi, props);
    }

    /** The answers of a Sutra's panels as the caller: the one path a standalone Rupaka host asks (LoweredHost behind {@code POST /api/v1/bi/sutra/ask}). */
    @Bean
    public com.ash.drishtiplatform.rupaka.report.SutraAsk sutraAsk(com.ash.drishtiplatform.framework.server.model.mq.ModelCatalog catalog,
            com.ash.drishtiplatform.framework.server.analytics.host.mq.MqService mq, DatasetService datasets, BiReportProperties props,
            com.ash.drishtiplatform.framework.server.api.LibraryOffer offer) {
        return new com.ash.drishtiplatform.rupaka.report.SutraAsk(catalog, mq, datasets, props, offer);
    }

    /** The fragment libraries as the Studio's catalogue reads them ({@code GET /api/v1/bi/studio/libraries}): the ones the caller is offered, once per library version. */
    @Bean
    public com.ash.drishtiplatform.rupaka.report.StudioLibraries studioLibraries(com.ash.drishtiplatform.framework.server.api.LibraryOffer offer) {
        return new com.ash.drishtiplatform.rupaka.report.StudioLibraries(offer);
    }

    /** The strict passage pipeline of the canvas ({@code POST /api/v1/bi/studio/passage}): the Offer as the caller, then the engine; no model is involved. */
    @Bean
    public com.ash.drishtiplatform.rupaka.passage.PassageService passageService(ItemService bi, com.ash.drishtiplatform.framework.server.model.mq.ModelCatalog catalog,
            com.ash.drishtiplatform.rupaka.theme.ThemeService themes) {
        return new com.ash.drishtiplatform.rupaka.passage.PassageService(bi, new com.ash.drishtiplatform.rupaka.passage.OfferSource(
                new com.ash.drishtiplatform.rupaka.passage.OfferSource.Models() {
                    @Override
                    public java.util.List<java.util.Map<String, Object>> list(com.ash.drishtiplatform.api.kernel.security.Principal p) {
                        return catalog.list(p);
                    }

                    @Override
                    public java.util.Map<String, Object> describe(com.ash.drishtiplatform.api.kernel.security.Principal p, String ref) {
                        return catalog.describe(p, ref);
                    }
                }, themes::list), new com.ash.drishtiplatform.rupaka.passage.StrictPipelineEngine());
    }

    @Bean
    public com.ash.drishtiplatform.rupaka.python.PythonFrames pythonFrames(com.ash.drishtiplatform.framework.server.model.mq.ModelCatalog catalog, com.ash.drishtiplatform.framework.server.analytics.host.mq.MqService mq,
            BiReportService reports) {
        return new com.ash.drishtiplatform.rupaka.python.PythonFrames(catalog, mq, reports);
    }

    @Bean
    public com.ash.drishtiplatform.rupaka.python.PythonTestRuns pythonTestRuns(com.ash.drishtiplatform.rupaka.python.PythonRuns runs, com.ash.drishtiplatform.rupaka.python.PythonFrames frames,
            com.ash.drishtiplatform.rupaka.python.PythonItems items, ItemService bi) {
        com.ash.drishtiplatform.rupaka.python.PythonTestRuns tests = new com.ash.drishtiplatform.rupaka.python.PythonTestRuns(runs, frames);
        bi.pythonTestGate((p, item) -> items.failingTests(p, item, tests));     // publishing a Python item runs its own tests on the pool
        return tests;
    }

    @Bean
    public com.ash.drishtiplatform.rupaka.python.PythonController pythonController(com.ash.drishtiplatform.rupaka.python.PythonItems items, com.ash.drishtiplatform.rupaka.python.PythonRuns runs,
            com.ash.drishtiplatform.rupaka.python.PythonFrames frames, com.ash.drishtiplatform.rupaka.python.PythonTestRuns tests, ItemService bi, BiReportService reports,
            com.ash.drishtiplatform.framework.server.analytics.host.transform.TransformProperties transform) {
        return new com.ash.drishtiplatform.rupaka.python.PythonController(items, runs, frames, tests, bi, reports, transform);
    }

    @Bean
    public BiReportController biReportController(BiReportService reports, BiLiveProperties live, java.util.concurrent.ExecutorService drishtiVirtualExecutor,
            org.springframework.beans.factory.ObjectProvider<com.ash.drishtiplatform.framework.server.analytics.host.runs.RunSources> runs) {
        return new BiReportController(reports, live, drishtiVirtualExecutor, runs);
    }

    @Bean
    public com.ash.drishtiplatform.rupaka.board.BiBoardService biBoardService(ItemService bi, BiReportService reports) {
        return new com.ash.drishtiplatform.rupaka.board.BiBoardService(bi, reports);
    }

    @Bean
    public com.ash.drishtiplatform.rupaka.theme.ThemeService biThemeService(ItemService bi, BiReportService reports) {
        com.ash.drishtiplatform.rupaka.theme.ThemeService themes = new com.ash.drishtiplatform.rupaka.theme.ThemeService(bi);
        reports.themes(themes);                                                  // a report's theme item, resolved for its viewer (R6)
        return themes;                                                           // its controller (ThemeController) is a scanned @RestController
    }

    @Bean
    public com.ash.drishtiplatform.rupaka.board.BiBoardController biBoardController(com.ash.drishtiplatform.rupaka.board.BiBoardService boards) {
        return new com.ash.drishtiplatform.rupaka.board.BiBoardController(boards);
    }

    @Bean
    public com.ash.drishtiplatform.rupaka.ai.BiAiService biAiService(com.ash.drishtiplatform.ai.api.llm.LLMFactory gateway, com.ash.drishtiplatform.framework.server.ai.AiProperties ai,
            com.ash.drishtiplatform.rupaka.ai.BiAiProperties props, ItemService bi, BiReportService reports, DatasetService datasets, AuditLog audit) {
        return new com.ash.drishtiplatform.rupaka.ai.BiAiService(gateway.gateway().factory(java.time.Duration.ofSeconds(props.timeoutSeconds())), ai, props, bi, reports,
                datasets, audit);
    }

    @Bean
    public com.ash.drishtiplatform.rupaka.ai.BiAiCopilot biAiCopilot(com.ash.drishtiplatform.rupaka.ai.BiAiService service) {
        return new com.ash.drishtiplatform.rupaka.ai.BiAiCopilot(service);
    }

    @Bean
    public com.ash.drishtiplatform.rupaka.ai.BiAiController biAiController(com.ash.drishtiplatform.rupaka.ai.BiAiService service, com.ash.drishtiplatform.rupaka.ai.BiAiCopilot copilot) {
        return new com.ash.drishtiplatform.rupaka.ai.BiAiController(service, copilot);
    }

    @Bean
    public BiGovernance biGovernance(ItemService bi, ItemStore store, ItemAccess access, ImpactAnalyzer impact, ItemGovProperties gov, PackRegistry packs, DatasetService datasets,
            ConnectorSource sources, org.springframework.beans.factory.ObjectProvider<com.ash.drishtiplatform.framework.server.analytics.host.mq.LayerLineage> lineage) {
        BiGovernance g = new BiGovernance(bi, store, access, impact, gov, packs, datasets, sources);
        lineage.ifAvailable(g::layered);                                // the model layer's items answer the lineage and impact of governance
        return g;
    }

    @Bean
    public ExpectedValueRunner expectedValueRunner(ItemService bi, DatasetService datasets, BiReportService reports, AuditLog audit,
            org.springframework.beans.factory.ObjectProvider<com.ash.drishtiplatform.framework.server.analytics.host.sql.SqlService> sqlService,
            org.springframework.beans.factory.ObjectProvider<com.ash.drishtiplatform.framework.server.analytics.host.sql.SqlProperties> sqlProps, ModelCatalog catalog,
            org.springframework.beans.factory.ObjectProvider<com.ash.drishtiplatform.rupaka.report.SutraAsk> sutraAsk) {
        bi.drawCheck(reports::errors);                                  // propose, approve and publish refuse a report that cannot be drawn
        ExpectedValueRunner runner = new ExpectedValueRunner(bi, datasets, reports, audit);
        com.ash.drishtiplatform.framework.server.analytics.host.sql.SqlService sql = sqlService.getIfAvailable();
        com.ash.drishtiplatform.framework.server.analytics.host.sql.SqlProperties sp = sqlProps.getIfAvailable();
        if (sql != null && sp != null && sp.enabled()) {
            runner.sqlTests((as, model, text) -> sql.answer(catalog.bind(as, model), model, text, null));      // a model's tests: [{ sql, expect }]
            runner.datasetTests((as, body, model, text) -> sql.answer(model == null ? catalog.bindText(as, body) : catalog.bind(as, model),   // a dataset's data tests
                    model == null ? "dataset" : model, text, null));
        }
        runner.sutra(sutraAsk.getIfAvailable());                         // a Sutra item's tests: the same endpoint, the same gate
        bi.testGate(runner::failures);                                   // publishing runs the item's tests (docs/guides/rupaka/README.md › Reports: the YAML, the visuals and how they behave, section 14)
        return runner;
    }

    @Bean
    public BiGovController biGovController(BiGovernance gov, BiBundles bundles, ItemService bi, ExpectedValueRunner tests) {
        return new BiGovController(gov, bundles, bi, tests);
    }

    @Bean
    public BiExporter biExporter(BiReportService reports, com.ash.drishtiplatform.framework.server.dist.DistProperties props) {
        return new BiExporter(reports, props.export());
    }

    @Bean
    public StatementService statementService(BiReportService reports, BiExporter bi, com.ash.drishtiplatform.framework.server.dist.DistProperties props,
            com.ash.drishtiplatform.framework.engine.time.BusinessDates dates, com.ash.drishtiplatform.api.kernel.services.ModuleExecutors executors) {
        return new StatementService(reports, bi, props.statements(), java.time.Clock.systemUTC(), dates.zone(), dates::current, executors);
    }

    /** A report (a statement page included) as an export or a subscription target (the platform's port). */
    @Bean
    public RupakaReportExports rupakaReportExports(BiExporter bi, StatementService statements) {
        return new RupakaReportExports(bi, statements);
    }

    /** The AI narrative of a subscription mail, from the BI AI. */
    @Bean
    public AiNarrator rupakaNarrator(BiAiService ai, com.ash.drishtiplatform.framework.server.dist.DistProperties props) {
        return new AiNarrator(ai, props.subscriptions().narrativeRows());
    }

    /** A statement run replayed after a restart is made again as its runner (the runs door asks for it). */
    @Bean
    public StatementReplayWiring statementReplay(com.ash.drishtiplatform.framework.server.analytics.host.runs.RunSources sources, StatementService statements, AuditLog audit) {
        sources.statements((p, body, kind) -> {
            StatementController c = new StatementController(statements, audit);
            return "file".equals(kind) ? c.fileAsRun(body, p) : c.preview(body, p);
        });
        return new StatementReplayWiring();
    }

    /** Marks that the statement replay is wired into the runs (a bean, so the wiring runs once when the module starts). */
    public static final class StatementReplayWiring {
    }

    /** The Python runtime as the table editors use it (the platform's port). */
    @Bean
    public com.ash.drishtiplatform.rupaka.python.RupakaPythonTableRuns pythonTableRuns(PythonRuns runs, PythonFrames frames) {
        return new com.ash.drishtiplatform.rupaka.python.RupakaPythonTableRuns(runs, frames);
    }

    @Bean
    public com.ash.drishtiplatform.rupaka.alerts.PythonAlertReader pythonAlertReader(DatasetService datasets, BiReportService reports, PythonItems items,
            PythonRuns runner, BiReportProperties report) {
        return new com.ash.drishtiplatform.rupaka.alerts.PythonAlertReader(datasets, reports, items, runner, report.pythonRows());
    }

    /** The report-bound sources of an alert: a visual, a board tile, a Python measure (the platform's port). */
    @Bean
    public com.ash.drishtiplatform.rupaka.alerts.RupakaReportAlertReader rupakaReportAlertReader(BiReportService reports, BiBoardService boards,
            com.ash.drishtiplatform.rupaka.alerts.PythonAlertReader python, DatasetService datasets) {
        return new com.ash.drishtiplatform.rupaka.alerts.RupakaReportAlertReader(reports, boards, python, datasets);
    }

    /** The board tiles that notify, as alerts (the platform's port). */
    @Bean
    public com.ash.drishtiplatform.rupaka.alerts.BoardAlertSource boardAlertSource(ItemService bi, UserService users, com.ash.drishtiplatform.framework.server.collab.Principals principals,
            com.ash.drishtiplatform.framework.server.alerts.AlertProperties props) {
        return new com.ash.drishtiplatform.rupaka.alerts.BoardAlertSource(bi, users, principals, props, java.time.Clock.systemUTC());
    }

    /** The permission names of the module, known to the platform's access check while the module is on. */
    @Bean(initMethod = "register", destroyMethod = "withdraw")
    public PermissionNames rupakaPermissionNames() {
        return new PermissionNames();
    }

    /** Registers {@link RupakaPermissions} on start and withdraws them on close. */
    public static final class PermissionNames {
        public void register() {
            RupakaPermissions.register();
        }

        public void withdraw() {
            RupakaPermissions.withdraw();
        }
    }
}
