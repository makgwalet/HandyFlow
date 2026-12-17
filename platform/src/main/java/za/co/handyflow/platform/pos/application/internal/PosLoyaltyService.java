package za.co.handyflow.platform.pos.application.internal;

import org.springframework.data.domain.PageRequest;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import za.co.handyflow.platform.audittrail.application.AuditTrailFacade;
import za.co.handyflow.platform.crm.CrmFacade;
import za.co.handyflow.platform.crm.CustomerSummary;
import za.co.handyflow.platform.pos.domain.model.PosLoyaltyEntry;
import za.co.handyflow.platform.pos.domain.model.PosLoyaltyMember;
import za.co.handyflow.platform.pos.domain.model.PosTransaction;
import za.co.handyflow.platform.pos.domain.repository.PosLoyaltyEntryRepository;
import za.co.handyflow.platform.pos.domain.repository.PosTransactionRepository;
import za.co.handyflow.platform.pos.domain.model.PosLoyaltySettings;
import za.co.handyflow.platform.pos.domain.repository.PosLoyaltyMemberRepository;
import za.co.handyflow.platform.pos.domain.repository.PosLoyaltySettingsRepository;
import za.co.handyflow.platform.pos.dto.PosLoyaltyDtos.*;
import za.co.handyflow.platform.shared.HandyFlowException;
import za.co.handyflow.platform.shared.TenantId;

import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/**
 * L1: loyalty members and consent. Off until the owner turns it on. Enrolment needs a recorded CRM consent that lists the purpose LOYALTY (Q18), so
 * "enrolled" always has evidence behind it; the consent's id is kept on the member. Withdrawing a member keeps their history. There are no points yet:
 * earning is L2. Nothing here touches a sale.
 */
@Service
public class PosLoyaltyService {

    private final PosLoyaltyMemberRepository members;
    private final PosLoyaltySettingsRepository settingsRepo;
    private final CrmFacade crm;
    private final AuditTrailFacade trail;
    private final PosLoyaltyEntryRepository entries;
    private final PosTransactionRepository sales;

    public PosLoyaltyService(PosLoyaltyMemberRepository members, PosLoyaltySettingsRepository settingsRepo, CrmFacade crm, AuditTrailFacade trail,
                             PosLoyaltyEntryRepository entries, PosTransactionRepository sales) {
        this.members = members; this.settingsRepo = settingsRepo; this.crm = crm; this.trail = trail; this.entries = entries; this.sales = sales;
    }

    @Transactional(readOnly = true)
    public Settings settings(TenantId tenantId) {
        PosLoyaltySettings s = settingsRepo.findOne(tenantId).orElse(null);
        return s == null ? new Settings(false, null) : new Settings(s.isEnabled(), s.getEarnRate());
    }

    @Transactional
    public Settings updateSettings(TenantId tenantId, Settings req, UUID userId) {
        String why = PosLoyaltyRules.earnRateProblem(req.earnRate());
        if (why != null) throw new HandyFlowException(why, HttpStatus.BAD_REQUEST, "LOYALTY_SETTINGS");
        PosLoyaltySettings s = settingsRepo.findOne(tenantId).orElseGet(() -> PosLoyaltySettings.off(tenantId));
        s.apply(req.enabled(), userId);
        s.setEarnRate(req.earnRate());
        settingsRepo.save(s);
        Map<String, Object> after = new LinkedHashMap<>();
        after.put("enabled", req.enabled());
        if (req.earnRate() != null) after.put("earnRate", req.earnRate());
        trail.record(tenantId, "POS_LOYALTY_SETTINGS", "POS_LOYALTY", tenantId.getValue(), null, after);
        return settings(tenantId);
    }

    /** Enrols a customer, or brings a withdrawn one back on a fresh consent. Enrolling a current member changes nothing. */
    @Transactional
    public MemberView enrol(TenantId tenantId, UUID customerId, UUID userId) {
        boolean on = settings(tenantId).enabled();
        Optional<CustomerSummary> customer = customerId == null ? Optional.empty() : crm.findCustomerById(tenantId, customerId);
        Optional<UUID> consent = customer.isPresent() ? crm.activeConsentFor(tenantId, customerId, PosLoyaltyRules.CONSENT_PURPOSE) : Optional.empty();
        String why = PosLoyaltyRules.enrolProblem(on, customer.isPresent(), customer.map(CustomerSummary::isBlocked).orElse(false), consent.isPresent());
        if (why != null) throw new HandyFlowException(why, HttpStatus.BAD_REQUEST, "LOYALTY_ENROL");

        PosLoyaltyMember m = members.findByCustomer(tenantId, customerId).orElse(null);
        if (m != null && m.isActive()) return view(m, customer.get().name());
        if (m == null) m = PosLoyaltyMember.enrol(tenantId, customerId, consent.get(), userId);
        else m.reactivate(consent.get(), userId);
        m = members.save(m);
        trail.record(tenantId, "POS_LOYALTY_ENROLLED", "POS_LOYALTY_MEMBER", m.getId(), null, audit("customerId", customerId.toString(), "consentId", consent.get().toString()));
        return view(m, customer.get().name());
    }

    @Transactional
    public MemberView withdraw(TenantId tenantId, UUID customerId, String reason, UUID userId) {
        PosLoyaltyMember m = members.findByCustomer(tenantId, customerId)
                .orElseThrow(() -> new HandyFlowException("That customer is not a loyalty member", HttpStatus.NOT_FOUND, "LOYALTY_NOT_FOUND"));
        String why = PosLoyaltyRules.withdrawProblem(m.getStatus(), reason);
        if (why != null) throw new HandyFlowException(why, HttpStatus.BAD_REQUEST, "LOYALTY_WITHDRAW");
        m.withdraw(userId, reason.trim());
        members.save(m);
        trail.record(tenantId, "POS_LOYALTY_WITHDRAWN", "POS_LOYALTY_MEMBER", m.getId(), audit("status", "ACTIVE"), audit("status", "WITHDRAWN", "reason", reason.trim()));
        return view(m, name(tenantId, customerId));
    }

    @Transactional(readOnly = true)
    public MemberView get(TenantId tenantId, UUID customerId) {
        PosLoyaltyMember m = members.findByCustomer(tenantId, customerId)
                .orElseThrow(() -> new HandyFlowException("That customer is not a loyalty member", HttpStatus.NOT_FOUND, "LOYALTY_NOT_FOUND"));
        return view(m, name(tenantId, customerId));
    }

    @Transactional(readOnly = true)
    public List<MemberView> recent(TenantId tenantId) {
        List<MemberView> out = new ArrayList<>();
        for (PosLoyaltyMember m : members.findRecent(tenantId, PageRequest.of(0, 200))) out.add(view(m, name(tenantId, m.getCustomerId())));
        return out;
    }

    /**
     * Earns points for a completed sale, once (the key is the sale). Called after the sale has committed and never fails it: the caller catches anything
     * thrown. Returns the points given, or the plain reason none were. Points are whole numbers, rounded down, of the sale's total; they have no cash value (Q17).
     * Everything the rule needs is looked up fresh: the programme and rate, the sale, the member, and that their consent is still on record.
     */
    @Transactional
    public EarnResult earnForSale(TenantId tenantId, UUID saleId, UUID userId, String userName) {
        Settings st = settings(tenantId);
        PosTransaction sale = sales.findByIdAndTenantId(saleId, tenantId).orElse(null);
        if (sale == null) return new EarnResult(saleId, 0, "Sale not found");
        PosLoyaltyMember member = sale.getCustomerId() == null ? null : members.findByCustomer(tenantId, sale.getCustomerId()).orElse(null);
        boolean consent = member != null && crm.activeConsentFor(tenantId, sale.getCustomerId(), PosLoyaltyRules.CONSENT_PURPOSE).isPresent();
        String skip = PosLoyaltyRules.earnSkip(st.enabled(), st.earnRate(), sale.getOriginalTransactionId() == null, sale.isCompleted() || sale.isRefunded(),
                sale.getCustomerId() != null, member != null && member.isActive(), consent);
        if (skip != null) return new EarnResult(saleId, 0, skip);
        long points = PosLoyaltyRules.points(sale.getTotalAmount(), st.earnRate());
        if (points <= 0) return new EarnResult(saleId, 0, "The sale is too small to earn a point");
        String key = PosLoyaltyRules.earnKey(saleId);
        if (entries.findByKey(tenantId, key).isPresent()) return new EarnResult(saleId, 0, "Points were already earned for this sale");

        PosLoyaltyMember locked = members.lockOne(tenantId, member.getId()).orElseThrow();
        long before = locked.getPointsBalance();
        entries.save(PosLoyaltyEntry.create(tenantId, locked.getId(), PosLoyaltyRules.EARN, points, saleId, "Sale " + sale.getTransactionNumber(), userId, userName, key));
        if (members.moveBalance(tenantId, locked.getId(), before, before + points) != 1) {
            throw new HandyFlowException("The member's points changed while this was being recorded. Try again.", HttpStatus.CONFLICT, "LOYALTY_BALANCE");
        }
        trail.record(tenantId, "POS_LOYALTY_EARNED", "POS_LOYALTY_MEMBER", locked.getId(), null, audit("sale", sale.getTransactionNumber(), "points", Long.toString(points)));
        return new EarnResult(saleId, points, null);
    }

    /** Takes back points for one refund (once; the key is the refund). Called after the refund commits and never fails it. */
    @Transactional
    public ReverseResult reverseForRefund(TenantId tenantId, UUID refundId, UUID userId, String userName) {
        PosTransaction refund = sales.findByIdAndTenantId(refundId, tenantId).orElse(null);
        if (refund == null || refund.getOriginalTransactionId() == null) return new ReverseResult(refundId, 0, 0, "Refund not found");
        UUID saleId = refund.getOriginalTransactionId();
        PosTransaction sale = sales.findByIdAndTenantId(saleId, tenantId).orElse(null);
        if (sale == null) return new ReverseResult(saleId, 0, 0, "Sale not found");
        java.math.BigDecimal refunded = java.math.BigDecimal.ZERO;
        for (PosTransaction r : sales.findByOriginalTransactionIdAndTenantId(saleId, tenantId)) {
            if (r.isCompleted() && r.getTotalAmount() != null) refunded = refunded.add(r.getTotalAmount());
        }
        return reverse(tenantId, sale, PosLoyaltyRules.reverseRefundKey(refundId), refunded, refundId, "Refund of sale " + sale.getTransactionNumber(), userId, userName);
    }

    /** Takes back every point a voided sale earned (once). */
    @Transactional
    public ReverseResult reverseForVoid(TenantId tenantId, UUID saleId, UUID userId, String userName) {
        PosTransaction sale = sales.findByIdAndTenantId(saleId, tenantId).orElse(null);
        if (sale == null) return new ReverseResult(saleId, 0, 0, "Sale not found");
        if (!sale.isVoided()) return new ReverseResult(saleId, 0, 0, "The sale is not voided");
        return reverse(tenantId, sale, PosLoyaltyRules.reverseVoidKey(saleId), sale.getTotalAmount(), saleId, "Void of sale " + sale.getTransactionNumber(), userId, userName);
    }

    private ReverseResult reverse(TenantId tenantId, PosTransaction sale, String key, java.math.BigDecimal refundedSoFar, UUID reference, String reason, UUID userId, String userName) {
        UUID saleId = sale.getId();
        PosLoyaltyEntry earn = entries.findByKey(tenantId, PosLoyaltyRules.earnKey(saleId)).orElse(null);
        if (earn == null) return new ReverseResult(saleId, 0, 0, "This sale earned no points");
        if (entries.findByKey(tenantId, key).isPresent()) return new ReverseResult(saleId, 0, 0, "Points were already taken back for this");
        PosLoyaltyMember m = members.lockOne(tenantId, earn.getMemberId()).orElseThrow();
        long already = -entries.sumForSale(tenantId, m.getId(), saleId, PosLoyaltyRules.REVERSE);
        PosLoyaltyRules.Reversal r = PosLoyaltyRules.reversal(earn.getPoints(), already, sale.getTotalAmount(), refundedSoFar, m.getPointsBalance());
        if (r.points() == 0 && r.shortfall() == 0) return new ReverseResult(saleId, 0, 0, "No points to take back");
        long before = m.getPointsBalance();
        if (r.points() > 0) {
            // The entry references the SALE (so what has been reversed for a sale can be summed); the key is what makes each refund once-only.
            entries.save(PosLoyaltyEntry.create(tenantId, m.getId(), PosLoyaltyRules.REVERSE, -r.points(), saleId, reason, userId, userName, key));
            if (members.moveBalance(tenantId, m.getId(), before, before - r.points()) != 1) {
                throw new HandyFlowException("The member's points changed while this was being recorded. Try again.", HttpStatus.CONFLICT, "LOYALTY_BALANCE");
            }
        }
        trail.record(tenantId, "POS_LOYALTY_REVERSED", "POS_LOYALTY_MEMBER", m.getId(), null,
                audit("sale", sale.getTransactionNumber(), "points", Long.toString(r.points()), "shortfall", Long.toString(r.shortfall())));
        return new ReverseResult(saleId, r.points(), r.shortfall(), r.shortfall() > 0 ? "The member no longer has enough points to take all back" : null);
    }

    /** Points report for the last {@code days} days (30 when not given). Counts points only; never a cash value. Includes the drift check. */
    @Transactional(readOnly = true)
    public Report report(TenantId tenantId, Integer days) {
        String why = PosLoyaltyRules.reportDaysProblem(days);
        if (why != null) throw new HandyFlowException(why, HttpStatus.BAD_REQUEST, "LOYALTY_REPORT");
        int d = PosLoyaltyRules.reportDays(days);
        Instant to = Instant.now(), from = to.minus(java.time.Duration.ofDays(d));
        Settings st = settings(tenantId);
        long earned = entries.sumByTypeBetween(tenantId, PosLoyaltyRules.EARN, from, to) + entries.sumByTypeBetween(tenantId, "BONUS", from, to);
        long reversed = -entries.sumByTypeBetween(tenantId, PosLoyaltyRules.REVERSE, from, to);
        long redeemed = -entries.sumByTypeBetween(tenantId, "REDEEM", from, to);
        long expired = -entries.sumByTypeBetween(tenantId, "EXPIRE", from, to);
        long adjusted = entries.sumByTypeBetween(tenantId, "ADJUST", from, to);
        List<UUID> drift = entries.membersOutOfBalance(tenantId);
        return new Report(from, to, d, st.enabled(), st.earnRate(),
                members.countByStatus(tenantId, "ACTIVE"), members.countByStatus(tenantId, "WITHDRAWN"), members.outstandingPoints(tenantId),
                earned, reversed, PosLoyaltyRules.reversedPercent(earned, reversed), expired, adjusted, redeemed,
                drift.size(), drift.size() > 50 ? drift.subList(0, 50) : drift);
    }

    /** The member's latest points entries, newest first. */
    @Transactional(readOnly = true)
    public List<PointsEntryView> pointsFor(TenantId tenantId, UUID customerId) {
        PosLoyaltyMember m = members.findByCustomer(tenantId, customerId)
                .orElseThrow(() -> new HandyFlowException("That customer is not a loyalty member", HttpStatus.NOT_FOUND, "LOYALTY_NOT_FOUND"));
        List<PointsEntryView> out = new ArrayList<>();
        for (PosLoyaltyEntry e : entries.findByMember(tenantId, m.getId(), PageRequest.of(0, 100))) out.add(new PointsEntryView(e.getEntryType(), e.getPoints(), e.getReason(), e.getCreatedAt()));
        return out;
    }

    private String name(TenantId tenantId, UUID customerId) {
        return crm.findCustomerById(tenantId, customerId).map(CustomerSummary::name).orElse(null);
    }

    private static MemberView view(PosLoyaltyMember m, String name) {
        return new MemberView(m.getCustomerId(), name, m.getStatus(), m.getPointsBalance(), m.getEnrolledAt(), m.getWithdrawnAt(), m.getWithdrawReason());
    }

    private static Map<String, Object> audit(String... kv) {
        Map<String, Object> m = new LinkedHashMap<>();
        for (int i = 0; i + 1 < kv.length; i += 2) m.put(kv[i], kv[i + 1]);
        return m;
    }
}
