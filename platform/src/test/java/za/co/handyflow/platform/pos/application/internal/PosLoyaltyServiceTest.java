package za.co.handyflow.platform.pos.application.internal;

import org.junit.jupiter.api.Test;
import za.co.handyflow.platform.audittrail.application.AuditTrailFacade;
import za.co.handyflow.platform.crm.CrmFacade;
import za.co.handyflow.platform.crm.CustomerSummary;
import za.co.handyflow.platform.pos.domain.model.PosLoyaltyMember;
import za.co.handyflow.platform.pos.domain.model.PosLoyaltySettings;
import za.co.handyflow.platform.pos.domain.model.PosLoyaltyEntry;
import za.co.handyflow.platform.pos.domain.model.PosTransaction;
import za.co.handyflow.platform.pos.domain.repository.PosLoyaltyEntryRepository;
import za.co.handyflow.platform.pos.domain.repository.PosTransactionRepository;
import za.co.handyflow.platform.pos.domain.repository.PosLoyaltyMemberRepository;
import za.co.handyflow.platform.pos.domain.repository.PosLoyaltySettingsRepository;
import za.co.handyflow.platform.pos.dto.PosLoyaltyDtos.*;
import za.co.handyflow.platform.shared.HandyFlowException;
import za.co.handyflow.platform.shared.TenantId;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;

/** Loyalty enrolment (L1): off by default, needs recorded consent, withdraw keeps history, and a current member is not enrolled twice. */
class PosLoyaltyServiceTest {

    private final PosLoyaltyMemberRepository members = mock(PosLoyaltyMemberRepository.class);
    private final PosLoyaltySettingsRepository settingsRepo = mock(PosLoyaltySettingsRepository.class);
    private final CrmFacade crm = mock(CrmFacade.class);
    private final AuditTrailFacade trail = mock(AuditTrailFacade.class);
    private final PosLoyaltyEntryRepository entries = mock(PosLoyaltyEntryRepository.class);
    private final PosTransactionRepository sales = mock(PosTransactionRepository.class);
    private final PosLoyaltyService service = new PosLoyaltyService(members, settingsRepo, crm, trail, entries, sales);
    private final TenantId tenant = TenantId.generate();
    private final UUID user = UUID.randomUUID(), customer = UUID.randomUUID(), consent = UUID.randomUUID();

    private void on(boolean enabled) { on(enabled, null); }
    private void on(boolean enabled, java.math.BigDecimal rate) {
        PosLoyaltySettings s = PosLoyaltySettings.off(tenant); s.apply(enabled, user); s.setEarnRate(rate);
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

    // ── Earning (L2) ──

    private final UUID saleId = UUID.randomUUID(), memberId = UUID.randomUUID();

    private PosTransaction sale(String total, UUID cust, UUID original, boolean completed) {
        PosTransaction t = mock(PosTransaction.class);
        when(t.getTotalAmount()).thenReturn(new java.math.BigDecimal(total)); when(t.getCustomerId()).thenReturn(cust);
        when(t.getOriginalTransactionId()).thenReturn(original); when(t.isCompleted()).thenReturn(completed); when(t.getTransactionNumber()).thenReturn("POS-000042");
        when(sales.findByIdAndTenantId(saleId, tenant)).thenReturn(Optional.of(t));
        return t;
    }

    private PosLoyaltyMember activeMember(long balance) {
        PosLoyaltyMember m = mock(PosLoyaltyMember.class);
        when(m.getId()).thenReturn(memberId); when(m.isActive()).thenReturn(true); when(m.getPointsBalance()).thenReturn(balance);
        when(members.findByCustomer(tenant, customer)).thenReturn(Optional.of(m)); when(members.lockOne(tenant, memberId)).thenReturn(Optional.of(m));
        when(crm.activeConsentFor(tenant, customer, "LOYALTY")).thenReturn(Optional.of(consent));
        return m;
    }

    @Test void aSaleEarnsWholePointsRoundedDownOnceAndTheBalanceMovesWithTheEntry() {
        on(true, new java.math.BigDecimal("1.5"));
        sale("115.50", customer, null, true); activeMember(10);
        when(members.moveBalance(tenant, memberId, 10, 183)).thenReturn(1);          // 115.50 x 1.5 = 173.25 -> 173
        EarnResult r = service.earnForSale(tenant, saleId, user, "Till 1");
        assertThat(r.points()).isEqualTo(173);
        assertThat(r.skipped()).isNull();
        verify(entries).save(argThat(e -> "EARN".equals(e.getEntryType()) && e.getPoints() == 173 && saleId.equals(e.getReferenceId())
                && ("EARN:" + saleId).equals(e.getIdempotencyKey())));
        verify(members).moveBalance(tenant, memberId, 10, 183);
    }

    @Test void aSecondCallForTheSameSaleGivesNothing() {
        on(true, new java.math.BigDecimal("1")); sale("100", customer, null, true); activeMember(0);
        when(entries.findByKey(eq(tenant), eq("EARN:" + saleId))).thenReturn(Optional.of(mock(PosLoyaltyEntry.class)));
        EarnResult r = service.earnForSale(tenant, saleId, user, "A");
        assertThat(r.points()).isZero();
        assertThat(r.skipped()).contains("already earned");
        verify(entries, never()).save(any());
        verify(members, never()).moveBalance(any(), any(), anyLong(), anyLong());
    }

    @Test void whyNoPointsIsSaidAndNothingIsWritten() {
        on(true, new java.math.BigDecimal("1"));
        sale("100", null, null, true);
        assertThat(service.earnForSale(tenant, saleId, user, "A").skipped()).contains("no customer");
        sale("100", customer, UUID.randomUUID(), true);
        assertThat(service.earnForSale(tenant, saleId, user, "A").skipped()).contains("refund");
        sale("100", customer, null, false);
        assertThat(service.earnForSale(tenant, saleId, user, "A").skipped()).contains("not completed");
        sale("100", customer, null, true);
        when(members.findByCustomer(tenant, customer)).thenReturn(Optional.empty());
        assertThat(service.earnForSale(tenant, saleId, user, "A").skipped()).contains("not an active loyalty member");
        activeMember(0);
        when(crm.activeConsentFor(tenant, customer, "LOYALTY")).thenReturn(Optional.empty());
        assertThat(service.earnForSale(tenant, saleId, user, "A").skipped()).contains("consent is no longer on record");
        when(sales.findByIdAndTenantId(saleId, tenant)).thenReturn(Optional.empty());
        assertThat(service.earnForSale(tenant, saleId, user, "A").skipped()).contains("not found");
        verify(entries, never()).save(any());
    }

    @Test void noRateOrProgrammeOffOrTooSmallMeansNoPoints() {
        on(true, null); sale("100", customer, null, true); activeMember(0);
        assertThat(service.earnForSale(tenant, saleId, user, "A").skipped()).contains("No earn rate");
        on(false, new java.math.BigDecimal("1"));
        assertThat(service.earnForSale(tenant, saleId, user, "A").skipped()).contains("not turned on");
        on(true, new java.math.BigDecimal("0.1")); sale("5", customer, null, true); activeMember(0);
        assertThat(service.earnForSale(tenant, saleId, user, "A").skipped()).contains("too small");
        verify(entries, never()).save(any());
    }

    @Test void aBalanceThatChangedUnderTheEntryStopsItSoTheCallerKnows() {
        on(true, new java.math.BigDecimal("1")); sale("100", customer, null, true); activeMember(5);
        when(members.moveBalance(any(), any(), anyLong(), anyLong())).thenReturn(0);
        assertThatThrownBy(() -> service.earnForSale(tenant, saleId, user, "A")).hasMessageContaining("changed");
    }

    @Test void theEarnRateIsCheckedWhenSaved() {
        assertThatThrownBy(() -> service.updateSettings(tenant, new Settings(true, java.math.BigDecimal.ZERO), user)).hasMessageContaining("more than zero");
        assertThatThrownBy(() -> service.updateSettings(tenant, new Settings(true, new java.math.BigDecimal("1001")), user)).hasMessageContaining("1000");
        verify(settingsRepo, never()).save(any());
    }

    // ── Reversal (L4) ──

    private final UUID refundId = UUID.randomUUID();

    private PosTransaction refundOf(String total, boolean completed) {
        PosTransaction r = mock(PosTransaction.class);
        when(r.getId()).thenReturn(refundId); when(r.getOriginalTransactionId()).thenReturn(saleId);
        when(r.getTotalAmount()).thenReturn(new java.math.BigDecimal(total)); when(r.isCompleted()).thenReturn(completed);
        when(sales.findByIdAndTenantId(refundId, tenant)).thenReturn(Optional.of(r));
        when(sales.findByOriginalTransactionIdAndTenantId(saleId, tenant)).thenReturn(List.of(r));
        return r;
    }

    private PosTransaction originalSale(String total) {
        PosTransaction t = mock(PosTransaction.class);
        when(t.getId()).thenReturn(saleId); when(t.getTotalAmount()).thenReturn(new java.math.BigDecimal(total)); when(t.getTransactionNumber()).thenReturn("POS-000042");
        when(sales.findByIdAndTenantId(saleId, tenant)).thenReturn(Optional.of(t));
        return t;
    }

    private PosLoyaltyMember memberWithEarn(long earned, long reversedSoFar, long balance) {
        PosLoyaltyEntry earn = mock(PosLoyaltyEntry.class);
        when(earn.getMemberId()).thenReturn(memberId); when(earn.getPoints()).thenReturn(earned);
        when(entries.findByKey(tenant, "EARN:" + saleId)).thenReturn(Optional.of(earn));
        PosLoyaltyMember m = mock(PosLoyaltyMember.class);
        when(m.getId()).thenReturn(memberId); when(m.getPointsBalance()).thenReturn(balance);
        when(members.lockOne(tenant, memberId)).thenReturn(Optional.of(m));
        when(entries.sumForSale(tenant, memberId, saleId, "REVERSE")).thenReturn(-reversedSoFar);
        return m;
    }

    @Test void aHalfRefundTakesBackHalfThePointsOnceAndMovesTheBalanceWithTheEntry() {
        originalSale("100"); refundOf("50", true); memberWithEarn(173, 0, 200);
        when(members.moveBalance(tenant, memberId, 200, 114)).thenReturn(1);
        ReverseResult r = service.reverseForRefund(tenant, refundId, user, "A");
        assertThat(r.points()).isEqualTo(86);
        verify(entries).save(argThat(e -> "REVERSE".equals(e.getEntryType()) && e.getPoints() == -86 && saleId.equals(e.getReferenceId())
                && ("REVERSE:" + refundId).equals(e.getIdempotencyKey())));
    }

    @Test void theSameRefundCannotTakeBackTwice() {
        originalSale("100"); refundOf("50", true); memberWithEarn(173, 0, 200);
        when(entries.findByKey(tenant, "REVERSE:" + refundId)).thenReturn(Optional.of(mock(PosLoyaltyEntry.class)));
        assertThat(service.reverseForRefund(tenant, refundId, user, "A").skipped()).contains("already");
        verify(entries, never()).save(any());
    }

    @Test void aSaleThatEarnedNothingTakesNothingBack() {
        originalSale("100"); refundOf("100", true);
        when(entries.findByKey(tenant, "EARN:" + saleId)).thenReturn(Optional.empty());
        assertThat(service.reverseForRefund(tenant, refundId, user, "A").skipped()).contains("earned no points");
        verify(entries, never()).save(any());
    }

    @Test void aShortBalanceTakesWhatItCanAndSaysSo() {
        originalSale("100"); refundOf("100", true); memberWithEarn(100, 0, 30);
        when(members.moveBalance(tenant, memberId, 30, 0)).thenReturn(1);
        ReverseResult r = service.reverseForRefund(tenant, refundId, user, "A");
        assertThat(r.points()).isEqualTo(30);
        assertThat(r.shortfall()).isEqualTo(70);
        assertThat(r.skipped()).contains("no longer has enough");
    }

    @Test void aVoidTakesBackEverythingLeftAndOnlyForAVoidedSale() {
        PosTransaction sale = originalSale("100");
        when(sale.isVoided()).thenReturn(false);
        assertThat(service.reverseForVoid(tenant, saleId, user, "A").skipped()).contains("not voided");
        when(sale.isVoided()).thenReturn(true);
        memberWithEarn(173, 86, 500);
        when(members.moveBalance(tenant, memberId, 500, 413)).thenReturn(1);
        assertThat(service.reverseForVoid(tenant, saleId, user, "A").points()).isEqualTo(87);
        verify(entries).save(argThat(e -> ("REVERSE:VOID:" + saleId).equals(e.getIdempotencyKey())));
    }

    @Test void aRefundThatIsNotARefundOrNotFoundIsSaidPlainly() {
        when(sales.findByIdAndTenantId(refundId, tenant)).thenReturn(Optional.empty());
        assertThat(service.reverseForRefund(tenant, refundId, user, "A").skipped()).contains("not found");
        verify(entries, never()).save(any());
    }

    // ── Report (L6) ──

    @Test void theReportCountsPointsOnlyAndShowsDrift() {
        on(true, new java.math.BigDecimal("2"));
        when(entries.sumByTypeBetween(eq(tenant), eq("EARN"), any(), any())).thenReturn(900L);
        when(entries.sumByTypeBetween(eq(tenant), eq("BONUS"), any(), any())).thenReturn(100L);
        when(entries.sumByTypeBetween(eq(tenant), eq("REVERSE"), any(), any())).thenReturn(-250L);
        when(entries.sumByTypeBetween(eq(tenant), eq("REDEEM"), any(), any())).thenReturn(0L);
        when(entries.sumByTypeBetween(eq(tenant), eq("EXPIRE"), any(), any())).thenReturn(0L);
        when(entries.sumByTypeBetween(eq(tenant), eq("ADJUST"), any(), any())).thenReturn(-10L);
        when(members.countByStatus(tenant, "ACTIVE")).thenReturn(12L);
        when(members.countByStatus(tenant, "WITHDRAWN")).thenReturn(2L);
        when(members.outstandingPoints(tenant)).thenReturn(4000L);
        UUID bad = UUID.randomUUID();
        when(entries.membersOutOfBalance(tenant)).thenReturn(List.of(bad));
        Report r = service.report(tenant, null);
        assertThat(r.days()).isEqualTo(30);
        assertThat(r.pointsEarned()).isEqualTo(1000);
        assertThat(r.pointsReversed()).isEqualTo(250);
        assertThat(r.reversedPercent()).isEqualTo(25L);
        assertThat(r.pointsAdjusted()).isEqualTo(-10);
        assertThat(r.activeMembers()).isEqualTo(12);
        assertThat(r.pointsOutstanding()).isEqualTo(4000);
        assertThat(r.outOfBalance()).isEqualTo(1);
        assertThat(r.outOfBalanceMembers()).containsExactly(bad);
    }

    @Test void aSillyPeriodIsRefused() {
        assertThatThrownBy(() -> service.report(tenant, 0)).hasMessageContaining("between 1 and 366");
        assertThatThrownBy(() -> service.report(tenant, 1000)).hasMessageContaining("366");
    }
}
