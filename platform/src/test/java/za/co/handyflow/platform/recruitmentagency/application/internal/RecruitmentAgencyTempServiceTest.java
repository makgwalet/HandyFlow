package za.co.handyflow.platform.recruitmentagency.application.internal;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import za.co.handyflow.platform.recruitmentagency.domain.model.RecAgencyCandidate;
import za.co.handyflow.platform.recruitmentagency.domain.model.RecAgencyClient;
import za.co.handyflow.platform.recruitmentagency.domain.model.RecAgencyTempAssignment;
import za.co.handyflow.platform.recruitmentagency.domain.model.RecAgencyTimesheet;
import za.co.handyflow.platform.recruitmentagency.domain.repository.RecAgencyCandidateRepository;
import za.co.handyflow.platform.recruitmentagency.domain.repository.RecAgencyClientRepository;
import za.co.handyflow.platform.recruitmentagency.domain.repository.RecAgencyTempAssignmentRepository;
import za.co.handyflow.platform.recruitmentagency.domain.repository.RecAgencyTimesheetRepository;
import za.co.handyflow.platform.recruitmentagency.dto.TempDtos.AssignmentRequest;
import za.co.handyflow.platform.recruitmentagency.dto.TempDtos.TimesheetRequest;
import za.co.handyflow.platform.shared.ResourceNotFoundException;
import za.co.handyflow.platform.shared.TenantId;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

class RecruitmentAgencyTempServiceTest {

    private final TenantId tenant = TenantId.of(UUID.randomUUID());
    private final UUID clientId = UUID.randomUUID();
    private final UUID candidateId = UUID.randomUUID();
    private RecAgencyTempAssignmentRepository assignments;
    private RecAgencyTimesheetRepository timesheets;
    private RecAgencyClientRepository clients;
    private RecAgencyCandidateRepository candidates;
    private RecruitmentAgencyService agencyService;
    private RecruitmentAgencyTempService service;
    private RecAgencyCandidate candidate;

    private static final LocalDate MONDAY = LocalDate.of(2026, 11, 30);

    @BeforeEach
    void setUp() {
        assignments = mock(RecAgencyTempAssignmentRepository.class);
        timesheets = mock(RecAgencyTimesheetRepository.class);
        clients = mock(RecAgencyClientRepository.class);
        candidates = mock(RecAgencyCandidateRepository.class);
        agencyService = mock(RecruitmentAgencyService.class);
        service = new RecruitmentAgencyTempService(assignments, timesheets, clients, candidates, agencyService);
        RecAgencyClient client = mock(RecAgencyClient.class);
        when(client.getId()).thenReturn(clientId);
        when(client.getTradingName()).thenReturn("Acme");
        when(clients.findActiveById(tenant.getValue(), clientId)).thenReturn(Optional.of(client));
        when(clients.findAllForTenant(tenant.getValue())).thenReturn(List.of(client));
        candidate = mock(RecAgencyCandidate.class);
        when(candidate.getId()).thenReturn(candidateId);
        when(candidate.getFullName()).thenReturn("Sipho Dlamini");
        when(candidate.getStatus()).thenReturn("ACTIVE");
        when(candidates.findByTenantAndId(tenant.getValue(), candidateId)).thenReturn(Optional.of(candidate));
        when(candidates.findAllForTenant(tenant.getValue())).thenReturn(List.of(candidate));
        when(assignments.findActiveForCandidate(any(), any())).thenReturn(List.of());
    }

    private AssignmentRequest request(LocalDate start, LocalDate end) {
        return new AssignmentRequest(clientId, candidateId, "Packer", start, end, new BigDecimal("50"), new BigDecimal("80"), null, null, null, null);
    }

    private RecAgencyTempAssignment existing(LocalDate start, LocalDate end) {
        return RecAgencyTempAssignment.create(tenant.getValue(), clientId, candidateId, "Packer", start, end, new BigDecimal("50"), new BigDecimal("80"),
                new BigDecimal("45"), new BigDecimal("1.5"), new BigDecimal("1.5"), null, "Rec");
    }

    private List<BigDecimal> hours(String monday) {
        return List.of(new BigDecimal(monday), BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO);
    }

    @Test
    void createsAnAssignmentWithDefaultOvertimeTerms() {
        var r = service.create(tenant, request(MONDAY, null), "Rec");
        assertThat(r.overtimeAfterHours()).isEqualByComparingTo("45");
        assertThat(r.overtimePayMultiplier()).isEqualByComparingTo("1.5");
        assertThat(r.sundayPayMultiplier()).isEqualByComparingTo("1");
        assertThat(r.holidayBillMultiplier()).isEqualByComparingTo("1");
        assertThat(r.clientName()).isEqualTo("Acme");
        assertThat(r.candidateName()).isEqualTo("Sipho Dlamini");
        verify(assignments).save(any(RecAgencyTempAssignment.class));
    }

    @Test
    void refusesAnErasedOrDoNotContactCandidate() {
        when(candidate.getStatus()).thenReturn("ERASED");
        assertThatThrownBy(() -> service.create(tenant, request(MONDAY, null), "Rec")).hasMessageContaining("erased");
        when(candidate.getStatus()).thenReturn("DO_NOT_CONTACT");
        assertThatThrownBy(() -> service.create(tenant, request(MONDAY, null), "Rec")).hasMessageContaining("do-not-contact");
        verify(assignments, never()).save(any());
    }

    @Test
    void refusesAnUnknownClient() {
        var req = new AssignmentRequest(UUID.randomUUID(), candidateId, "Packer", MONDAY, null, new BigDecimal("50"), new BigDecimal("80"), null, null, null, null);
        assertThatThrownBy(() -> service.create(tenant, req, "Rec")).isInstanceOf(ResourceNotFoundException.class);
    }

    @Test
    void refusesAnOverlappingAssignmentForTheSameCandidate() {
        when(assignments.findActiveForCandidate(tenant.getValue(), candidateId)).thenReturn(List.of(existing(LocalDate.of(2026, 11, 1), null)));
        assertThatThrownBy(() -> service.create(tenant, request(MONDAY, null), "Rec")).hasMessageContaining("already on another temp assignment");
    }

    @Test
    void allowsBackToBackAssignments() {
        when(assignments.findActiveForCandidate(tenant.getValue(), candidateId)).thenReturn(List.of(existing(LocalDate.of(2026, 11, 1), LocalDate.of(2026, 11, 29))));
        assertThat(service.create(tenant, request(MONDAY, null), "Rec").startDate()).isEqualTo(MONDAY);
    }

    @Test
    void savingHoursNeedsAMondayAndAWeekThatHasStarted() {
        var a = existing(LocalDate.of(2026, 11, 1), null);
        when(assignments.findByTenantAndId(tenant.getValue(), a.getId())).thenReturn(Optional.of(a));
        assertThatThrownBy(() -> service.saveHours(tenant, a.getId(), MONDAY.plusDays(1), new TimesheetRequest(hours("8"), null))).hasMessageContaining("Monday");
        assertThatThrownBy(() -> service.saveHours(tenant, a.getId(), MONDAY.plusWeeks(260), new TimesheetRequest(hours("8"), null))).hasMessageContaining("not started");
    }

    @Test
    void savingHoursOutsideTheAssignmentIsRefused() {
        var a = existing(LocalDate.of(2026, 12, 2), null); // starts Wednesday
        when(assignments.findByTenantAndId(tenant.getValue(), a.getId())).thenReturn(Optional.of(a));
        assertThatThrownBy(() -> service.saveHours(tenant, a.getId(), MONDAY, new TimesheetRequest(hours("8"), null))).hasMessageContaining("outside this assignment");
    }

    @Test
    void savesANewWeekAndShowsWhatItIsWorth() {
        var a = existing(LocalDate.of(2026, 11, 1), null);
        when(assignments.findByTenantAndId(tenant.getValue(), a.getId())).thenReturn(Optional.of(a));
        when(timesheets.findByWeek(tenant.getValue(), a.getId(), MONDAY)).thenReturn(Optional.empty());
        var r = service.saveHours(tenant, a.getId(), MONDAY, new TimesheetRequest(hours("8"), "ok"));
        assertThat(r.status()).isEqualTo("DRAFT");
        assertThat(r.billAmount()).isEqualByComparingTo("640.00");
        assertThat(r.amountsFinal()).isFalse();
    }

    @Test
    void approvingFreezesTheAmountsAtTheRatesOfThatDay() {
        var a = existing(LocalDate.of(2026, 11, 1), null);
        when(assignments.findByTenantAndId(tenant.getValue(), a.getId())).thenReturn(Optional.of(a));
        var t = RecAgencyTimesheet.start(tenant.getValue(), a.getId(), MONDAY);
        t.saveHours(hours("8"), null);
        t.submit();
        when(timesheets.findByWeek(tenant.getValue(), a.getId(), MONDAY)).thenReturn(Optional.of(t));
        var r = service.approve(tenant, a.getId(), MONDAY, "Boss");
        assertThat(r.amountsFinal()).isTrue();
        assertThat(r.billAmount()).isEqualByComparingTo("640.00");
        // a later rate change does not move an approved week
        a.setTerms("Packer", a.getStartDate(), null, new BigDecimal("60"), new BigDecimal("100"), new BigDecimal("45"), new BigDecimal("1.5"), new BigDecimal("1.5"), null);
        assertThat(t.getBillAmount()).isEqualByComparingTo("640.00");
    }

    @Test
    void anEndedAssignmentCannotBeChanged() {
        var a = existing(LocalDate.of(2026, 11, 1), null);
        a.end(LocalDate.of(2026, 11, 30));
        when(assignments.findByTenantAndId(tenant.getValue(), a.getId())).thenReturn(Optional.of(a));
        assertThatThrownBy(() -> service.update(tenant, a.getId(), request(LocalDate.of(2026, 11, 1), null))).isInstanceOf(IllegalStateException.class);
    }

    @Test
    void endingBeforeCapturedHoursIsRefused() {
        var a = existing(LocalDate.of(2026, 11, 1), null);
        when(assignments.findByTenantAndId(tenant.getValue(), a.getId())).thenReturn(Optional.of(a));
        var t = RecAgencyTimesheet.start(tenant.getValue(), a.getId(), MONDAY);
        t.saveHours(List.of(BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO, new BigDecimal("8"), BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO), null); // Thursday
        when(timesheets.findForAssignment(tenant.getValue(), a.getId())).thenReturn(List.of(t));
        assertThatThrownBy(() -> service.end(tenant, a.getId(), LocalDate.of(2026, 12, 2))).hasMessageContaining("after that end date");
    }

    @Test
    void billableGroupsApprovedWeeksByClient() {
        var a = existing(LocalDate.of(2026, 11, 1), null);
        when(assignments.findForTenant(tenant.getValue(), "")).thenReturn(List.of(a));
        var t1 = RecAgencyTimesheet.start(tenant.getValue(), a.getId(), MONDAY);
        t1.saveHours(hours("8"), null); t1.submit();
        t1.approve("Boss", new za.co.handyflow.platform.recruitmentagency.domain.model.RecAgencyTempRules.Amounts(new BigDecimal("8"), BigDecimal.ZERO, new BigDecimal("400.00"), new BigDecimal("640.00")));
        var t2 = RecAgencyTimesheet.start(tenant.getValue(), a.getId(), MONDAY.minusDays(7));
        t2.saveHours(hours("4"), null); t2.submit();
        t2.approve("Boss", new za.co.handyflow.platform.recruitmentagency.domain.model.RecAgencyTempRules.Amounts(new BigDecimal("4"), BigDecimal.ZERO, new BigDecimal("200.00"), new BigDecimal("320.00")));
        when(timesheets.findByStatus(tenant.getValue(), "APPROVED")).thenReturn(List.of(t1, t2));
        var rows = service.billable(tenant);
        assertThat(rows).hasSize(1);
        assertThat(rows.get(0).clientName()).isEqualTo("Acme");
        assertThat(rows.get(0).weeks()).isEqualTo(2);
        assertThat(rows.get(0).hours()).isEqualByComparingTo("12");
        assertThat(rows.get(0).billAmount()).isEqualByComparingTo("960.00");
        assertThat(rows.get(0).margin()).isEqualByComparingTo("360.00");
    }

    // ── Invoicing ────────────────────────────────────────────────────────────

    private RecAgencyTimesheet approvedWeek(RecAgencyTempAssignment a, LocalDate week, String hours, String bill) {
        var t = RecAgencyTimesheet.start(tenant.getValue(), a.getId(), week);
        t.saveHours(hours(hours), null);
        t.submit();
        t.approve("Boss", new za.co.handyflow.platform.recruitmentagency.domain.model.RecAgencyTempRules.Amounts(new BigDecimal(hours), BigDecimal.ZERO, BigDecimal.ONE, new BigDecimal(bill)));
        return t;
    }

    private za.co.handyflow.platform.recruitmentagency.dto.AgencyInvoiceResponse invoiceResponse(UUID id) {
        return new za.co.handyflow.platform.recruitmentagency.dto.AgencyInvoiceResponse(id, "RAI00001", "d", LocalDate.now(), LocalDate.now(),
                BigDecimal.ONE, BigDecimal.ZERO, BigDecimal.ONE, BigDecimal.ZERO, BigDecimal.ONE, "DRAFT", null, null, null, BigDecimal.ZERO, BigDecimal.ZERO, false, null, null, null, null);
    }

    @Test
    void invoicesAllApprovedWeeksInOneInvoiceAndStampsThem() {
        var a = existing(LocalDate.of(2026, 11, 1), null);
        when(assignments.findForTenant(tenant.getValue(), "")).thenReturn(List.of(a));
        var w1 = approvedWeek(a, MONDAY.minusDays(7), "8", "640.00");
        var w2 = approvedWeek(a, MONDAY, "4", "320.00");
        when(timesheets.findUninvoicedForUpdate(any(), any(), any())).thenReturn(List.of(w1, w2));
        UUID invoiceId = UUID.randomUUID();
        when(agencyService.issueTempInvoice(any(), any(), any(), any(), any(), any(), org.mockito.ArgumentMatchers.anyBoolean(), any())).thenReturn(invoiceResponse(invoiceId));

        var r = service.invoiceClient(tenant, clientId, new za.co.handyflow.platform.recruitmentagency.dto.TempDtos.InvoiceTempRequest(LocalDate.of(2026, 12, 4), null, true, null, null));

        assertThat(r.id()).isEqualTo(invoiceId);
        var subtotal = org.mockito.ArgumentCaptor.forClass(BigDecimal.class);
        var description = org.mockito.ArgumentCaptor.forClass(String.class);
        verify(agencyService).issueTempInvoice(any(), any(), description.capture(), subtotal.capture(), any(), any(), org.mockito.ArgumentMatchers.eq(true), any());
        assertThat(subtotal.getValue()).isEqualByComparingTo("960.00");
        assertThat(description.getValue()).contains("Sipho Dlamini (12 h)").startsWith("Temp staffing, 23 Nov 2026 to 6 Dec 2026");
        assertThat(w1.getInvoiceId()).isEqualTo(invoiceId);
        assertThat(w2.getInvoiceId()).isEqualTo(invoiceId);
    }

    @Test
    void nothingApprovedMeansNoInvoice() {
        var a = existing(LocalDate.of(2026, 11, 1), null);
        when(assignments.findForTenant(tenant.getValue(), "")).thenReturn(List.of(a));
        when(timesheets.findUninvoicedForUpdate(any(), any(), any())).thenReturn(List.of());
        assertThatThrownBy(() -> service.invoiceClient(tenant, clientId, new za.co.handyflow.platform.recruitmentagency.dto.TempDtos.InvoiceTempRequest(LocalDate.now(), null, true, null, null)))
                .hasMessageContaining("no approved hours");
        verify(agencyService, never()).issueTempInvoice(any(), any(), any(), any(), any(), any(), org.mockito.ArgumentMatchers.anyBoolean(), any());
    }

    @Test
    void aClientWithNoTempAssignmentsCannotBeInvoiced() {
        when(assignments.findForTenant(tenant.getValue(), "")).thenReturn(List.of());
        assertThatThrownBy(() -> service.invoiceClient(tenant, clientId, new za.co.handyflow.platform.recruitmentagency.dto.TempDtos.InvoiceTempRequest(LocalDate.now(), null, true, null, null)))
                .hasMessageContaining("no temp assignments");
    }

    @Test
    void theInvoiceDateIsRequired() {
        assertThatThrownBy(() -> service.invoiceClient(tenant, clientId, new za.co.handyflow.platform.recruitmentagency.dto.TempDtos.InvoiceTempRequest(null, null, true, null, null)))
                .hasMessageContaining("invoice date");
    }

    @Test
    void invoicedWeeksLeaveTheReadyToBillTotals() {
        var a = existing(LocalDate.of(2026, 11, 1), null);
        when(assignments.findForTenant(tenant.getValue(), "")).thenReturn(List.of(a));
        var billed = approvedWeek(a, MONDAY.minusDays(7), "8", "640.00");
        billed.markInvoiced(UUID.randomUUID());
        var open = approvedWeek(a, MONDAY, "4", "320.00");
        when(timesheets.findByStatus(tenant.getValue(), "APPROVED")).thenReturn(List.of(billed, open));
        var rows = service.billable(tenant);
        assertThat(rows).hasSize(1);
        assertThat(rows.get(0).weeks()).isEqualTo(1);
        assertThat(rows.get(0).billAmount()).isEqualByComparingTo("320.00");
    }

    @Test
    void savesPremiumTermsAndPricesAHolidayWeekWithThem() {
        var req = new AssignmentRequest(clientId, candidateId, "Packer", LocalDate.of(2026, 11, 1), null, new BigDecimal("50"), new BigDecimal("80"),
                null, null, null, new BigDecimal("1.5"), new BigDecimal("1.5"), new BigDecimal("2"), new BigDecimal("2"), null);
        var made = service.create(tenant, req, "Rec");
        assertThat(made.sundayPayMultiplier()).isEqualByComparingTo("1.5");
        assertThat(made.holidayPayMultiplier()).isEqualByComparingTo("2");

        var a = RecAgencyTempAssignment.create(tenant.getValue(), clientId, candidateId, "Packer", LocalDate.of(2026, 11, 1), null,
                new za.co.handyflow.platform.recruitmentagency.domain.model.RecAgencyTempRules.Terms(new BigDecimal("50"), new BigDecimal("80"),
                        new BigDecimal("45"), new BigDecimal("1.5"), new BigDecimal("1.5"), new BigDecimal("1.5"), new BigDecimal("1.5"), new BigDecimal("2"), new BigDecimal("2")),
                null, "Rec");
        when(assignments.findByTenantAndId(tenant.getValue(), a.getId())).thenReturn(Optional.of(a));
        LocalDate week = LocalDate.of(2026, 11, 30);
        when(timesheets.findByWeek(tenant.getValue(), a.getId(), week)).thenReturn(Optional.empty());
        // Thursday marked as an extra public holiday
        var hours = List.of(BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO, new BigDecimal("8"), BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO);
        var r = service.saveHours(tenant, a.getId(), week, new TimesheetRequest(hours, null, java.util.Arrays.asList(false, false, false, true, false, false, false)));
        assertThat(r.holidayHours()).isEqualByComparingTo("8");
        assertThat(r.payAmount()).isEqualByComparingTo("800.00");
        assertThat(r.billAmount()).isEqualByComparingTo("1280.00");
        assertThat(r.dayKinds().get(3)).isEqualTo("HOLIDAY");
        assertThat(r.dayKinds().get(0)).isEqualTo("NORMAL");
        assertThat(r.extraHolidays().get(3)).isTrue();
    }
}
