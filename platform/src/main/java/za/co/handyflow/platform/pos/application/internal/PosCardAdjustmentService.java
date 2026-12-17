package za.co.handyflow.platform.pos.application.internal;

import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import za.co.handyflow.platform.audittrail.application.AuditTrailFacade;
import za.co.handyflow.platform.pos.domain.model.PosCard;
import za.co.handyflow.platform.pos.domain.model.PosCardAdjustment;
import za.co.handyflow.platform.pos.domain.model.PosCardEntry;
import za.co.handyflow.platform.pos.domain.repository.PosCardAdjustmentRepository;
import za.co.handyflow.platform.pos.domain.repository.PosCardEntryRepository;
import za.co.handyflow.platform.pos.domain.repository.PosCardRepository;
import za.co.handyflow.platform.pos.dto.PosCardDtos.*;
import za.co.handyflow.platform.shared.HandyFlowException;
import za.co.handyflow.platform.shared.TenantId;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * G7: a manual change to a gift card's balance, asked for by one person and approved by a different one. Nothing moves until it is approved; then the
 * balance and an append-only ADJUST entry (carrying both people) change together, once. The rules are in {@link PosCardRules}.
 */
@Service
public class PosCardAdjustmentService {

    private final PosCardAdjustmentRepository adjustments;
    private final PosCardRepository cards;
    private final PosCardEntryRepository entries;
    private final PosCardService cardService;
    private final AuditTrailFacade trail;

    public PosCardAdjustmentService(PosCardAdjustmentRepository adjustments, PosCardRepository cards, PosCardEntryRepository entries,
                                    PosCardService cardService, AuditTrailFacade trail) {
        this.adjustments = adjustments; this.cards = cards; this.entries = entries; this.cardService = cardService; this.trail = trail;
    }

    @Transactional
    public AdjustmentView request(TenantId tenantId, UUID cardId, AdjustRequest req, UUID userId, String userName) {
        Settings st = cardService.requireOn(tenantId);
        PosCard card = cardService.lock(tenantId, cardId);
        String why = PosCardRules.adjustRequestProblem(req.change(), card.getBalance(), card.getStatus(), req.reason(), st.maxSingle());
        if (why != null) throw new HandyFlowException(why, HttpStatus.BAD_REQUEST, "CARD_ADJUST");
        PosCardAdjustment a = adjustments.save(PosCardAdjustment.request(tenantId, cardId, req.change(), req.reason().trim(), userId, userName));
        trail.record(tenantId, "POS_CARD_ADJUST_REQUESTED", "POS_CARD", cardId, null,
                audit("adjustmentId", a.getId(), "lastFour", card.getLastFour(), "change", req.change(), "reason", a.getReason()));
        return view(a, card);
    }

    @Transactional
    public AdjustmentView approve(TenantId tenantId, UUID adjustmentId, String note, UUID userId, String userName) {
        cardService.requireOn(tenantId);
        PosCardAdjustment a = adjustments.lockOne(tenantId, adjustmentId)
                .orElseThrow(() -> new HandyFlowException("Adjustment not found", HttpStatus.NOT_FOUND, "CARD_ADJUST_NOT_FOUND"));
        String why = PosCardRules.decideProblem(a.getStatus(), a.getRequestedBy(), userId);
        if (why != null) throw new HandyFlowException(why, HttpStatus.CONFLICT, "CARD_ADJUST_STATE");
        PosCard card = cardService.lock(tenantId, a.getCardId());
        // Checked again now: the balance or the card may have changed since it was asked for.
        why = PosCardRules.adjustProblem(a.getChange(), card.getBalance(), a.getReason(), a.getRequestedBy(), userId);
        if (why == null && !PosCardRules.ACTIVE.equals(card.getStatus())) why = "Only an active card can be adjusted";
        if (why != null) throw new HandyFlowException(why, HttpStatus.CONFLICT, "CARD_ADJUST");
        BigDecimal before = card.getBalance();
        entries.save(PosCardEntry.create(tenantId, card.getId(), PosCardRules.ADJUST, a.getChange(), a.getId(), a.getReason(),
                a.getRequestedBy(), a.getRequestedByName(), userId, PosCardRules.adjustKey(a.getId())));
        if (cards.moveBalance(tenantId, card.getId(), before, before.add(a.getChange())) != 1) {
            throw new HandyFlowException("The card changed while this was being recorded. Try again.", HttpStatus.CONFLICT, "CARD_BALANCE");
        }
        a.decide(PosCardRules.ADJ_APPROVED, userId, userName, blankToNull(note));
        adjustments.save(a);
        trail.record(tenantId, "POS_CARD_ADJUSTED", "POS_CARD", card.getId(), audit("balance", before),
                audit("adjustmentId", a.getId(), "lastFour", card.getLastFour(), "change", a.getChange(), "balance", before.add(a.getChange()),
                        "reason", a.getReason(), "requestedBy", a.getRequestedBy(), "approvedBy", userId));
        return view(a, card);
    }

    @Transactional
    public AdjustmentView reject(TenantId tenantId, UUID adjustmentId, String note, UUID userId, String userName) {
        cardService.requireOn(tenantId);
        if (note == null || note.isBlank()) throw new HandyFlowException("Say why the adjustment is refused", HttpStatus.BAD_REQUEST, "CARD_ADJUST");
        if (note.trim().length() > 200) throw new HandyFlowException("The note can be at most 200 characters", HttpStatus.BAD_REQUEST, "CARD_ADJUST");
        PosCardAdjustment a = adjustments.lockOne(tenantId, adjustmentId)
                .orElseThrow(() -> new HandyFlowException("Adjustment not found", HttpStatus.NOT_FOUND, "CARD_ADJUST_NOT_FOUND"));
        String why = PosCardRules.decideProblem(a.getStatus(), a.getRequestedBy(), userId);
        if (why != null) throw new HandyFlowException(why, HttpStatus.CONFLICT, "CARD_ADJUST_STATE");
        a.decide(PosCardRules.ADJ_REJECTED, userId, userName, note.trim());
        adjustments.save(a);
        PosCard card = cards.findOne(tenantId, a.getCardId()).orElse(null);
        trail.record(tenantId, "POS_CARD_ADJUST_REFUSED", "POS_CARD", a.getCardId(), null,
                audit("adjustmentId", a.getId(), "change", a.getChange(), "note", a.getDecisionNote(), "refusedBy", userId));
        return view(a, card);
    }

    @Transactional(readOnly = true)
    public List<AdjustmentView> list(TenantId tenantId, String status) {
        String s = status == null || status.isBlank() ? PosCardRules.ADJ_PENDING : status.trim().toUpperCase();
        if (!List.of(PosCardRules.ADJ_PENDING, PosCardRules.ADJ_APPROVED, PosCardRules.ADJ_REJECTED).contains(s)) {
            throw new HandyFlowException("Status must be PENDING, APPROVED or REJECTED", HttpStatus.BAD_REQUEST, "CARD_ADJUST");
        }
        List<AdjustmentView> out = new ArrayList<>();
        for (PosCardAdjustment a : adjustments.findByStatus(tenantId, s, org.springframework.data.domain.PageRequest.of(0, 100))) {
            out.add(view(a, cards.findOne(tenantId, a.getCardId()).orElse(null)));
        }
        return out;
    }

    private static AdjustmentView view(PosCardAdjustment a, PosCard card) {
        return new AdjustmentView(a.getId(), a.getCardId(), card == null ? null : PosCardRules.mask(card.getLastFour()), a.getChange(), a.getReason(), a.getStatus(),
                a.getRequestedByName(), a.getRequestedAt(), a.getDecidedByName(), a.getDecidedAt(), a.getDecisionNote());
    }

    private static String blankToNull(String s) { return s == null || s.isBlank() ? null : s.trim(); }

    private static Map<String, Object> audit(Object... kv) {
        Map<String, Object> m = new LinkedHashMap<>();
        for (int i = 0; i + 1 < kv.length; i += 2) if (kv[i + 1] != null) m.put((String) kv[i], kv[i + 1] instanceof UUID ? kv[i + 1].toString() : kv[i + 1]);
        return m;
    }
}
