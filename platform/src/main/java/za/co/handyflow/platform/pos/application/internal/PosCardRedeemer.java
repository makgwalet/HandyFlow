package za.co.handyflow.platform.pos.application.internal;

import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import za.co.handyflow.platform.pos.domain.model.PosCard;
import za.co.handyflow.platform.pos.dto.ProcessSaleRequest;
import za.co.handyflow.platform.shared.BusinessException;
import za.co.handyflow.platform.shared.HandyFlowException;
import za.co.handyflow.platform.shared.TenantId;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * G4: paying a sale with a gift card. {@link #prepare} runs first in {@code processSale}: it finds the cards (with the lookup lock), checks them, and hands back
 * the request rewritten so the code goes no further. {@link #apply} runs once the sale exists and its total is known, and takes the money off the cards.
 * A sale with no gift card passes straight through, untouched. Both steps run inside the sale's transaction, so a refusal undoes the whole sale.
 */
@Service
public class PosCardRedeemer {

    /** One card and what it pays. {@code amount} is null when the card pays the whole total (a single GIFT_CARD sale). */
    record Redeem(UUID cardId, BigDecimal amount) {}

    record Prepared(ProcessSaleRequest req, List<Redeem> redeems) {
        static Prepared none(ProcessSaleRequest r) { return new Prepared(r, List.of()); }
        boolean any() { return !redeems.isEmpty(); }
    }

    static final String NO_EXCHANGE = "A gift card cannot be used in an exchange yet";
    static final String PAID_BY_CARD = "This sale was paid by gift card, so it cannot be exchanged in one step. Refund it (back to the card, or as store credit), then ring up the new items and pay with the card.";

    private final PosCardService cards;

    public PosCardRedeemer(PosCardService cards) { this.cards = cards; }

    Prepared prepare(TenantId tenantId, UUID userId, ProcessSaleRequest req, boolean viaExchange) {
        if (!PosCardTender.usesCard(req)) return Prepared.none(req);
        if (viaExchange) throw new BusinessException(NO_EXCHANGE);
        String why = PosCardTender.problem(req);
        if (why != null) throw new BusinessException(why);

        Map<UUID, BigDecimal> perCard = new LinkedHashMap<>();   // a card named twice is one redemption for the sum
        Map<String, String> maskByCode = new LinkedHashMap<>();
        Instant now = Instant.now();
        boolean wholeTotal = false;
        for (PosCardTender.Leg leg : PosCardTender.legs(req)) {
            PosCard card = cards.resolveForSpend(tenantId, userId, leg.code());
            String problem = PosCardRules.spendableProblem(card.getStatus(), card.getExpiresAt(), now);
            if (problem != null) throw new BusinessException(problem);
            maskByCode.put(leg.code(), PosCardRules.mask(card.getLastFour()));
            if (leg.amount() == null) { wholeTotal = true; perCard.putIfAbsent(card.getId(), null); }
            else perCard.merge(card.getId(), leg.amount(), BigDecimal::add);
            if (leg.amount() != null && leg.amount().compareTo(card.getBalance()) > 0) {
                throw new BusinessException("The card holds " + card.getBalance().toPlainString() + ", which is less than that");
            }
        }
        List<Redeem> redeems = new ArrayList<>();
        perCard.forEach((id, amt) -> redeems.add(new Redeem(id, amt)));
        return new Prepared(PosCardTender.sanitise(req, maskByCode::get), redeems);
    }

    /** Takes the money off. A single-card sale pays {@code saleTotal}. Throws, undoing the sale, if a card cannot cover it now. */
    void apply(TenantId tenantId, UUID userId, String userName, UUID saleId, BigDecimal saleTotal, Prepared prepared) {
        for (Redeem r : prepared.redeems()) {
            cards.redeem(tenantId, r.cardId(), r.amount() == null ? saleTotal : r.amount(), saleId, userId, userName);
        }
    }

    /** True when a gift card paid for any of the sale. */
    boolean paidByCard(TenantId tenantId, UUID saleId) { return cards.paidByCard(tenantId, saleId); }

    /** Refuses an exchange of a sale a gift card paid for (exchanges on cards are not built). */
    void refuseIfPaidByCard(TenantId tenantId, UUID saleId) {
        if (cards.paidByCard(tenantId, saleId)) throw new HandyFlowException(PAID_BY_CARD, HttpStatus.CONFLICT, "PAID_BY_CARD");
    }

    /**
     * Checks, before anything is written, that a refund of {@code amount} can go wholly back to the cards that paid. Throws with the most that can,
     * so a refund bigger than the card part is refused as a whole rather than half done.
     */
    void checkRefundFitsCards(TenantId tenantId, UUID saleId, BigDecimal amount) {
        PosCardRules.Allocation a = PosCardRules.allocateReturn(cards.returnShares(tenantId, saleId), amount);
        if (a.leftover().signum() > 0) {
            BigDecimal most = amount.subtract(a.leftover());
            throw new HandyFlowException("This sale was paid partly by gift card. A refund can only go back to the card, up to " + most.toPlainString()
                    + ". A larger refund cannot be made yet; ask a manager.", HttpStatus.CONFLICT, "REFUND_EXCEEDS_CARD");
        }
    }

    /** Puts a refund back on the cards that paid, in the order they were used. */
    void returnForRefund(TenantId tenantId, UUID saleId, UUID refundId, BigDecimal amount, UUID userId, String userName) {
        PosCardRules.Allocation a = PosCardRules.allocateReturn(cards.returnShares(tenantId, saleId), amount);
        if (a.leftover().signum() > 0) throw new BusinessException("The refund is more than the gift card paid");
        for (PosCardRules.Part p : a.parts()) cards.returnToCard(tenantId, p.cardId(), p.amount(), saleId, refundId, "Refund", userId, userName);
    }

    /** A void puts back on each card everything the sale took from it that has not already come back. */
    void returnForVoid(TenantId tenantId, UUID saleId, UUID userId) {
        for (PosCardRules.Share s : cards.returnShares(tenantId, saleId)) {
            if (s.remaining().signum() > 0) cards.returnToCard(tenantId, s.cardId(), s.remaining(), saleId, saleId, "Void", userId, null);
        }
    }
}
