package za.co.handyflow.platform.pos.application.internal;

import lombok.RequiredArgsConstructor;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import za.co.handyflow.platform.audittrail.application.AuditTrailFacade;
import za.co.handyflow.platform.pos.domain.model.PosTill;
import za.co.handyflow.platform.pos.domain.repository.PosCashSessionRepository;
import za.co.handyflow.platform.pos.domain.repository.PosTillRepository;
import za.co.handyflow.platform.pos.dto.CreateTillRequest;
import za.co.handyflow.platform.pos.dto.TillResponse;
import za.co.handyflow.platform.pos.dto.UpdateTillRequest;
import za.co.handyflow.platform.shared.BusinessException;
import za.co.handyflow.platform.shared.NotFoundException;
import za.co.handyflow.platform.shared.TenantId;

import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Tills and the multi-till setting (phase 1B-2a). Nothing here changes how a sale finds its session; that is 1B-2b.
 */
@Service
@RequiredArgsConstructor
public class PosTillService {

    private final PosTillRepository tillRepo;
    private final PosCashSessionRepository sessionRepo;
    private final PosSettingsService settings;
    private final AuditTrailFacade trail;

    @Transactional(readOnly = true)
    public List<TillResponse> list(TenantId tenantId) {
        return tillRepo.findAllForTenant(tenantId).stream().map(PosTillService::map).toList();
    }

    @Transactional
    public TillResponse create(TenantId tenantId, CreateTillRequest req) {
        String code = PosTillRules.normaliseCode(req == null ? null : req.code());
        String name = PosTillRules.normaliseName(req == null ? null : req.name());
        if (code == null) throw new BusinessException("Till code must be 1 to 20 letters, digits or dashes.");
        if (name == null) throw new BusinessException("Till name must be 1 to 100 characters.");
        if (tillRepo.codeExists(tenantId, code)) throw new BusinessException("A till with code " + code + " already exists.");
        PosTill till;
        try {
            till = tillRepo.saveAndFlush(PosTill.create(tenantId, code, name));
        } catch (DataIntegrityViolationException e) {
            throw new BusinessException("A till with code " + code + " already exists.");
        }
        trail.record(tenantId, "POS_TILL_CREATED", "POS_TILL", till.getId(), null, Map.of("code", code, "name", name));
        return map(till);
    }

    @Transactional
    public TillResponse update(TenantId tenantId, UUID id, UpdateTillRequest req) {
        PosTill till = tillRepo.findByIdAndTenantId(id, tenantId).orElseThrow(() -> new NotFoundException("Till not found"));
        Map<String, Object> before = Map.of("name", till.getName(), "active", till.isActive());
        if (req != null && req.name() != null) {
            String name = PosTillRules.normaliseName(req.name());
            if (name == null) throw new BusinessException("Till name must be 1 to 100 characters.");
            till.rename(name);
        }
        if (req != null && req.active() != null && req.active() != till.isActive()) {
            if (!req.active()) {
                String why = PosTillRules.cannotRetire(sessionRepo.hasOpenSessionOnTill(tenantId, id));
                if (why != null) throw new BusinessException(why);
                if (settings.multiTill(tenantId) && tillRepo.countActive(tenantId) <= 1) {
                    throw new BusinessException("Keep at least one active till while several tills are on.");
                }
            }
            till.setActive(req.active());
        }
        tillRepo.save(till);
        trail.record(tenantId, "POS_TILL_UPDATED", "POS_TILL", till.getId(), before,
                Map.of("name", till.getName(), "active", till.isActive()));
        return map(till);
    }

    /** Turns the multi-till setting on or off. Takes effect for sales in 1B-2b. */
    @Transactional
    public boolean setMultiTill(TenantId tenantId, boolean enabled, UUID userId) {
        boolean current = settings.multiTill(tenantId);
        if (current == enabled) return enabled;
        String why = enabled
                ? PosTillRules.cannotTurnOn(sessionRepo.countOpen(tenantId), tillRepo.countActive(tenantId))
                : PosTillRules.cannotTurnOff(sessionRepo.hasOpenTillSession(tenantId));
        if (why != null) throw new BusinessException(why);
        settings.setMultiTill(tenantId, enabled);
        trail.record(tenantId, "POS_MULTI_TILL_CHANGED", "POS_SETTINGS", tenantId.getValue(),
                Map.of("multiTill", current), Map.of("multiTill", enabled, "by", String.valueOf(userId)));
        return enabled;
    }

    private static TillResponse map(PosTill t) {
        return new TillResponse(t.getId(), t.getCode(), t.getName(), t.isActive(), t.getCreatedAt());
    }
}
