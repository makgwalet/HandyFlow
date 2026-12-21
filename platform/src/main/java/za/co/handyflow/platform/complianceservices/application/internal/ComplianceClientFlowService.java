package za.co.handyflow.platform.complianceservices.application.internal;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import za.co.handyflow.platform.complianceservices.domain.model.*;
import za.co.handyflow.platform.complianceservices.domain.repository.*;
import za.co.handyflow.platform.complianceservices.dto.ClientFlowDtos.*;
import za.co.handyflow.platform.shared.HandyFlowException;
import za.co.handyflow.platform.shared.ResourceNotFoundException;
import za.co.handyflow.platform.shared.TenantId;

import java.time.LocalDate;
import java.util.*;

/**
 * Things that make a long client list workable: who looks after each client, counts that do not depend on how many are on screen, a
 * one-page overview of a client with the steps still to do, and actions on many clients at once. A bulk action does each client on its own,
 * so one that fails never stops the rest, and says which failed and why.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class ComplianceClientFlowService {

    static final int NEXT_DEADLINES = 5;

    private final ComplianceClientRepository clients;
    private final ClientComplianceDeadlineRepository deadlines;
    private final ComplianceDocumentRequestRepository requests;
    private final ComplianceAgreementRepository agreements;
    private final ComplianceClientObligationRepository obligations;
    private final CompliancePortalGrantRepository grants;
    private final ClientDeadlineGenerationService generation;

    @Transactional(readOnly = true)
    public Counts counts(TenantId tenantId) {
        long active = clients.countByStatus(tenantId, "ACTIVE");
        long inactive = clients.countByStatus(tenantId, "INACTIVE");
        return new Counts(active + inactive, active, inactive);
    }

    @Transactional
    public void assignOwner(TenantId tenantId, UUID clientId, UUID userId, UUID by) {
        ComplianceClient c = clients.findByIdForTenant(tenantId, clientId).orElseThrow(() -> new ResourceNotFoundException("ComplianceClient", clientId.toString()));
        c.assignOwner(userId, by);
        clients.save(c);
    }

    public BulkResult bulkAssignOwner(TenantId tenantId, List<UUID> ids, UUID userId, UUID by) {
        requireBulk(ids);
        int done = 0;
        List<BulkFailure> failed = new ArrayList<>();
        for (UUID id : new LinkedHashSet<>(ids)) {
            try {
                assignOwner(tenantId, id, userId, by);
                done++;
            } catch (RuntimeException e) {
                failed.add(new BulkFailure(id, nameOf(tenantId, id), e.getMessage()));
            }
        }
        return new BulkResult(done, failed.size(), 0, failed);
    }

    /** Works out the next 12 months of deadlines for each chosen client. A client with no obligations decided yet is reported, not treated as an error that stops the rest. */
    public BulkResult bulkGenerate(TenantId tenantId, List<UUID> ids, UUID by, LocalDate today) {
        requireBulk(ids);
        int done = 0, created = 0;
        List<BulkFailure> failed = new ArrayList<>();
        for (UUID id : new LinkedHashSet<>(ids)) {
            try {
                created += generation.generate(tenantId, id, 12, by, today).created();
                done++;
            } catch (HandyFlowException e) {
                failed.add(new BulkFailure(id, nameOf(tenantId, id), "DEADLINES_NO_OBLIGATIONS".equals(e.getErrorCode()) ? "No obligations decided yet" : e.getMessage()));
            } catch (RuntimeException e) {
                log.warn("[ComplianceServices] bulk generate for client {} failed: {}", id, e.getMessage());
                failed.add(new BulkFailure(id, nameOf(tenantId, id), "Could not be done"));
            }
        }
        return new BulkResult(done, failed.size(), created, failed);
    }

    @Transactional(readOnly = true)
    public Overview overview(TenantId tenantId, UUID clientId, LocalDate today) {
        ComplianceClient c = clients.findByIdForTenant(tenantId, clientId).orElseThrow(() -> new ResourceNotFoundException("ComplianceClient", clientId.toString()));
        List<ClientComplianceDeadline> open = deadlines.findPendingByClient(tenantId, clientId);
        int overdue = 0;
        List<DeadlineItem> next = new ArrayList<>();
        for (ClientComplianceDeadline d : open) {
            boolean late = d.getDueDate().isBefore(today);
            if (late) overdue++;
            if (next.size() < NEXT_DEADLINES) next.add(new DeadlineItem(d.getId(), d.getDueDate(), d.getDeadlineType(), d.getDescription(), d.getStatus(), late));
        }
        int openRequests = 0;
        for (ComplianceDocumentRequest r : requests.findForClient(tenantId, clientId)) if ("OPEN".equals(r.getStatus())) openRequests++;
        int active = 0;
        LocalDate nextBilling = null;
        for (ComplianceAgreement a : agreements.findForClient(tenantId, clientId)) {
            if (!AgreementRules.ACTIVE.equals(a.getStatus())) continue;
            active++;
            LocalDate n = AgreementRules.nextBilling(a.getFirstBillingDate(), a.getEndDate(), a.getBillingFrequency(), today);
            if (n != null && (nextBilling == null || n.isBefore(nextBilling))) nextBilling = n;
        }
        boolean hasObligations = !obligations.findForClient(tenantId, clientId).isEmpty();
        boolean hasDeadlines = !deadlines.findLiveByClient(tenantId, clientId).isEmpty();
        boolean invited = !grants.findForClient(tenantId, clientId).isEmpty();
        List<SetupStep> steps = ClientSetupRules.steps(c.getCrmCustomerId() != null, c.getOwnerUserId() != null, hasObligations, hasDeadlines, invited);
        return new Overview(clientId, c.getOwnerUserId(), open.size(), overdue, next, openRequests, active, nextBilling, steps, ClientSetupRules.doneCount(steps));
    }

    private void requireBulk(List<UUID> ids) {
        String p = ClientListRules.bulkProblem(ids);
        if (p != null) throw new HandyFlowException(p, HttpStatus.BAD_REQUEST, "CLIENT_BULK_INVALID");
    }

    private String nameOf(TenantId tenantId, UUID id) {
        return clients.findByIdForTenant(tenantId, id).map(ComplianceClient::getName).orElse(null);
    }
}
