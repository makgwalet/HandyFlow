package za.co.handyflow.platform.insurance.application.internal;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import za.co.handyflow.platform.insurance.domain.model.InsPolicy;
import za.co.handyflow.platform.insurance.domain.model.InsuranceRules;
import za.co.handyflow.platform.insurance.domain.repository.InsPolicyEventRepository;
import za.co.handyflow.platform.insurance.domain.repository.InsPolicyRepository;
import za.co.handyflow.platform.insurance.dto.*;
import za.co.handyflow.platform.shared.HandyFlowException;
import za.co.handyflow.platform.shared.ResourceNotFoundException;
import za.co.handyflow.platform.shared.TenantId;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.*;

@Slf4j
@Service
@RequiredArgsConstructor
public class InsPolicyService {

    private static final ZoneId SAST = ZoneId.of("Africa/Johannesburg");
    private static final UUID NO_ID = new UUID(0L, 0L);

    private final InsPolicyRepository policyRepository;
    private final InsPolicyEventRepository eventRepository;
    private final InsPolicyAudit audit;
    private final InsPremiumService premiums;
    private final InsAccess access;
    private final InsEntityService entities;
    private final org.springframework.jdbc.core.JdbcTemplate jdbc;

    private static HandyFlowException bad(String message) {
        return new HandyFlowException(message, HttpStatus.BAD_REQUEST, "INSURANCE_INVALID");
    }

    /** Same insurer and number already on file: refuse unless the person has seen the warning and said to go ahead. */
    private void checkDuplicate(TenantId tenantId, String insurer, String number, UUID excludeId, Boolean allow) {
        if (Boolean.TRUE.equals(allow)) return;
        if (policyRepository.countDuplicates(tenantId, insurer.trim(), number.trim(), excludeId == null ? NO_ID : excludeId) > 0) {
            throw new HandyFlowException("A policy numbered " + number.trim() + " from " + insurer.trim() + " is already on file. Save it anyway?",
                    HttpStatus.CONFLICT, "DUPLICATE_POLICY_NUMBER");
        }
    }

    @Transactional
    public InsPolicyResponse create(TenantId tenantId, CreateInsPolicyRequest req) {
        String problem = InsuranceRules.problem(req.lineOfBusiness(), req.assetType(), req.premiumFrequency(), req.premiumAmount(),
                req.sumInsured(), req.excessAmount(), req.startDate(), req.expiryDate());
        if (problem != null) throw bad(problem);
        checkDuplicate(tenantId, req.insurerName(), req.policyNumber(), null, req.allowDuplicate());
        access.requireCanUse(tenantId, req.lineOfBusiness());
        InsPolicy policy = InsPolicy.create(tenantId, req.policyNumber(), req.insurerName(), req.lineOfBusiness(),
                req.assetType(), req.assetReference(), req.sumInsured(), req.premiumAmount(), req.premiumFrequency(),
                req.excessAmount(), req.brokerOrInsurerContact(), req.startDate(), req.expiryDate(), req.notes(), null);
        policyRepository.save(policy);
        entities.assign(tenantId, policy.getId(), req.legalEntityId());
        audit.record(policy, "CREATED", "Policy captured (" + policy.getStatus() + ")", null, policy.getPolicyNumber());
        premiums.rebuild(policy);
        return toResponse(policy);
    }

    @Transactional(readOnly = true)
    public InsPolicyResponse get(TenantId tenantId, UUID id) {
        return toResponse(findOwn(tenantId, id));
    }

    @Transactional(readOnly = true)
    public Page<InsPolicyResponse> search(TenantId tenantId, String status, String lineOfBusiness, String search, Pageable pageable) {
        java.util.Set<String> lines = access.lines(tenantId);
        java.util.Set<java.util.UUID> mine = access.entities(tenantId);
        if (!mine.isEmpty()) {   // limited to some entities: only policies held by them
            java.util.List<java.util.UUID> ids = new java.util.ArrayList<>();
            for (java.util.UUID e : mine) ids.addAll(jdbcIds(tenantId, e));
            if (ids.isEmpty()) return Page.empty(pageable);
            if (lineOfBusiness != null && !lineOfBusiness.isBlank() && !lines.isEmpty() && !lines.contains(lineOfBusiness)) return Page.empty(pageable);
            return policyRepository.searchInIds(tenantId, status, lineOfBusiness, search, lines.isEmpty() ? InsuranceRules.LINES : lines, ids, pageable).map(this::toResponse);
        }
        if (lines.isEmpty()) return policyRepository.search(tenantId, status, lineOfBusiness, search, pageable).map(this::toResponse);
        if (lineOfBusiness != null && !lineOfBusiness.isBlank() && !lines.contains(lineOfBusiness)) return Page.empty(pageable);
        return policyRepository.searchIn(tenantId, status, lineOfBusiness, search, lines, pageable).map(this::toResponse);
    }

    /** Every term of this cover, back to the first and forward to the latest, oldest first. */
    @Transactional(readOnly = true)
    public List<InsPolicyResponse> renewalChain(TenantId tenantId, UUID policyId) {
        InsPolicy start = findOwn(tenantId, policyId);
        Map<UUID, InsPolicy> chain = new LinkedHashMap<>();
        chain.put(start.getId(), start);
        InsPolicy cur = start;
        for (int i = 0; i < 100 && cur.getRenewalOfPolicyId() != null && !chain.containsKey(cur.getRenewalOfPolicyId()); i++) {
            InsPolicy prev = policyRepository.findActiveById(tenantId, cur.getRenewalOfPolicyId()).orElse(null);
            if (prev == null) break;
            chain.put(prev.getId(), prev);
            cur = prev;
        }
        Deque<InsPolicy> todo = new ArrayDeque<>(List.of(start));
        while (!todo.isEmpty() && chain.size() < 200) {
            for (InsPolicy next : policyRepository.findSuccessors(tenantId, todo.poll().getId())) {
                if (chain.putIfAbsent(next.getId(), next) == null) todo.add(next);
            }
        }
        return chain.values().stream().sorted(Comparator.comparing(InsPolicy::getStartDate)).map(this::toResponse).toList();
    }

    /** The policy's history, newest first. */
    @Transactional(readOnly = true)
    public List<InsPolicyEventResponse> events(TenantId tenantId, UUID policyId) {
        findOwn(tenantId, policyId);
        return eventRepository.findForPolicy(tenantId, policyId).stream()
                .map(e -> new InsPolicyEventResponse(e.getId(), e.getEventType(), e.getSummary(), e.getOldValue(), e.getNewValue(), e.getActorName(), e.getCreatedAt()))
                .toList();
    }

    @Transactional
    public InsPolicyResponse update(TenantId tenantId, UUID id, UpdateInsPolicyRequest req) {
        InsPolicy policy = findOwn(tenantId, id);
        Map<String, String> before = snapshot(policy);
        try {
            policy.update(req.insurerName(), req.assetType(), req.assetReference(), req.sumInsured(), req.premiumAmount(),
                    req.premiumFrequency(), req.excessAmount(), req.brokerOrInsurerContact(), req.startDate(),
                    req.expiryDate(), req.notes());
        } catch (IllegalArgumentException e) {
            throw bad(e.getMessage());
        }
        policyRepository.save(policy);
        premiums.rebuild(policy);
        Map<String, String> after = snapshot(policy);
        for (String field : after.keySet()) {
            if (!Objects.equals(before.get(field), after.get(field))) {
                audit.record(policy, "sumInsured".equals(field) ? "SUM_INSURED" : "UPDATED", labelOf(field) + " changed", before.get(field), after.get(field));
            }
        }
        return toResponse(policy);
    }

    @Transactional
    public InsPolicyResponse cancel(TenantId tenantId, UUID id, CancelInsPolicyRequest req) {
        InsPolicy policy = findOwn(tenantId, id);
        String before = policy.getStatus();
        policy.cancel(req.cancelledDate(), req.reason());
        policyRepository.save(policy);
        audit.record(policy, "CANCELLED", "Policy cancelled" + (req.reason() == null || req.reason().isBlank() ? "" : ": " + req.reason()), before, "CANCELLED");
        premiums.cancelFrom(policy);
        return toResponse(policy);
    }

    @Transactional
    public InsPolicyResponse markLapsed(TenantId tenantId, UUID id) {
        InsPolicy policy = findOwn(tenantId, id);
        policy.markLapsed();
        policyRepository.save(policy);
        audit.record(policy, "LAPSED", "Marked as lapsed", "ACTIVE", "LAPSED");
        return toResponse(policy);
    }

    @Transactional
    public InsPolicyResponse reinstate(TenantId tenantId, UUID id) {
        InsPolicy policy = findOwn(tenantId, id);
        policy.reinstate();
        policyRepository.save(policy);
        audit.record(policy, "REINSTATED", "Reinstated", "LAPSED", "ACTIVE");
        return toResponse(policy);
    }

    /**
     * Creates the next term. If it starts today or earlier, the current term is closed as RENEWED straight away. If it starts
     * later (an early renewal), the new term is SCHEDULED and the current one stays ACTIVE until the nightly job switches
     * them over on the start date, so the list always shows the cover that is really in force.
     * Insurer, line of business, asset and excess carry forward unchanged.
     */
    @Transactional
    public InsPolicyResponse renew(TenantId tenantId, UUID id, RenewInsPolicyRequest req) {
        InsPolicy current = findOwn(tenantId, id);
        if (!current.isRenewable()) {
            throw new HandyFlowException("Policy " + current.getPolicyNumber() + " is " + current.getStatus() + " and cannot be renewed",
                    HttpStatus.CONFLICT, "INSURANCE_NOT_RENEWABLE");
        }
        if (policyRepository.findSuccessors(tenantId, current.getId()).stream().anyMatch(s -> !"CANCELLED".equals(s.getStatus()))) {
            throw new HandyFlowException("Policy " + current.getPolicyNumber() + " already has a renewal", HttpStatus.CONFLICT, "INSURANCE_ALREADY_RENEWED");
        }
        BigDecimal sum = req.sumInsured() != null ? req.sumInsured() : current.getSumInsured();
        String problem = InsuranceRules.problem(current.getLineOfBusiness(), current.getAssetType(), current.getPremiumFrequency(), req.premiumAmount(),
                sum, current.getExcessAmount(), req.startDate(), req.expiryDate());
        if (problem != null) throw bad(problem);
        if (!req.policyNumber().trim().equalsIgnoreCase(current.getPolicyNumber())) { // keeping the same number across terms is normal
            checkDuplicate(tenantId, current.getInsurerName(), req.policyNumber(), current.getId(), req.allowDuplicate());
        }
        InsPolicy renewed = InsPolicy.create(tenantId, req.policyNumber(), current.getInsurerName(),
                current.getLineOfBusiness(), current.getAssetType(), current.getAssetReference(), sum, req.premiumAmount(),
                current.getPremiumFrequency(), current.getExcessAmount(), current.getBrokerOrInsurerContact(),
                req.startDate(), req.expiryDate(), current.getNotes(), current.getId());
        policyRepository.save(renewed);
        entities.copy(tenantId, current.getId(), renewed.getId());
        audit.record(renewed, "CREATED", "Renewal of " + current.getPolicyNumber() + " (" + renewed.getStatus() + ")", null, renewed.getPolicyNumber());
        premiums.rebuild(renewed);
        if (!req.startDate().isAfter(LocalDate.now(SAST))) {
            String before = current.getStatus();
            current.markRenewed();
            policyRepository.save(current);
            audit.record(current, "RENEWED", "Renewed by " + renewed.getPolicyNumber(), before, "RENEWED");
        } else {
            audit.record(current, "RENEWAL_SCHEDULED", "Renewal " + renewed.getPolicyNumber() + " is scheduled to start " + req.startDate(), null, renewed.getPolicyNumber());
        }
        log.info("[Insurance] Policy {} renewed as {} ({}) for tenant={}", current.getPolicyNumber(), renewed.getPolicyNumber(), renewed.getStatus(), tenantId.getValue());
        return toResponse(renewed);
    }

    private static Map<String, String> snapshot(InsPolicy p) {
        Map<String, String> m = new LinkedHashMap<>();
        m.put("insurerName", p.getInsurerName());
        m.put("assetType", p.getAssetType());
        m.put("assetReference", p.getAssetReference());
        m.put("sumInsured", p.getSumInsured() == null ? null : p.getSumInsured().toPlainString());
        m.put("premiumAmount", p.getPremiumAmount() == null ? null : p.getPremiumAmount().toPlainString());
        m.put("premiumFrequency", p.getPremiumFrequency());
        m.put("excessAmount", p.getExcessAmount() == null ? null : p.getExcessAmount().toPlainString());
        m.put("brokerOrInsurerContact", p.getBrokerOrInsurerContact());
        m.put("startDate", String.valueOf(p.getStartDate()));
        m.put("expiryDate", String.valueOf(p.getExpiryDate()));
        return m;
    }

    private static String labelOf(String field) {
        return switch (field) {
            case "insurerName" -> "Insurer";
            case "assetType" -> "Asset type";
            case "assetReference" -> "Asset";
            case "sumInsured" -> "Sum insured";
            case "premiumAmount" -> "Premium";
            case "premiumFrequency" -> "Premium frequency";
            case "excessAmount" -> "Excess";
            case "brokerOrInsurerContact" -> "Broker / contact";
            case "startDate" -> "Start date";
            case "expiryDate" -> "End date";
            default -> field;
        };
    }

    private InsPolicy findOwn(TenantId tenantId, UUID id) {
        InsPolicy found = policyRepository.findActiveById(tenantId, id)
                .orElseThrow(() -> new ResourceNotFoundException("InsPolicy", id.toString()));
        access.requireLine(tenantId, found.getLineOfBusiness());
        access.requirePolicyEntity(tenantId, found.getId());
        return found;
    }

    private java.util.List<java.util.UUID> jdbcIds(TenantId t, java.util.UUID entityId) {
        return jdbc.queryForList("SELECT id FROM ins_policies WHERE tenant_id = ? AND legal_entity_id = ?", java.util.UUID.class, t.getValue(), entityId);
    }

    private InsPolicyResponse toResponse(InsPolicy p) {
        InsEntityService.PolicyEntity ent = entities.of(p.getTenantId(), p.getId());
        return new InsPolicyResponse(p.getId(), p.getPolicyNumber(), p.getInsurerName(), p.getLineOfBusiness(),
                p.getAssetType(), p.getAssetReference(), p.getSumInsured(), p.getPremiumAmount(), p.getPremiumFrequency(),
                p.getExcessAmount(), p.getBrokerOrInsurerContact(), p.getStartDate(), p.getExpiryDate(), p.getStatus(),
                p.getRenewalOfPolicyId(), p.getCancelledDate(), p.getCancelReason(), p.getNotes(), p.getCreatedAt(), p.getUpdatedAt(), ent.legalEntityId(), ent.legalEntityName());
    }
}
