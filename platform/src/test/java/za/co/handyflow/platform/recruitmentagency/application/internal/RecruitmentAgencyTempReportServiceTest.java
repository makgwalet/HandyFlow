package za.co.handyflow.platform.recruitmentagency.application.internal;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import za.co.handyflow.platform.recruitmentagency.domain.model.*;
import za.co.handyflow.platform.recruitmentagency.domain.repository.*;
import za.co.handyflow.platform.shared.ResourceNotFoundException;
import za.co.handyflow.platform.shared.TenantId;
import za.co.handyflow.platform.shared.document.DocumentRenderer;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;

class RecruitmentAgencyTempReportServiceTest {

    private final TenantId tenant = TenantId.of(UUID.randomUUID());
    private final UUID clientId = UUID.randomUUID();
    private final UUID candidateId = UUID.randomUUID();
    private RecAgencyTempAssignmentRepository assignments;
    private RecAgencyTimesheetRepository timesheets;
    private RecAgencyClientRepository clients;
    private RecAgencyCandidateRepository candidates;
    private RecAgencyInvoiceRepository invoices;
    private RecAgencyProfileRepository profiles;
    private DocumentRenderer renderer;
    private RecruitmentAgencyTempReportService service;
    private RecAgencyTempAssignment assignment;

    private static final LocalDate MONDAY = LocalDate.of(2026, 11, 30);

    @BeforeEach
    void setUp() {
        assignments = mock(RecAgencyTempAssignmentRepository.class);
        timesheets = mock(RecAgencyTimesheetRepository.class);
        clients = mock(RecAgencyClientRepository.class);
        candidates = mock(RecAgencyCandidateRepository.class);
        invoices = mock(RecAgencyInvoiceRepository.class);
        profiles = mock(RecAgencyProfileRepository.class);
        renderer = mock(DocumentRenderer.class);
        service = new RecruitmentAgencyTempReportService(assignments, timesheets, clients, candidates, invoices, profiles, renderer);

        RecAgencyClient client = mock(RecAgencyClient.class);
        when(client.getId()).thenReturn(clientId);
        when(client.getTradingName()).thenReturn("Acme, Cape Town");
        when(clients.findAllForTenant(tenant.getValue())).thenReturn(List.of(client));
        when(clients.findActiveById(tenant.getValue(), clientId)).thenReturn(Optional.of(client));
        RecAgencyCandidate candidate = mock(RecAgencyCandidate.class);
        when(candidate.getId()).thenReturn(candidateId);
        when(candidate.getFullName()).thenReturn("=Sipho Dlamini");
        when(candidates.findAllForTenant(tenant.getValue())).thenReturn(List.of(candidate));
        assignment = RecAgencyTempAssignment.create(tenant.getValue(), clientId, candidateId, "Packer", LocalDate.of(2026, 11, 1), null,
                new BigDecimal("50"), new BigDecimal("80"), new BigDecimal("45"), new BigDecimal("1.5"), new BigDecimal("1.5"), null, "Rec");
        when(assignments.findForTenant(tenant.getValue(), "")).thenReturn(List.of(assignment));
        when(profiles.findByTenantId(tenant.getValue())).thenReturn(Optional.empty());
    }

    private RecAgencyTimesheet approved(LocalDate week, String monday) {
        var t = RecAgencyTimesheet.start(tenant.getValue(), assignment.getId(), week);
        t.saveHours(List.of(new BigDecimal(monday), BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO), null);
        t.submit();
        t.approve("Boss", RecAgencyTempRules.amountsFor(week, t.hours(), 0, assignment.terms()));
        return t;
    }

    @Test
    void payrollCsvHasOneRowPerApprovedWeekWithHoursAndPay() {
        when(timesheets.findApprovedBetween(tenant.getValue(), MONDAY.minusDays(7), MONDAY)).thenReturn(List.of(approved(MONDAY.minusDays(7), "8"), approved(MONDAY, "4")));
        String csv = service.payrollCsv(tenant, MONDAY.minusDays(7), MONDAY);
        String[] lines = csv.split("\r\n");
        assertThat(lines).hasSize(3);
        assertThat(lines[0]).startsWith("﻿Temp,Client,Role,Week from");
        assertThat(lines[1]).contains("2026-11-23,2026-11-29,8.00,0.00,0.00,0.00,8.00,400.00");
        assertThat(lines[2]).contains("2026-11-30,2026-12-06,4.00,0.00,0.00,0.00,4.00,200.00");
    }

    @Test
    void payrollCsvDefusesFormulasAndQuotesCommas() {
        when(timesheets.findApprovedBetween(any(), any(), any())).thenReturn(List.of(approved(MONDAY, "8")));
        String row = service.payrollCsv(tenant, MONDAY, MONDAY).split("\r\n")[1];
        assertThat(row).startsWith("'=Sipho Dlamini,\"Acme, Cape Town\",Packer,");
    }

    @Test
    void payrollPeriodIsChecked() {
        assertThatThrownBy(() -> service.payrollCsv(tenant, null, MONDAY)).hasMessageContaining("first and last date");
        assertThatThrownBy(() -> service.payrollCsv(tenant, MONDAY, MONDAY.minusDays(1))).hasMessageContaining("before the first");
        assertThatThrownBy(() -> service.payrollCsv(tenant, MONDAY, MONDAY.plusDays(400))).hasMessageContaining("a year or less");
    }

    @Test
    void payrollCsvWithNothingApprovedIsJustTheHeading() {
        when(timesheets.findApprovedBetween(any(), any(), any())).thenReturn(List.of());
        assertThat(service.payrollCsv(tenant, MONDAY, MONDAY).split("\r\n")).hasSize(1);
    }

    @Test
    void scheduleListsEachWeekAndTotalsThem() {
        UUID invoiceId = UUID.randomUUID();
        var invoice = RecAgencyInvoice.createTemp(tenant.getValue(), clientId, "RAI00007", "Temp staffing", LocalDate.of(2026, 12, 4), LocalDate.of(2027, 1, 3),
                new BigDecimal("960.00"), new BigDecimal("144.00"));
        when(invoices.findByTenantAndId(tenant.getValue(), invoiceId)).thenReturn(Optional.of(invoice));
        var w1 = approved(MONDAY.minusDays(7), "8");
        var w2 = approved(MONDAY, "4");
        when(timesheets.findForInvoice(tenant.getValue(), invoiceId)).thenReturn(List.of(w1, w2));
        var m = service.scheduleModel(tenant, invoiceId);
        assertThat(m.invoiceNumber()).isEqualTo("RAI00007");
        assertThat(m.clientName()).isEqualTo("Acme, Cape Town");
        assertThat(m.agencyName()).isEqualTo("Recruitment agency");
        assertThat(m.sections()).hasSize(1);
        var s = m.sections().get(0);
        assertThat(s.rows()).hasSize(2);
        assertThat(s.rows().get(0).days().get(0)).isEqualTo("8");
        assertThat(s.rows().get(0).days().get(1)).isEqualTo("–");
        assertThat(s.hours()).isEqualTo("12");
        assertThat(s.amount()).isEqualTo("R 960.00");
        assertThat(m.grandAmount()).isEqualTo("R 960.00");
        assertThat(m.hasVat()).isTrue();
        assertThat(m.vatLine()).contains("R 144.00").contains("R 1 104.00");
    }

    @Test
    void aPlacementInvoiceHasNoSchedule() {
        UUID invoiceId = UUID.randomUUID();
        var invoice = RecAgencyInvoice.create(tenant.getValue(), clientId, UUID.randomUUID(), "RAI00008", "Placement fee", LocalDate.now(), LocalDate.now().plusDays(30),
                new BigDecimal("1000"), BigDecimal.ZERO);
        when(invoices.findByTenantAndId(tenant.getValue(), invoiceId)).thenReturn(Optional.of(invoice));
        assertThatThrownBy(() -> service.scheduleModel(tenant, invoiceId)).hasMessageContaining("placement fee invoice");
    }

    @Test
    void anUnknownInvoiceIsNotFound() {
        assertThatThrownBy(() -> service.scheduleModel(tenant, UUID.randomUUID())).isInstanceOf(ResourceNotFoundException.class);
    }

    @Test
    void anInvoiceWithNoWeeksHasNoSchedule() {
        UUID invoiceId = UUID.randomUUID();
        var invoice = RecAgencyInvoice.createTemp(tenant.getValue(), clientId, "RAI00009", "Temp staffing", LocalDate.now(), LocalDate.now().plusDays(30), BigDecimal.TEN, BigDecimal.ZERO);
        when(invoices.findByTenantAndId(tenant.getValue(), invoiceId)).thenReturn(Optional.of(invoice));
        when(timesheets.findForInvoice(tenant.getValue(), invoiceId)).thenReturn(List.of());
        assertThatThrownBy(() -> service.scheduleModel(tenant, invoiceId)).hasMessageContaining("No timesheets");
    }

    @Test
    void theScheduleIsPrintedFromTheTemplate() {
        UUID invoiceId = UUID.randomUUID();
        var invoice = RecAgencyInvoice.createTemp(tenant.getValue(), clientId, "RAI00007", "Temp staffing", LocalDate.of(2026, 12, 4), LocalDate.of(2027, 1, 3), BigDecimal.TEN, BigDecimal.ZERO);
        when(invoices.findByTenantAndId(tenant.getValue(), invoiceId)).thenReturn(Optional.of(invoice));
        when(timesheets.findForInvoice(tenant.getValue(), invoiceId)).thenReturn(List.of(approved(MONDAY, "8")));
        when(renderer.pdf(eq("temp-schedule"), any())).thenReturn(new byte[] { 1, 2, 3 });
        assertThat(service.schedulePdf(tenant, invoiceId)).containsExactly(1, 2, 3);
    }

    @Test
    void tempInvoicesListOnlyInvoicesThatBilledTimesheets() {
        UUID billed = UUID.randomUUID();
        var invoice = mock(RecAgencyInvoice.class);
        when(invoice.getId()).thenReturn(billed);
        when(invoice.getClientId()).thenReturn(clientId);
        when(invoice.getInvoiceNumber()).thenReturn("RAI00007");
        when(invoice.getInvoiceDate()).thenReturn(LocalDate.of(2026, 12, 4));
        when(invoice.getTotal()).thenReturn(new BigDecimal("1104.00"));
        when(invoice.getStatus()).thenReturn("DRAFT");
        var other = mock(RecAgencyInvoice.class);
        when(other.getId()).thenReturn(UUID.randomUUID());
        when(invoices.findAllForTenant(tenant.getValue())).thenReturn(List.of(other, invoice));
        var w = approved(MONDAY, "8");
        w.markInvoiced(billed);
        when(timesheets.findInvoiced(tenant.getValue())).thenReturn(List.of(w));
        var rows = service.tempInvoices(tenant);
        assertThat(rows).hasSize(1);
        assertThat(rows.get(0).invoiceNumber()).isEqualTo("RAI00007");
        assertThat(rows.get(0).weeks()).isEqualTo(1);
        assertThat(rows.get(0).clientName()).isEqualTo("Acme, Cape Town");
    }
}
