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
    static final String PAID_BY_CARD = "This sale was paid by gift card. Refunds and voids of a sale paid by gift card are not available yet; ask a manager.";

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

    /** Refuses a refund, void or exchange of a sale that a gift card paid for, until refund-to-card is built. */
    void refuseIfPaidByCard(TenantId tenantId, UUID saleId) {
        if (cards.paidByCard(tenantId, saleId)) throw new HandyFlowException(PAID_BY_CARD, HttpStatus.CONFLICT, "PAID_BY_CARD");
    }
}
