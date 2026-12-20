package za.co.handyflow.platform.insurance.application.internal;

import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import za.co.handyflow.platform.insurance.domain.model.InsPolicy;
import za.co.handyflow.platform.insurance.domain.model.InsPolicyEvent;
import za.co.handyflow.platform.insurance.domain.repository.InsPolicyEventRepository;
import za.co.handyflow.platform.shared.TenantContext;

import java.util.UUID;

/** Writes the policy history. Runs inside the caller's transaction, so a change and its history line save together or not at all. */
@Component
@RequiredArgsConstructor
public class InsPolicyAudit {
    private final InsPolicyEventRepository events;

    public void record(InsPolicy p, String type, String summary, String oldValue, String newValue) {
        UUID actor = null;
        String name = null;
        try {
            if (TenantContext.hasTenant()) { actor = TenantContext.getCurrentUserId(); name = TenantContext.getCurrentUserName(); }
        } catch (RuntimeException ignored) { /* system run: no signed-in person */ }
        events.save(InsPolicyEvent.of(p.getTenantId(), p.getId(), type, summary, oldValue, newValue, actor, actor == null ? "System" : name));
    }
}
