package za.co.handyflow.platform.pos.application.internal;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import za.co.handyflow.platform.audittrail.application.AuditTrailFacade;
import za.co.handyflow.platform.pos.domain.model.PosCard;
import za.co.handyflow.platform.pos.domain.repository.PosCardRepository;
import za.co.handyflow.platform.pos.dto.PosCardDtos.*;
import za.co.handyflow.platform.shared.BusinessException;
import za.co.handyflow.platform.shared.TenantId;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;

/**
 * G3b: selling a gift card at the till. Deliberately separate from {@code PosService.processSale}: a card is not goods, so the sale path, its totals,
 * VAT, revenue lines and reports are untouched. The sale makes a card, activates it, and (for cash) puts the cash into the drawer as a paid-in so the
 * cash-up expects it. Everything happens in one transaction: if any step fails, none of it is kept.
 * <p>
 * What it does NOT do yet: it is not revenue and not VAT (correct), but it also posts nothing to the ledger (that waits for F2 and Q4). The numbered
 * till slip (OD-13) is made by {@link PosCardSlipService} (G8).
 */
@Service
public class PosCardSaleService {

    private final PosCardService cardService;
    private final PosCardRepository cards;
    private final PosService posService;
    private final AuditTrailFacade trail;
    /** The numbered slip (G8). Optional, like the other late additions, so older wiring and tests are unaffected; with none, no slip number is given. */
    @Autowired(required = false) private PosCardSlipService slips;

    void setSlips(PosCardSlipService slips) { this.slips = slips; }

    public PosCardSaleService(PosCardService cardService, PosCardRepository cards, PosService posService, AuditTrailFacade trail) {
        this.cardService = cardService; this.cards = cards; this.posService = posService; this.trail = trail;
    }

    @Transactional
    public Sold sell(TenantId tenantId, UUID userId, String userName, UUID tillId, boolean manager, SellRequest req) {
        if (req == null) throw new BusinessException("Say what card is being sold");
        String key = req.clientKey() == null || req.clientKey().isBlank() ? null : req.clientKey().trim();
        if (key != null && key.length() > 40) throw new BusinessException("The client key must be 40 characters or fewer");
        // The sale's identity: the same key from the same business is the same sale, so a retry cannot make a second card or take the cash twice.
        UUID saleId = key == null ? UUID.randomUUID() : UUID.nameUUIDFromBytes((tenantId.getValue() + "|card-sale|" + key).getBytes(java.nio.charset.StandardCharsets.UTF_8));
        PosCard again = key == null ? null : cards.findBySourceSale(tenantId, saleId).orElse(null);
        if (again != null) return new Sold(PosCardService.view(again, Instant.now()), null, BigDecimal.ZERO, true, slips == null ? null : slips.numberFor(tenantId, again.getId()));

        String method = req.paymentMethod() == null ? null : req.paymentMethod().trim().toUpperCase(java.util.Locale.ROOT);
        String why = PosCardRules.saleProblem(method, req.amount(), req.amountTendered(), req.reference());
        if (why != null) throw new BusinessException(why);
        BigDecimal amount = req.amount().setScale(2, java.math.RoundingMode.HALF_UP);
        if (amount.compareTo(req.amount()) != 0) throw new BusinessException("The amount can have at most two decimals");

        // Cash first: with no open drawer nothing is made. All in one transaction, so a later failure takes the paid-in back too.
        UUID session = null;
        if ("CASH".equals(method)) {
            session = posService.recordCardSaleCash(tenantId, userId, userName, tillId, manager, amount,
                    "Gift card sale", "card:" + saleId);
        }
        Issued issued = cardService.issue(tenantId, PosCardRules.GIFT_CARD, amount, req.customerId(), saleId, null, userId, userName);
        CardView live = cardService.activate(tenantId, issued.card().id(), userId, userName);

        Map<String, Object> after = new LinkedHashMap<>();
        after.put("method", method); after.put("amount", amount); after.put("lastFour", live.maskedCode().substring(live.maskedCode().length() - 4));
        if (session != null) after.put("session", session.toString());
        if (!"CASH".equals(method)) after.put("reference", req.reference().trim());
        BigDecimal change = PosCardRules.change(method, amount, req.amountTendered());
        String slip = slips == null ? null : slips.issue(tenantId, live.id(), userId, userName, method, amount,
                "CASH".equals(method) ? req.amountTendered() : null, "CASH".equals(method) ? change : null, "CASH".equals(method) ? null : req.reference());
        if (slip != null) after.put("slip", slip);
        trail.record(tenantId, "POS_CARD_SOLD", "POS_CARD", live.id(), null, after);
        return new Sold(live, issued.code(), change, false, slip);
    }
}
