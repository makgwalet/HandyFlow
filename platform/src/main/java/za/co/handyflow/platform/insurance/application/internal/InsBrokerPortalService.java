package za.co.handyflow.platform.insurance.application.internal;

import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.PageRequest;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;
import za.co.handyflow.platform.billing.FeatureGuard;
import za.co.handyflow.platform.insurance.domain.model.BrokerLinkRules;
import za.co.handyflow.platform.insurance.dto.InsClaimDtos.ClaimSummary;
import za.co.handyflow.platform.insurance.dto.InsDetailDtos.DocumentResponse;
import za.co.handyflow.platform.insurance.dto.InsPolicyResponse;
import za.co.handyflow.platform.insurance.dto.InsPremiumDtos.InstalmentResponse;
import za.co.handyflow.platform.shared.HandyFlowException;
import za.co.handyflow.platform.shared.RateLimiter;
import za.co.handyflow.platform.shared.TenantContext;
import za.co.handyflow.platform.shared.TenantId;

import java.time.Instant;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.function.Supplier;
import java.util.stream.Collectors;

/**
 * What a broker can do with a private link. No sign-in: the link's secret is the credential, so every request re-checks it, and
 * a wrong, expired or switched-off link all look the same (not found). The broker acts through the ordinary insurance services,
 * as "Broker: &lt;name&gt;", so every rule those services enforce still applies and history shows who did it.
 * A link may be limited to one legal entity; then nothing of any other entity can be reached through it.
 * Deliberately NOT transactional here: the rate limiter writes, and each service call makes its own transaction.
 */
@Service
@RequiredArgsConstructor
public class InsBrokerPortalService {

    public record Link(UUID id, UUID tenantId, String label, boolean canWrite, UUID entityId, Instant expiresAt) {}
    public record Info(String label, boolean canWrite, Instant expiresAt, List<String> policyDocTypes, List<String> claimDocTypes) {}
    public record Overview(Info info, List<InsPolicyResponse> policies, List<ClaimSummary> claims, List<InstalmentResponse> premiums) {}

    private final JdbcTemplate jdbc;
    private final RateLimiter rateLimiter;
    private final FeatureGuard featureGuard;
    private final InsPolicyService policyService;
    private final InsClaimService claimService;
    private final InsPremiumService premiumService;
    private final InsPolicyDetailService detailService;
    private final InsDocumentService documentService;

    private static HandyFlowException notFound() { return new HandyFlowException("This link is not available", HttpStatus.NOT_FOUND, "NOT_FOUND"); }

    // ── the link itself ──────────────────────────────────────────────────────

    public Link resolve(String token, String clientIp) {
        String ip = clientIp == null || clientIp.isBlank() ? "unknown" : clientIp;
        if (!rateLimiter.tryConsume("insurance:broker:" + ip, 60, 60_000L)) throw new HandyFlowException("Too many requests, please try again shortly", HttpStatus.TOO_MANY_REQUESTS, "RATE_LIMITED");
        if (!BrokerLinkRules.tokenFormatOk(token)) throw notFound();
        record Row(UUID id, UUID tenant, String label, boolean write, UUID entity, Instant expires, Instant revoked) {}
        Row r = jdbc.query("SELECT id, tenant_id, label, can_write, legal_entity_id, expires_at, revoked_at FROM ins_broker_links WHERE token_hash = ?",
                rs -> rs.next() ? new Row(rs.getObject(1, UUID.class), rs.getObject(2, UUID.class), rs.getString(3), rs.getBoolean(4), rs.getObject(5, UUID.class),
                        rs.getTimestamp(6).toInstant(), rs.getTimestamp(7) == null ? null : rs.getTimestamp(7).toInstant()) : null, BrokerLinkRules.hash(token));
        if (r == null || !"ACTIVE".equals(BrokerLinkRules.state(r.expires(), r.revoked(), Instant.now()))) throw notFound();
        jdbc.update("UPDATE ins_broker_links SET last_used_at = now(), use_count = use_count + 1 WHERE id = ?", r.id());
        return new Link(r.id(), r.tenant(), r.label(), r.write(), r.entity(), r.expires());
    }

    /** Runs {@code work} as this link's broker, in the link's company, and always leaves the thread clean. */
    private <T> T as(Link l, Supplier<T> work) {
        TenantContext.setTenantId(l.tenantId().toString());
        TenantContext.setUserName(BrokerLinkRules.actor(l.label()));
        try {
            featureGuard.requireModule("insurance");
            return work.get();
        } finally {
            TenantContext.clear();
        }
    }

    private static TenantId t(Link l) { return TenantId.of(l.tenantId()); }

    private void requireWrite(Link l) {
        if (!l.canWrite()) throw new HandyFlowException("This link is for viewing only", HttpStatus.FORBIDDEN, "INSURANCE_BROKER_READ_ONLY");
    }

    private Set<UUID> policyIds(Link l) {
        if (l.entityId() == null) return null;   // null = no limit
        return Set.copyOf(jdbc.queryForList("SELECT id FROM ins_policies WHERE tenant_id = ? AND legal_entity_id = ?", UUID.class, l.tenantId(), l.entityId()));
    }

    private void requirePolicy(Link l, UUID policyId) {
        Set<UUID> ids = policyIds(l);
        if (ids != null && !ids.contains(policyId)) throw notFound();
    }

    private void requireClaim(Link l, UUID claimId) {
        if (l.entityId() == null) return;
        List<UUID> p = jdbc.queryForList("SELECT policy_id FROM ins_claims WHERE tenant_id = ? AND id = ?", UUID.class, l.tenantId(), claimId);
        if (p.isEmpty()) throw notFound();
        requirePolicy(l, p.get(0));
    }

    // ── reading ──────────────────────────────────────────────────────────────

    public Overview overview(Link l) {
        return as(l, () -> {
            Set<UUID> ids = policyIds(l);
            List<InsPolicyResponse> policies = policyService.search(t(l), null, null, null, PageRequest.of(0, 500)).getContent().stream()
                    .filter(p -> ids == null || ids.contains(p.id())).collect(Collectors.toList());
            List<ClaimSummary> claims = claimService.list(t(l), null, null, null).stream().filter(c -> ids == null || ids.contains(c.policyId())).collect(Collectors.toList());
            List<InstalmentResponse> premiums = premiumService.list(t(l), null, null, null, null).stream().filter(p -> ids == null || ids.contains(p.policyId())).collect(Collectors.toList());
            return new Overview(new Info(l.label(), l.canWrite(), l.expiresAt(), za.co.handyflow.platform.insurance.domain.model.InsuranceRules.DOC_TYPES, za.co.handyflow.platform.insurance.domain.model.ClaimRules.DOC_TYPES),
                    policies, claims, premiums);
        });
    }

    public List<DocumentResponse> policyDocuments(Link l, UUID policyId) {
        requirePolicy(l, policyId);
        return as(l, () -> detailService.documents(t(l), policyId));
    }

    public List<DocumentResponse> claimDocuments(Link l, UUID claimId) {
        requireClaim(l, claimId);
        return as(l, () -> claimService.documents(t(l), claimId));
    }

    public byte[] policyPdf(Link l, UUID policyId, String kind) {
        requirePolicy(l, policyId);
        return as(l, () -> switch (kind) {
            case "schedule" -> documentService.schedule(t(l), policyId);
            case "proof-of-cover" -> documentService.proofOfCover(t(l), policyId);
            default -> throw notFound();
        });
    }

    // ── writing ──────────────────────────────────────────────────────────────

    public DocumentResponse uploadPolicyDocument(Link l, UUID policyId, String docType, MultipartFile file) {
        requireWrite(l);
        requirePolicy(l, policyId);
        return as(l, () -> detailService.upload(t(l), policyId, docType, file));
    }

    public DocumentResponse uploadClaimDocument(Link l, UUID claimId, String docType, MultipartFile file) {
        requireWrite(l);
        requireClaim(l, claimId);
        return as(l, () -> claimService.upload(t(l), claimId, docType, file));
    }

    public void addClaimNote(Link l, UUID claimId, String text) {
        requireWrite(l);
        requireClaim(l, claimId);
        String problem = BrokerLinkRules.noteProblem(text);
        if (problem != null) throw new HandyFlowException(problem, HttpStatus.BAD_REQUEST, "INSURANCE_NOTE_INVALID");
        as(l, () -> { claimService.addNote(t(l), claimId, BrokerLinkRules.actor(l.label()) + ": " + text.trim()); return null; });
    }
}
