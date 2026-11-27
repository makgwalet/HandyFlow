package za.co.handyflow.platform.payrollbureau.application.internal;

import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import za.co.handyflow.platform.payrollbureau.domain.model.PayClient;
import za.co.handyflow.platform.payrollbureau.domain.model.PayClientDesign;
import za.co.handyflow.platform.payrollbureau.domain.repository.PayClientDesignRepository;
import za.co.handyflow.platform.payrollbureau.domain.repository.PayClientRepository;
import za.co.handyflow.platform.payrollbureau.domain.rules.DesignRules;
import za.co.handyflow.platform.payrollbureau.domain.rules.DesignRules.Design;
import za.co.handyflow.platform.payrollbureau.dto.PayDesignDtos.*;
import za.co.handyflow.platform.shared.HandyFlowException;
import za.co.handyflow.platform.shared.ResourceNotFoundException;
import za.co.handyflow.platform.shared.TenantId;

import java.util.UUID;

/** Each client's look for payslips and tax certificate copies. It is read whenever a PDF is made, so a saved change applies from then on. */
@Service
@RequiredArgsConstructor
public class PayDesignService {

    private final PayClientDesignRepository designRepo;
    private final PayClientRepository clientRepo;
    private final PayStaffDirectory staffDirectory;

    /** The client's design, or the defaults. Used when a PDF is made; never writes. */
    @Transactional(readOnly = true)
    public Design designFor(UUID tenantId, UUID clientId) {
        return designRepo.findByClient(tenantId, clientId).map(PayClientDesign::toDesign).orElse(DesignRules.defaults());
    }

    @Transactional(readOnly = true)
    public DesignResponse get(TenantId tenantId, UUID clientId) {
        UUID tid = tenantId.getValue();
        PayClient client = client(tid, clientId);
        PayClientDesign saved = designRepo.findByClient(tid, clientId).orElse(null);
        Design d = saved == null ? DesignRules.defaults() : saved.toDesign();
        String by = saved == null || saved.getUpdatedBy() == null ? null : staffDirectory.find(tid, saved.getUpdatedBy()).map(s -> s.name()).orElse(null);
        return new DesignResponse(clientId, d.accent(), d.paper(), d.fontSize(), d.footer(), d.employerContributions(), d.leaveBalances(), d.taxReferences(),
                d.bankDetails(), saved != null, client.getLogoEvidenceId() != null, by, saved == null ? null : saved.getUpdatedAt());
    }

    @Transactional
    public DesignResponse save(TenantId tenantId, UUID clientId, UUID userId, DesignRequest req) {
        UUID tid = tenantId.getValue();
        client(tid, clientId);
        Design d = validate(req);
        PayClientDesign entity = designRepo.findByClient(tid, clientId).orElseGet(() -> PayClientDesign.create(tid, clientId));
        entity.apply(d, userId);
        designRepo.save(entity);
        return get(tenantId, clientId);
    }

    /** Checks a design from the screen, saved or not. Used by save and by the previews. */
    public Design validate(DesignRequest req) {
        String problem = DesignRules.problem(req.accent(), req.paper(), req.fontSize(), req.footer());
        if (problem != null) throw new HandyFlowException(problem, HttpStatus.BAD_REQUEST, "INVALID_DESIGN");
        return new Design(req.accent().toUpperCase(), req.paper(), req.fontSize(), DesignRules.cleanFooter(req.footer()),
                req.employerContributions(), req.leaveBalances(), req.taxReferences(), req.bankDetails());
    }

    private PayClient client(UUID tid, UUID clientId) {
        return clientRepo.findActiveById(tid, clientId).orElseThrow(() -> new ResourceNotFoundException("PayClient", clientId.toString()));
    }
}
