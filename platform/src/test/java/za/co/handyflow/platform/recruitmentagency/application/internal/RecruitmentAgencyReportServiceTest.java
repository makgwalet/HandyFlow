package za.co.handyflow.platform.recruitmentagency.application.internal;

import org.junit.jupiter.api.Test;
import za.co.handyflow.platform.recruitmentagency.dto.ReportDtos.Column;
import za.co.handyflow.platform.recruitmentagency.dto.ReportDtos.ReportTable;
import za.co.handyflow.platform.shared.HandyFlowException;

import java.util.Arrays;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class RecruitmentAgencyReportServiceTest {

    @Test
    void csvQuotesCellsAndDefusesSpreadsheetFormulas() {
        assertThat(RecruitmentAgencyReportService.csv("Plain")).isEqualTo("\"Plain\"");
        assertThat(RecruitmentAgencyReportService.csv("He said \"hi\"")).isEqualTo("\"He said \"\"hi\"\"\"");
        assertThat(RecruitmentAgencyReportService.csv("=HYPERLINK(\"x\")")).startsWith("\"'=");
        assertThat(RecruitmentAgencyReportService.csv("+27 82 000 0000")).startsWith("\"'+");
        // A plain negative number must stay a number.
        assertThat(RecruitmentAgencyReportService.csv("-120.50")).isEqualTo("\"-120.50\"");
        assertThat(RecruitmentAgencyReportService.csv(null)).isEqualTo("\"\"");
    }

    @Test
    void csvHasAHeaderRowDataRowsAndTotals() {
        ReportTable t = new ReportTable("x", "X", "", List.of(new Column("a", "Name", "TEXT"), new Column("b", "Amount", "MONEY")),
                List.of(Arrays.asList("Acme", new java.math.BigDecimal("10.50")), Arrays.asList("Beta", null)),
                Arrays.asList("Total", new java.math.BigDecimal("10.50")));
        String csv = RecruitmentAgencyReportService.toCsv(t);
        assertThat(csv.split("\r\n")).containsExactly("\"Name\",\"Amount\"", "\"Acme\",\"10.50\"", "\"Beta\",", "\"Total\",\"10.50\"");
    }

    @Test
    void theCatalogueListsEveryReportOnceAndEachHasAGroup() {
        assertThat(RecruitmentAgencyReportService.CATALOGUE).extracting(r -> r.type()).doesNotHaveDuplicates()
                .contains("funnel", "sources", "time-to-fill", "placements", "billing-by-client", "guarantees", "receivables", "compliance");
        assertThat(RecruitmentAgencyReportService.CATALOGUE).allSatisfy(r -> assertThat(r.group()).isNotBlank());
    }

    private RecruitmentAgencyReportService emptyService() {
        var clients = org.mockito.Mockito.mock(za.co.handyflow.platform.recruitmentagency.domain.repository.RecAgencyClientRepository.class);
        var candidates = org.mockito.Mockito.mock(za.co.handyflow.platform.recruitmentagency.domain.repository.RecAgencyCandidateRepository.class);
        var reqs = org.mockito.Mockito.mock(za.co.handyflow.platform.recruitmentagency.domain.repository.RecAgencyRequisitionRepository.class);
        var apps = org.mockito.Mockito.mock(za.co.handyflow.platform.recruitmentagency.domain.repository.RecAgencyApplicationRepository.class);
        var places = org.mockito.Mockito.mock(za.co.handyflow.platform.recruitmentagency.domain.repository.RecAgencyPlacementRepository.class);
        var invoices = org.mockito.Mockito.mock(za.co.handyflow.platform.recruitmentagency.domain.repository.RecAgencyInvoiceRepository.class);
        var consents = org.mockito.Mockito.mock(za.co.handyflow.platform.recruitmentagency.domain.repository.RecAgencyCandidateConsentRepository.class);
        var agreements = org.mockito.Mockito.mock(za.co.handyflow.platform.recruitmentagency.domain.repository.RecAgencyClientAgreementRepository.class);
        // Mockito returns empty lists for List-returning methods, which is exactly an agency with no records yet.
        var erasures = org.mockito.Mockito.mock(za.co.handyflow.platform.recruitmentagency.domain.repository.RecAgencyErasureRequestRepository.class);
        return new RecruitmentAgencyReportService(clients, candidates, reqs, apps, places, invoices, consents, agreements, erasures);
    }

    private static final za.co.handyflow.platform.shared.TenantId TENANT = za.co.handyflow.platform.shared.TenantId.of(java.util.UUID.randomUUID());

    @Test
    void anUnknownReportIsRejected() {
        assertThatThrownBy(() -> emptyService().report(TENANT, "nope", null, null))
                .isInstanceOf(HandyFlowException.class).hasMessageContaining("Unknown report");
    }

    @Test
    void backwardsDatesAreRejected() {
        assertThatThrownBy(() -> emptyService().report(TENANT, "funnel", java.time.LocalDate.of(2026, 12, 2), java.time.LocalDate.of(2026, 1, 1)))
                .isInstanceOf(HandyFlowException.class).hasMessageContaining("start date");
    }

    @Test
    void anAgencyWithNoRecordsGetsAnEmptyDashboardAndEveryReportRuns() {
        var service = emptyService();
        var d = service.dashboard(TENANT);
        assertThat(d.openRoles()).isZero();
        assertThat(d.attention()).isEmpty();
        for (var info : RecruitmentAgencyReportService.CATALOGUE) {
            ReportTable t = service.report(TENANT, info.type(), null, null);
            assertThat(t.columns()).isNotEmpty();
            // Some reports (the funnel, ageing buckets) always list their fixed rows; with no records every number in them must be zero.
            for (var row : t.rows()) {
                for (Object cell : row) {
                    if (cell instanceof Number n) {
                        assertThat(n.doubleValue()).as(info.type() + " " + row).isZero();
                    }
                }
            }
        }
        assertThat(service.pipeline(TENANT)).isEmpty();
        assertThat(service.roles(TENANT, null)).isEmpty();
        assertThat(service.invoices(TENANT, null)).isEmpty();
    }
}
