package za.co.handyflow.platform.pos.application.internal;

import org.junit.jupiter.api.Test;
import za.co.handyflow.platform.pos.domain.model.PosCard;
import za.co.handyflow.platform.pos.dto.ProcessSaleRequest;
import za.co.handyflow.platform.pos.dto.SplitPaymentLine;
import za.co.handyflow.platform.shared.BusinessException;
import za.co.handyflow.platform.shared.HandyFlowException;
import za.co.handyflow.platform.shared.TenantId;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;

/** Paying with a gift card (G4): checked first, masked in the stored request, spent once the sale exists, and a sale it paid cannot be refunded yet. */
class PosCardRedeemerTest {

    private static final String CODE = "GC-7K2M-Q9XD-4T8B";
    private final PosCardService cards = mock(PosCardService.class);
    private final PosCardRedeemer redeemer = new PosCardRedeemer(cards);
    private final TenantId tenant = TenantId.generate();
    private final UUID user = UUID.randomUUID();
    private static BigDecimal d(String s) { return new BigDecimal(s); }
    private static final List<ProcessSaleRequest.SaleLineItem> ITEMS = List.of(new ProcessSaleRequest.SaleLineItem(UUID.randomUUID(), "Tap", d("1"), d("100"), null));

    private PosCard card(String status, String balance, Instant expires) {
        PosCard c = mock(PosCard.class);
        when(c.getId()).thenReturn(UUID.randomUUID()); when(c.getStatus()).thenReturn(status); when(c.getBalance()).thenReturn(d(balance));
        when(c.getLastFour()).thenReturn("4T8B"); when(c.getExpiresAt()).thenReturn(expires);
        return c;
    }
    private ProcessSaleRequest single() { return new ProcessSaleRequest(null, null, ITEMS, "GIFT_CARD", null, CODE, null, null, null, null); }
    private ProcessSaleRequest split(String amount) {
        return new ProcessSaleRequest(null, null, ITEMS, "SPLIT", null, null,
                List.of(new SplitPaymentLine("CASH", d("60"), d("60"), null), new SplitPaymentLine("GIFT_CARD", d(amount), null, CODE)), null, null, null);
    }

    @Test void aSaleWithoutACardDoesNotTouchTheCardService() {
        var r = new ProcessSaleRequest(null, null, ITEMS, "CASH", d("100"), null, null, null, null, null);
        assertThat(redeemer.prepare(tenant, user, r, false).req()).isSameAs(r);
        verifyNoInteractions(cards);
    }

    @Test void aCardLegIsCheckedAndTheStoredRequestHoldsOnlyTheMask() {
        PosCard c = card("ACTIVE", "100", null);
        when(cards.resolveForSpend(tenant, user, CODE)).thenReturn(c);
        var p = redeemer.prepare(tenant, user, split("40"), false);
        assertThat(p.req().splitPayments().get(1).paymentMethod()).isEqualTo("VOUCHER");
        assertThat(p.req().splitPayments().get(1).paymentRef()).isEqualTo("GC-••••-••••-4T8B");
        assertThat(p.redeems()).containsExactly(new PosCardRedeemer.Redeem(c.getId(), d("40")));
    }

    @Test void aCardThatCannotPayIsRefusedBeforeAnythingIsStored() {
        when(cards.resolveForSpend(tenant, user, CODE)).thenReturn(card("ACTIVE", "30", null));
        assertThatThrownBy(() -> redeemer.prepare(tenant, user, split("40"), false)).isInstanceOf(BusinessException.class).hasMessageContaining("less than that");
        when(cards.resolveForSpend(tenant, user, CODE)).thenReturn(card("PENDING", "100", null));
        assertThatThrownBy(() -> redeemer.prepare(tenant, user, split("40"), false)).hasMessageContaining("not been activated");
        when(cards.resolveForSpend(tenant, user, CODE)).thenReturn(card("ACTIVE", "100", Instant.now().minusSeconds(5)));
        assertThatThrownBy(() -> redeemer.prepare(tenant, user, split("40"), false)).hasMessageContaining("expired");
    }

    @Test void aWrongCodeStaysTheLookupMessageAndAnExchangeCannotUseACard() {
        when(cards.resolveForSpend(tenant, user, CODE)).thenThrow(new HandyFlowException(PosCardService.NO_MATCH, org.springframework.http.HttpStatus.NOT_FOUND, "CARD_NOT_FOUND"));
        assertThatThrownBy(() -> redeemer.prepare(tenant, user, single(), false)).hasMessage(PosCardService.NO_MATCH);
        assertThatThrownBy(() -> redeemer.prepare(tenant, user, single(), true)).hasMessageContaining("exchange");
    }

    @Test void aSingleCardSalePaysTheWholeTotalWhenAppliedAndASplitPaysItsLeg() {
        PosCard c = card("ACTIVE", "500", null);
        when(cards.resolveForSpend(tenant, user, CODE)).thenReturn(c);
        UUID sale = UUID.randomUUID();
        var whole = redeemer.prepare(tenant, user, single(), false);
        assertThat(whole.redeems().get(0).amount()).isNull();
        redeemer.apply(tenant, user, "Till 1", sale, d("115.00"), whole);
        verify(cards).redeem(tenant, c.getId(), d("115.00"), sale, user, "Till 1");
        var part = redeemer.prepare(tenant, user, split("40"), false);
        redeemer.apply(tenant, user, "Till 1", sale, d("100"), part);
        verify(cards).redeem(tenant, c.getId(), d("40"), sale, user, "Till 1");
    }

    @Test void aSaleAGiftCardPaidForCannotBeExchangedYet() {
        UUID paid = UUID.randomUUID(), plain = UUID.randomUUID();
        when(cards.paidByCard(tenant, paid)).thenReturn(true);
        assertThatThrownBy(() -> redeemer.refuseIfPaidByCard(tenant, paid)).hasMessageContaining("cannot be exchanged");
        redeemer.refuseIfPaidByCard(tenant, plain);                                    // an ordinary sale is not affected
    }

    private final UUID sale = UUID.randomUUID(), c1 = UUID.randomUUID(), c2 = UUID.randomUUID();

    @Test void aRefundGoesBackToTheCardsInOrderUpToWhatEachPaid() {
        when(cards.returnShares(tenant, sale)).thenReturn(List.of(new PosCardRules.Share(c1, d("30")), new PosCardRules.Share(c2, d("50"))));
        UUID refund = UUID.randomUUID();
        redeemer.checkRefundFitsCards(tenant, sale, d("70"));
        redeemer.returnForRefund(tenant, sale, refund, d("70"), user, "Till 1");
        verify(cards).returnToCard(tenant, c1, d("30"), sale, refund, "Refund", user, "Till 1");
        verify(cards).returnToCard(tenant, c2, d("40"), sale, refund, "Refund", user, "Till 1");
    }

    @Test void aRefundBiggerThanTheCardPartIsRefusedWholeAndMovesNothing() {
        when(cards.returnShares(tenant, sale)).thenReturn(List.of(new PosCardRules.Share(c1, d("40"))));
        assertThatThrownBy(() -> redeemer.checkRefundFitsCards(tenant, sale, d("100")))
                .isInstanceOf(HandyFlowException.class).hasMessageContaining("up to 40");
        verify(cards, never()).returnToCard(any(), any(), any(), any(), any(), any(), any(), any());
    }

    @Test void aVoidPutsBackEverythingNotAlreadyReturnedAndSkipsSpentShares() {
        when(cards.returnShares(tenant, sale)).thenReturn(List.of(new PosCardRules.Share(c1, d("0")), new PosCardRules.Share(c2, d("25"))));
        redeemer.returnForVoid(tenant, sale, user);
        verify(cards).returnToCard(tenant, c2, d("25"), sale, sale, "Void", user, null);
        verify(cards, times(1)).returnToCard(any(), any(), any(), any(), any(), any(), any(), any());
    }
}
