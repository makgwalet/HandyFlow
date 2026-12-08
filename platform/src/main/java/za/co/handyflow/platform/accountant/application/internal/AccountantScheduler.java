package za.co.handyflow.platform.accountant.application.internal;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import za.co.handyflow.platform.accountant.domain.model.AccClient;
import za.co.handyflow.platform.accountant.domain.model.AccFicaDocument;
import za.co.handyflow.platform.accountant.domain.model.FeeNote;
import za.co.handyflow.platform.accountant.domain.model.TaxDeadline;
import za.co.handyflow.platform.accountant.domain.repository.*;
import za.co.handyflow.platform.shared.EmailService;
import za.co.handyflow.platform.shared.EmailTemplates;

import za.co.handyflow.platform.shared.SchedulerLease;
import za.co.handyflow.platform.shared.TenantId;

import java.time.Duration;
import java.time.LocalDate;
import java.util.HashSet;
import java.util.Set;
import java.util.UUID;

@Slf4j
@Component
@RequiredArgsConstructor
public class AccountantScheduler {

    private final TaxDeadlineRepository deadlineRepo;
    private final AccClientRepository   clientRepo;
    private final FeeNoteRepository     feeNoteRepo;
    private final EmailService          emailService;
    private final JdbcTemplate          jdbc;
    // NEW: backs processFicaDocumentReminders() — closes the "FICA
    // expiry reminders" gap.
    private final AccFicaDocumentRepository ficaDocRepo;
    private final SchedulerLease        lease;
    private final AccountantMailer      mailer;
    private final FeeNoteReminderService feeNoteReminders;

    /** Clients that must not be nagged or have things flipped: archived, inactive, or in a paused/closing stage. */
    private Set<UUID> quietClients() {
        Set<UUID> ids = new HashSet<>();
        jdbc.query("SELECT client_id FROM acc_client_lifecycle WHERE stage IN ('PAUSED','OFFBOARDING','CLOSED')",
                rs -> { ids.add(rs.getObject(1, UUID.class)); });
        jdbc.query("SELECT id FROM acc_clients WHERE deleted_at IS NOT NULL OR active = false",
                rs -> { ids.add(rs.getObject(1, UUID.class)); });
        return ids;
    }

    @Scheduled(cron = "0 0 6 * * *", zone = "Africa/Johannesburg")
    public void processDeadlines() {
        lease.runExclusively("accountant-deadlines", Duration.ofMinutes(30), this::runDeadlines);
    }

    void runDeadlines() {
        LocalDate today = LocalDate.now();
        log.info("AccountantScheduler: processing deadlines for {}", today);
        Set<UUID> quiet = quietClients();

        int flipped = 0;
        for (TaxDeadline d : deadlineRepo.findOverdue(today)) {
            if (quiet.contains(d.getClientId())) continue;
            try { d.markOverdue(); deadlineRepo.save(d); flipped++; }
            catch (Exception e) { log.warn("Could not mark deadline {} overdue: {}", d.getId(), e.toString()); }
        }

        int sent = 0;
        for (TaxDeadline d : deadlineRepo.findReminderCandidates(today, today.plusDays(30))) {
            if (quiet.contains(d.getClientId())) continue;
            try {
                long days = java.time.temporal.ChronoUnit.DAYS.between(today, d.getAdjustedDueDate());
                var decision = ReminderRules.decide(days, d.isReminder30Sent(), d.isReminder7Sent(), d.isReminder1Sent());
                if (!decision.send()) continue;
                sendDeadlineReminder(d, (int) days);
                if (decision.mark30()) d.markReminder30Sent();
                if (decision.mark7())  d.markReminder7Sent();
                if (decision.mark1())  d.markReminder1Sent();
                deadlineRepo.save(d);
                sent++;
            } catch (Exception e) {
                log.warn("Deadline reminder failed for {}: {}", d.getId(), e.toString());
            }
        }
        log.info("AccountantScheduler: deadline processing complete. Overdue={} reminders={}", flipped, sent);
    }

    @Scheduled(cron = "0 0 7 * * *", zone = "Africa/Johannesburg")
    public void processOverdueFeeNotes() {
        lease.runExclusively("accountant-overdue-fee-notes", Duration.ofMinutes(30), () -> {
            Set<UUID> quiet = quietClients();
            int n = 0;
            for (FeeNote f : feeNoteRepo.findOverdue(null, LocalDate.now())) {
                if (quiet.contains(f.getClientId())) continue;
                try { f.markOverdue(); feeNoteRepo.save(f); n++; }
                catch (Exception e) { log.warn("Could not mark fee note {} overdue: {}", f.getId(), e.toString()); }
            }
            if (n > 0) log.info("AccountantScheduler: marked {} fee notes OVERDUE", n);
        });
    }

    @Scheduled(cron = "0 0 8 * * *", zone = "Africa/Johannesburg")
    public void processFeeNoteReminders() {
        lease.runExclusively("accountant-fee-note-reminders", Duration.ofMinutes(30), () -> {
            int n = feeNoteReminders.run(LocalDate.now(), quietClients());
            if (n > 0) log.info("AccountantScheduler: sent {} payment reminders", n);
        });
    }

    @Scheduled(cron = "0 15 6 * * *", zone = "Africa/Johannesburg")
    public void processTcsPinReminders() {
        lease.runExclusively("accountant-tcs-pin", Duration.ofMinutes(30), () -> {
            LocalDate today = LocalDate.now();
            Set<UUID> quiet = quietClients();
            int n = 0;
            for (AccClient c : clientRepo.findTcsPinReminderCandidates(today, today.plusDays(30))) {
                if (quiet.contains(c.getId())) continue;
                try {
                    long days = java.time.temporal.ChronoUnit.DAYS.between(today, c.getTcsPinExpiry());
                    var decision = ReminderRules.decide(days, c.isTcsPinReminder30Sent(), c.isTcsPinReminder7Sent(), c.isTcsPinReminder1Sent());
                    if (!decision.send()) continue;
                    String firmEmail = lookupFirmEmail(c.getTenantId().getValue());
                    if (firmEmail != null) {
                        emailService.send(firmEmail,
                                String.format("[ACTION] TCS PIN expires in %d day%s — %s", days, days == 1 ? "" : "s", c.getTradingName()),
                                EmailTemplates.tcsPinExpiryReminder(c.getTradingName(), c.getTcsPinExpiry().toString(), (int) days));
                    }
                    if (decision.mark30()) c.markTcsPinReminder30Sent();
                    if (decision.mark7())  c.markTcsPinReminder7Sent();
                    if (decision.mark1())  c.markTcsPinReminder1Sent();
                    clientRepo.save(c);
                    n++;
                } catch (Exception e) {
                    log.warn("TCS PIN reminder failed for client {}: {}", c.getId(), e.toString());
                }
            }
            if (n > 0) log.info("AccountantScheduler: sent {} TCS PIN reminders", n);
        });
    }

    @Scheduled(cron = "0 45 6 * * *", zone = "Africa/Johannesburg")
    public void processFicaDocumentReminders() {
        lease.runExclusively("accountant-fica-docs", Duration.ofMinutes(30), () -> {
            LocalDate today = LocalDate.now();
            Set<UUID> quiet = quietClients();
            int n = 0;
            for (AccFicaDocument d : ficaDocRepo.findReminderCandidates(today, today.plusDays(30))) {
                if (quiet.contains(d.getClientId())) continue;
                try {
                    long days = java.time.temporal.ChronoUnit.DAYS.between(today, d.getExpiryDate());
                    var decision = ReminderRules.decide(days, d.isReminder30Sent(), d.isReminder7Sent(), d.isReminder1Sent());
                    if (!decision.send()) continue;
                    var client = clientRepo.findById(d.getClientId()).orElse(null);
                    String firmEmail = lookupFirmEmail(d.getTenantId());
                    if (client != null && firmEmail != null) {
                        emailService.send(firmEmail,
                                String.format("[ACTION] FICA document expires in %d day%s — %s", days, days == 1 ? "" : "s", client.getTradingName()),
                                EmailTemplates.ficaDocumentExpiryReminder(client.getTradingName(), d.getDocType(), d.getFileName(),
                                        d.getExpiryDate().toString(), (int) days));
                    }
                    if (decision.mark30()) d.markReminder30Sent();
                    if (decision.mark7())  d.markReminder7Sent();
                    if (decision.mark1())  d.markReminder1Sent();
                    ficaDocRepo.save(d);
                    n++;
                } catch (Exception e) {
                    log.warn("FICA reminder failed for document {}: {}", d.getId(), e.toString());
                }
            }
            if (n > 0) log.info("AccountantScheduler: sent {} FICA document reminders", n);
        });
    }

    private void sendDeadlineReminder(TaxDeadline d, int days) {
        var client = clientRepo.findById(d.getClientId()).orElse(null);
        if (client == null) return;
        String firmEmail = lookupFirmEmail(d.getTenantId());
        if (firmEmail != null) {
            emailService.send(firmEmail,
                    String.format("[ACTION] SARS %s due in %d day%s — %s", d.getDeadlineType(), days, days == 1 ? "" : "s", client.getTradingName()),
                    EmailTemplates.taxDeadlineReminder(client.getTradingName(), d.getDeadlineType(),
                            d.getAdjustedDueDate().toString(), days, d.getPeriodYear(), d.getPeriodMonth()));
        }
        // Separate, client-facing email in the firm's branding; honours the per-client opt-out.
        if (client.isClientDeadlineRemindersEnabled() && client.getContactEmail() != null) {
            mailer.send(TenantId.of(d.getTenantId()), client.getContactEmail(),
                    String.format("Reminder: your %s is due in %d day%s", ClientEmailContent.label(d.getDeadlineType()), days, days == 1 ? "" : "s"),
                    ClientEmailContent.deadlineReminder(client.getTradingName(), d.getDeadlineType(), d.getAdjustedDueDate(), days),
                    java.util.List.of());
        }
    }

    private String lookupFirmEmail(UUID tenantId) {
        try {
            return jdbc.queryForObject("SELECT contact_email FROM accountant_profiles WHERE tenant_id = ?", String.class, tenantId);
        } catch (Exception e) {
            log.warn("Could not look up firm email for tenant={}", tenantId);
            return null;
        }
    }
}
