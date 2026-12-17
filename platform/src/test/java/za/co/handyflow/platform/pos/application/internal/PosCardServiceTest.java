package za.co.handyflow.platform.pos.application.internal;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import za.co.handyflow.platform.audittrail.application.AuditTrailFacade;
import za.co.handyflow.platform.pos.domain.model.PosCard;
import za.co.handyflow.platform.pos.domain.model.PosCardEntry;
import za.co.handyflow.platform.pos.domain.model.PosCardSettings;
import za.co.handyflow.platform.pos.domain.repository.PosCardEntryRepository;
import za.co.handyflow.platform.pos.domain.repository.PosCardRepository;
import za.co.handyflow.platform.pos.domain.repository.PosCardSettingsRepository;
import za.co.handyflow.platform.pos.dto.PosCardDtos.*;
import za.co.handyflow.platform.shared.HandyFlowException;
import za.co.handyflow.platform.shared.TenantId;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;

/** Issue, activate, cancel and look up (G3): off by default, the code shown once and never stored or audited, wrong codes lock the caller. */
class PosCardServiceTest {

    private final PosCardRepository cards = mock(PosCardRepository.class);
    private final PosCardEntryRepository entries = mock(PosCardEntryRepository.class);
    private final PosCardSettingsRepository settingsRepo = mock(PosCardSettingsRepository.class);
    private final AuditTrailFacade trail = mock(AuditTrailFacade.class);
    private final TenantId tenant = TenantId.generate();
    private final UUID user = UUID.randomUUID();
    private PosCardService service;

    private static BigDecimal d(String s) { return new BigDecimal(s); }

    @BeforeEach void setUp() {
        service = new PosCardService(cards, entries, settingsRepo, trail, "test-secret");
        turnOn(null, null, null);
    }

    private void turnOn(BigDecimal maxSingle, BigDecimal maxDaily, Integer expiryMonths) {
        PosCardSettings s = PosCardSettings.off(tenant);
        s.apply(true, 3, 15, maxSingle, maxDaily, expiryMonths, user);
        when(settingsRepo.findOne(tenant)).thenReturn(Optional.of(s));
    }

    private PosCard card(String status, String balance, Instant expires) {
        PosCard c = mock(PosCard.class);
        UUID id = UUID.randomUUID();
        when(c.getId()).thenReturn(id); when(c.getStatus()).thenReturn(status); when(c.getBalance()).thenReturn(d(balance));
        when(c.getFaceValue()).thenReturn(d("100")); when(c.getKind()).thenReturn("GIFT_CARD"); when(c.getLastFour()).thenReturn("4T8B");
        when(c.getExpiresAt()).thenReturn(expires);
        when(cards.lockOne(tenant, id)).thenReturn(Optional.of(c)); when(cards.findOne(tenant, id)).thenReturn(Optional.of(c));
        return c;
    }

    @Test void offByDefaultEverythingIsRefused() {
        when(settingsRepo.findOne(tenant)).thenReturn(Optional.empty());
        assertThatThrownBy(() -> service.issue(tenant, "GIFT_CARD", d("50"), null, null, null, user, "A")).isInstanceOf(HandyFlowException.class).hasMessageContaining("not turned on");
        assertThatThrownBy(() -> service.lookup(tenant, user, "GC-AAAA-BBBB-CCCC")).isInstanceOf(HandyFlowException.class);
        verify(cards, never()).saveAndFlush(any());
    }

    @Test void cardsCannotBeTurnedOnWithoutTheLockNumbersOrTheServerSecret() {
        assertThatThrownBy(() -> service.updateSettings(tenant, new Settings(true, null, null, null, null, null), user)).hasMessageContaining("before turning gift cards on");
        PosCardService noSecret = new PosCardService(cards, entries, settingsRepo, trail, " ");
        assertThatThrownBy(() -> noSecret.updateSettings(tenant, new Settings(true, 3, 15, null, null, null), user)).hasMessageContaining("code secret");
        verify(settingsRepo, never()).save(any());
    }

    @Test void issuingMakesAPendingCardWithAnIssueEntryAndShowsTheCodeOnce() {
        when(cards.issuedSince(eq(tenant), any())).thenReturn(BigDecimal.ZERO);
        when(cards.findByHash(eq(tenant), anyString())).thenReturn(Optional.empty());
        when(cards.saveAndFlush(any(PosCard.class))).thenAnswer(i -> i.getArgument(0));
        when(cards.moveBalance(eq(tenant), any(), eq(BigDecimal.ZERO), eq(d("100")))).thenReturn(1);
        PosCard stored = card("PENDING", "100", null);
        when(cards.findOne(eq(tenant), any())).thenReturn(Optional.of(stored));

        Issued out = service.issue(tenant, "GIFT_CARD", d("100"), null, UUID.randomUUID(), null, user, "Till 1");

        assertThat(out.code()).matches("GC-[0-9A-Z]{4}-[0-9A-Z]{4}-[0-9A-Z]{4}");
        assertThat(out.card().maskedCode()).doesNotContain(out.code()).endsWith("4T8B");
        assertThat(out.card().spendable()).isFalse();                                   // pending until activated
        ArgumentCaptor<PosCard> saved = ArgumentCaptor.forClass(PosCard.class);
        verify(cards).saveAndFlush(saved.capture());
        assertThat(saved.getValue().getCodeHash()).hasSize(64).isNotEqualTo(out.code());
        ArgumentCaptor<PosCardEntry> entry = ArgumentCaptor.forClass(PosCardEntry.class);
        verify(entries).save(entry.capture());
        assertThat(entry.getValue().getEntryType()).isEqualTo("ISSUE");
        assertThat(entry.getValue().getAmount()).isEqualByComparingTo("100");
    }

    @Test void theCodeNeverReachesTheAuditTrail() {
        when(cards.issuedSince(eq(tenant), any())).thenReturn(BigDecimal.ZERO);
        when(cards.findByHash(eq(tenant), anyString())).thenReturn(Optional.empty());
        when(cards.saveAndFlush(any(PosCard.class))).thenAnswer(i -> i.getArgument(0));
        when(cards.moveBalance(eq(tenant), any(), any(), any())).thenReturn(1);
        when(cards.findOne(eq(tenant), any())).thenReturn(Optional.of(card("PENDING", "100", null)));
        Issued out = service.issue(tenant, "GIFT_CARD", d("100"), null, null, null, user, "Till 1");
        ArgumentCaptor<Map<String, ?>> after = ArgumentCaptor.forClass(Map.class);
        verify(trail).record(eq(tenant), eq("POS_CARD_ISSUED"), eq("POS_CARD"), any(), any(), after.capture());
        assertThat(after.getValue().toString()).doesNotContain(out.code()).doesNotContain(out.code().replace("-", ""));
        assertThat(after.getValue()).containsKey("lastFour").doesNotContainKeys("code", "codeHash");
    }

    @Test void limitsAndStoreCreditRulesApplyAtIssue() {
        turnOn(d("500"), d("1000"), null);
        when(cards.issuedSince(eq(tenant), any())).thenReturn(d("900"));
        assertThatThrownBy(() -> service.issue(tenant, "GIFT_CARD", d("501"), null, null, null, user, "A")).hasMessageContaining("most one card");
        assertThatThrownBy(() -> service.issue(tenant, "GIFT_CARD", d("200"), null, null, null, user, "A")).hasMessageContaining("daily limit");
        assertThatThrownBy(() -> service.issue(tenant, "STORE_CREDIT", d("50"), null, null, null, user, "A")).hasMessageContaining("customer");
        verify(cards, never()).saveAndFlush(any());
    }

    @Test void activatingWorksOnceAndOnlyOnAPendingCard() {
        PosCard pending = card("PENDING", "100", null);
        when(cards.activate(eq(tenant), eq(pending.getId()), any())).thenReturn(1);
        service.activate(tenant, pending.getId(), user, "A");
        verify(entries).save(argThat(e -> "ACTIVATE".equals(e.getEntryType()) && e.getAmount().signum() == 0));
        PosCard active = card("ACTIVE", "100", null);
        assertThatThrownBy(() -> service.activate(tenant, active.getId(), user, "A")).hasMessageContaining("has not been activated");
        verify(cards, never()).activate(eq(tenant), eq(active.getId()), any());
    }

    @Test void cancellingNeedsAReasonAndTakesOffExactlyWhatRemains() {
        PosCard c = card("ACTIVE", "62.50", null);
        assertThatThrownBy(() -> service.cancel(tenant, c.getId(), " ", user, "A")).hasMessageContaining("why");
        verify(entries, never()).save(any());
        when(cards.cancel(eq(tenant), eq(c.getId()), eq(user), any(), eq("Lost"))).thenReturn(1);
        service.cancel(tenant, c.getId(), " Lost ", user, "A");
        verify(entries).save(argThat(e -> "CANCEL".equals(e.getEntryType()) && e.getAmount().compareTo(d("-62.50")) == 0 && "Lost".equals(e.getReason())));
        assertThatThrownBy(() -> service.cancel(tenant, card("CANCELLED", "0", null).getId(), "x", user, "A")).hasMessageContaining("already cancelled");
    }

    @Test void aRightCodeFindsTheCardAndAPastExpiryIsNotSpendable() {
        PosCard live = card("ACTIVE", "40", null);
        PosCard old = card("ACTIVE", "40", Instant.now().minusSeconds(60));
        when(cards.findByHash(eq(tenant), anyString())).thenReturn(Optional.of(live));
        CardView v = service.lookup(tenant, user, "gc-7k2m q9xd 4t8b");
        assertThat(v.spendable()).isTrue();
        assertThat(v.balance()).isEqualByComparingTo("40");
        when(cards.findByHash(eq(tenant), anyString())).thenReturn(Optional.of(old));
        CardView o = service.lookup(tenant, user, "GC-7K2M-Q9XD-4T8B");
        assertThat(o.spendable()).isFalse();
        assertThat(o.problem()).contains("expired");
    }

    @Test void wrongCodesLockTheCallerAfterTheOwnersNumberAndAllMissesLookAlike() {
        when(cards.findByHash(eq(tenant), anyString())).thenReturn(Optional.empty());
        for (int i = 0; i < 3; i++) {
            String tried = i % 2 == 0 ? "GC-7K2M-Q9XD-4T8B" : "nonsense";
            assertThatThrownBy(() -> service.lookup(tenant, user, tried))
                    .isInstanceOf(HandyFlowException.class).hasMessage(PosCardService.NO_MATCH)
                    .satisfies(e -> assertThat(((HandyFlowException) e).getErrorCode()).isEqualTo("CARD_NOT_FOUND"));
        }
        // now locked: even a correct code is refused, with the same words
        PosCard live = card("ACTIVE", "40", null);
        when(cards.findByHash(eq(tenant), anyString())).thenReturn(Optional.of(live));
        assertThatThrownBy(() -> service.lookup(tenant, user, "GC-7K2M-Q9XD-4T8B")).hasMessage(PosCardService.NO_MATCH)
                .satisfies(e -> assertThat(((HandyFlowException) e).getErrorCode()).isEqualTo("CARD_LOOKUP_LOCKED"));
        // another person is not locked by it
        assertThat(service.lookup(tenant, UUID.randomUUID(), "GC-7K2M-Q9XD-4T8B").spendable()).isTrue();
    }

    @Test void aHitClearsEarlierMisses() {
        PosCard live = card("ACTIVE", "40", null);
        when(cards.findByHash(eq(tenant), anyString())).thenReturn(Optional.empty());
        for (int i = 0; i < 2; i++) assertThatThrownBy(() -> service.lookup(tenant, user, "GC-7K2M-Q9XD-4T8B")).isInstanceOf(HandyFlowException.class);
        when(cards.findByHash(eq(tenant), anyString())).thenReturn(Optional.of(live));
        service.lookup(tenant, user, "GC-7K2M-Q9XD-4T8B");
        when(cards.findByHash(eq(tenant), anyString())).thenReturn(Optional.empty());
        for (int i = 0; i < 2; i++) assertThatThrownBy(() -> service.lookup(tenant, user, "GC-7K2M-Q9XD-4T8B")).hasMessage(PosCardService.NO_MATCH);
        when(cards.findByHash(eq(tenant), anyString())).thenReturn(Optional.of(live));
        assertThat(service.lookup(tenant, user, "GC-7K2M-Q9XD-4T8B")).isNotNull();    // two fresh misses, not locked
    }

    @Test void redeemingTakesTheMoneyOnceUnderTheLockAndANewCallForTheSameSaleChangesNothing() {
        PosCard c = card("ACTIVE", "100", null);
        UUID sale = UUID.randomUUID();
        when(cards.moveBalance(eq(tenant), eq(c.getId()), eq(d("100")), eq(d("60")))).thenReturn(1);
        service.redeem(tenant, c.getId(), d("40"), sale, user, "Till 1");
        verify(entries).save(argThat(e -> "REDEEM".equals(e.getEntryType()) && e.getAmount().compareTo(d("-40")) == 0 && sale.equals(e.getReferenceId())));
        verify(cards).moveBalance(tenant, c.getId(), d("100"), d("60"));
        when(entries.findByKey(eq(tenant), anyString())).thenReturn(Optional.of(mock(PosCardEntry.class)));
        service.redeem(tenant, c.getId(), d("40"), sale, user, "Till 1");
        verify(entries, times(1)).save(any());                                       // the repeat added nothing
    }

    @Test void redeemingMoreThanTheBalanceOrFromACardThatCannotBeSpentIsRefusedAndMovesNothing() {
        PosCard c = card("ACTIVE", "30", null);
        assertThatThrownBy(() -> service.redeem(tenant, c.getId(), d("40"), UUID.randomUUID(), user, "A")).hasMessageContaining("less than that");
        PosCard cancelled = card("CANCELLED", "0", null);
        assertThatThrownBy(() -> service.redeem(tenant, cancelled.getId(), d("1"), UUID.randomUUID(), user, "A")).hasMessageContaining("cancelled");
        verify(entries, never()).save(any());
        verify(cards, never()).moveBalance(any(), any(), any(), any());
    }

    @Test void aBalanceThatChangedUnderTheSaleStopsTheSale() {
        PosCard c = card("ACTIVE", "100", null);
        when(cards.moveBalance(any(), any(), any(), any())).thenReturn(0);
        assertThatThrownBy(() -> service.redeem(tenant, c.getId(), d("40"), UUID.randomUUID(), user, "A")).hasMessageContaining("changed");
    }

    @Test void aReturnPutsMoneyBackOnceAndRefusesMoreThanTheSaleTookOrACancelledCard() {
        PosCard c = card("ACTIVE", "60", null);
        UUID sale = UUID.randomUUID(), refund = UUID.randomUUID();
        when(entries.redeemedBySale(tenant, c.getId(), sale)).thenReturn(d("40"));
        when(entries.returnedForSale(tenant, c.getId(), sale)).thenReturn(d("10"));
        when(cards.moveBalance(eq(tenant), eq(c.getId()), eq(d("60")), eq(d("90")))).thenReturn(1);
        service.returnToCard(tenant, c.getId(), d("30"), sale, refund, "Refund", user, "A");
        verify(entries).save(argThat(e -> "RETURN_TO_CARD".equals(e.getEntryType()) && e.getAmount().compareTo(d("30")) == 0 && sale.equals(e.getReferenceId())));
        assertThatThrownBy(() -> service.returnToCard(tenant, c.getId(), d("30.01"), sale, UUID.randomUUID(), "Refund", user, "A")).hasMessageContaining("Only 30");
        PosCard dead = card("CANCELLED", "0", null);
        assertThatThrownBy(() -> service.returnToCard(tenant, dead.getId(), d("5"), sale, UUID.randomUUID(), "Void", user, "A")).hasMessageContaining("no longer take money back");
        PosCard lapsed = card("ACTIVE", "10", Instant.now().minusSeconds(5));
        assertThatThrownBy(() -> service.returnToCard(tenant, lapsed.getId(), d("5"), sale, UUID.randomUUID(), "Void", user, "A")).hasMessageContaining("expired");
    }

    @Test void aRepeatedReturnForTheSameRefundAddsNothing() {
        PosCard c = card("ACTIVE", "60", null);
        when(entries.findByKey(eq(tenant), anyString())).thenReturn(Optional.of(mock(PosCardEntry.class)));
        service.returnToCard(tenant, c.getId(), d("30"), UUID.randomUUID(), UUID.randomUUID(), "Refund", user, "A");
        verify(entries, never()).save(any());
        verify(cards, never()).moveBalance(any(), any(), any(), any());
    }

    @Test void theExpiryRunTakesOffTheLeftoverMarksTheCardAndSkipsOneNoLongerDue() {
        Instant past = Instant.now().minusSeconds(60);
        PosCard due = card("ACTIVE", "33.30", past), spent = card("ACTIVE", "0", past), alreadyCancelled = card("CANCELLED", "0", past);
        when(cards.findDueToExpire(eq(tenant), any())).thenReturn(List.of(due, spent, alreadyCancelled));
        when(cards.expire(tenant, due.getId())).thenReturn(1); when(cards.expire(tenant, spent.getId())).thenReturn(1);
        ExpiryResult r = service.runExpiry(tenant, user, "A");
        assertThat(r.cardsExpired()).isEqualTo(2);                                         // the cancelled one was skipped
        assertThat(r.amountExpired()).isEqualByComparingTo("33.30");
        verify(entries).save(argThat(e -> "EXPIRE".equals(e.getEntryType()) && e.getAmount().compareTo(d("-33.30")) == 0));
        verify(cards, never()).expire(tenant, alreadyCancelled.getId());
    }

    @Test void aReplacementMovesTheBalanceKeepsTheExpiryAndCreatesNoNewMoney() {
        Instant expires = Instant.now().plusSeconds(86400L * 90);
        PosCard old = card("ACTIVE", "75.00", expires);
        when(old.getCustomerId()).thenReturn(null);
        when(cards.cancel(eq(tenant), eq(old.getId()), eq(user), any(), eq("Replaced: Lost"))).thenReturn(1);
        when(cards.findByHash(eq(tenant), anyString())).thenReturn(Optional.empty());
        when(cards.saveAndFlush(any(PosCard.class))).thenAnswer(i -> i.getArgument(0));
        when(cards.moveBalance(eq(tenant), any(), eq(BigDecimal.ZERO), eq(d("75.00")))).thenReturn(1);
        when(cards.activate(eq(tenant), any(), any())).thenReturn(1);
        PosCard fresh = card("ACTIVE", "75.00", expires);
        when(cards.findOne(eq(tenant), argThat(id -> !id.equals(old.getId())))).thenReturn(Optional.of(fresh));
        when(cards.lockOne(eq(tenant), argThat(id -> !id.equals(old.getId())))).thenReturn(Optional.of(fresh));
        Issued out = service.reissue(tenant, old.getId(), " Lost ", user, "A");
        assertThat(out.code()).matches("GC-[0-9A-Z]{4}-[0-9A-Z]{4}-[0-9A-Z]{4}");
        verify(entries).save(argThat(e -> "CANCEL".equals(e.getEntryType()) && e.getAmount().compareTo(d("-75.00")) == 0));
        verify(entries).save(argThat(e -> "ISSUE".equals(e.getEntryType()) && e.getAmount().compareTo(d("75.00")) == 0));
        verify(cards).saveAndFlush(argThat(c -> expires.equals(c.getExpiresAt())));      // the same expiry, not a fresh one
    }

    @Test void aCardThatCannotBeReplacedChangesNothing() {
        PosCard cancelled = card("CANCELLED", "0", null);
        assertThatThrownBy(() -> service.reissue(tenant, cancelled.getId(), "Lost", user, "A")).hasMessageContaining("active");
        PosCard noReason = card("ACTIVE", "10", null);
        assertThatThrownBy(() -> service.reissue(tenant, noReason.getId(), " ", user, "A")).hasMessageContaining("why");
        verify(entries, never()).save(any());
    }

    @Test void theLiabilityReportShowsTheProofAndFlagsDrift() {
        when(entries.sumByType(tenant)).thenReturn(List.of(new Object[]{"ISSUE", d("500")}, new Object[]{"REDEEM", d("-200")}, new Object[]{"CANCEL", d("-50")}));
        when(cards.balanceByKindStatus(tenant)).thenReturn(List.<Object[]>of(new Object[]{"GIFT_CARD", "ACTIVE", 3L, d("250")}, new Object[]{"GIFT_CARD", "CANCELLED", 1L, d("0")}));
        when(cards.expiringBalance(eq(tenant), any(), any())).thenReturn(d("40")); when(cards.dueBalance(eq(tenant), any())).thenReturn(d("5"));
        when(entries.cardsOutOfBalance(tenant)).thenReturn(List.of());
        Liability l = service.liability(tenant);
        assertThat(l.outstanding()).isEqualByComparingTo("250");
        assertThat(l.issued()).isEqualByComparingTo("500");
        assertThat(l.redeemed()).isEqualByComparingTo("200");
        assertThat(l.cancelled()).isEqualByComparingTo("50");
        assertThat(l.reconciliationDifference()).isEqualByComparingTo("0");
        assertThat(l.cardsOutOfBalance()).isZero();
        assertThat(l.expiringIn30Days()).isEqualByComparingTo("40");
        assertThat(l.dueToExpire()).isEqualByComparingTo("5");
        when(entries.cardsOutOfBalance(tenant)).thenReturn(List.of(UUID.randomUUID()));
        assertThat(service.liability(tenant).cardsOutOfBalance()).isEqualTo(1);
    }
}
