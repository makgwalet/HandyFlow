package za.co.handyflow.platform.pos.application.internal;

import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import za.co.handyflow.platform.audittrail.application.AuditTrailFacade;
import za.co.handyflow.platform.pos.domain.model.PosCard;
import za.co.handyflow.platform.pos.domain.repository.PosCardRepository;
import za.co.handyflow.platform.pos.dto.PosCardDtos.*;
import za.co.handyflow.platform.shared.BusinessException;
import za.co.handyflow.platform.shared.TenantId;

import java.math.BigDecimal;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.startsWith;
import static org.mockito.Mockito.*;

/** Selling a gift card (G3b): the cash goes into the drawer, the card is made and activated, a retry changes nothing, and no sale path is touched. */
class PosCardSaleServiceTest {

    private final PosCardService cardService = mock(PosCardService.class);
    private final PosCardRepository cards = mock(PosCardRepository.class);
    private final PosService posService = mock(PosService.class);
    private final AuditTrailFacade trail = mock(AuditTrailFacade.class);
    private final PosCardSaleService service = new PosCardSaleService(cardService, cards, posService, trail);
    private final TenantId tenant = TenantId.generate();
    private final UUID user = UUID.randomUUID(), cardId = UUID.randomUUID(), session = UUID.randomUUID();

    private static BigDecimal d(String s) { return new BigDecimal(s); }

    private CardView view() {
        return new CardView(cardId, "GIFT_CARD", "GC-••••-••••-4T8B", "ACTIVE", d("100"), d("100"), null, null, null, null, true, null);
    }

    private void cardWillBeMade() {
        when(cardService.issue(eq(tenant), eq("GIFT_CARD"), any(), any(), any(), any(), eq(user), any()))
                .thenReturn(new Issued(view(), "GC-7K2M-Q9XD-4T8B"));
        when(cardService.activate(eq(tenant), eq(cardId), eq(user), any())).thenReturn(view());
        when(posService.recordCardSaleCash(eq(tenant), eq(user), any(), any(), anyBoolean(), any(), any(), any())).thenReturn(session);
    }

    @Test void aCashSaleTakesTheCashIntoTheDrawerMakesTheCardAndGivesChange() {
        cardWillBeMade();
        Sold out = service.sell(tenant, user, "Till 1", null, false, new SellRequest(d("100"), "cash", d("120"), null, null, "k1"));
        assertThat(out.code()).isEqualTo("GC-7K2M-Q9XD-4T8B");
        assertThat(out.change()).isEqualByComparingTo("20");
        assertThat(out.repeat()).isFalse();
        verify(posService).recordCardSaleCash(eq(tenant), eq(user), eq("Till 1"), any(), eq(false), eq(d("100.00")), eq("Gift card sale"), startsWith("card:"));
        verify(cardService).activate(eq(tenant), eq(cardId), eq(user), any());
    }

    @Test void aCardOrEftSaleTouchesNoDrawerButNeedsAReference() {
        cardWillBeMade();
        service.sell(tenant, user, "Till 1", null, false, new SellRequest(d("100"), "CARD", null, "AUTH77", null, null));
        verify(posService, never()).recordCardSaleCash(any(), any(), any(), any(), anyBoolean(), any(), any(), any());
        assertThatThrownBy(() -> service.sell(tenant, user, "Till 1", null, false, new SellRequest(d("100"), "EFT", null, " ", null, null)))
                .isInstanceOf(BusinessException.class).hasMessageContaining("reference");
    }

    @Test void nothingIsMadeWhenThePaymentIsRefusedOrThereIsNoOpenDrawer() {
        assertThatThrownBy(() -> service.sell(tenant, user, "A", null, false, new SellRequest(d("100"), "ACCOUNT", null, "x", null, null))).isInstanceOf(BusinessException.class);
        assertThatThrownBy(() -> service.sell(tenant, user, "A", null, false, new SellRequest(d("100"), "CASH", d("50"), null, null, null))).hasMessageContaining("less than");
        assertThatThrownBy(() -> service.sell(tenant, user, "A", null, false, new SellRequest(d("10.005"), "CARD", null, "R1", null, null))).hasMessageContaining("two decimals");
        when(posService.recordCardSaleCash(any(), any(), any(), any(), anyBoolean(), any(), any(), any())).thenThrow(new BusinessException("No open cash session."));
        assertThatThrownBy(() -> service.sell(tenant, user, "A", null, false, new SellRequest(d("100"), "CASH", d("100"), null, null, null))).hasMessageContaining("No open cash session");
        verify(cardService, never()).issue(any(), any(), any(), any(), any(), any(), any(), any());
    }

    @Test void aRetryWithTheSameKeyFindsTheFirstCardAndTakesNoMoreCash() {
        PosCard first = mock(PosCard.class);
        when(first.getId()).thenReturn(cardId); when(first.getStatus()).thenReturn("ACTIVE"); when(first.getBalance()).thenReturn(d("100"));
        when(first.getFaceValue()).thenReturn(d("100")); when(first.getKind()).thenReturn("GIFT_CARD"); when(first.getLastFour()).thenReturn("4T8B");
        when(cards.findBySourceSale(eq(tenant), any())).thenReturn(Optional.of(first));
        Sold out = service.sell(tenant, user, "A", null, false, new SellRequest(d("100"), "CASH", d("100"), null, null, "k1"));
        assertThat(out.repeat()).isTrue();
        assertThat(out.code()).isNull();                                   // the code is shown once
        verifyNoInteractions(posService);
        verify(cardService, never()).issue(any(), any(), any(), any(), any(), any(), any(), any());
    }

    @Test void theAuditRowNamesTheSaleButNeverTheCode() {
        cardWillBeMade();
        service.sell(tenant, user, "Till 1", null, false, new SellRequest(d("100"), "CARD", null, "AUTH77", null, null));
        ArgumentCaptor<Map<String, ?>> after = ArgumentCaptor.forClass(Map.class);
        verify(trail).record(eq(tenant), eq("POS_CARD_SOLD"), eq("POS_CARD"), eq(cardId), any(), after.capture());
        Map<String, Object> logged = new java.util.HashMap<>(after.getValue());
        assertThat(logged.toString()).doesNotContain("7K2M").doesNotContain("Q9XD");
        assertThat(logged).containsEntry("lastFour", "4T8B").containsEntry("method", "CARD");
    }

    @Test void aSaleGetsANumberedSlipWithTheCashLinesOnlyForCash() {
        cardWillBeMade();
        PosCardSlipService slips = mock(PosCardSlipService.class);
        service.setSlips(slips);
        when(slips.issue(eq(tenant), eq(cardId), eq(user), any(), any(), any(), any(), any(), any())).thenReturn("GCS-000007");
        Sold cash = service.sell(tenant, user, "Till 1", null, false, new SellRequest(d("100"), "cash", d("120"), null, null, "k7"));
        assertThat(cash.slipNumber()).isEqualTo("GCS-000007");
        verify(slips).issue(tenant, cardId, user, "Till 1", "CASH", d("100.00"), d("120"), d("20"), null);
        service.sell(tenant, user, "Till 1", null, false, new SellRequest(d("100"), "eft", null, "REF 9", null, "k8"));
        verify(slips).issue(tenant, cardId, user, "Till 1", "EFT", d("100.00"), null, null, "REF 9");
    }

    @Test void withNoSlipServiceTheSaleStillWorksAndHasNoSlipNumber() {
        cardWillBeMade();
        assertThat(service.sell(tenant, user, "Till 1", null, false, new SellRequest(d("100"), "cash", d("100"), null, null, "k9")).slipNumber()).isNull();
    }

    @Test void aRepeatedSaleReturnsTheSameSlipNumberAndNoCode() {
        PosCardSlipService slips = mock(PosCardSlipService.class);
        service.setSlips(slips);
        PosCard existing = mock(PosCard.class);
        when(existing.getId()).thenReturn(cardId); when(existing.getStatus()).thenReturn("ACTIVE"); when(existing.getBalance()).thenReturn(d("100"));
        when(existing.getFaceValue()).thenReturn(d("100")); when(existing.getKind()).thenReturn("GIFT_CARD"); when(existing.getLastFour()).thenReturn("4T8B");
        when(cards.findBySourceSale(eq(tenant), any())).thenReturn(Optional.of(existing));
        when(slips.numberFor(tenant, cardId)).thenReturn("GCS-000007");
        Sold again = service.sell(tenant, user, "Till 1", null, false, new SellRequest(d("100"), "cash", d("100"), null, null, "k7"));
        assertThat(again.repeat()).isTrue();
        assertThat(again.code()).isNull();
        assertThat(again.slipNumber()).isEqualTo("GCS-000007");
        verify(slips, never()).issue(any(), any(), any(), any(), any(), any(), any(), any(), any());
    }
}
