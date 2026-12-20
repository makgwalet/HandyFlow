package za.co.handyflow.platform.insurance.application.internal;

import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import za.co.handyflow.platform.identity.TenantFacade;
import za.co.handyflow.platform.insurance.domain.model.DocumentMailRules;
import za.co.handyflow.platform.insurance.domain.model.InsPolicy;
import za.co.handyflow.platform.insurance.domain.repository.InsPolicyRepository;
import za.co.handyflow.platform.shared.EmailService;
import za.co.handyflow.platform.shared.HandyFlowException;
import za.co.handyflow.platform.shared.ResourceNotFoundException;
import za.co.handyflow.platform.shared.TenantContext;
import za.co.handyflow.platform.shared.TenantId;

import java.util.List;
import java.util.UUID;

/** Emails one of the Insurance PDFs to one address, from the business's own letterhead, and notes it in the history. */
@Service
@RequiredArgsConstructor
public class InsDocumentMailService {

    public record MailRequest(String to, String message) {}

    private final InsDocumentService documents;
    private final InsPolicyRepository policies;
    private final InsPolicyAudit audit;
    private final InsAccess access;
    private final EmailService email;
    private final TenantFacade tenants;
    private final JdbcTemplate jdbc;

    private static HandyFlowException bad(String m) { return new HandyFlowException(m, HttpStatus.BAD_REQUEST, "INSURANCE_EMAIL_INVALID"); }

    private String company(TenantId t) {
        return tenants.findTenantDetails(t).map(d -> d.companyName()).orElse(null);
    }

    private void check(MailRequest r) {
        String p = DocumentMailRules.addressProblem(r.to());
        if (p == null) p = DocumentMailRules.messageProblem(r.message());
        if (p != null) throw bad(p);
    }

    @Transactional
    public void sendPolicyPdf(TenantId t, UUID policyId, String kind, MailRequest r) {
        if (!DocumentMailRules.POLICY_KINDS.contains(kind)) throw bad("Unknown document");
        check(r);
        InsPolicy p = policies.findActiveById(t, policyId).orElseThrow(() -> new ResourceNotFoundException("InsPolicy", policyId.toString()));
        access.requireLine(t, p.getLineOfBusiness());
        access.requirePolicyEntity(t, p.getId());
        byte[] pdf = switch (kind) {
            case DocumentMailRules.SCHEDULE -> documents.schedule(t, policyId);
            case DocumentMailRules.PROOF_OF_COVER -> documents.proofOfCover(t, policyId);
            default -> documents.renewalComparison(t, policyId);
        };
        String to = r.to().trim(), co = company(t);
        email.sendWithAttachment(to, DocumentMailRules.subject(kind, co, p.getPolicyNumber()), DocumentMailRules.body(kind, co, p.getPolicyNumber(), r.message()),
                DocumentMailRules.fileName(kind, p.getPolicyNumber()), pdf);
        audit.record(p, "DOCUMENT_EMAILED", DocumentMailRules.kindLabel(kind) + " emailed to " + to, null, null);
    }

    @Transactional
    public void sendClaimPack(TenantId t, UUID claimId, MailRequest r) {
        check(r);
        byte[] pdf = documents.claimPack(t, claimId);   // also checks the claim exists and is within the person's types of cover
        String ref = jdbc.query("SELECT claim_number FROM ins_claims WHERE tenant_id = ? AND id = ?", rs -> rs.next() ? rs.getString(1) : null, t.getValue(), claimId);
        String to = r.to().trim(), co = company(t);
        email.sendWithAttachment(to, DocumentMailRules.subject(DocumentMailRules.CLAIM_PACK, co, ref), DocumentMailRules.body(DocumentMailRules.CLAIM_PACK, co, ref, r.message()),
                DocumentMailRules.fileName(DocumentMailRules.CLAIM_PACK, ref), pdf);
        UUID actor = null; String name = null;
        try { actor = TenantContext.getCurrentUserId(); name = TenantContext.getCurrentUserName(); } catch (RuntimeException ignored) { /* system */ }
        jdbc.update("INSERT INTO ins_claim_events (id, tenant_id, claim_id, event_type, summary, actor_id, actor_name) VALUES (?,?,?,?,?,?,?)",
                UUID.randomUUID(), t.getValue(), claimId, "EMAIL", "Claim pack emailed to " + to, actor, name);
    }

    public static List<String> kinds() { return DocumentMailRules.POLICY_KINDS; }
}
