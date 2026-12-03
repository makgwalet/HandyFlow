package za.co.handyflow.platform.recruitmentagency.application.internal;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import za.co.handyflow.platform.recruitmentagency.domain.model.*;
import za.co.handyflow.platform.recruitmentagency.domain.repository.*;
import za.co.handyflow.platform.recruitmentagency.dto.PortalTimesheetDtos.PortalTimesheet;
import za.co.handyflow.platform.shared.HandyFlowException;
import za.co.handyflow.platform.shared.PortalUserRepository;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.*;

/** A client answers only for its own temps, in the grant's tenant, and never sees what anyone is paid or billed. */
class RecruitmentAgencyPortalTimesheetServiceTest {

    private final RecPortalAccessGrantRepository grants = mock(RecPortalAccessGrantRepository.class);
    private final RecAgencyTempAssignmentRepository assignments = mock(RecAgencyTempAssignmentRepository.class);
    private final RecAgencyTimesheetRepository timesheets = mock(RecAgencyTimesheetRepository.class);
    private final RecAgencyCandidateRepository candidates = mock(RecAgencyCandidateRepository.class);
    private final PortalUserRepository portalUsers = mock(PortalUserRepository.class);
    private final RecruitmentAgencyPortalTimesheetService service =
            new RecruitmentAgencyPortalTimesheetService(grants, assignments, timesheets, candidates, portalUsers);

    private final UUID user = UUID.randomUUID(), tenant = UUID.randomUUID(), clientId = UUID.randomUUID(), candidateId = UUID.randomUUID();
    private RecAgencyTempAssignment mine, other;
    private RecAgencyTimesheet week, otherWeek;

    private static List<BigDecimal> eight() {
        return List.of(new BigDecimal("8"), BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO);
    }

    private RecAgencyTempAssignment assignment(UUID client) {
        return RecAgencyTempAssignment.create(tenant, client, candidateId, "Packer", LocalDate.of(2026, 11, 1), null,
                new BigDecimal("50"), new BigDecimal("80"), new BigDecimal("45"), new BigDecimal("1.5"), new BigDecimal("1.5"), null, "Rec");
    }

    private RecAgencyTimesheet submitted(RecAgencyTempAssignment a) {
        var t = RecAgencyTimesheet.start(tenant, a.getId(), LocalDate.of(2026, 11, 23));
        t.saveHours(eight(), "note");
        t.submit();
        return t;
    }

    @BeforeEach
    void setUp() {
        RecPortalAccessGrant grant = mock(RecPortalAccessGrant.class);
        when(grant.getTenantId()).thenReturn(tenant);
        when(grant.getInviteEmail()).thenReturn("pat@client.co.za");
        when(grants.findActiveGrant(user, clientId)).thenReturn(Optional.of(grant));
        mine = assignment(clientId);
        other = assignment(UUID.randomUUID());
        week = submitted(mine);
        otherWeek = submitted(other);
        RecAgencyCandidate c = mock(RecAgencyCandidate.class);
        when(c.getId()).thenReturn(candidateId);
        when(c.getFullName()).thenReturn("Sipho Dlamini");
        when(candidates.findAllForTenant(tenant)).thenReturn(List.of(c));
        when(candidates.findById(candidateId)).thenReturn(Optional.of(c));
        when(assignments.findForTenant(tenant, "")).thenReturn(List.of(mine, other));
        when(assignments.findByTenantAndId(tenant, mine.getId())).thenReturn(Optional.of(mine));
        when(assignments.findByTenantAndId(tenant, other.getId())).thenReturn(Optional.of(other));
        when(timesheets.findByStatus(tenant, "SUBMITTED")).thenReturn(List.of(week, otherWeek));
        when(timesheets.findById(week.getId())).thenReturn(Optional.of(week));
        when(timesheets.findById(otherWeek.getId())).thenReturn(Optional.of(otherWeek));
        when(portalUsers.findById(user)).thenReturn(Optional.empty());
    }

    @Test
    void aClientSeesOnlyItsOwnTempsWeeks() {
        List<PortalTimesheet> out = service.pending(user, clientId);
        assertThat(out).hasSize(1);
        assertThat(out.get(0).candidateName()).isEqualTo("Sipho Dlamini");
        assertThat(out.get(0).totalHours()).isEqualByComparingTo("8");
    }

    @Test
    void thePortalViewCarriesNoMoney() {
        assertThat(PortalTimesheet.class.getRecordComponents()).extracting(c -> c.getName().toLowerCase())
                .noneMatch(n -> n.contains("pay") || n.contains("bill") || n.contains("amount") || n.contains("rate"));
    }

    @Test
    void confirmingRecordsTheAnswerAgainstTheClientContact() {
        PortalTimesheet out = service.confirm(user, clientId, week.getId());
        assertThat(out.clientResponse()).isEqualTo("CONFIRMED");
        assertThat(week.getClientResponseName()).isEqualTo("pat@client.co.za");
        verify(timesheets).save(week);
    }

    @Test
    void disputingNeedsACommentAndIsStored() {
        assertThatThrownBy(() -> service.dispute(user, clientId, week.getId(), " ")).isInstanceOf(IllegalArgumentException.class);
        PortalTimesheet out = service.dispute(user, clientId, week.getId(), "Left at noon on Monday");
        assertThat(out.clientResponse()).isEqualTo("DISPUTED");
        assertThat(out.clientComment()).isEqualTo("Left at noon on Monday");
    }

    @Test
    void anotherClientsWeekLooksLikeItDoesNotExist() {
        assertThatThrownBy(() -> service.confirm(user, clientId, otherWeek.getId())).isInstanceOf(HandyFlowException.class).hasMessageContaining("not found");
        assertThat(otherWeek.getClientResponse()).isNull();
    }

    @Test
    void aWeekInAnotherTenantLooksLikeItDoesNotExist() {
        var foreign = RecAgencyTimesheet.start(UUID.randomUUID(), mine.getId(), LocalDate.of(2026, 11, 23));
        when(timesheets.findById(foreign.getId())).thenReturn(Optional.of(foreign));
        assertThatThrownBy(() -> service.confirm(user, clientId, foreign.getId())).isInstanceOf(HandyFlowException.class);
    }

    @Test
    void withoutAGrantNothingIsReachable() {
        UUID stranger = UUID.randomUUID();
        when(grants.findActiveGrant(stranger, clientId)).thenReturn(Optional.empty());
        assertThatThrownBy(() -> service.pending(stranger, clientId)).isInstanceOf(HandyFlowException.class).hasMessageContaining("access");
        assertThatThrownBy(() -> service.confirm(stranger, clientId, week.getId())).isInstanceOf(HandyFlowException.class);
        verify(timesheets, never()).save(any());
    }
}
