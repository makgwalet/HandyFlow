package za.co.handyflow.platform.complianceservices.application.internal;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.domain.PageRequest;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import za.co.handyflow.platform.complianceservices.application.internal.CompliancePortalDataService.Scope;
import za.co.handyflow.platform.complianceservices.domain.model.ClientTender;
import za.co.handyflow.platform.complianceservices.domain.model.ClientTenderApproval;
import za.co.handyflow.platform.complianceservices.domain.model.ClientTenderApprovalRules;
import za.co.handyflow.platform.complianceservices.domain.model.ClientTenderApprovalRules.State;
import za.co.handyflow.platform.complianceservices.domain.model.CompliancePortalGrant;
import za.co.handyflow.platform.complianceservices.domain.repository.ClientTenderApprovalRepository;
import za.co.handyflow.platform.complianceservices.domain.repository.ClientTenderPersonnelRepository;
import za.co.handyflow.platform.complianceservices.domain.repository.ClientTenderPricingLineRepository;
import za.co.handyflow.platform.complianceservices.domain.repository.ClientTenderPricingRepository;
import za.co.handyflow.platform.complianceservices.domain.repository.ClientTenderRepository;
import za.co.handyflow.platform.complianceservices.domain.repository.ClientTenderRequirementRepository;
import za.co.handyflow.platform.complianceservices.domain.repository.CompliancePortalGrantRepository;
import za.co.handyflow.platform.complianceservices.dto.ClientTenderApprovalResponse;
import za.co.handyflow.platform.complianceservices.dto.PortalDtos.TenderView;
import za.co.handyflow.platform.shared.AuditDetails;
import za.co.handyflow.platform.shared.HandyFlowException;
import za.co.handyflow.platform.shared.PortalUser;
import za.co.handyflow.platform.shared.PortalUserRepository;
import za.co.handyflow.platform.shared.ResourceNotFoundException;
import za.co.handyflow.platform.shared.TenantId;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;

/**
 * The client's approval of a client tender before it is submitted for them (decision 3 of 2026-12-01).
 * <p>
 * The approval records a fingerprint of the tender's details, requirements, key personnel and pricing, and counts only while today's fingerprint still equals it.
 * {@link #reconcile} compares them whenever approvals are read, decided or checked at the submission gate, and marks an approval INVALIDATED the moment the work
 * has moved on, so a stale approval can never be used. Only a portal user with an active grant for that client who has been named the authorised
 * representative may decide; the practice's own staff cannot approve on the client's behalf.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class ClientTenderApprovalService {

    private final ClientTenderRepository tenders;
    private final ClientTenderApprovalRepository approvals;
    private final ClientTenderRequirementRepository requirements;
    private final ClientTenderPersonnelRepository personnel;
    private final ClientTenderPricingRepository pricing;
    private final ClientTenderPricingLineRepository pricingLines;
    private final CompliancePortalDataService portalData;
    private final CompliancePortalGrantRepository grants;
    private final PortalUserRepository portalUsers;
    private final ClientTenderPricingService pricingService;
    private final ClientTenderAuditLog audit;

    // ── The practice's side ──────────────────────────────────────────────────

    @Transactional
    public ClientTenderApprovalResponse status(TenantId tenantId, UUID tenderId) {
        ClientTender tender = find(tenantId, tenderId);
        reconcile(tenantId, tender);
        List<ClientTenderApproval> all = approvals.findByTender(tenantId, tenderId);
        State state = stateOf(all);
        ClientTenderApproval newest = all.isEmpty() ? null : all.get(0);
        return new ClientTenderApprovalResponse(tenderId, tender.isClientApprovalRequired(), state.name(),
                newest == null ? null : newest.getDecidedByName(), newest == null ? null : newest.getDecidedAt(), newest == null ? null : newest.getNote(),
                newest == null ? null : newest.getInvalidatedReason(), ClientTenderApprovalRules.blockers(tender.isClientApprovalRequired(), state),
                all.stream().map(a -> new ClientTenderApprovalResponse.Entry(a.getId(), a.getStatus(), a.getDecidedByName(), a.getDecidedByEmail(), a.getDecidedAt(),
                        a.getNote(), a.getInvalidatedAt(), a.getInvalidatedReason())).toList());
    }

    /** What stops the tender being submitted for want of the client's approval. Empty when not required. Not overridable. */
    @Transactional
    public List<String> blockers(TenantId tenantId, ClientTender tender) {
        if (!tender.isClientApprovalRequired()) return List.of();
        reconcile(tenantId, tender);
        return ClientTenderApprovalRules.blockers(true, stateOf(approvals.findByTender(tenantId, tender.getId())));
    }

    /** Who approved what, for the audit entry written when the tender is submitted. Empty when there is no approval in force. */
    @Transactional(readOnly = true)
    public Map<String, Object> submittedRecord(TenantId tenantId, UUID tenderId) {
        Map<String, Object> out = new java.util.LinkedHashMap<>();
        approvals.findByTender(tenantId, tenderId).stream().filter(ClientTenderApproval::isApproved).findFirst().ifPresent(a -> {
            out.put("clientApprovalId", a.getId().toString());
            out.put("clientApprovedBy", a.getDecidedByName() + " <" + a.getDecidedByEmail() + ">");
            out.put("clientApprovedAt", a.getDecidedAt().toString());
            out.put("clientApprovedVersion", a.getSubjectVersion());
        });
        return out;
    }

    /** Administrator switch. Turning it off needs a reason; either way it is audited. */
    @Transactional
    public ClientTenderApprovalResponse setRequired(TenantId tenantId, UUID tenderId, boolean required, String reason, UUID by) {
        ClientTender tender = find(tenantId, tenderId);
        if (!required && (reason == null || reason.trim().length() < ClientTenderApprovalRules.MIN_REASON_LENGTH)) {
            throw new HandyFlowException("Give a reason of at least " + ClientTenderApprovalRules.MIN_REASON_LENGTH + " characters for not needing the client's approval.",
                    HttpStatus.BAD_REQUEST, "REASON_REQUIRED");
        }
        boolean was = tender.isClientApprovalRequired();
        try {
            tender.setClientApprovalRequired(required, by);
        } catch (IllegalStateException e) {
            throw new HandyFlowException(e.getMessage(), HttpStatus.CONFLICT, "TENDER_LOCKED");
        }
        tenders.save(tender);
        audit.record(tenantId, "CLIENT_TENDER_CLIENT_APPROVAL_REQUIRED_CHANGED", tenderId, AuditDetails.of("required", was), AuditDetails.of("required", required, "reason", reason));
        return status(tenantId, tenderId);
    }

    // ── The client's side (portal) ───────────────────────────────────────────

    /** The tenders the practice is preparing for this client, with where each stands on the client's approval. */
    @Transactional
    public List<TenderView> forPortal(UUID portalUserId, UUID selectedClientId) {
        Scope scope = portalData.resolveScope(portalUserId, selectedClientId);
        boolean representative = isRepresentative(portalUserId, scope);
        List<TenderView> out = new ArrayList<>();
        for (ClientTender t : tenders.findByClient(scope.tenantId(), scope.clientId(), null, PageRequest.of(0, 200)).getContent()) {
            if (!t.isPreparing() && !t.isSubmitted()) continue;     // closed, withdrawn or decided tenders are not for approving
            if (!t.isClientApprovalRequired()) continue;
            out.add(view(scope.tenantId(), t, representative));
        }
        return out;
    }

    @Transactional
    public TenderView decide(UUID portalUserId, UUID tenderId, boolean approve, String note) {
        ClientTender tender = null;
        Scope scope = null;
        for (Scope s : portalData.scopesOf(portalUserId)) {
            ClientTender t = tenders.findByIdForTenant(s.tenantId(), tenderId).filter(x -> x.getClientId().equals(s.clientId())).orElse(null);
            if (t != null) { tender = t; scope = s; break; }
        }
        if (tender == null) throw new ResourceNotFoundException("ClientTender", tenderId.toString());
        TenantId tenantId = scope.tenantId();
        reconcile(tenantId, tender);

        boolean representative = isRepresentative(portalUserId, scope);
        String problem = ClientTenderApprovalRules.decisionProblem(representative, tender.getStatus(), tender.isClientApprovalRequired());
        if (problem == null && !approve) problem = ClientTenderApprovalRules.rejectionProblem(note);
        if (problem != null) {
            throw new HandyFlowException(problem, representative ? HttpStatus.CONFLICT : HttpStatus.FORBIDDEN, "CLIENT_APPROVAL_NOT_ALLOWED");
        }
        List<ClientTenderApproval> all = approvals.findByTender(tenantId, tenderId);
        if (approve && stateOf(all) == State.APPROVED) {
            throw new HandyFlowException("You have already approved this tender as it stands.", HttpStatus.CONFLICT, "ALREADY_APPROVED");
        }
        for (ClientTenderApproval a : all) {
            if (a.isApproved()) { a.invalidate("Replaced by a later decision from the client."); approvals.save(a); }
        }
        PortalUser user = portalUsers.findById(portalUserId).orElseThrow(() -> new ResourceNotFoundException("PortalUser", portalUserId.toString()));
        String subject = fingerprint(tenantId, tender);
        ClientTenderApproval row = ClientTenderApproval.decide(tenantId, tenderId, approve, subject, note, portalUserId, user.getFullName(), user.getEmail());
        approvals.save(row);
        audit.record(tenantId, approve ? "CLIENT_TENDER_CLIENT_APPROVED" : "CLIENT_TENDER_CLIENT_REJECTED", tenderId, AuditDetails.of(),
                AuditDetails.of("approvalId", row.getId(), "subjectVersion", row.getSubjectVersion(), "decidedBy", user.getFullName(), "email", user.getEmail(), "note", row.getNote()));
        log.info("Client tender {} by portal user={} tender={} tenant={}", approve ? "approved" : "rejected", portalUserId, tenderId, tenantId);
        return view(tenantId, tender, true);
    }

    // ── Keeping the approval honest ──────────────────────────────────────────

    /** Ends the approval in force if the tender has changed since it was given. Audited, with the reason. */
    @Transactional
    public void reconcile(TenantId tenantId, ClientTender tender) {
        List<ClientTenderApproval> all = approvals.findByTender(tenantId, tender.getId());
        ClientTenderApproval inForce = all.stream().filter(ClientTenderApproval::isApproved).findFirst().orElse(null);
        if (inForce == null) return;
        if (Objects.equals(inForce.getSubjectVersion(), fingerprint(tenantId, tender))) return;
        inForce.invalidate(ClientTenderApprovalRules.INVALIDATION_REASON);
        approvals.save(inForce);
        audit.record(tenantId, "CLIENT_TENDER_CLIENT_APPROVAL_ENDED", tender.getId(), AuditDetails.of("approvalId", inForce.getId(), "status", ClientTenderApproval.APPROVED),
                AuditDetails.of("status", ClientTenderApproval.INVALIDATED, "reason", inForce.getInvalidatedReason()));
    }

    /** What the client approves: the details, the requirements and where each stands, the key personnel and the whole price schedule. */
    String fingerprint(TenantId tenantId, ClientTender t) {
        List<String> lines = new ArrayList<>();
        lines.add("details|" + String.join("|", Objects.toString(t.getName()), Objects.toString(t.getTenderAuthority()), Objects.toString(t.getAuthorityReferenceNumber()),
                Objects.toString(t.getClosingDate()), Objects.toString(t.getBriefingDate()), Objects.toString(t.getSiteInspectionDate()),
                Objects.toString(t.getEstimatedValue()), Objects.toString(t.getIndustry()), Objects.toString(t.getRequiredClassOfWork())));
        requirements.findByTender(tenantId, t.getId()).forEach(r -> lines.add("req|" + r.getId() + "|" + r.getDescription() + "|" + r.getStatus()));
        personnel.findByTender(tenantId, t.getId()).forEach(p -> lines.add("person|" + p.getId() + "|" + p.getEmployeeId() + "|" + p.getRole()));
        pricing.findByTender(tenantId, t.getId()).ifPresent(p -> lines.add("pricing|" + p.getOverheadPct() + "|" + p.getContingencyPct() + "|" + p.getProfitPct() + "|"
                + p.isVatApplies() + "|" + p.getVatRatePct()));
        pricingLines.findByTender(tenantId, t.getId()).forEach(l -> lines.add("line|" + l.getId() + "|" + l.getSection() + "|" + l.getItemRef() + "|" + l.getDescription()
                + "|" + l.getUnit() + "|" + l.getQuantity() + "|" + l.getUnitCost()));
        return ClientTenderApprovalRules.fingerprint(lines);
    }

    // ── Helpers ──────────────────────────────────────────────────────────────

    private TenderView view(TenantId tenantId, ClientTender t, boolean representative) {
        reconcile(tenantId, t);
        List<ClientTenderApproval> all = approvals.findByTender(tenantId, t.getId());
        State state = stateOf(all);
        ClientTenderApproval newest = all.isEmpty() ? null : all.get(0);
        var reqs = requirements.findByTender(tenantId, t.getId());
        long open = reqs.stream().filter(r -> "MISSING".equals(r.getStatus()) || "PENDING_REVIEW".equals(r.getStatus())).count();
        BigDecimal price = null;
        try {
            var p = pricingService.getPricing(tenantId, t.getId());
            if (p != null && p.breakdown() != null) price = p.breakdown().priceInclVat();
        } catch (RuntimeException e) {
            log.debug("No price to show for client tender {}: {}", t.getId(), e.getMessage());
        }
        String why = ClientTenderApprovalRules.decisionProblem(representative, t.getStatus(), t.isClientApprovalRequired());
        return new TenderView(t.getId(), t.getTenderNumber(), t.getName(), t.getTenderAuthority(), t.getClosingDate(), t.getEstimatedValue(), t.getStatus(), price,
                reqs.size(), (int) open, personnel.findByTender(tenantId, t.getId()).size(), state.name(), why == null, why,
                newest == null ? null : newest.getDecidedByName(), newest == null ? null : newest.getDecidedAt(), newest == null ? null : newest.getNote());
    }

    private boolean isRepresentative(UUID portalUserId, Scope scope) {
        return grants.findActiveForUser(portalUserId).stream()
                .anyMatch(g -> g.getTenantId().equals(scope.tenantId().getValue()) && g.getClientId().equals(scope.clientId()) && g.isAuthorisedRepresentative());
    }

    private static State stateOf(List<ClientTenderApproval> newestFirst) {
        if (newestFirst.isEmpty()) return State.NONE;
        return switch (newestFirst.get(0).getStatus()) {
            case ClientTenderApproval.APPROVED -> State.APPROVED;
            case ClientTenderApproval.REJECTED -> State.REJECTED;
            default -> State.INVALIDATED;
        };
    }

    private ClientTender find(TenantId tenantId, UUID id) {
        return tenders.findByIdForTenant(tenantId, id).orElseThrow(() -> new ResourceNotFoundException("ClientTender", id.toString()));
    }
}
