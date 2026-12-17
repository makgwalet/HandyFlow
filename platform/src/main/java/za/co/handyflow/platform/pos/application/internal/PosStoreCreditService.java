package za.co.handyflow.platform.pos.application.internal;

import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import za.co.handyflow.platform.audittrail.application.AuditTrailFacade;
import za.co.handyflow.platform.pos.domain.model.PosCard;
import za.co.handyflow.platform.pos.domain.model.PosTransaction;
import za.co.handyflow.platform.pos.domain.repository.PosCardRepository;
import za.co.handyflow.platform.pos.domain.repository.PosTransactionRepository;
import za.co.handyflow.platform.pos.dto.PosCardDtos.*;
import za.co.handyflow.platform.shared.BusinessException;
import za.co.handyflow.platform.shared.NotFoundException;
import za.co.handyflow.platform.shared.TenantId;

import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * G5: the store credit a STORE_CREDIT refund promised. Until now such a refund was only a stored promise with no balance. This turns it into a real card
 * for the customer. It is a separate step after the refund, so the refund path itself is unchanged: the refund is made as before, then this issues the
 * credit for exactly the refund's total, once. The code is shown only the first time; asking again returns the card without it.
 */
@Service
public class PosStoreCreditService {

    private final PosTransactionRepository transactions;
    private final PosCardRepository cards;
    private final PosCardService cardService;
    private final AuditTrailFacade trail;

    public PosStoreCreditService(PosTransactionRepository transactions, PosCardRepository cards, PosCardService cardService, AuditTrailFacade trail) {
        this.transactions = transactions; this.cards = cards; this.cardService = cardService; this.trail = trail;
    }

    @Transactional
    public StoreCredit issueForRefund(TenantId tenantId, UUID refundId, UUID userId, String userName) {
        PosTransaction refund = transactions.findByIdAndTenantId(refundId, tenantId).orElseThrow(() -> new NotFoundException("Refund not found"));
        PosCard again = cards.findBySourceRefund(tenantId, refundId).orElse(null);
        if (again != null) return new StoreCredit(PosCardService.view(again, Instant.now()), null, true);

        // An exchange settles its returned items as STORE_CREDIT against the new sale; issuing a card for it would pay the customer twice.
        if (refund.getExchangeId() != null) throw new BusinessException("That refund was part of an exchange; its value was used on the new sale");
        String why = PosCardRules.storeCreditProblem(refund.getOriginalTransactionId() != null, refund.isCompleted(), refund.getPaymentMethod(),
                refund.getCustomerId(), refund.getTotalAmount());
        if (why != null) throw new BusinessException(why);

        Issued issued = cardService.issue(tenantId, PosCardRules.STORE_CREDIT, refund.getTotalAmount(), refund.getCustomerId(), null, refundId, userId, userName);
        CardView live = cardService.activate(tenantId, issued.card().id(), userId, userName);
        Map<String, Object> after = new LinkedHashMap<>();
        after.put("refund", refund.getTransactionNumber()); after.put("amount", refund.getTotalAmount());
        after.put("customerId", refund.getCustomerId().toString());
        trail.record(tenantId, "POS_STORE_CREDIT_ISSUED", "POS_CARD", live.id(), null, after);
        return new StoreCredit(live, issued.code(), false);
    }

    /** G14: refunds promised as store credit with no card yet (up to 100, oldest first). Read-only. */
    @Transactional(readOnly = true)
    public List<CreditWaiting> waiting(TenantId tenantId) {
        return transactions.findStoreCreditsWaiting(tenantId, PageRequest.of(0, 100)).stream()
                .map(t -> new CreditWaiting(t.getId(), t.getTransactionNumber(), t.getTotalAmount(), t.getCustomerName(), t.getCreatedAt()))
                .toList();
    }
}
