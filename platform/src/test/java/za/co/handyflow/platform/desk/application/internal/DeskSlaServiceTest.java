package za.co.handyflow.platform.desk.application.internal;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import za.co.handyflow.platform.audittrail.application.AuditTrailFacade;
import za.co.handyflow.platform.desk.domain.model.DeskSlaPolicy;
import za.co.handyflow.platform.desk.domain.model.DeskTicket;
import za.co.handyflow.platform.desk.domain.repository.*;
import za.co.handyflow.platform.desk.dto.BusinessCalendarDto;
import za.co.handyflow.platform.desk.dto.UpdateTicketRequest;
import za.co.handyflow.platform.shared.EmailService;
import za.co.handyflow.platform.shared.HandyFlowException;
import za.co.handyflow.platform.shared.TenantId;

import java.time.Instant;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

/** Deadlines when priority changes, first-response sweep and calendar validation (patch 0277). Mocks only. */
class DeskSlaServiceTest {

    DeskTicketRepository tickets = mock(DeskTicketRepository.class);
    DeskSlaPolicyRepository sla = mock(DeskSlaPolicyRepository.class);
    JdbcTemplate jdbc = mock(JdbcTemplate.class);
    AuditTrailFacade audit = mock(AuditTrailFacade.class);
    DeskService service;
    TenantId tenant = TenantId.generate();

    @BeforeEach
    void setUp() {
        service = new DeskService(tickets, mock(DeskCommentRepository.class), mock(DeskCategoryRepository.class),
                sla, mock(EmailService.class), jdbc, audit);
        when(tickets.save(any())).thenAnswer(i -> i.getArgument(0));
    }

    private DeskTicket ticket(long dueExtraSeconds) {
        DeskTicket t = DeskTicket.create(tenant, "TKT-0001", "HELPDESK", "Ann", "ann@example.com", null, null,
                "S", "D", null, "NORMAL", null, null);
        Instant created = t.getCreatedAt();
        t.applySla(created.plusSeconds(4 * 3600), created.plusSeconds(24 * 3600 + dueExtraSeconds), 4, 24, false);
        when(tickets.findByIdAndTenantId(t.getId(), tenant)).thenReturn(Optional.of(t));
        return t;
    }

    private void policy(String priority, int fr, int res) {
        when(sla.findByTenantIdAndPriority(tenant, priority)).thenReturn(Optional.of(DeskSlaPolicy.create(tenant, priority, fr, res)));
    }

    private UpdateTicketRequest priority(String p) { return new UpdateTicketRequest(null, null, null, p, null); }

    @Test
    void raisingThePriorityMovesTheDeadlinesFromCreation() {
        DeskTicket t = ticket(0);
        policy("HIGH", 2, 8);
        service.updateTicket(tenant, t.getId(), priority("HIGH"));
        assertThat(t.getDueAt()).isEqualTo(t.getCreatedAt().plusSeconds(8 * 3600));
        assertThat(t.getFirstResponseDueAt()).isEqualTo(t.getCreatedAt().plusSeconds(2 * 3600));
        assertThat(t.getSlaResolutionHours()).isEqualTo(8);
        assertThat(t.getSlaFirstResponseHours()).isEqualTo(2);
    }

    @Test
    void timeAlreadyAddedForAPauseIsKept() {
        DeskTicket t = ticket(3600); // one hour was added for a pause
        policy("HIGH", 2, 8);
        service.updateTicket(tenant, t.getId(), priority("HIGH"));
        assertThat(t.getDueAt()).isEqualTo(t.getCreatedAt().plusSeconds(9 * 3600));
    }

    @Test
    void firstResponseDeadlineIsKeptOnceTheTicketHasBeenAnswered() {
        DeskTicket t = ticket(0);
        Instant before = t.getFirstResponseDueAt();
        t.recordFirstResponse();
        policy("URGENT", 1, 4);
        service.updateTicket(tenant, t.getId(), priority("URGENT"));
        assertThat(t.getFirstResponseDueAt()).isEqualTo(before);
        assertThat(t.getDueAt()).isEqualTo(t.getCreatedAt().plusSeconds(4 * 3600));
    }

    @Test
    void aResolvedTicketKeepsItsDeadlines() {
        DeskTicket t = ticket(0);
        Instant due = t.getDueAt();
        t.resolve();
        policy("HIGH", 2, 8);
        service.updateTicket(tenant, t.getId(), priority("HIGH"));
        assertThat(t.getDueAt()).isEqualTo(due);
        assertThat(t.getSlaResolutionHours()).isEqualTo(24);
        assertThat(t.getPriority()).isEqualTo("HIGH");
    }

    @Test
    void aPriorityWithoutAPolicyChangesNothingElse() {
        DeskTicket t = ticket(0);
        Instant due = t.getDueAt();
        when(sla.findByTenantIdAndPriority(tenant, "LOW")).thenReturn(Optional.empty());
        service.updateTicket(tenant, t.getId(), priority("LOW"));
        assertThat(t.getDueAt()).isEqualTo(due);
    }

    @Test
    void overdueFirstResponseIsFlaggedAndCountsAsABreach() {
        DeskTicket t = ticket(0);
        t.applySla(Instant.now().minusSeconds(60), t.getDueAt(), 4, 24, false);
        when(tickets.findSlaBreaches(any())).thenReturn(List.of());
        when(tickets.findFirstResponseBreaches(any())).thenReturn(List.of(t));
        service.checkSlaBreaches();
        assertThat(t.isFirstResponseBreached()).isTrue();
        assertThat(t.isSlaBreached()).isTrue();
    }

    @Test
    void calendarIsValidatedBeforeSaving() {
        List<BusinessCalendarDto.Holiday> none = List.of();
        assertBad(new BusinessCalendarDto("Not/AZone", "08:00", "17:00", List.of("MON"), true, none));
        assertBad(new BusinessCalendarDto("Africa/Johannesburg", "17:00", "08:00", List.of("MON"), true, none));
        assertBad(new BusinessCalendarDto("Africa/Johannesburg", "8am", "17:00", List.of("MON"), true, none));
        assertBad(new BusinessCalendarDto("Africa/Johannesburg", "08:00", "17:00", List.of(), true, none));
        assertBad(new BusinessCalendarDto("Africa/Johannesburg", "08:00", "17:00", List.of("FUNDAY"), true, none));
        assertBad(new BusinessCalendarDto("Africa/Johannesburg", "08:00", "17:00", List.of("MON"), true,
                List.of(new BusinessCalendarDto.Holiday(null, "No date"))));
        verify(jdbc, never()).update(anyString(), any(Object[].class));
    }

    private void assertBad(BusinessCalendarDto dto) {
        assertThatThrownBy(() -> service.updateBusinessCalendar(tenant, dto))
                .isInstanceOfSatisfying(HandyFlowException.class, e -> {
                    assertThat(e.getErrorCode()).isEqualTo("DESK_INVALID_INPUT");
                    assertThat(e.getStatus()).isEqualTo(HttpStatus.BAD_REQUEST);
                });
    }

    @Test
    void warningRulesAreValidated() {
        for (var bad : List.of(
                new za.co.handyflow.platform.desk.dto.EscalationRuleDto("NOPE", 80, "ADMIN"),
                new za.co.handyflow.platform.desk.dto.EscalationRuleDto("RESOLUTION", 0, "ADMIN"),
                new za.co.handyflow.platform.desk.dto.EscalationRuleDto("RESOLUTION", 100, "ADMIN"),
                new za.co.handyflow.platform.desk.dto.EscalationRuleDto("RESOLUTION", 80, "EVERYONE"))) {
            assertThatThrownBy(() -> service.updateEscalationRules(tenant, List.of(bad)))
                    .isInstanceOfSatisfying(HandyFlowException.class, e -> assertThat(e.getErrorCode()).isEqualTo("DESK_INVALID_INPUT"));
        }
        var dup = List.of(new za.co.handyflow.platform.desk.dto.EscalationRuleDto("RESOLUTION", 80, "ADMIN"),
                new za.co.handyflow.platform.desk.dto.EscalationRuleDto("resolution", 80, "ASSIGNEE"));
        assertThatThrownBy(() -> service.updateEscalationRules(tenant, dup)).isInstanceOf(HandyFlowException.class);
        verify(jdbc, never()).update(anyString(), any(Object[].class));
    }

    @Test
    void breachesAreRecordedInTheSlaHistory() {
        DeskTicket t = ticket(0);
        when(tickets.findSlaBreaches(any())).thenReturn(List.of(t));
        when(tickets.findFirstResponseBreaches(any())).thenReturn(List.of());
        service.checkSlaBreaches();
        verify(jdbc).update(contains("desk_sla_events"), any(Object[].class));
        assertThat(t.isSlaBreached()).isTrue();
    }
}
