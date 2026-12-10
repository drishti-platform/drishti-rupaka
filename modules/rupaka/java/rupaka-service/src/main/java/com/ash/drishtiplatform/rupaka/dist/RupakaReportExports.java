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
package com.ash.drishtiplatform.rupaka.dist;

import com.ash.drishtiplatform.api.error.DrishtiException;
import com.ash.drishtiplatform.api.error.ErrorCode;
import com.ash.drishtiplatform.api.kernel.security.Principal;
import com.ash.drishtiplatform.framework.server.dist.ContentExporter;
import com.ash.drishtiplatform.framework.server.dist.ExportDoc;
import com.ash.drishtiplatform.framework.server.dist.ReportExports;
import com.fasterxml.jackson.databind.JsonNode;

/** A report as an export or subscription target (the port {@link ReportExports}): the report's document, and a statement page made page-exact. */
public final class RupakaReportExports implements ReportExports {

    private final BiExporter bi;
    private final StatementService statements;

    public RupakaReportExports(BiExporter bi, StatementService statements) {
        this.bi = bi;
        this.statements = statements;
    }

    @Override
    public void check(Principal who, String reportId) {
        bi.check(who, reportId);
    }

    @Override
    public ExportDoc build(Principal who, String reportId, String page, String visual, JsonNode state, String date) {
        return bi.build(who, reportId, page, visual, state, date);
    }

    /** A statement for one reader: page-exact PDF, Excel with the paper's print setup, or (an email body) its tables. */
    @Override
    public ContentExporter.Output statement(Principal who, ContentExporter.Target t, ContentExporter.Format f, long maxBytes) {
        if (!statements.isStatement(who, t)) {
            return null;
        }
        StatementService.Run run = statements.run(who, t.id(), null, t.page(), t.state(), t.date());
        byte[] bytes = switch (f) {
            case PDF -> statements.pdf(run);
            case XLSX -> statements.xlsx(run);
            default -> new byte[0];
        };
        if (bytes.length > maxBytes) {
            throw new DrishtiException(ErrorCode.EXPORT_FAILED, "the statement is " + bytes.length + " bytes, over the limit of " + maxBytes
                    + " (drishti.distribution.export.max-bytes): narrow it with filters or parameters");
        }
        return new ContentExporter.Output(bytes, f.contentType(), StatementService.filename(run, who, f), run.doc().rowCount(), run.doc(), run.pages().pages().size());
    }
}
