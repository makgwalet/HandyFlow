package za.co.handyflow.platform.contracting.scheduler;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import za.co.handyflow.platform.contracting.application.internal.ContractingService;
import za.co.handyflow.platform.contracting.domain.model.Contract;
import za.co.handyflow.platform.contracting.domain.model.SignerReminderRules;
import za.co.handyflow.platform.contracting.domain.repository.ContractRepository;
import za.co.handyflow.platform.shared.SchedulerLease;

import java.time.Duration;
import java.time.Instant;

/**
 * Reminds signers who have not signed: three days after their link went out, then every three days, at most three times
 * (SignerReminderRules). Each reminder carries a fresh signing link. Runs once a day, on one server at a time.
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class ContractSignerReminderScheduler {

    static final String LOCK = "contracting-signer-reminders";

    private final SchedulerLease lease;
    private final ContractRepository contractRepo;
    private final ContractingService service;

    @Scheduled(cron = "0 0 9 * * *", zone = "Africa/Johannesburg")
    public void sweep() {
        lease.runExclusively(LOCK, Duration.ofMinutes(30), this::run);
    }

    void run() {
        int reminded = 0, failures = 0;
        for (Contract c : contractRepo.findOutForSigningSince(Instant.now().minus(SignerReminderRules.GAP))) {
            try {
                reminded += service.remindSigners(c.getTenantId(), c.getId());
            } catch (Exception e) {
                failures++;
                log.warn("[Contracting] Signer reminder failed for contract {}: {}", c.getContractNumber(), e.getMessage());
            }
        }
        if (reminded > 0 || failures > 0) log.info("[Contracting] Signer reminders: {} sent, {} failure(s)", reminded, failures);
    }
}
