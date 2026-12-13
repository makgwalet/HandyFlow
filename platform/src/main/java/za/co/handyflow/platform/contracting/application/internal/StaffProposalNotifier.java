package za.co.handyflow.platform.contracting.application.internal;

import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;
import za.co.handyflow.platform.contracting.domain.model.StaffProposalNoticeRules;
import za.co.handyflow.platform.shared.TenantId;

import java.time.Clock;
import java.time.Instant;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Tells a counterparty, after the commit, that staff proposed a change to them. A rolled-back proposal sends nothing and a mail failure
 * never undoes a proposal. At most one email per party in ten minutes (per instance, in memory: after a restart an extra email is
 * possible, never a missing one).
 */
@Slf4j
@Component
public class StaffProposalNotifier {

    private final ContractNegotiationAccessService access;
    private final Clock clock;
    private final Map<UUID, Instant> lastSent = new ConcurrentHashMap<>();

    @org.springframework.beans.factory.annotation.Autowired
    StaffProposalNotifier(ContractNegotiationAccessService access) { this(access, Clock.systemUTC()); }

    StaffProposalNotifier(ContractNegotiationAccessService access, Clock clock) {
        this.access = access;
        this.clock = clock;
    }

    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT, fallbackExecution = true)
    void on(StaffProposalMade e) {
        try {
            Instant now = clock.instant();
            if (StaffProposalNoticeRules.tooSoon(lastSent.get(e.partyId()), now)) return;
            access.tellPartyOfStaffProposal(TenantId.of(e.tenantId()), e.contractId(), e.partyId(), e.by());
            lastSent.put(e.partyId(), now);
        } catch (Exception ex) {
            log.error("[NEGOTIATION] Could not tell party={} about a staff proposal on contract={}: {}", e.partyId(), e.contractId(), ex.getMessage());
        }
    }
}
