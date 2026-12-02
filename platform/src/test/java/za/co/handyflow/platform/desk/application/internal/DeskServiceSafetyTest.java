package za.co.handyflow.platform.desk.application.internal;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.dao.EmptyResultDataAccessException;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import za.co.handyflow.platform.audittrail.application.AuditTrailFacade;
import za.co.handyflow.platform.desk.domain.model.DeskTicket;
import za.co.handyflow.platform.desk.domain.repository.*;
import za.co.handyflow.platform.desk.dto.CreateTicketRequest;
import za.co.handyflow.platform.desk.dto.DeskAddCommentRequest;
import za.co.handyflow.platform.shared.EmailService;
import za.co.handyflow.platform.shared.HandyFlowException;
import za.co.handyflow.platform.shared.TenantId;

import java.time.Instant;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

/** Safety rules added in patch 0273. Mocks only; no database. */
class DeskServiceSafetyTest {

    DeskTicketRepository tickets = mock(DeskTicketRepository.class);
    DeskCommentRepository comments = mock(DeskCommentRepository.class);
    DeskCategoryRepository categories = mock(DeskCategoryRepository.class);
    DeskSlaPolicyRepository sla = mock(DeskSlaPolicyRepository.class);
    EmailService email = mock(EmailService.class);
    JdbcTemplate jdbc = mock(JdbcTemplate.class);
    AuditTrailFacade audit = mock(AuditTrailFacade.class);
    DeskService service;
    TenantId tenant = TenantId.generate();

    @BeforeEach
    void setUp() {
        service = new DeskService(tickets, comments, categories, sla, email, jdbc, audit);
        when(tickets.save(any())).thenAnswer(i -> i.getArgument(0));
        when(comments.save(any())).thenAnswer(i -> i.getArgument(0));
    }

    private DeskTicket ticket() {
        return DeskTicket.create(tenant, "TKT-0001", "HELPDESK", "Ann", "ann@example.com", null, null,
                "Printer <b>down</b>", "Broken", null, "NORMAL", Instant.now().plusSeconds(3600), null);
    }

    @Test
    void customerReplyToAClosedTicketStartsALinkedFollowUpAndLeavesTheOldTicketClosed() {
        DeskTicket t = ticket();
        t.close();
        when(tickets.findByPublicToken(t.getPublicToken())).thenReturn(Optional.of(t));
        java.util.List<DeskTicket> saved = new java.util.ArrayList<>();
        when(tickets.save(any())).thenAnswer(i -> { saved.add(i.getArgument(0)); return i.getArgument(0); });
        when(tickets.findByIdAndTenantId(any(), eq(tenant))).thenAnswer(i -> saved.stream()
                .filter(x -> x.getId().equals(i.getArgument(0))).findFirst());

        var result = service.addCustomerComment(t.getPublicToken(), new DeskAddCommentRequest("still broken", false, "Ann"));

        assertThat(result.followUpCreated()).isTrue();
        assertThat(result.reopened()).isFalse();
        assertThat(result.followUpNumber()).startsWith("HD-");
        assertThat(t.getStatus()).isEqualTo("CLOSED");
        DeskTicket child = saved.stream().filter(x -> x != t).findFirst().orElseThrow();
        assertThat(child.getParentTicketId()).isEqualTo(t.getId());
        assertThat(child.getSubject()).startsWith("Follow-up: ");
        assertThat(child.getDescription()).contains("TKT-0001").contains("still broken");
    }

    @Test
    void customerReplyToARecentlyResolvedTicketReopensIt() {
        DeskTicket t = ticket();
        t.resolve();
        when(tickets.findByPublicToken(t.getPublicToken())).thenReturn(Optional.of(t));

        var result = service.addCustomerComment(t.getPublicToken(), new DeskAddCommentRequest("not fixed", false, "Ann"));

        assertThat(result.reopened()).isTrue();
        assertThat(t.getStatus()).isEqualTo("IN_PROGRESS");
        assertThat(t.getResolvedAt()).isNull();
        assertThat(t.getReopenCount()).isEqualTo(1);
        verify(jdbc).update(contains("desk_reopen_events"), any(Object[].class));
        verify(audit).record(any(), eq("DESK_TICKET_REOPENED"), anyString(), any(), any(), any());
    }

    @Test
    void aRepeatedDeliveryOfTheSameReplyDoesNotReopenTwice() {
        DeskTicket t = ticket();
        t.resolve();
        when(tickets.findByPublicToken(t.getPublicToken())).thenReturn(Optional.of(t));
        when(jdbc.queryForObject(contains("desk_comments"), eq(Integer.class), any(Object[].class))).thenReturn(1);

        var result = service.addCustomerComment(t.getPublicToken(), new DeskAddCommentRequest("not fixed", false, "Ann"));

        assertThat(result.reopened()).isFalse();
        assertThat(t.getStatus()).isEqualTo("RESOLVED");
        verify(comments, never()).save(any());
    }

    @Test
    void replyToAnOpenTicketJustJoinsTheThread() {
        DeskTicket t = ticket();
        when(tickets.findByPublicToken(t.getPublicToken())).thenReturn(Optional.of(t));
        var result = service.addCustomerComment(t.getPublicToken(), new DeskAddCommentRequest("any news?", false, "Ann"));
        assertThat(result.reopened()).isFalse();
        assertThat(result.followUpCreated()).isFalse();
        verify(comments).save(any());
    }

    @Test
    void customerReplyIsEscapedInTheStaffEmail() {
        DeskTicket t = ticket();
        when(tickets.findByPublicToken(t.getPublicToken())).thenReturn(Optional.of(t));
        when(jdbc.queryForObject(anyString(), eq(String.class), any(Object[].class))).thenReturn("team@example.com");

        service.addCustomerComment(t.getPublicToken(),
                new DeskAddCommentRequest("<script>alert(1)</script>\nsecond", false, "<img src=x>"));

        ArgumentCaptor<String> body = ArgumentCaptor.forClass(String.class);
        verify(email).send(eq("team@example.com"), anyString(), body.capture());
        assertThat(body.getValue()).doesNotContain("<script>").doesNotContain("<img").doesNotContain("<b>down");
        assertThat(body.getValue()).contains("&lt;script&gt;").contains("&lt;img src=x&gt;").contains("<br/>");
    }

    @Test
    void closeOnAClosedTicketIsRefused() {
        DeskTicket t = ticket();
        t.close();
        when(tickets.findByIdAndTenantId(t.getId(), tenant)).thenReturn(Optional.of(t));
        assertThatThrownBy(() -> service.updateStatus(tenant, t.getId(), "close"))
                .isInstanceOfSatisfying(HandyFlowException.class, e -> {
                    assertThat(e.getErrorCode()).isEqualTo("DESK_INVALID_TRANSITION");
                    assertThat(e.getStatus()).isEqualTo(HttpStatus.CONFLICT);
                });
        verify(audit, never()).record(any(), anyString(), anyString(), any(), any(), any());
    }

    @Test
    void validTransitionIsAuditedWithBeforeAndAfter() {
        DeskTicket t = ticket();
        when(tickets.findByIdAndTenantId(t.getId(), tenant)).thenReturn(Optional.of(t));
        service.updateStatus(tenant, t.getId(), "START");
        assertThat(t.getStatus()).isEqualTo("IN_PROGRESS");
        verify(audit).record(eq(tenant), eq("DESK_TICKET_STATUS_CHANGED"), eq("DESK_TICKET"), eq(t.getId()), any(), any());
    }

    @Test
    void staffCreateRefusesAnUnknownPriorityBeforeTouchingTheDatabase() {
        CreateTicketRequest req = new CreateTicketRequest("HELPDESK", "Ann", null, null, null, "S", "D", null, "SUPER", null);
        assertThatThrownBy(() -> service.createTicket(tenant, UUID.randomUUID(), req))
                .isInstanceOfSatisfying(HandyFlowException.class, e -> assertThat(e.getErrorCode()).isEqualTo("DESK_INVALID_INPUT"));
        verify(tickets, never()).save(any());
    }

    @Test
    void assigningToAUserOutsideTheTenantIsRefused() {
        DeskTicket t = ticket();
        when(tickets.findByIdAndTenantId(t.getId(), tenant)).thenReturn(Optional.of(t));
        when(jdbc.queryForObject(anyString(), eq(Integer.class), any(Object[].class))).thenReturn(0);
        assertThatThrownBy(() -> service.assignTicket(tenant, t.getId(), UUID.randomUUID()))
                .isInstanceOfSatisfying(HandyFlowException.class, e -> assertThat(e.getErrorCode()).isEqualTo("DESK_ASSIGNEE_INVALID"));
        assertThat(t.getAssignedTo()).isNull();
    }

    @Test
    void unknownCompanySlugIsNotFoundButBadInputIsNot404() {
        when(jdbc.queryForObject(anyString(), eq(String.class), any(Object[].class))).thenThrow(new EmptyResultDataAccessException(1));
        CreateTicketRequest ok = new CreateTicketRequest(null, "Ann", null, null, null, "S", "D", null, null, null);
        assertThatThrownBy(() -> service.createPublicTicketBySlug("nope", ok))
                .isInstanceOfSatisfying(HandyFlowException.class, e -> assertThat(e.getStatus()).isEqualTo(HttpStatus.NOT_FOUND));

        when(jdbc.queryForObject(anyString(), eq(String.class), any(Object[].class))).thenReturn(tenant.getValue().toString());
        CreateTicketRequest bad = new CreateTicketRequest(null, "Ann", "bad-email", null, null, "S", "D", null, null, null);
        assertThatThrownBy(() -> service.createPublicTicketBySlug("acme", bad))
                .isInstanceOfSatisfying(HandyFlowException.class, e -> assertThat(e.getStatus()).isEqualTo(HttpStatus.BAD_REQUEST));
    }

    @Test
    void impactAndUrgencySetThePriority() {
        // default profile (no settings row) and no matrix overrides
        when(jdbc.queryForObject(anyString(), eq(Integer.class), any(Object[].class))).thenReturn(1);
        when(jdbc.queryForObject(anyString(), eq(String.class), any(Object[].class))).thenReturn("x");
        CreateTicketRequest req = new CreateTicketRequest("HELPDESK", "Ann", null, null, null, "S", "D", null, null, null,
                "COMPLAINT", "HIGH", "HIGH", null);
        var res = service.createTicket(tenant, UUID.randomUUID(), req);
        assertThat(res.priority()).isEqualTo("URGENT");
        assertThat(res.ticketType()).isEqualTo("COMPLAINT");
        assertThat(res.priorityOverridden()).isFalse();
    }

    @Test
    void overridingTheCalculatedPriorityNeedsAReasonAndIsRecorded() {
        when(jdbc.queryForObject(anyString(), eq(Integer.class), any(Object[].class))).thenReturn(1);
        when(jdbc.queryForObject(anyString(), eq(String.class), any(Object[].class))).thenReturn("x");
        CreateTicketRequest noReason = new CreateTicketRequest("HELPDESK", "Ann", null, null, null, "S", "D", null, "LOW", null,
                null, "HIGH", "HIGH", null);
        assertThatThrownBy(() -> service.createTicket(tenant, UUID.randomUUID(), noReason))
                .isInstanceOfSatisfying(HandyFlowException.class,
                        e -> assertThat(e.getErrorCode()).isEqualTo("DESK_OVERRIDE_REASON_REQUIRED"));

        CreateTicketRequest withReason = new CreateTicketRequest("HELPDESK", "Ann", null, null, null, "S", "D", null, "LOW", null,
                null, "HIGH", "HIGH", "Customer confirmed it can wait");
        var res = service.createTicket(tenant, UUID.randomUUID(), withReason);
        assertThat(res.priority()).isEqualTo("LOW");
        assertThat(res.priorityOverridden()).isTrue();
        assertThat(res.priorityOverrideReason()).isEqualTo("Customer confirmed it can wait");
    }

    @Test
    void impactWithoutUrgencyAndTypesOutsideTheProfileAreRefused() {
        CreateTicketRequest half = new CreateTicketRequest("HELPDESK", "Ann", null, null, null, "S", "D", null, null, null,
                null, "HIGH", null, null);
        assertThatThrownBy(() -> service.createTicket(tenant, UUID.randomUUID(), half))
                .isInstanceOfSatisfying(HandyFlowException.class, e -> assertThat(e.getErrorCode()).isEqualTo("DESK_INVALID_INPUT"));

        CreateTicketRequest access = new CreateTicketRequest("HELPDESK", "Ann", null, null, null, "S", "D", null, null, null,
                "ACCESS", null, null, null); // not offered by the default business profile
        assertThatThrownBy(() -> service.createTicket(tenant, UUID.randomUUID(), access))
                .isInstanceOfSatisfying(HandyFlowException.class, e -> assertThat(e.getErrorCode()).isEqualTo("DESK_TYPE_NOT_ALLOWED"));
    }

    // ── 0287: customer check and confidential at creation ─────────────────────

    private void stubLookupsFound() {
        when(jdbc.queryForObject(anyString(), eq(Integer.class), any(Object[].class))).thenReturn(1);
        when(jdbc.queryForObject(anyString(), eq(String.class), any(Object[].class))).thenReturn("x");
    }

    @Test
    void aCustomerFromAnotherCompanyIsRefused() {
        stubLookupsFound();
        when(jdbc.queryForObject(contains("FROM customers"), eq(Integer.class), any(Object[].class))).thenReturn(0);
        CreateTicketRequest req = new CreateTicketRequest("HELPDESK", "Ann", null, null, UUID.randomUUID(), "S", "D", null, null, null);
        assertThatThrownBy(() -> service.createTicket(tenant, UUID.randomUUID(), req))
                .isInstanceOfSatisfying(HandyFlowException.class, e -> assertThat(e.getErrorCode()).isEqualTo("DESK_CUSTOMER_INVALID"));
        verify(tickets, never()).save(any());
    }

    @Test
    void staffCanRaiseAConfidentialTicketAndItIsNotAnnouncedToTheSharedInbox() {
        stubLookupsFound();
        UUID other = UUID.randomUUID();
        CreateTicketRequest req = new CreateTicketRequest("INTERNAL", "Ann", null, null, null, "Grievance", "D", null, null, null,
                null, null, null, null, true, "HR", java.util.List.of(other));
        var res = service.createTicket(tenant, UUID.randomUUID(), req);
        assertThat(res.restricted()).isTrue();
        assertThat(res.restrictionCategory()).isEqualTo("HR");
        verify(jdbc).update(contains("INSERT INTO desk_ticket_access"), any(), any(), eq(other), any());
        verifyNoInteractions(email);
    }

    @Test
    void confidentialNeedsACategory() {
        stubLookupsFound();
        CreateTicketRequest req = new CreateTicketRequest("INTERNAL", "Ann", null, null, null, "S", "D", null, null, null,
                null, null, null, null, true, null, null);
        assertThatThrownBy(() -> service.createTicket(tenant, UUID.randomUUID(), req))
                .isInstanceOfSatisfying(HandyFlowException.class, e -> assertThat(e.getErrorCode()).isEqualTo("DESK_INVALID_INPUT"));
        verify(tickets, never()).save(any());
    }

    @Test
    void aPortalCustomerCannotMakeATicketConfidential() {
        stubLookupsFound();
        CreateTicketRequest req = new CreateTicketRequest("HELPDESK", "Ann", null, null, null, "S", "D", null, null, null,
                null, null, null, null, true, "HR", null);
        var res = service.createTicket(tenant, null, req);
        assertThat(res.restricted()).isFalse();
    }

    // ── 0288: type filter and category admin ──────────────────────────────────

    @Test
    void ticketTypeFilterIsPassedToTheVisibleQueryInCapitals() {
        when(tickets.findVisible(any(), any(), any(), any(), any(), anyBoolean(), anyBoolean(), any(), any()))
                .thenReturn(org.springframework.data.domain.Page.empty());
        service.getTickets(tenant, null, null, null, " complaint ", org.springframework.data.domain.Pageable.unpaged());
        verify(tickets).findVisible(eq(tenant), isNull(), isNull(), isNull(), eq("COMPLAINT"), anyBoolean(), anyBoolean(), any(), any());
        service.getTickets(tenant, null, null, null, "  ", org.springframework.data.domain.Pageable.unpaged());
        verify(tickets).findVisible(eq(tenant), isNull(), isNull(), isNull(), isNull(), anyBoolean(), anyBoolean(), any(), any());
    }

    private za.co.handyflow.platform.desk.domain.model.DeskCategory category(TenantId t) {
        return za.co.handyflow.platform.desk.domain.model.DeskCategory.create(t, "Billing", null, null, 0);
    }

    @Test
    void renamingToAnExistingNameIsRefused() {
        var cat = category(tenant);
        when(categories.findById(cat.getId())).thenReturn(Optional.of(cat));
        when(jdbc.queryForObject(contains("LOWER(name)"), eq(Integer.class), any(Object[].class))).thenReturn(1);
        var req = new za.co.handyflow.platform.desk.dto.UpdateCategoryRequest("Sales", null, null, 0, true);
        assertThatThrownBy(() -> service.updateCategory(tenant, cat.getId(), req))
                .isInstanceOfSatisfying(HandyFlowException.class, e -> assertThat(e.getErrorCode()).isEqualTo("DESK_CATEGORY_DUPLICATE"));
        verify(categories, never()).save(any());
    }

    @Test
    void aCategoryOfAnotherCompanyIsNotFound() {
        var cat = category(TenantId.generate());
        when(categories.findById(cat.getId())).thenReturn(Optional.of(cat));
        var req = new za.co.handyflow.platform.desk.dto.UpdateCategoryRequest("Sales", null, null, 0, true);
        assertThatThrownBy(() -> service.updateCategory(tenant, cat.getId(), req))
                .isInstanceOfSatisfying(HandyFlowException.class, e -> assertThat(e.getStatus()).isEqualTo(HttpStatus.NOT_FOUND));
    }

    @Test
    void invalidCategoryDetailsAreRefusedBeforeAnyLookup() {
        var req = new za.co.handyflow.platform.desk.dto.CreateCategoryRequest("Billing", null, "blue", 0);
        assertThatThrownBy(() -> service.createCategory(tenant, req)).isInstanceOf(HandyFlowException.class);
        verify(categories, never()).save(any());
    }
}
