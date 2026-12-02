package za.co.handyflow.platform.desk.application.internal;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;

/**
 * Runs rules only after the ticket change has been saved for good, so a rule that fails or is slow can never undo or block
 * creating a ticket, replying to one or changing its status.
 */
@Component
@RequiredArgsConstructor
@Slf4j
public class DeskAutomationListener {

    private final DeskAutomationService automation;

    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT, fallbackExecution = true)
    public void on(DeskAutomationEvent e) {
        try {
            automation.run(e.tenantId(), e.ticketId(), e.trigger(), e.newStatus());
        } catch (RuntimeException ex) {
            log.warn("Automation failed for ticket={} trigger={}: {}", e.ticketId(), e.trigger(), ex.toString());
        }
    }
}
