package za.co.handyflow.platform.pos.application.internal;

import org.junit.jupiter.api.Test;
import za.co.handyflow.platform.audittrail.application.AuditTrailFacade;
import za.co.handyflow.platform.crm.CrmFacade;
import za.co.handyflow.platform.crm.CustomerSummary;
import za.co.handyflow.platform.pos.domain.model.PosLoyaltyMember;
import za.co.handyflow.platform.pos.domain.model.PosLoyaltySettings;
import za.co.handyflow.platform.pos.domain.repository.PosLoyaltyMemberRepository;
import za.co.handyflow.platform.pos.domain.repository.PosLoyaltySettingsRepository;
import za.co.handyflow.platform.pos.dto.PosLoyaltyDtos.*;
import za.co.handyflow.platform.shared.HandyFlowException;
import za.co.handyflow.platform.shared.TenantId;

import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;

/** Loyalty enrolment (L1): off by default, needs recorded consent, withdraw keeps history, and a current member is not enrolled twice. */
class PosLoyaltyServiceTest {

    private final PosLoyaltyMemberRepository members = mock(PosLoyaltyMemberRepository.class);
    private final PosLoyaltySettingsRepository settingsRepo = mock(PosLoyaltySettingsRepository.class);
    private final CrmFacade crm = mock(CrmFacade.class);
    private final AuditTrailFacade trail = mock(AuditTrailFacade.class);
    private final PosLoyaltyService service = new PosLoyaltyService(members, settingsRepo, crm, trail);
    private final TenantId tenant = TenantId.generate();
    private final UUID user = UUID.randomUUID(), customer = UUID.randomUUID(), consent = UUID.randomUUID();

    private void on(boolean enabled) {
        PosLoyaltySettings s = PosLoyaltySettings.off(tenant); s.apply(enabled, user);
        when(settingsRepo.findOne(tenant)).thenReturn(Optional.of(s));
    }
    private void customer(boolean blocked) {
        CustomerSummary c = mock(CustomerSummary.class);
        when(c.name()).thenReturn("Thandi"); when(c.isBlocked()).thenReturn(blocked);
        when(crm.findCustomerById(tenant, customer)).thenReturn(Optional.of(c));
    }

    @Test void offByDefault() {
        when(settingsRepo.findOne(tenant)).thenReturn(Optional.empty());
        assertThat(service.settings(tenant).enabled()).isFalse();
        assertThatThrownBy(() -> service.enrol(tenant, customer, user)).isInstanceOf(HandyFlowException.class).hasMessageContaining("not turned on");
        verify(members, never()).save(any());
    }

    @Test void aCustomerWithRecordedConsentIsEnrolledWithTheConsentIdKept() {
        on(true); customer(false);
        when(crm.activeConsentFor(tenant, customer, "LOYALTY")).thenReturn(Optional.of(consent));
        when(members.findByCustomer(tenant, customer)).thenReturn(Optional.empty());
        when(members.save(any(PosLoyaltyMember.class))).thenAnswer(i -> i.getArgument(0));
        MemberView v = service.enrol(tenant, customer, user);
        assertThat(v.status()).isEqualTo("ACTIVE");
        assertThat(v.customerName()).isEqualTo("Thandi");
        assertThat(v.pointsBalance()).isZero();
        verify(members).save(argThat(m -> consent.equals(m.getConsentId()) && customer.equals(m.getCustomerId())));
        verify(trail).record(eq(tenant), eq("POS_LOYALTY_ENROLLED"), eq("POS_LOYALTY_MEMBER"), any(), any(), any());
    }

    @Test void withoutConsentOrWithABlockedOrUnknownCustomerNobodyIsEnrolled() {
        on(true); customer(false);
        when(crm.activeConsentFor(tenant, customer, "LOYALTY")).thenReturn(Optional.empty());
        assertThatThrownBy(() -> service.enrol(tenant, customer, user)).hasMessageContaining("not agreed");
        customer(true);
        when(crm.activeConsentFor(tenant, customer, "LOYALTY")).thenReturn(Optional.of(consent));
        assertThatThrownBy(() -> service.enrol(tenant, customer, user)).hasMessageContaining("blocked");
        when(crm.findCustomerById(tenant, customer)).thenReturn(Optional.empty());
        assertThatThrownBy(() -> service.enrol(tenant, customer, user)).hasMessageContaining("not found");
        assertThatThrownBy(() -> service.enrol(tenant, null, user)).hasMessageContaining("not found");
        verify(members, never()).save(any());
    }

    @Test void enrollingACurrentMemberAgainChangesNothing() {
        on(true); customer(false);
        when(crm.activeConsentFor(tenant, customer, "LOYALTY")).thenReturn(Optional.of(consent));
        PosLoyaltyMember existing = PosLoyaltyMember.enrol(tenant, customer, consent, user);
        when(members.findByCustomer(tenant, customer)).thenReturn(Optional.of(existing));
        assertThat(service.enrol(tenant, customer, user).status()).isEqualTo("ACTIVE");
        verify(members, never()).save(any());
        verifyNoInteractions(trail);
    }

    @Test void aWithdrawnMemberComesBackOnAFreshConsentAndKeepsTheirRecord() {
        on(true); customer(false);
        UUID fresh = UUID.randomUUID();
        when(crm.activeConsentFor(tenant, customer, "LOYALTY")).thenReturn(Optional.of(fresh));
        PosLoyaltyMember m = PosLoyaltyMember.enrol(tenant, customer, consent, user);
        m.withdraw(user, "Left");
        when(members.findByCustomer(tenant, customer)).thenReturn(Optional.of(m));
        when(members.save(any(PosLoyaltyMember.class))).thenAnswer(i -> i.getArgument(0));
        service.enrol(tenant, customer, user);
        assertThat(m.isActive()).isTrue();
        assertThat(m.getConsentId()).isEqualTo(fresh);
        assertThat(m.getWithdrawReason()).isNull();
    }

    @Test void withdrawingNeedsAReasonAndAMemberAndKeepsTheRow() {
        on(true); customer(false);
        PosLoyaltyMember m = PosLoyaltyMember.enrol(tenant, customer, consent, user);
        when(members.findByCustomer(tenant, customer)).thenReturn(Optional.of(m));
        assertThatThrownBy(() -> service.withdraw(tenant, customer, " ", user)).hasMessageContaining("why");
        MemberView v = service.withdraw(tenant, customer, " Asked to leave ", user);
        assertThat(v.status()).isEqualTo("WITHDRAWN");
        assertThat(v.withdrawReason()).isEqualTo("Asked to leave");
        verify(members, never()).delete(any());
        assertThatThrownBy(() -> service.withdraw(tenant, customer, "again", user)).hasMessageContaining("already");
        when(members.findByCustomer(tenant, customer)).thenReturn(Optional.empty());
        assertThatThrownBy(() -> service.withdraw(tenant, customer, "x", user)).hasMessageContaining("not a loyalty member");
    }
}
