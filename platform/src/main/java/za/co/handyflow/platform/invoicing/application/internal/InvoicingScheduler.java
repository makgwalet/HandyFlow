package za.co.handyflow.platform.invoicing.application.internal;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;
import za.co.handyflow.platform.crm.CrmFacade;
import za.co.handyflow.platform.identity.TenantFacade;
import za.co.handyflow.platform.invoicing.domain.model.ReminderRules;
import za.co.handyflow.platform.invoicing.domain.model.Invoice;
import za.co.handyflow.platform.invoicing.domain.model.InvoiceLineItem;
import za.co.handyflow.platform.invoicing.domain.model.Quote;
import za.co.handyflow.platform.invoicing.domain.model.RecurringSchedule;
import za.co.handyflow.platform.invoicing.domain.model.RecurringScheduleStatus;
import za.co.handyflow.platform.invoicing.domain.repository.InvoiceRepository;
import za.co.handyflow.platform.invoicing.domain.repository.QuoteRepository;
import za.co.handyflow.platform.invoicing.domain.repository.RecurringScheduleRepository;
import za.co.handyflow.platform.notifications.domain.model.NotificationType;
import za.co.handyflow.platform.shared.EmailService;
import za.co.handyflow.platform.shared.TenantId;

import java.time.Instant;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.UUID;

@Slf4j
@Component
@RequiredArgsConstructor
class InvoicingScheduler {

    /** The company's calendar; field-injected so the constructor stays as it was (absent only in a hand-built service). */
    @org.springframework.beans.factory.annotation.Autowired(required = false)
    private za.co.handyflow.platform.shared.BusinessCalendar calendar;

    // VAT is due at the rate in force on the issue day, so stored schedule lines are re-rated when the invoice is issued.
    @org.springframework.beans.factory.annotation.Autowired(required = false)
    private VatRerate vatRerate;

    /** The company's business day today, never the server's. */
    private LocalDate today(TenantId tenantId) {
        return za.co.handyflow.platform.shared.BusinessCalendar.todayOf(calendar, tenantId);
    }

    /** The company's reminder settings (field-injected so the constructor stays as it was; absent only in a hand-built service). */
    @org.springframework.beans.factory.annotation.Autowired(required = false)
    private ReminderSettingsService reminderSettings;

    /** SMS reminders on the same ladder as the email (field-injected; off unless the company switches them on). */
    @org.springframework.beans.factory.annotation.Autowired(required = false)
    private SmsReminderService smsReminders;

    private final QuoteRepository              quoteRepository;
    private final org.springframework.context.ApplicationEventPublisher eventPublisher;
    private final RecurringScheduleRepository  scheduleRepository;
    private final InvoiceRepository            invoiceRepository;
    private final InvoiceNumberGenerator       invoiceNumberGenerator;
    private final InvoicePaymentTermsResolver  paymentTermsResolver;
    private final StaffNotifier                staffNotifier;
    private final QuoteService                 quoteService;
    private final EmailService                 emailService;
    private final CrmFacade                    crmFacade;
    // NEW: sign-off given to close out the recurring-invoice email send.
    // Same two dependencies QuoteService.convertToInvoice already uses for
    // the identical "generate PDF, email it, don't let a bounce roll back
    // an already-saved invoice" pattern.
    private final InvoicePdfService            invoicePdfService;
    private final TenantFacade                 tenantFacade;
    // Hard invoice cap (Decision 2): a recurring invoice that would go over the cap is delayed, never skipped or forced.
    private final za.co.handyflow.platform.usage.UsageCapFacade usageCap;
    private final RecurringInvoiceQueue        delayQueue;
    private final org.springframework.transaction.support.TransactionTemplate tx;
    private final CustomerMailer               mailer;

    /** How long a delayed recurring invoice may wait, from its original billing date, before the administrators are escalated to. */
    @org.springframework.beans.factory.annotation.Value("${handyflow.invoicing.recurring-max-delay-days:7}")
    private int maxDelayDays;

    private static final java.time.ZoneId SA = java.time.ZoneId.of("Africa/Johannesburg");
    private static final java.time.Duration LEASE_MAX_HOLD = java.time.Duration.ofMinutes(30);

    // With several application instances each nightly sweep must run on exactly one (a second recurring-invoice sweep
    // would issue the same invoices twice). Field-injected so hand-built schedulers in tests still construct.
    @org.springframework.beans.factory.annotation.Autowired(required = false)
    private za.co.handyflow.platform.shared.SchedulerLease lease;

    private void exclusively(String lockName, Runnable task) {
        if (lease == null) task.run();
        else lease.runExclusively(lockName, LEASE_MAX_HOLD, task);
    }

    @Scheduled(cron = "0 30 2 * * *")
    void expireOverdueQuotes() {
        exclusively("inv-expire-quotes", () -> tx.executeWithoutResult(st -> expireOverdueQuotesNow()));
    }

    private void expireOverdueQuotesNow() {
        var expired = quoteRepository.findExpiredQuotes(Instant.now());
        expired.forEach(quote -> {
            quote.expire();
            quoteRepository.save(quote);
            log.info("Expired quote={} tenant={}", quote.getId(), quote.getTenantId());
        });
        if (!expired.isEmpty()) {
            log.info("Expired {} overdue quotes", expired.size());
        }
    }

    @Scheduled(cron = "0 35 2 * * *")
    void sendQuoteExpiryReminders() {
        exclusively("inv-quote-expiry-reminders", this::sendQuoteExpiryRemindersNow);
    }

    private void sendQuoteExpiryRemindersNow() {
        Instant now = Instant.now();
        Instant warningThreshold = now.plus(3, ChronoUnit.DAYS);
        List<Quote> needingReminder = quoteRepository.findQuotesNeedingExpiryReminder(warningThreshold, now);
        log.info("Quote expiry reminders: {} quote(s) due", needingReminder.size());
        needingReminder.forEach(quoteService::sendExpiryReminder);
    }

    @Scheduled(cron = "0 40 2 * * *")
    void detectOverdueInvoices() {
        exclusively("inv-detect-overdue", this::detectOverdueInvoicesNow);
    }

    private void detectOverdueInvoicesNow() {
        // Fetch with the widest possible day, then judge each invoice on its own company's business day.
        var overdue = invoiceRepository.findOverdueInvoices(RecurringQueueRules.latestPossibleToday(Instant.now())).stream()
                .filter(i -> i.getDueDate().isBefore(today(i.getTenantId()))).toList();
        log.info("Overdue invoice detection: {} invoice(s) currently overdue", overdue.size());

        for (var invoice : overdue) {
            try {
                markOverdueAndMaybeEscalate(invoice, today(invoice.getTenantId()));
            } catch (Exception e) {
                log.error("Failed to process overdue invoice={}: {}", invoice.getId(), e.getMessage(), e);
            }
        }
    }

    @Transactional
    protected void markOverdueAndMaybeEscalate(Invoice invoice, LocalDate today) {
        invoice.markOverdue();
        invoiceRepository.save(invoice);

        int daysOverdue = (int) ChronoUnit.DAYS.between(invoice.getDueDate(), today);
        var tenantId = invoice.getTenantId();
        var settings = reminderSettings == null ? ReminderRules.Settings.DEFAULT : reminderSettings.get(tenantId);
        Integer threshold = invoice.nextOverdueReminderThreshold(daysOverdue, settings.ladderArray());

        if (threshold == null) {
            return;
        }

        String urgencyLabel = ReminderRules.label(settings.ladder().indexOf(threshold), settings.ladder().size());
        // The customer is emailed only if the company chases at all and has not asked us to leave this customer alone. Staff are alerted either way.
        boolean mayEmail = settings.enabled() && !(reminderSettings != null && reminderSettings.optedOut(tenantId, invoice.getCustomerId()));

        try {
            String clientEmail = resolveClientEmail(invoice);
            if (!mayEmail) {
                log.info("Invoice={} reminder step {}d not emailed: reminders are off for this company or customer", invoice.getInvoiceNumber(), threshold);
            } else if (clientEmail != null && !clientEmail.isBlank()) {
                String clientName = resolveClientName(invoice);
                String amount = "R " + String.format(java.util.Locale.US, "%,.2f",
                        invoice.getBalanceDue());   // finance patch F8: credit notes count
                // FIX: same "PDF and the email that should carry it exist
                // independently" gap as ClinicBillingService's claim-status
                // email — this fires an escalating collections email
                // ("Payment reminder" through "Final notice", up to 5 times
                // per invoice) telling the client to pay, without ever
                // attaching what they're supposed to pay. invoicePdfService
                // was already injected into this exact class for the
                // recurring-invoice-generated email below — reused here.
                byte[] pdfBytes = invoicePdfService.generateInvoicePdf(invoice.getId(), invoice.getTenantId());
                String company = mailer.companyName(invoice.getTenantId()).orElse(null);
                if (company != null) {
                    mailer.send(invoice.getTenantId(), EmailOutboxService.DocRef.invoice(invoice.getId(), "REMINDER").notBefore(
                                    ReminderRules.notBefore(Instant.now(), za.co.handyflow.platform.shared.BusinessCalendar.zoneOf(calendar, tenantId), settings.sendHour(), settings.weekdaysOnly())), clientEmail,
                            urgencyLabel + ": Invoice " + invoice.getInvoiceNumber() + " is overdue",
                            InvoiceEmails.overdueReminder(company, clientName, invoice.getInvoiceNumber(), amount, daysOverdue, urgencyLabel),
                            java.util.List.of(new EmailService.Attachment(invoice.getInvoiceNumber() + ".pdf", pdfBytes, "application/pdf")));
                }
            } else {
                log.warn("Invoice={} overdue threshold={}d reached but no client email on file — reminder not sent",
                        invoice.getInvoiceNumber(), threshold);
            }
        } catch (Exception e) {
            log.warn("Overdue reminder email not sent for invoice={}: {}", invoice.getId(), e.getMessage());
        }

        // The same step is also texted when the company has SMS reminders on and the customer has not asked to be left alone.
        if (smsReminders != null && mayEmail) {
            try {
                String company = mailer.companyName(tenantId).orElse(null);
                if (company != null) {
                    smsReminders.queue(tenantId, invoice.getId(), invoice.getCustomerId(), company, invoice.getInvoiceNumber(), invoice.getBalanceDue(), daysOverdue,
                            resolveClientPhone(invoice),
                            ReminderRules.notBefore(Instant.now(), za.co.handyflow.platform.shared.BusinessCalendar.zoneOf(calendar, tenantId), settings.sendHour(), settings.weekdaysOnly()));
                }
            } catch (Exception e) {
                log.warn("SMS reminder not queued for invoice={}: {}", invoice.getId(), e.getMessage());
            }
        }

        staffNotifier.notify(invoice.getTenantId(), NotificationType.INVOICE_OVERDUE,
                urgencyLabel + ": " + invoice.getInvoiceNumber(),
                "Invoice " + invoice.getInvoiceNumber() + " is now " + daysOverdue + " day(s) overdue.",
                "/invoices", invoice.getId().toString());

        invoice.recordOverdueReminderSent(threshold, Instant.now());
        invoiceRepository.save(invoice);

        log.info("Overdue reminder sent invoice={} threshold={}d actualDaysOverdue={}",
                invoice.getInvoiceNumber(), threshold, daysOverdue);
    }

    @Scheduled(cron = "0 45 2 * * *")
    void fireRecurringSchedules() {
        exclusively("inv-recurring-schedules", this::fireRecurringSchedulesNow);
    }

    private void fireRecurringSchedulesNow() {
        var due = scheduleRepository.findDueSchedules(Instant.now());
        log.info("Recurring scheduler: {} schedule(s) due", due.size());

        for (var schedule : due) {
            UUID scheduleId = schedule.getId();
            try {
                tx.executeWithoutResult(st -> fireOne(scheduleId));
            } catch (Exception e) {
                log.error("Failed to spawn invoice for schedule={} tenant={}: {}",
                        schedule.getId(), schedule.getTenantId(), e.getMessage(), e);

                staffNotifier.notify(schedule.getTenantId(), NotificationType.RECURRING_SCHEDULE_FAILED,
                        "Recurring billing failed: " + schedule.getTitle(),
                        "The recurring schedule \"" + schedule.getTitle()
                                + "\" failed to generate an invoice tonight: " + e.getMessage(),
                        "/recurring", schedule.getId().toString());
            }
        }
        drainDelayedInvoices();
    }

    /** One due schedule, in one transaction, so the cap check, the invoice and the queue entry stand or fall together. */
    private void fireOne(UUID scheduleId) {
        var schedule = scheduleRepository.findById(scheduleId).orElse(null);
        if (schedule == null || schedule.getStatus() != RecurringScheduleStatus.ACTIVE || schedule.getNextRunAt().isAfter(Instant.now())) return;
        var tenantId = schedule.getTenantId();
        // The yearly price increase, when due, goes on before this occurrence is made or delayed, in the same transaction.
        applyYearlyIncrease(schedule);
        var cap = usageCap.checkAndLock(tenantId);
        if (RecurringQueueRules.shouldQueue(cap.enforced(), cap.allowed(), delayQueue.hasQueued(tenantId))) {
            delay(schedule, cap);
            return;
        }
        spawnInvoiceForSchedule(schedule, null);
    }

    /** Field-injected so the constructor stays as it was; absent only in a hand-built scheduler (tests). */
    @org.springframework.beans.factory.annotation.Autowired(required = false)
    private RecurringEscalationService escalation;

    private void applyYearlyIncrease(RecurringSchedule schedule) {
        if (escalation == null) return;
        var applied = escalation.applyIfDue(schedule, schedule.getNextRunAt().atZone(SA).toLocalDate());
        if (applied == null) return;
        staffNotifier.notify(schedule.getTenantId(), NotificationType.RECURRING_PRICE_INCREASED,
                RecurringEscalationNotice.title(applied.title()), RecurringEscalationNotice.message(applied.title(), applied.percent(), applied.totalBefore(), applied.totalAfter(), applied.appliedOn(), applied.nextOn()),
                "/recurring", schedule.getId().toString());
    }

    /** The occurrence waits with its original billing date and the period it covers; the schedule moves on to the next one. */
    private void delay(RecurringSchedule schedule, za.co.handyflow.platform.usage.UsageCapFacade.Decision cap) {
        Instant scheduled = schedule.getNextRunAt();
        LocalDate start = scheduled.atZone(SA).toLocalDate();
        LocalDate end = RecurringQueueRules.periodEnd(start, schedule.followingRun(scheduled).atZone(SA).toLocalDate());
        boolean added = delayQueue.enqueue(schedule.getTenantId(), schedule.getId(), start, start, end);
        schedule.deferOccurrence(scheduled);
        scheduleRepository.save(schedule);
        log.warn("RECURRING-DELAYED tenant={} schedule={} scheduledFor={} cap={}/{} period={}", schedule.getTenantId().getValue(),
                schedule.getId(), start, cap.used(), cap.limit(), cap.period());
        if (added) {
            String why = cap.allowed() ? "Earlier delayed invoices are being issued first."
                    : "You have used " + cap.used() + " of the " + cap.limit() + " invoices your plan allows for " + cap.period() + ".";
            staffNotifier.notify(schedule.getTenantId(), NotificationType.RECURRING_INVOICE_DELAYED,
                    "Recurring invoice delayed: " + schedule.getTitle(),
                    "The invoice for \"" + schedule.getTitle() + "\" due on " + start + " (service period " + start + " to " + end
                            + ") has been delayed, not skipped. " + why + " It will be issued as soon as there is room, with today's date as its issue date.",
                    "/recurring", schedule.getId().toString());
        }
    }

    /** Issues delayed occurrences, oldest first, wherever the cap now allows. Each is issued exactly once. */
    void drainDelayedInvoices() {
        java.util.Set<UUID> full = new java.util.HashSet<>();
        for (UUID id : delayQueue.queuedIds()) {
            try {
                tx.executeWithoutResult(st -> issueDelayed(id, full));
            } catch (Exception e) {
                log.error("Could not issue delayed recurring invoice queue={}: {}", id, e.getMessage(), e);
            }
        }
        escalateOverdue();
    }

    private void issueDelayed(UUID queueId, java.util.Set<UUID> full) {
        var entry = delayQueue.lockQueued(queueId).orElse(null);   // gone or already issued: nothing to do
        if (entry == null || full.contains(entry.tenantId())) return;
        var tenantId = TenantId.of(entry.tenantId());
        var cap = usageCap.checkAndLock(tenantId);
        if (cap.enforced() && !cap.allowed()) {
            full.add(entry.tenantId());
            delayQueue.attempted(queueId, "Waiting for room: " + cap.used() + " of " + cap.limit() + " invoices used for " + cap.period() + ".");
            return;
        }
        var schedule = scheduleRepository.findById(entry.scheduleId()).orElse(null);
        if (schedule == null || schedule.getStatus() == RecurringScheduleStatus.PAUSED || schedule.getStatus() == RecurringScheduleStatus.CANCELLED) {
            delayQueue.attempted(queueId, "The recurring schedule is " + (schedule == null ? "missing" : schedule.getStatus().name().toLowerCase())
                    + ". Resume it to issue this invoice.");
            return;
        }
        spawnInvoiceForSchedule(schedule, entry);
    }

    /** Tells the administrators, once, about an occurrence that has waited longer than the configured limit. */
    private void escalateOverdue() {
        for (var e : delayQueue.needingEscalation(RecurringQueueRules.latestPossibleToday(Instant.now()), maxDelayDays)) {
            TenantId owner = TenantId.of(e.tenantId());
            LocalDate companyToday = today(owner);
            if (!RecurringQueueRules.overdue(e.scheduledFor(), companyToday, maxDelayDays)) continue;
            try {
                staffNotifier.notify(owner, NotificationType.RECURRING_INVOICE_DELAY_ESCALATED,
                        "Recurring invoice still waiting: " + e.scheduleTitle(),
                        "The invoice for \"" + e.scheduleTitle() + "\" due on " + e.scheduledFor() + " (service period " + e.periodStart() + " to "
                                + e.periodEnd() + ") has been waiting " + RecurringQueueRules.daysDelayed(e.scheduledFor(), companyToday)
                                + " days, more than the " + maxDelayDays + "-day limit. It cannot be issued until your plan has room: upgrade your plan or wait for the new month.",
                        "/recurring", e.scheduleId().toString());
                delayQueue.escalated(e.id());
                log.warn("RECURRING-ESCALATED tenant={} schedule={} scheduledFor={}", e.tenantId(), e.scheduleId(), e.scheduledFor());
            } catch (RuntimeException ex) {
                log.warn("Could not escalate delayed recurring invoice {}: {}", e.id(), ex.getMessage());
            }
        }
    }

    /** {@code delayed} is the queue entry when this occurrence was held back by the cap; it is then issued late, once. */
    protected void spawnInvoiceForSchedule(RecurringSchedule schedule, RecurringInvoiceQueue.Entry delayed) {
        var tenantId      = schedule.getTenantId();
        var invoiceNumber = invoiceNumberGenerator.next(tenantId);

        var invoice = Invoice.createFromSchedule(
                tenantId,
                schedule.getCustomerId(),
                schedule.getId(),
                invoiceNumber,
                delayed == null ? schedule.getTitle()
                        : RecurringQueueRules.delayedTitle(schedule.getTitle(), delayed.periodStart(), delayed.periodEnd()),
                schedule.getSubtotal(),
                schedule.getVatTotal(),
                schedule.getTotal(),
                schedule.getWalkinClientName(),
                schedule.getWalkinClientEmail(),
                schedule.getWalkinClientPhone()
        );

        LocalDate issueDay = today(tenantId);
        schedule.getLineItems().forEach(sli -> {
            var ili = InvoiceLineItem.create(
                    invoice, tenantId,
                    sli.getCatalogueItemId(), sli.getDescription(),
                    sli.getUnit(), sli.getQuantity(), sli.getUnitPrice(),
                    vatRerate == null ? sli.getVatRate() : vatRerate.rate(tenantId, sli.getVatRate(), schedule.getCreatedAt(), issueDay),
                    sli.getSortOrder()
            );
            invoice.addLineItem(ili);
        });

        invoice.recalculateTotals();
        invoiceRepository.save(invoice);
        // A schedule set to be reviewed leaves the invoice as a draft: not issued, not posted, not emailed. A person checks it and issues it.
        boolean draftForReview = RecurringReviewRules.leaveAsDraft(schedule.isReviewBeforeIssue(), schedule.isVariableHours());
        if (!draftForReview) {
            LocalDate dueDate = paymentTermsResolver.resolveDueDate(tenantId, invoice.getCustomerId(), today(tenantId));
            invoice.markIssued(dueDate);
            // INV-01: this path used to issue the invoice without telling the ledger. The posting is once per invoice, so
            // it is safe if anything else also announces it.
            eventPublisher.publishEvent(za.co.handyflow.platform.invoicing.InvoiceIssuedEvent.of(
                    tenantId, invoice.getId(), invoice.getInvoiceNumber(), invoice.getCustomerId(),
                    invoice.getSubtotal(), invoice.getVatTotal(), invoice.getTotal()));
        }
        if (schedule.getCustomerId() != null) {
            // On the customer's timeline. A timeline failure must not fail the invoice.
            try {
                crmFacade.notifyInvoiceLinked(tenantId, schedule.getCustomerId(), invoice.getId(), null);
            } catch (RuntimeException e) {
                log.warn("Could not record invoice={} on the customer timeline: {}", invoiceNumber, e.getMessage());
            }
        }

        if (delayed == null) {
            schedule.markRan(Instant.now());
            scheduleRepository.save(schedule);
        } else {
            // Already moved on when it was delayed; here the waiting occurrence is closed against the invoice it became.
            delayQueue.issued(delayed.id(), invoice.getId());
            log.info("Issued delayed recurring invoice={} for occurrence {} (period {} to {})", invoiceNumber,
                    delayed.scheduledFor(), delayed.periodStart(), delayed.periodEnd());
        }

        log.info("Spawned recurring invoice={} from schedule={} nextRun={}",
                invoiceNumber, schedule.getId(), schedule.getNextRunAt());

        // FIXED: was resolved-but-not-sent. Now mirrors
        // QuoteService.convertToInvoice's exact pattern — generate the PDF,
        // email it with attachment, and never let an SMTP failure roll back
        // the invoice that's already correctly saved and issued above.
        if (!draftForReview) try {
            String clientEmail = resolveClientEmail(invoice);
            if (clientEmail != null && !clientEmail.isBlank()) {
                String clientName = resolveClientName(invoice);
                tenantFacade.findTenantDetails(tenantId).ifPresent(tenant -> {
                    byte[] pdfBytes = invoicePdfService.generateInvoicePdf(invoice.getId(), tenantId);
                    String amount = "R " + String.format(java.util.Locale.US, "%,.2f", invoice.getTotal());
                    // FIXED: was reusing invoiceGeneratedWithPdf, whose copy
                    // says "generated from your accepted quote" — factually
                    // wrong for a recurring/scheduled invoice, which has no
                    // quote involved. Now uses a dedicated template with
                    // correct wording and a reference to the schedule name.
                    mailer.send(tenantId, EmailOutboxService.DocRef.invoice(invoice.getId(), "RECURRING"), clientEmail,
                            "Invoice " + invoiceNumber + " from " + tenant.companyName(),
                            InvoiceEmails.recurringInvoice(tenant.companyName(), clientName, invoiceNumber, amount, schedule.getTitle()),
                            java.util.List.of(new EmailService.Attachment(invoiceNumber + ".pdf", pdfBytes, "application/pdf")));
                });
            } else {
                log.warn("Recurring invoice={} has no resolvable client email (schedule={}) — not emailed",
                        invoiceNumber, schedule.getId());
            }
        } catch (Exception e) {
            log.warn("Recurring invoice email not sent for invoice={}: {}", invoice.getId(), e.getMessage());
        }

        // A period that started under a different VAT rate is flagged for a person to check (VAT Act s67A); nothing is split automatically.
        if (vatRerate != null) {
            LocalDate periodStart = delayed != null ? delayed.periodStart()
                    : schedule.getLastRunAt() == null ? null : schedule.getLastRunAt().atZone(za.co.handyflow.platform.shared.BusinessCalendar.zoneOf(calendar, tenantId)).toLocalDate();
            String review = vatRerate.reviewNote(tenantId, invoiceNumber, periodStart, issueDay);
            if (review != null) {
                log.warn("VAT-RATE-SPAN tenant={} invoice={}", tenantId, invoiceNumber);
                staffNotifier.notify(tenantId, NotificationType.INVOICE_ISSUED, "Check the VAT on " + invoiceNumber, review, "/invoices", invoice.getId().toString());
            }
        }

        if (draftForReview) {
            staffNotifier.notify(tenantId, NotificationType.RECURRING_INVOICE_READY,
                    RecurringReviewRules.readyTitle(schedule.getTitle()), RecurringReviewRules.readyMessage(schedule.getTitle(), invoiceNumber),
                    "/invoices", invoice.getId().toString());
            return;
        }
        staffNotifier.notify(tenantId, NotificationType.INVOICE_ISSUED,
                "Recurring invoice generated: " + invoiceNumber,
                "Schedule \"" + schedule.getTitle() + "\" generated invoice " + invoiceNumber + ".",
                "/invoices", invoice.getId().toString());
    }

    // ── Shared client-resolution helpers ──────────────────────────────────────

    private String resolveClientEmail(Invoice invoice) {
        UUID customerId = invoice.getCustomerId();
        if (customerId != null) {
            TenantId tenantId = invoice.getTenantId();
            return crmFacade.findCustomerById(tenantId, customerId)
                    .map(c -> c.email())
                    .orElse(null);
        }
        return invoice.getWalkinClientEmail();
    }

    private String resolveClientPhone(Invoice invoice) {
        UUID customerId = invoice.getCustomerId();
        if (customerId != null) {
            return crmFacade.findCustomerById(invoice.getTenantId(), customerId).map(c -> c.phone()).orElse(null);
        }
        return invoice.getWalkinClientPhone();
    }

    private String resolveClientName(Invoice invoice) {
        UUID customerId = invoice.getCustomerId();
        if (customerId != null) {
            TenantId tenantId = invoice.getTenantId();
            return crmFacade.findCustomerById(tenantId, customerId)
                    .map(c -> c.name()).orElse("Customer");
        }
        return invoice.getWalkinClientName() != null ? invoice.getWalkinClientName() : "Client";
    }
}