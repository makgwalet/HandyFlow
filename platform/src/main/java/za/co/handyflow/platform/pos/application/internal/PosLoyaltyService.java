package za.co.handyflow.platform.pos.application.internal;

import org.springframework.data.domain.PageRequest;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import za.co.handyflow.platform.audittrail.application.AuditTrailFacade;
import za.co.handyflow.platform.crm.CrmFacade;
import za.co.handyflow.platform.crm.CustomerSummary;
import za.co.handyflow.platform.pos.domain.model.PosLoyaltyMember;
import za.co.handyflow.platform.pos.domain.model.PosLoyaltySettings;
import za.co.handyflow.platform.pos.domain.repository.PosLoyaltyMemberRepository;
import za.co.handyflow.platform.pos.domain.repository.PosLoyaltySettingsRepository;
import za.co.handyflow.platform.pos.dto.PosLoyaltyDtos.*;
import za.co.handyflow.platform.shared.HandyFlowException;
import za.co.handyflow.platform.shared.TenantId;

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

    public PosLoyaltyService(PosLoyaltyMemberRepository members, PosLoyaltySettingsRepository settingsRepo, CrmFacade crm, AuditTrailFacade trail) {
        this.members = members; this.settingsRepo = settingsRepo; this.crm = crm; this.trail = trail;
    }

    @Transactional(readOnly = true)
    public Settings settings(TenantId tenantId) {
        return new Settings(settingsRepo.findOne(tenantId).map(PosLoyaltySettings::isEnabled).orElse(false));
    }

    @Transactional
    public Settings updateSettings(TenantId tenantId, Settings req, UUID userId) {
        PosLoyaltySettings s = settingsRepo.findOne(tenantId).orElseGet(() -> PosLoyaltySettings.off(tenantId));
        s.apply(req.enabled(), userId);
        settingsRepo.save(s);
        trail.record(tenantId, "POS_LOYALTY_SETTINGS", "POS_LOYALTY", tenantId.getValue(), null, Map.of("enabled", req.enabled()));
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
