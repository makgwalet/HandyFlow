package za.co.handyflow.platform.ap.application.internal;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import za.co.handyflow.platform.ap.domain.ApPaymentRules;
import za.co.handyflow.platform.ap.domain.model.*;
import za.co.handyflow.platform.ap.domain.repository.*;
import za.co.handyflow.platform.ap.dto.*;
import za.co.handyflow.platform.shared.*;
import za.co.handyflow.platform.notifications.application.NotificationRequest;
import za.co.handyflow.platform.notifications.application.Recipient;
import za.co.handyflow.platform.notifications.application.TenantAdminRecipients;
import za.co.handyflow.platform.notifications.application.internal.NotificationService;
import za.co.handyflow.platform.notifications.domain.model.NotificationType;
import za.co.handyflow.platform.accounting.application.AccountingFacade;
import za.co.handyflow.platform.accounting.application.PostingKeys;
import za.co.handyflow.platform.accounting.dto.CreateJournalEntryRequest;
import za.co.handyflow.platform.accounting.dto.JournalEntryResponse;
import za.co.handyflow.platform.approvals.application.ApprovalFacade;
import za.co.handyflow.platform.approvals.dto.ApprovalRequestResponse;
import za.co.handyflow.platform.approvals.dto.ApprovalStepResponse;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.*;

/**
 * FIX: backlog 1.1b — approveBill() is now resubmission-aware. Your
 * confirmed decisions: a real REJECTED status distinct from CANCELLED,
 * and the same bill is editable and resubmittable, not terminal. Uses
 * ApprovalFacade.resubmit() (widened this session to accept REJECTED,
 * not just RETURNED_FOR_CORRECTION) so the new ApprovalRequest stays
 * linked to the rejected one via resubmittedFromId — a real audit
 * trail, not a disconnected fresh history for a bill that's genuinely
 * been through this before.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class ApService {

    // The company's own calendar (field-injected so hand-built services in tests keep their constructors).
    @org.springframework.beans.factory.annotation.Autowired(required = false)
    private za.co.handyflow.platform.shared.BusinessCalendar calendar;

    private LocalDate today(TenantId tenantId) { return za.co.handyflow.platform.shared.BusinessCalendar.todayOf(calendar, tenantId); }

    private final ApBillRepository      billRepo;
    private final ApEftBatchRepository  batchRepo;
    private final ApBatchItemRepository batchItemRepo;
    private final ApSupplierBankingRepository supplierBankingRepo;
    // Finance patch F10: every payment is its own record (part payments, and a key for the ledger posting).
    private final ApBillPaymentRepository paymentRepo;
    private final JdbcTemplate          jdbc;
    private final AccountingFacade      accountingFacade;

    // Module seam step 2 (SEAM-02): skip ledger postings for a tenant without Accounting once handyflow.seams.skip
    // includes "accounting". Not final, so the constructor (and tests that call it) are unchanged.
    @org.springframework.beans.factory.annotation.Autowired(required = false)
    private za.co.handyflow.platform.billing.Seams seams;
    private final NotificationService   notificationService;
    private final TenantAdminRecipients tenantAdminRecipients;
    // FIX: backlog 1.1 — the shared approval engine. See approveBill()'s
    // own comment block below for the full migration rationale.
    private final ApprovalFacade        approvalFacade;
    // Finance patch F6: separation of duties (preparer, approvers, payer and releaser are different people).
    private final ApDutyChecks          duties;
    private final ApPaymentCheck        paymentCheck;
    private final ApPaymentSettings     paymentSettings;
    private final ApBillEvents          events;
    private final za.co.handyflow.platform.audittrail.application.AuditTrailFacade auditTrail;

    // ── Category → expense account code mapping ───────────────────────────────
    private static final Map<String, String> CATEGORY_ACCOUNT = Map.ofEntries(
            Map.entry("RENT",             "5120"),
            Map.entry("UTILITIES",        "5130"),
            Map.entry("FUEL",             "5140"),
            Map.entry("SALARY",           "5110"),
            Map.entry("PROFESSIONAL_FEES","5190"),
            Map.entry("EQUIPMENT",        "5530"),
            Map.entry("MAINTENANCE",      "5150"),
            Map.entry("INSURANCE",        "5200"),
            Map.entry("SUBSCRIPTIONS",    "5160"),
            Map.entry("MARKETING",        "5180"),
            Map.entry("OTHER",            "5100")
    );

    /** The expense account a bill category is booked to (finance patch F10: a supplier credit note reverses the same one). */
    static String expenseAccountCode(String category) {
        return CATEGORY_ACCOUNT.getOrDefault(category, "5100");
    }

    // WHY a dedicated constant, not baked into the SQL string? Same
    // reasoning as CATEGORY_ACCOUNT above — one place to change if this
    // tenant's Chart of Accounts ever uses a different code for VAT
    // Input/Claimable.
    private static final String VAT_INPUT_ACCOUNT_CODE = "1300";

    // NO LONGER READ DIRECTLY BY approveBill() — the threshold now lives
    // as data on the platform-default ApprovalRule seeded by the
    // approvals engine's own migration (V246), so it's tenant-editable
    // instead of a fixed property. Left here, unused, deliberately not
    // deleted: dropping a @Value-backed property is a more consequential
    // change than leaving an unused field, and someone may still be
    // relying on the ap.approval.second-approval-threshold config key
    // existing even if nothing reads it anymore right now.
    @Value("${ap.approval.second-approval-threshold:10000}")
    private BigDecimal secondApprovalThreshold;

    // ── Bills ─────────────────────────────────────────────────────────────────

    @Transactional(readOnly = true)
    public Page<BillResponse> getBills(TenantId tenantId, String status, Pageable pageable) {
        return billRepo.findAll(tenantId, status, pageable).map(this::toBillResponse);
    }

    @Transactional(readOnly = true)
    public BillResponse getBill(TenantId tenantId, UUID id) {
        return toBillResponse(findBill(tenantId, id));
    }

    @Transactional
    public BillResponse createBill(TenantId tenantId, UUID createdBy, CreateBillRequest req) {
        ApBillNumbers.requireFree(billRepo, tenantId, req.supplierName(), req.billNumber(), null);

        // Possible-duplicate WARNING (not a block) — same supplier, same
        // total amount, within a tight date window. See
        // ApBillRepository.findPossibleDuplicates()'s own comment for why
        // this is deliberately narrow enough not to flag genuinely
        // recurring bills (rent, salaries) at the same amount.
        BigDecimal vat = req.vatAmount() != null ? req.vatAmount() : BigDecimal.ZERO;
        BigDecimal totalAmount = req.amount().add(vat);
        List<ApBill> possibleDuplicates = billRepo.findPossibleDuplicates(
                tenantId, req.supplierName(), totalAmount,
                req.billDate().minusDays(10), req.billDate().plusDays(10));
        String duplicateWarning = null;
        if (!possibleDuplicates.isEmpty()) {
            ApBill match = possibleDuplicates.get(0);
            duplicateWarning = "Possible duplicate — " + req.supplierName()
                    + " already has bill #" + match.getBillNumber()
                    + " for the same amount (R " + totalAmount + ") dated " + match.getBillDate();
            log.warn("Possible duplicate bill on create: new supplier={} amount={} date={} matches existing bill={}",
                    req.supplierName(), totalAmount, req.billDate(), match.getId());
        }

        ApBill bill = ApBill.create(
                tenantId, req.supplierId(), req.supplierName(),
                req.billNumber(), req.billDate(), req.dueDate(),
                req.category(), req.description(),
                req.amount(), req.vatAmount(),
                req.attachmentBase64(), req.attachmentName(),
                req.notes(), createdBy);
        if (req.projectId() != null || req.projectBudgetLineId() != null) {
            requireProjects().requireCostAllowed(tenantId, req.projectId(), req.projectBudgetLineId());
            bill.assignProject(req.projectId(), req.projectBudgetLineId());
        }

        try { billRepo.saveAndFlush(bill); }
        catch (org.springframework.dao.DataIntegrityViolationException e) {   // somebody captured the same bill a moment ago
            if (String.valueOf(e.getMessage()).contains("uq_ap_bills_supplier_number")) throw ApBillNumbers.taken(req.supplierName(), req.billNumber(), null);
            throw e;
        }
        log.info("Created AP bill={} supplier={} amount={}", bill.getId(),
                req.supplierName(), req.amount());

        notifyBillPendingApproval(tenantId, bill);

        return toBillResponse(bill, duplicateWarning);
    }

    /**
     * FIX: backlog 1.1b — guard widened to also allow REJECTED, not just
     * DRAFT. A rejected bill needs to be editable so it can actually be
     * corrected before resubmission — see approveBill()'s own comment
     * for the full resubmission flow this unlocks.
     */
    @Transactional
    public BillResponse updateBill(TenantId tenantId, UUID id, UpdateBillRequest req, UUID editedBy) {
        ApBill bill = findBillForChange(tenantId, id);
        if (!"DRAFT".equals(bill.getStatus()) && !"REJECTED".equals(bill.getStatus())) {
            throw new HandyFlowException("Only DRAFT or REJECTED bills can be edited",
                    HttpStatus.BAD_REQUEST, "BILL_NOT_EDITABLE");
        }
        // A first approval from the Approvals inbox leaves the bill a draft. What that person approved must stay what it was.
        if (approvalFacade.getLatestRequestForEntity(tenantId, "ap", "BILL", id).filter(this::isOpen).isPresent())
            throw new HandyFlowException("Somebody already approved this bill and a second approval is waiting. Reject it first, then change it", HttpStatus.CONFLICT, "APPROVAL_STARTED");
        if (req.amount() != null && req.amount().signum() <= 0) throw new HandyFlowException("The amount must be more than zero", HttpStatus.BAD_REQUEST, "INVALID_AMOUNT");
        ApBillNumbers.requireFree(billRepo, tenantId, req.supplierName() != null ? req.supplierName() : bill.getSupplierName(), req.billNumber() != null ? req.billNumber() : bill.getBillNumber(), id);
        Map<String, List<String>> changes = bill.edit(req.supplierName(), req.billNumber(), req.billDate(), req.dueDate(), req.category(), req.description(), req.amount(), req.vatAmount(), req.notes());
        if (!changes.isEmpty()) {
            billRepo.saveAndFlush(bill);
            events.add(tenantId, id, ApBillEvents.EDITED, editedBy, null, changes);
        }
        return toBillResponse(bill);
    }

    /**
     * FIX: backlog 1.1 — migrated onto the shared approval engine.
     * FIX: backlog 1.1b — now resubmission-aware. If this bill is
     * currently REJECTED and has a prior REJECTED approval request on
     * file, this call is treated as a genuine resubmission (the bill has
     * been edited via updateBill() and is being sent back through
     * approval) rather than a fresh first approval — resets the bill to
     * DRAFT and calls resubmit() instead of submit(), keeping the new
     * ApprovalRequest linked to the rejected one via resubmittedFromId.
     * <p>
     * completeApprovalAndPostJournal() is called directly here (not left
     * purely to ApApprovalEventHandler's async listener) so the HTTP
     * caller gets back a bill that's ALREADY APPROVED with a real
     * journal reference in the same response — @ApplicationModuleListener
     * runs after this transaction commits, which would otherwise mean
     * the immediate response still shows the pre-approval status. The
     * listener also calls the same method as a second, idempotent path
     * (guarded — see that method) so approving via the new generic
     * /api/v1/approvals/steps/{id}/approve endpoint instead of this one
     * still posts the journal correctly.
     */
    @Transactional
    public BillResponse approveBill(TenantId tenantId, UUID id, UUID approvedBy) {
        ApBill bill = findBillForChange(tenantId, id);
        if ("CANCELLED".equals(bill.getStatus())) throw new HandyFlowException("Bill " + bill.getBillNumber() + " is cancelled", HttpStatus.CONFLICT, "BILL_CANCELLED");
        boolean rejected = "REJECTED".equals(bill.getStatus());
        if (!rejected && !bill.isWaitingForApproval()) throw new HandyFlowException("Bill " + bill.getBillNumber() + " is already approved", HttpStatus.CONFLICT, "BILL_ALREADY_APPROVED");

        var existing = approvalFacade.getLatestRequestForEntity(tenantId, "ap", "BILL", id);
        // The engine asks the same for every step (ApDutyChecks.requireMayApprove). A bill that no approval rule covers has no steps, so it is asked here as well.
        boolean exception = duties.mayApprove(tenantId, id, approvedBy, null, existing.filter(this::isOpen).map(ApService::approvedSoFar).orElse(List.of()));
        ApprovalRequestResponse approvalResult;
        if (rejected) {
            bill.backToDraftForResubmission();
            billRepo.save(bill);
        }

        if (rejected && existing.isPresent()
                && "REJECTED".equals(existing.get().status())) {
            // FIX: backlog 1.1b — resubmission of a previously rejected,
            // now-edited bill. See this method's own class-level comment.
            approvalResult = approvalFacade.resubmit(tenantId, existing.get().id(), approvedBy,
                    approvalMetadata(tenantId, bill));
            if (isOpen(approvalResult)) {
                ApprovalStepResponse firstStep = firstPendingStep(approvalResult)
                        .orElseThrow(() -> new IllegalStateException("A freshly-resubmitted request has no pending step"));
                approvalResult = approvalFacade.actOnStep(tenantId, firstStep.id(), approvedBy,
                        currentUserAuthorities(), "APPROVE", null, null);
            }
        } else if (existing.isPresent() && isOpen(existing.get())) {
            ApprovalStepResponse pendingStep = firstPendingStep(existing.get())
                    .orElseThrow(() -> new HandyFlowException(
                            "This bill's approval request has no pending step — data inconsistency, needs manual review",
                            HttpStatus.CONFLICT, "NO_PENDING_STEP"));
            approvalResult = approvalFacade.actOnStep(tenantId, pendingStep.id(), approvedBy,
                    currentUserAuthorities(), "APPROVE", null, null);
        } else {
            approvalResult = approvalFacade.submit(tenantId, "ap", "BILL", id, approvedBy,
                    approvalMetadata(tenantId, bill));
            // submit() only creates the steps, it doesn't act on any of
            // them — this very call is also the first approver's action,
            // so act on step 1 immediately rather than requiring a
            // second, separate click for what the user experienced as
            // one "Approve" action.
            if (isOpen(approvalResult)) {
                ApprovalStepResponse firstStep = firstPendingStep(approvalResult)
                        .orElseThrow(() -> new IllegalStateException("A freshly-submitted request has no pending step"));
                approvalResult = approvalFacade.actOnStep(tenantId, firstStep.id(), approvedBy,
                        currentUserAuthorities(), "APPROVE", null, null);
            }
        }

        if (exception && approvalResult.steps().isEmpty()) duties.recordApprovalException(tenantId, id, approvedBy);
        if ("APPROVED".equals(approvalResult.status())) {
            complete(tenantId, id, approvedBy);
        } else if ("REJECTED".equals(approvalResult.status())) {
            // FIX: backlog 1.1b — real rejection handling. Reloads the
            // bill since the resubmission branch above may already have
            // mutated it (backToDraftForResubmission()) earlier in this
            // same call.
            reject(tenantId, findBill(tenantId, id), findRejectionReason(tenantId, id), approvedBy);
        } else {
            // Still IN_PROGRESS — first approval recorded, further
            // approval(s) still pending per this bill's approval rule.
            //
            // requestSecondApproval()'s own guard only accepts DRAFT/
            // OVERDUE as the prior state, so this only fires on the FIRST
            // step of an in-flight request — correct for AP's actual
            // seeded rule (exactly two steps), but worth being honest
            // about the limit: if a tenant ever configures a 3+-step rule
            // for AP bills (possible now that rules are tenant-editable —
            // see backlog 1.1 Q3), a bill already in SECOND_APPROVAL has
            // no further ApBill status to move into for step 3 onward —
            // ApBill's status enum has no room for "third of four
            // approvals still pending." Guarding rather than letting that
            // hit requestSecondApproval()'s own IllegalStateException.
            if ("DRAFT".equals(bill.getStatus()) || "OVERDUE".equals(bill.getStatus())) {
                bill.requestSecondApproval(approvedBy);
                billRepo.save(bill);
                events.add(tenantId, id, ApBillEvents.FIRST_APPROVAL, approvedBy, null);
            } else {
                log.info("Bill={} received another approval beyond the second — ApBill's status has no representation for this; status unchanged", id);
            }
            // Same notification already used for a brand-new pending
            // bill; its phrasing already reads correctly for "still needs
            // one more approval" too.
            notifyBillPendingApproval(tenantId, bill);
            log.info("Bill={} received one approval from={}, still awaiting further approval(s) per its approval rule",
                    id, approvedBy);
        }

        return toBillResponse(findBill(tenantId, id)); // reload — journal posting above may have changed status
    }

    /**
     * FIX: backlog 1.1. Extracted from the old approveBill()'s inline
     * "below threshold" and "second approval received" branches —
     * unchanged logic, just now callable from two places (directly above,
     * and from ApApprovalEventHandler for approvals completed via the
     * generic engine endpoint). Idempotency guard makes both call sites
     * safe together: whichever one runs first does the real work, the
     * other becomes a no-op.
     */
    @Transactional
    public void completeApprovalAndPostJournal(TenantId tenantId, UUID billId) {
        complete(tenantId, billId, approvalFacade.getLatestRequestForEntity(tenantId, "ap", "BILL", billId).map(ApService::approvedSoFar).filter(l -> !l.isEmpty()).map(l -> l.get(l.size() - 1)).orElse(null));
    }

    private void complete(TenantId tenantId, UUID billId, UUID approvedBy) {
        ApBill bill = findBillForChange(tenantId, billId);
        if ("CANCELLED".equals(bill.getStatus())) {
            log.info("[AP] Bill={} was cancelled while its approval waited in the Approvals inbox: nothing is posted", billId);
            return;
        }
        if (!bill.isWaitingForApproval()) return; // already completed by the other call path, or rejected
        String expenseAccount = CATEGORY_ACCOUNT.getOrDefault(bill.getCategory(), "5100");
        UUID journalId = postApprovalJournal(tenantId, bill, expenseAccount);
        bill.approve(journalId);
        billRepo.save(bill);
        events.add(tenantId, billId, ApBillEvents.APPROVED, approvedBy, null);
        postToProject(tenantId, bill, bill.getAmount(), "approved");
        log.info("Approved bill={} journal={}", billId, journalId);
    }

    /**
     * An approver says no, with a reason. The bill goes back to whoever captured it, who can correct it and send it again. Nothing is in the ledger yet. An approved bill is cancelled
     * instead. The approval engine keeps the rejection, so it shows with the approvals; anybody who may approve may reject, also a bill of their own.
     */
    @Transactional
    public BillResponse rejectBill(TenantId tenantId, UUID id, String reason, UUID by) {
        ApBill bill = findBillForChange(tenantId, id);
        String why = reason == null ? "" : reason.trim(), no = "Bill " + bill.getBillNumber();
        if (why.length() < MIN_CANCEL_REASON || why.length() > MAX_CANCEL_REASON)
            throw new HandyFlowException("Say why the bill is rejected (" + MIN_CANCEL_REASON + " to " + MAX_CANCEL_REASON + " characters)", HttpStatus.BAD_REQUEST, "REJECT_REASON_REQUIRED");
        if ("REJECTED".equals(bill.getStatus())) throw new HandyFlowException(no + " is already rejected", HttpStatus.CONFLICT, "BILL_REJECTED");
        if ("CANCELLED".equals(bill.getStatus())) throw new HandyFlowException(no + " is cancelled", HttpStatus.CONFLICT, "BILL_CANCELLED");
        if (!bill.isWaitingForApproval()) throw new HandyFlowException(no + " is already approved. Cancel it instead", HttpStatus.CONFLICT, "BILL_ALREADY_APPROVED");

        // No request yet: one step is made for this decision. The company's own rule is not used, because it could approve a small bill by itself; it is asked again when the bill comes back.
        ApprovalRequestResponse open = approvalFacade.getLatestRequestForEntity(tenantId, "ap", "BILL", id).filter(this::isOpen)
                .orElseGet(() -> approvalFacade.submitAdHoc(tenantId, "ap", "BILL", id, by, za.co.handyflow.platform.approvals.domain.model.ApprovalRule.ApprovalMode.SEQUENTIAL,
                        List.of(new za.co.handyflow.platform.approvals.dto.ChainEntryInput("ROLE", "AP_APPROVE", null, false)), approvalMetadata(tenantId, bill)));
        ApprovalStepResponse step = firstPendingStep(open).orElseThrow(() -> new HandyFlowException("This bill's approval request has no step left. Ask support", HttpStatus.CONFLICT, "NO_PENDING_STEP"));
        ApprovalRequestResponse result = approvalFacade.actOnStep(tenantId, step.id(), by, currentUserAuthorities(), "REJECT", why, null);
        if (!"REJECTED".equals(result.status()))   // only with a company's own rule where any one of several may approve
            return toBillResponse(bill);
        reject(tenantId, bill, why, by);
        if (!by.equals(bill.getCreatedBy())) notifyRejected(tenantId, bill);
        return toBillResponse(bill);
    }

    private void reject(TenantId tenantId, ApBill bill, String reason, UUID by) {
        bill.reject(reason);
        billRepo.save(bill);
        events.add(tenantId, bill.getId(), ApBillEvents.REJECTED, by, reason);
        log.info("[AP] Bill={} tenant={} rejected by={}", bill.getId(), tenantId, by);
    }

    private void notifyRejected(TenantId tenantId, ApBill bill) {
        String email = bill.getCreatedBy() == null ? null : fetchUserEmail(bill.getCreatedBy());
        if (email == null || email.isBlank()) return;
        notificationService.send(NotificationRequest.builder()
                .tenantId(tenantId)
                .type(NotificationType.BILL_PENDING_APPROVAL)
                .title("Bill rejected: " + bill.getSupplierName())
                .message(bill.getSupplierName() + " — " + bill.getBillNumber() + " was rejected: " + bill.getRejectionReason() + ". Correct it and it can be approved.")
                .actionUrl("/ap/bills/" + bill.getId())
                .sourceModule("ap")
                .sourceEntityId(bill.getId().toString())
                .recipient(Recipient.user(bill.getCreatedBy(), fetchUserName(bill.getCreatedBy()), email, null))
                .build());
    }

    /**
     * A rejection from the Approvals inbox. The message about it can come late: when the bill was corrected and approved in the meantime, or its request was sent again, it changes nothing.
     */
    @Transactional
    public void rejectBillFromEngine(TenantId tenantId, UUID billId) {
        ApBill bill = findBillForChange(tenantId, billId);
        ApprovalRequestResponse latest = approvalFacade.getLatestRequestForEntity(tenantId, "ap", "BILL", billId).orElse(null);
        if (!bill.isWaitingForApproval() || latest == null || !"REJECTED".equals(latest.status())) return;
        reject(tenantId, bill, findRejectionReason(tenantId, billId), latest.steps().stream().filter(s -> "REJECTED".equals(s.status())).map(ApprovalStepResponse::actedBy).filter(Objects::nonNull).findFirst().orElse(null));
        notifyRejected(tenantId, bill);
    }

    /** Who approved the steps so far, in order. */
    static List<UUID> approvedSoFar(ApprovalRequestResponse request) {
        return request.steps().stream().filter(s -> "APPROVED".equals(s.status()) && s.actedBy() != null).sorted(Comparator.comparingInt(ApprovalStepResponse::stepOrder)).map(ApprovalStepResponse::actedBy).toList();
    }

    /**
     * FIX: backlog 1.1b. ApprovalCompletedEvent only carries the outcome
     * string, not the rejecting approver's own comment — that lives on
     * the individual ApprovalStep. Looks up the request's steps and
     * finds whichever one was actually REJECTED to recover it.
     */
    private String findRejectionReason(TenantId tenantId, UUID billId) {
        return approvalFacade.getLatestRequestForEntity(tenantId, "ap", "BILL", billId)
                .flatMap(r -> r.steps().stream()
                        .filter(s -> "REJECTED".equals(s.status()))
                        .findFirst())
                .map(ApprovalStepResponse::comment)
                .orElse(null);
    }

    private boolean isOpen(ApprovalRequestResponse r) {
        return "SUBMITTED".equals(r.status()) || "IN_PROGRESS".equals(r.status());
    }

    private Optional<ApprovalStepResponse> firstPendingStep(ApprovalRequestResponse r) {
        return r.steps().stream()
                .filter(s -> "PENDING".equals(s.status()))
                .min(Comparator.comparingInt(ApprovalStepResponse::stepOrder));
    }

    /** Same SecurityContextHolder read as ApprovalController's own helper — this module has no other way to know the acting user's roles without depending on identity (see approvals.package-info.java). */
    private List<String> currentUserAuthorities() {
        var auth = SecurityContextHolder.getContext().getAuthentication();
        if (auth == null) return List.of();
        return auth.getAuthorities().stream().map(GrantedAuthority::getAuthority).toList();
    }

    /**
     * Pays a bill, whole or in part (finance patch F10). {@code amount} left empty pays the balance. Each payment is its
     * own record and its own ledger posting. A bill in an EFT batch is paid through the batch, never here as well.
     */
    @Transactional
    public BillResponse payBill(TenantId tenantId, UUID id, PayBillRequest req, UUID paidBy) {
        ApBill bill = findBillForChange(tenantId, id);
        requireNotBeingCancelled(bill);
        duties.require(tenantId, ApDutyRules.Duty.PAY_OWN_BILL, "AP_PAY", bill.getCreatedBy(), paidBy,
                "bill=" + bill.getBillNumber());
        if (!ApPaymentRules.payable(bill.getStatus())) {
            throw new HandyFlowException("Only APPROVED, OVERDUE or PARTIALLY_PAID bills can be paid",
                    HttpStatus.BAD_REQUEST, "BILL_NOT_APPROVED");
        }
        if (bill.getBatchId() != null) {
            throw new HandyFlowException("Bill " + bill.getBillNumber() + " is in an EFT batch; pay it through the batch",
                    HttpStatus.CONFLICT, "BILL_IN_BATCH");
        }
        BigDecimal amount = ApPaymentRules.amountToPay(req.amount(), bill.getBalance());
        String problem = ApPaymentRules.paymentProblem(amount, bill.getBalance(), req.bankAccountId() != null);
        if (problem != null) throw new HandyFlowException(problem, HttpStatus.BAD_REQUEST, "PAYMENT_NOT_ALLOWED");

        paymentCheck.require(tenantId, List.of(new ApPaymentCheck.Line(bill, amount)), ApPaymentCheck.Step.PAY);

        recordPayment(tenantId, bill, amount, req.bankAccountId(), req.paymentRef(), null, paidBy);
        log.info("Paid bill={} amount={} ref={} balance={}", id, amount, req.paymentRef(), bill.getBalance());
        return toBillResponse(bill);
    }

    /** Saves the payment, posts it once, and settles the bill. A failed posting stops the payment (the caller's transaction rolls back). */
    private void recordPayment(TenantId tenantId, ApBill bill, BigDecimal amount, UUID bankAccountId,
                               String ref, UUID batchId, UUID paidBy) {
        ApBillPayment payment = ApBillPayment.of(tenantId, bill.getId(), amount, bankAccountId, ref, batchId, paidBy, today(tenantId));
        paymentRepo.save(payment);
        UUID journalId = postPaymentJournal(tenantId, bill, payment, bankAccountId, ref);
        payment.postedAs(journalId);
        paymentRepo.save(payment);
        bill.applyPayment(amount, journalId, ref, paidBy);
        billRepo.save(bill);
    }

    @Transactional(readOnly = true)
    public List<BillPaymentResponse> getPayments(TenantId tenantId, UUID billId) {
        findBill(tenantId, billId);
        return paymentRepo.findByBill(tenantId, billId).stream()
                .map(p -> new BillPaymentResponse(p.getId(), p.getAmount(), p.getPaidOn(), p.getReference(),
                        p.getBatchId(), p.getJournalEntryId(), p.getPaidBy(), p.getCreatedAt()))
                .toList();
    }

    // ── Cancelling ────────────────────────────────────────────────────────────

    static final int MIN_CANCEL_REASON = 5, MAX_CANCEL_REASON = 500;

    /**
     * Cancels a bill that is not approved yet. For an approved bill this only asks: it is in the ledger, so a second person has to agree with
     * {@link #confirmCancel} before anything changes. Meanwhile the bill is neither paid nor put in a batch.
     */
    @Transactional
    public BillResponse cancelBill(TenantId tenantId, UUID id, String reason, UUID by) {
        ApBill bill = findBillForChange(tenantId, id);
        String why = reason == null ? "" : reason.trim();
        if (why.length() < MIN_CANCEL_REASON || why.length() > MAX_CANCEL_REASON)
            throw new HandyFlowException("Say why the bill is cancelled (" + MIN_CANCEL_REASON + " to " + MAX_CANCEL_REASON + " characters)", HttpStatus.BAD_REQUEST, "CANCEL_REASON_REQUIRED");
        requireCancellable(tenantId, bill);
        if (!approved(bill)) {
            bill.cancel(by, why, null);
            billRepo.save(bill);
            events.add(tenantId, id, ApBillEvents.CANCELLED, by, why);
            log.info("[AP] Bill={} cancelled before approval by={}", bill.getBillNumber(), by);
            return toBillResponse(bill);
        }
        if (bill.isCancelWaiting())
            throw new HandyFlowException("Somebody already asked to cancel this bill. A second person has to agree", HttpStatus.CONFLICT, "CANCEL_WAITING");
        bill.askToCancel(by, why);
        billRepo.save(bill);
        events.add(tenantId, id, ApBillEvents.CANCEL_ASKED, by, why);
        notifyCancelWaiting(tenantId, bill);
        log.info("[AP] Cancelling approved bill={} asked by={}", bill.getBillNumber(), by);
        return toBillResponse(bill);
    }

    /** The second person agrees: the approval journal is reversed, the project gets its cost back, and the bill is cancelled, all together or not at all. */
    @Transactional
    public BillResponse confirmCancel(TenantId tenantId, UUID id, UUID by) {
        ApBill bill = findBillForChange(tenantId, id);
        requireCancellable(tenantId, bill);
        if (!bill.isCancelWaiting()) throw new HandyFlowException("Nobody asked to cancel this bill", HttpStatus.CONFLICT, "CANCEL_NOT_ASKED");
        duties.require(tenantId, ApDutyRules.Duty.CONFIRM_OWN_CANCELLATION, "AP_APPROVE", "AP_MANAGE", bill.getCancelAskedBy(), by, "bill=" + bill.getBillNumber());
        UUID reversal = bill.getJournalEntryId() == null ? null
                : accountingFacade.reverseOnce(tenantId, bill.getJournalEntryId(), PostingKeys.of("ap", "bill-cancelled", bill.getId()),
                        "AP bill cancelled: " + bill.getBillNumber() + " — " + bill.getSupplierName() + ": " + bill.getCancelReason(), by).id();
        bill.cancel(by, bill.getCancelReason(), reversal);
        billRepo.save(bill);
        events.add(tenantId, id, ApBillEvents.CANCELLED, by, bill.getCancelReason());
        postToProject(tenantId, bill, bill.getAmount().negate(), "cancelled");
        log.info("[AP] Cancelled approved bill={} asked by={} agreed by={} reversal journal={}", bill.getBillNumber(), bill.getCancelAskedBy(), by, reversal);
        return toBillResponse(bill);
    }

    /** The bill is not cancelled after all, and can be paid again. */
    @Transactional
    public BillResponse keepBill(TenantId tenantId, UUID id, UUID by) {
        ApBill bill = findBillForChange(tenantId, id);
        if (!bill.isCancelWaiting()) throw new HandyFlowException("Nobody asked to cancel this bill", HttpStatus.CONFLICT, "CANCEL_NOT_ASKED");
        log.info("[AP] Bill={} is kept: by={}, asked by={}, reason={}", bill.getBillNumber(), by, bill.getCancelAskedBy(), bill.getCancelReason());
        events.add(tenantId, id, ApBillEvents.KEPT, by, bill.getCancelReason());
        bill.keepAfterAll();
        billRepo.save(bill);
        return toBillResponse(bill);
    }

    /** Approved, so it counts: in the ledger, or only here when the company has no Accounting. */
    private static boolean approved(ApBill bill) { return bill.getJournalEntryId() != null || ApPaymentRules.payable(bill.getStatus()); }

    /** Asked when somebody wants to cancel and again when the second person agrees, because a payment or a credit note may have come in between. */
    private void requireCancellable(TenantId tenantId, ApBill bill) {
        String no = "Bill " + bill.getBillNumber();
        if ("CANCELLED".equals(bill.getStatus())) throw new HandyFlowException(no + " is already cancelled", HttpStatus.CONFLICT, "BILL_CANCELLED");
        if ("PAID".equals(bill.getStatus())) throw new HandyFlowException(no + " is paid and cannot be cancelled. Capture the supplier's credit note instead", HttpStatus.BAD_REQUEST, "BILL_PAID");
        if (ApPaymentRules.money(bill.getPaidAmount()).signum() > 0 || ApPaymentRules.money(bill.getCreditedAmount()).signum() > 0)
            throw new HandyFlowException(no + " has been part paid or credited and cannot be cancelled. Capture a credit note for the rest instead", HttpStatus.BAD_REQUEST, "BILL_PART_SETTLED");
        List<String> batches = batchItemRepo.findOpenBatchesOf(bill.getId());
        if (!batches.isEmpty()) throw new HandyFlowException(no + " is in payment batch " + batches.get(0) + ". Cancel that batch first", HttpStatus.CONFLICT, "BILL_IN_BATCH");
        Integer credits = jdbc.queryForObject("SELECT count(*) FROM ap_credit_notes WHERE tenant_id = ? AND bill_id = ? AND status <> 'REJECTED'", Integer.class, tenantId.getValue(), bill.getId());
        if (credits != null && credits > 0)
            throw new HandyFlowException(no + " has a supplier credit note. Reject that first if it is still waiting, or credit the rest of the bill instead", HttpStatus.CONFLICT, "BILL_HAS_CREDIT");
        // The input VAT was claimed in a return that is closed. Until the owner decides otherwise it is corrected with the supplier's credit note, which puts it right in an open period.
        if (approved(bill) && bill.getJournalEntryId() != null && ApPaymentRules.money(bill.getVatAmount()).signum() > 0 && accountingFacade.vatDeclared(tenantId, bill.getBillDate()))
            throw new HandyFlowException("The VAT of bill " + bill.getBillNumber() + " is in a VAT period that is closed, so it cannot be cancelled. Capture the supplier's credit note instead",
                    HttpStatus.CONFLICT, "BILL_VAT_DECLARED");
    }

    private static void requireNotBeingCancelled(ApBill bill) {
        if (bill.isCancelWaiting())
            throw new HandyFlowException("Somebody asked to cancel bill " + bill.getBillNumber() + ". Agree to that, or keep the bill, before paying it", HttpStatus.CONFLICT, "CANCEL_WAITING");
    }

    private ApEftBatch findBatchForChange(TenantId tenantId, UUID id) {
        return batchRepo.findForChange(id, tenantId).orElseThrow(() -> new ResourceNotFoundException("Batch", id.toString()));
    }

    private ApBill findBillForChange(TenantId tenantId, UUID id) {
        return billRepo.findForChange(id, tenantId).orElseThrow(() -> new ResourceNotFoundException("Bill", id.toString()));
    }

    private void notifyCancelWaiting(TenantId tenantId, ApBill bill) {
        List<Recipient> recipients = tenantAdminRecipients.resolveTenantAdmins(tenantId);
        if (recipients.isEmpty()) return;
        notificationService.send(NotificationRequest.builder()
                .tenantId(tenantId)
                .type(NotificationType.BILL_PENDING_APPROVAL)
                .title("Cancel a bill? " + bill.getSupplierName())
                .message("Somebody asked to cancel approved bill " + bill.getBillNumber() + " (R " + bill.getTotalAmount() + "): " + bill.getCancelReason() + ". A second person has to agree.")
                .actionUrl("/ap/bills/" + bill.getId())
                .sourceModule("ap")
                .sourceEntityId(bill.getId().toString())
                .recipients(recipients)
                .build());
    }

    // ── Evidence upload ───────────────────────────────────────────────────────

    @Transactional
    public BillResponse uploadBillAttachment(TenantId tenantId, UUID id,
                                             UploadEvidenceRequest req) {
        ApBill bill = findBill(tenantId, id);
        bill.uploadAttachment(req.fileBase64(), req.fileName());
        billRepo.save(bill);
        log.info("Uploaded attachment for bill={} file={}", id, req.fileName());
        return toBillResponse(bill);
    }

    @Transactional
    public BillResponse uploadBillPop(TenantId tenantId, UUID id,
                                      UploadEvidenceRequest req, UUID uploadedBy) {
        ApBill bill = findBill(tenantId, id);
        bill.uploadPop(req.fileBase64(), req.fileName(), uploadedBy);
        billRepo.save(bill);
        log.info("Uploaded POP for bill={} file={}", id, req.fileName());
        return toBillResponse(bill);
    }

    @Transactional
    public BatchResponse uploadBatchPop(TenantId tenantId, UUID id,
                                        UploadEvidenceRequest req, UUID uploadedBy) {
        ApEftBatch batch = findBatch(tenantId, id);
        batch.uploadPop(req.fileBase64(), req.fileName(), uploadedBy);
        batchRepo.save(batch);
        return toBatchResponse(batch, null);
    }

    // ── Summary ───────────────────────────────────────────────────────────────

    @Transactional(readOnly = true)
    public ApSummaryResponse getSummary(TenantId tenantId) {
        LocalDate today     = today(tenantId);
        LocalDate weekEnd   = today.plusDays(7);
        LocalDate monthEnd  = today.plusDays(30);

        BigDecimal outstanding = billRepo.sumOutstanding(tenantId);
        BigDecimal dueWeek     = billRepo.sumDueBetween(tenantId, today, weekEnd);
        BigDecimal dueMonth    = billRepo.sumDueBetween(tenantId, today, monthEnd);

        long draftCount    = billRepo.countByStatus(tenantId, "DRAFT");
        long approvedCount = billRepo.countByStatus(tenantId, "APPROVED");
        long overdueCount  = billRepo.countByStatus(tenantId, "OVERDUE");

        // Count pending batches via JDBC
        long pendingBatches = jdbc.queryForObject(
                "SELECT COUNT(*) FROM ap_eft_batches WHERE tenant_id = ? " +
                        "AND status IN ('DRAFT','SUBMITTED')",
                Long.class, tenantId.getValue());

        BigDecimal overdueAmount = billRepo.sumDueBetween(
                tenantId, today.minusYears(10), today.minusDays(1));

        return new ApSummaryResponse(outstanding, overdueAmount, dueWeek, dueMonth,
                draftCount, approvedCount, overdueCount, pendingBatches);
    }

    /**
     * AP aging report — mirrors Accounting's AR aging exactly (same
     * bucket boundaries: CURRENT, 1-30, 31-60, 61-90, 90+ days overdue),
     * sourced from ApBill instead of Invoice. Only APPROVED, OVERDUE and PARTIALLY_PAID
     * bills count, each at what it still owes (finance patch F10), matching sumOutstanding()'s own status filter above —
     * not a new definition of "outstanding" invented for this report.
     */
    @Transactional(readOnly = true)
    public ApAgingReportResponse getAgingReport(TenantId tenantId) {
        LocalDate today = today(tenantId);
        List<ApBill> bills = billRepo.findAllOutstanding(tenantId);

        List<ApAgingReportResponse.AgingLine> lines = new ArrayList<>();
        BigDecimal current = BigDecimal.ZERO, d1to30 = BigDecimal.ZERO, d31to60 = BigDecimal.ZERO,
                d61to90 = BigDecimal.ZERO, over90 = BigDecimal.ZERO;

        for (ApBill b : bills) {
            long daysOverdue = ChronoUnit.DAYS.between(b.getDueDate(), today);
            String bucket;
            if (daysOverdue <= 0)       { bucket = "CURRENT"; current = current.add(b.getBalance()); }
            else if (daysOverdue <= 30) { bucket = "1-30";    d1to30  = d1to30.add(b.getBalance()); }
            else if (daysOverdue <= 60) { bucket = "31-60";   d31to60 = d31to60.add(b.getBalance()); }
            else if (daysOverdue <= 90) { bucket = "61-90";   d61to90 = d61to90.add(b.getBalance()); }
            else                        { bucket = "90+";     over90  = over90.add(b.getBalance()); }

            lines.add(new ApAgingReportResponse.AgingLine(b.getId(), b.getBillNumber(), b.getSupplierName(),
                    b.getDueDate(), (int) Math.max(daysOverdue, 0), b.getBalance(), bucket));
        }

        BigDecimal total = current.add(d1to30).add(d31to60).add(d61to90).add(over90);
        return new ApAgingReportResponse(today, lines, current, d1to30, d31to60, d61to90, over90, total);
    }

    // ── EFT Batches ───────────────────────────────────────────────────────────

    @Transactional(readOnly = true)
    public Page<BatchResponse> getBatches(TenantId tenantId, Pageable pageable) {
        return batchRepo.findAll(tenantId, pageable)
                .map(b -> toBatchResponse(b, null));
    }

    @Transactional(readOnly = true)
    public BatchResponse getBatch(TenantId tenantId, UUID id) {
        ApEftBatch batch = findBatch(tenantId, id);
        List<BillResponse> bills = batchItemRepo.findByBatchId(id).stream()
                .map(item -> billRepo.findById(item.getBillId())
                        .map(this::toBillResponse).orElse(null))
                .filter(Objects::nonNull)
                .toList();
        return toBatchResponse(batch, bills);
    }

    @Transactional
    public BatchResponse createBatch(TenantId tenantId, UUID createdBy, CreateBatchRequest req) {
        // One batch of a company at a time: the next number is the highest plus one, and a bill goes to whoever came first.
        jdbc.queryForList("SELECT pg_advisory_xact_lock(hashtext(?))::text", String.class, "ap-batch:" + tenantId.getValue());
        // Generate batch number: EFT-0001, EFT-0002, ...
        int seq = batchRepo.findMaxBatchSequence(tenantId) + 1;
        String batchNumber = "EFT-%04d".formatted(seq);

        ApEftBatch batch = ApEftBatch.create(tenantId, batchNumber,
                req.bankAccountId(), req.description(), req.paymentDate(), createdBy);
        batchRepo.save(batch);

        // Add bills to batch
        // Always in the same order, so that two people with the same bills wait for each other instead of blocking each other.
        for (UUID billId : req.billIds().stream().distinct().sorted().toList()) {
            ApBill bill = findBillForChange(tenantId, billId);
            requireNotBeingCancelled(bill);

            if (!ApPaymentRules.payable(bill.getStatus()) || bill.getBalance().signum() <= 0) {
                throw new HandyFlowException(
                        "Bill " + bill.getBillNumber() + " is not approved",
                        HttpStatus.BAD_REQUEST, "BILL_NOT_APPROVED");
            }
            List<String> holding = batchItemRepo.findOpenBatchesOf(billId);
            if (!holding.isEmpty()) {
                throw new HandyFlowException(
                        "Bill " + bill.getBillNumber() + " is already in batch " + holding.get(0),
                        HttpStatus.CONFLICT, "BILL_IN_BATCH");
            }

            // Finance patch F10: the batch pays what the bill still owes, not what it was first for.
            ApBatchItem item = ApBatchItem.of(batch.getId(), billId, bill.getBalance());
            batchItemRepo.save(item);
            batch.addBill(bill.getBalance());
            bill.assignToBatch(batch.getId());
            billRepo.save(bill);
        }

        batchRepo.save(batch);
        log.info("Created EFT batch={} bills={} total={}",
                batchNumber, req.billIds().size(), batch.getTotalAmount());
        return toBatchResponse(batch, null);
    }

    @Transactional
    public BatchResponse submitBatch(TenantId tenantId, UUID id, UUID releasedBy) {
        ApEftBatch batch = findBatchForChange(tenantId, id);
        if (!batch.isDraft()) throw new HandyFlowException("Batch " + batch.getBatchNumber() + " is " + (batch.isSubmitted() ? "already released" : batch.isPaid() ? "already paid" : "cancelled"), HttpStatus.CONFLICT, "BATCH_NOT_DRAFT");
        // Finance patch F6: releasing is the step that sends money; not by whoever made the batch, and never to bank
        // details that were changed and not yet checked by a second person.
        duties.require(tenantId, ApDutyRules.Duty.RELEASE_OWN_BATCH, "AP_PAY", batch.getCreatedBy(), releasedBy,
                "batch=" + batch.getBatchNumber());
        paymentCheck.require(tenantId, linesOf(tenantId, id), ApPaymentCheck.Step.RELEASE);
        batch.submit(releasedBy);
        batchRepo.save(batch);
        auditTrail.record(tenantId, "AP_BATCH_RELEASED", "AP_BATCH", id, Map.of("status", "DRAFT"), Map.of("status", "SUBMITTED", "batchNumber", batch.getBatchNumber(), "total", batch.getTotalAmount().toPlainString()));

        // Notify whoever captured each bill in this batch — previously
        // the person who requested a payment had no way to know their
        // bill's batch had actually gone to the bank, short of manually
        // checking. Deduped so someone who created multiple bills in the
        // same batch gets one notification, not one per bill.
        notifyBatchSubmitted(tenantId, batch);

        return toBatchResponse(batch, null);
    }

    @Transactional
    public BatchResponse confirmBatchPaid(TenantId tenantId, UUID id,
                                          ConfirmBatchPaidRequest req, UUID paidBy) {
        ApEftBatch batch = findBatchForChange(tenantId, id);
        if (batch.isPaid() || !paymentRepo.findByBatch(tenantId, id).isEmpty()) {
            throw new HandyFlowException("This batch has already been paid", HttpStatus.CONFLICT, "BATCH_PAID");
        }
        if ("CANCELLED".equals(batch.getStatus())) throw new HandyFlowException("Batch " + batch.getBatchNumber() + " is cancelled", HttpStatus.CONFLICT, "BATCH_CANCELLED");
        if (!batch.isSubmitted() && paymentSettings.strict(tenantId))
            throw new HandyFlowException("Batch " + batch.getBatchNumber() + " is not released yet. Somebody else than its maker releases it first", HttpStatus.CONFLICT, "BATCH_NOT_RELEASED");
        duties.requireMayConfirm(tenantId, batch.getCreatedBy(), batch.getReleasedBy(), paidBy, batch.getBatchNumber());
        List<ApPaymentCheck.Line> lines = linesOf(tenantId, id);
        paymentCheck.require(tenantId, lines, ApPaymentCheck.Step.CONFIRM);

        // Finance patch F10: pay each bill what the batch planned (its balance when the batch was made), as its own payment.
        for (ApPaymentCheck.Line line : lines) recordPayment(tenantId, line.bill(), line.planned(), batch.getBankAccountId(), req.paymentRef(), id, paidBy);

        batch.confirmPaid(req.paymentRef(), paidBy);
        batchRepo.save(batch);
        log.info("Confirmed batch={} paid ref={}", id, req.paymentRef());
        return toBatchResponse(batch, null);
    }

    @Transactional
    public BatchResponse cancelBatch(TenantId tenantId, UUID id) {
        ApEftBatch batch = findBatchForChange(tenantId, id);
        if ("PAID".equals(batch.getStatus())) {
            throw new HandyFlowException("Paid batches cannot be cancelled",
                    HttpStatus.BAD_REQUEST, "BATCH_PAID");
        }
        if ("CANCELLED".equals(batch.getStatus())) {
            throw new HandyFlowException("Batch " + batch.getBatchNumber() + " is already cancelled",
                    HttpStatus.CONFLICT, "BATCH_CANCELLED");
        }
        // Release bills from batch. The items stay, as the record of what was in it.
        batchItemRepo.findByBatchId(id).forEach(item ->
                billRepo.findByIdAndTenantId(item.getBillId(), tenantId).filter(bill -> id.equals(bill.getBatchId()))
                        .ifPresent(bill -> { bill.removeFromBatch(); billRepo.save(bill); }));
        batch.cancel();
        batchRepo.save(batch);
        return toBatchResponse(batch, null);
    }

    /** The bank file of a batch: CSV, and what is kept of it on the batch. */
    public record BankFile(String batchNumber, byte[] content, String sha256) {}

    /**
     * Makes the bank file and records who took it, when, and a SHA-256 of its content, so that a file at the bank can be compared with it. With the stricter checks only a batch
     * that was released, and is not paid yet, gives a file, and only to somebody with AP_PAY.
     */
    @Transactional
    public BankFile exportBatchCsv(TenantId tenantId, UUID id, UUID by) {
        ApEftBatch batch = findBatchForChange(tenantId, id);
        if (paymentSettings.strict(tenantId)) {
            if (!currentUserAuthorities().contains("AP_PAY")) throw new HandyFlowException("Only somebody who may pay (AP_PAY) can take the bank file", HttpStatus.FORBIDDEN, "NOT_AUTHORIZED");
            if (!batch.isSubmitted()) throw new HandyFlowException("Batch " + batch.getBatchNumber() + (batch.isDraft() ? " is not released yet. The bank file is there after somebody releases it"
                    : batch.isPaid() ? " is already paid, so it gives no bank file any more" : " is cancelled"), HttpStatus.CONFLICT, batch.isDraft() ? "BATCH_NOT_RELEASED" : "BATCH_CLOSED");
        }
        List<ApPaymentCheck.Line> lines = linesOf(tenantId, id);
        paymentCheck.require(tenantId, lines, ApPaymentCheck.Step.EXPORT);

        StringBuilder csv = new StringBuilder();
        csv.append("Supplier Name,Account Number,Branch Code,Amount,Reference\n");
        for (ApPaymentCheck.Line line : lines) {
            ApBill bill = line.bill();
            String[] banking = fetchSupplierBanking(tenantId, bill.getSupplierName());
            csv.append(escapeCsv(bill.getSupplierName())).append(",")
                    .append(escapeCsv(banking[0])).append(",")   // account number
                    .append(escapeCsv(banking[1])).append(",")   // branch code
                    .append(line.planned()).append(",")
                    .append(escapeCsv(batch.getBatchNumber() + "-" + bill.getBillNumber()))
                    .append("\n");
        }
        byte[] content = csv.toString().getBytes(java.nio.charset.StandardCharsets.UTF_8);
        String sha256 = sha256(content);
        batch.exported(by, sha256);
        batchRepo.save(batch);
        auditTrail.record(tenantId, "AP_BATCH_EXPORTED", "AP_BATCH", id, null, Map.of("batchNumber", batch.getBatchNumber(), "sha256", sha256, "time", batch.getExportCount(), "status", batch.getStatus()));
        return new BankFile(batch.getBatchNumber(), content, sha256);
    }

    private static String sha256(byte[] content) {
        try { return java.util.HexFormat.of().formatHex(java.security.MessageDigest.getInstance("SHA-256").digest(content)); }
        catch (java.security.NoSuchAlgorithmException e) { throw new IllegalStateException(e); }
    }

    /** What a batch pays, always in the same order. The bills are held until the transaction ends. */
    private List<ApPaymentCheck.Line> linesOf(TenantId tenantId, UUID batchId) {
        return batchItemRepo.findByBatchId(batchId).stream().sorted(Comparator.comparing(ApBatchItem::getBillId))
                .map(item -> new ApPaymentCheck.Line(findBillForChange(tenantId, item.getBillId()), item.getAmount())).toList();
    }

    // ── Who acts next ─────────────────────────────────────────────────────────

    @Transactional(readOnly = true)
    public List<BillEventResponse> getBillHistory(TenantId tenantId, UUID id) {
        findBill(tenantId, id);
        return events.of(tenantId, id);
    }

    @Transactional(readOnly = true)
    public NextStepResponse nextForBill(TenantId tenantId, UUID id, UUID asks) {
        ApBill bill = findBill(tenantId, id);
        if (bill.isCancelWaiting()) return next("AGREE_CANCEL", ApDutyRules.whoMay(duties.holders(tenantId, "AP_APPROVE", "AP_MANAGE"), one(bill.getCancelAskedBy())), asks, null);
        if ("REJECTED".equals(bill.getStatus())) return next("CORRECT", new ApDutyRules.Allowed(new LinkedHashSet<>(duties.holders(tenantId, "AP_MANAGE")), false), asks, null);
        if (bill.isWaitingForApproval()) {
            var open = approvalFacade.getLatestRequestForEntity(tenantId, "ap", "BILL", id).filter(this::isOpen);
            String permission = open.flatMap(this::firstPendingStep).filter(s -> "ROLE".equals(s.approverType())).map(ApprovalStepResponse::approverValue).orElse(null);
            return next("APPROVE", duties.approvers(tenantId, id, permission, open.map(ApService::approvedSoFar).orElse(List.of())), asks, null);
        }
        if (!ApPaymentRules.payable(bill.getStatus())) return new NextStepResponse("NONE", List.of(), false, false, null);
        List<String> batches = batchItemRepo.findOpenBatchesOf(id);
        if (!batches.isEmpty()) return new NextStepResponse("NONE", List.of(), false, false, "In payment batch " + batches.get(0));
        HandyFlowException problem = paymentCheck.problem(tenantId, List.of(new ApPaymentCheck.Line(bill, null)), ApPaymentCheck.Step.PAY);
        return next("PAY", ApDutyRules.whoMay(duties.holders(tenantId, "AP_PAY"), one(bill.getCreatedBy())), asks, problem == null ? null : problem.getMessage());
    }

    @Transactional(readOnly = true)
    public NextStepResponse nextForBatch(TenantId tenantId, UUID id, UUID asks) {
        ApEftBatch batch = findBatch(tenantId, id);
        if (!batch.isDraft() && !batch.isSubmitted()) return new NextStepResponse("NONE", List.of(), false, false, null);
        List<ApPaymentCheck.Line> lines = batchItemRepo.findByBatchId(id).stream().map(item -> new ApPaymentCheck.Line(findBill(tenantId, item.getBillId()), item.getAmount())).toList();
        HandyFlowException problem = paymentCheck.problem(tenantId, lines, batch.isDraft() ? ApPaymentCheck.Step.RELEASE : ApPaymentCheck.Step.CONFIRM);
        return batch.isDraft() ? next("RELEASE", ApDutyRules.whoMay(duties.holders(tenantId, "AP_PAY"), one(batch.getCreatedBy())), asks, problem == null ? null : problem.getMessage())
                : next("CONFIRM", duties.confirmers(tenantId, batch.getCreatedBy(), batch.getReleasedBy(), null), asks, problem == null ? null : problem.getMessage());
    }

    private static List<UUID> one(UUID person) { return person == null ? List.of() : List.of(person); }

    private NextStepResponse next(String action, ApDutyRules.Allowed allowed, UUID asks, String problem) {
        return new NextStepResponse(action, allowed.people().stream().map(this::fetchUserName).filter(Objects::nonNull).sorted().toList(), allowed.people().contains(asks), allowed.exception(), problem);
    }

    // ── The stricter payment checks ───────────────────────────────────────────

    @Transactional(readOnly = true)
    public PaymentChecksResponse getPaymentChecks(TenantId tenantId) {
        List<String> without = new ArrayList<>(), toCheck = new ArrayList<>();
        billRepo.findAllOutstanding(tenantId).stream().map(ApBill::getSupplierName).filter(n -> n != null && !n.isBlank()).collect(java.util.stream.Collectors.toCollection(() -> new TreeSet<>(String.CASE_INSENSITIVE_ORDER)))
                .forEach(name -> supplierBankingRepo.findByTenantIdAndSupplierName(tenantId, name).ifPresentOrElse(b -> { if (!b.isVerified()) toCheck.add(name); }, () -> without.add(name)));
        boolean everyone = paymentSettings.forEveryone();
        return new PaymentChecksResponse(everyone || paymentSettings.switchedOn(tenantId), everyone, without, toCheck, duties.holders(tenantId, "AP_APPROVE").size(), duties.holders(tenantId, "AP_PAY").size());
    }

    /** On only. Switching off is done by HandyFlow (docs/ap/PAYMENT_CONTROLS.md), because otherwise one person could switch the checks off and pay alone. */
    @Transactional
    public PaymentChecksResponse switchPaymentChecksOn(TenantId tenantId, UUID by) {
        if (!paymentSettings.strict(tenantId)) {
            paymentSettings.switchOn(tenantId, by);
            auditTrail.record(tenantId, "AP_PAYMENT_CHECKS_ON", "AP_PAYMENT_CHECKS", tenantId.getValue(), Map.of("strict", false), Map.of("strict", true));
        }
        return getPaymentChecks(tenantId);
    }

    // ── Scheduler: mark overdue ───────────────────────────────────────────────

    @Transactional
    public void markOverdueBills() {
        // Fetch with the widest possible day (UTC+14), then judge each bill on its own company's business day.
        LocalDate widest = ApPaymentRules.widestToday(java.time.Instant.now());
        List<ApBill> overdue = billRepo.findAllOverdueAcrossTenants(widest).stream()
                .filter(b -> b.getDueDate().isBefore(today(b.getTenantId()))).toList();
        overdue.forEach(bill -> {
            bill.markOverdue(today(bill.getTenantId()));
            billRepo.save(bill);
        });
        if (!overdue.isEmpty()) {
            log.info("Marked {} bills as OVERDUE", overdue.size());
        }
    }

    // ── Notifications ────────────────────────────────────────────────────────

    private void notifyBillPendingApproval(TenantId tenantId, ApBill bill) {
        List<Recipient> recipients = tenantAdminRecipients.resolveTenantAdmins(tenantId);
        if (recipients.isEmpty()) return;

        notificationService.send(NotificationRequest.builder()
                .tenantId(tenantId)
                .type(NotificationType.BILL_PENDING_APPROVAL)
                .title("Bill awaiting approval: " + bill.getSupplierName())
                .message(bill.getSupplierName() + " — " + bill.getBillNumber()
                        + " (R " + bill.getTotalAmount() + ") is waiting for approval.")
                .actionUrl("/ap/bills/" + bill.getId())
                .sourceModule("ap")
                .sourceEntityId(bill.getId().toString())
                .recipients(recipients)
                .build());
    }

    private void notifyBatchSubmitted(TenantId tenantId, ApEftBatch batch) {
        List<ApBatchItem> items = batchItemRepo.findByBatchId(batch.getId());
        // Distinct createdBy across all bills in the batch — one
        // notification per person, not one per bill.
        Set<UUID> notified = new HashSet<>();
        for (ApBatchItem item : items) {
            billRepo.findById(item.getBillId()).ifPresent(bill -> {
                UUID createdBy = bill.getCreatedBy();
                if (createdBy == null || !notified.add(createdBy)) return;

                String email = fetchUserEmail(createdBy);
                if (email == null || email.isBlank()) return;
                String name = fetchUserName(createdBy);

                notificationService.send(NotificationRequest.builder()
                        .tenantId(tenantId)
                        .type(NotificationType.EFT_BATCH_SUBMITTED)
                        .title("Batch submitted: " + batch.getBatchNumber())
                        .message("Your bill " + bill.getBillNumber() + " is included in EFT batch "
                                + batch.getBatchNumber() + ", now submitted to the bank.")
                        .actionUrl("/ap/batches/" + batch.getId())
                        .sourceModule("ap")
                        .sourceEntityId(batch.getId().toString())
                        .recipient(Recipient.user(createdBy, name, email, null))
                        .build());
            });
        }
    }

    // Deliberate duplicates of the identically-named helpers already used
    // in the recruiter module (RecruiterService/InterviewReminderScheduler)
    // rather than a cross-module dependency between AP and Recruiter for
    // three lines of JDBC — same "duplication costs less than coupling"
    // tradeoff made repeatedly elsewhere this session.
    private String fetchUserName(UUID userId) {
        if (userId == null) return null;
        try {
            return jdbc.queryForObject(
                    "SELECT first_name || ' ' || last_name FROM users WHERE id = ?",
                    String.class, userId);
        } catch (Exception e) { return null; }
    }

    private String fetchUserEmail(UUID userId) {
        if (userId == null) return null;
        try {
            return jdbc.queryForObject(
                    "SELECT email FROM users WHERE id = ?",
                    String.class, userId);
        } catch (Exception e) { return null; }
    }

    // ── Private helpers ───────────────────────────────────────────────────────

    private ApBill findBill(TenantId tenantId, UUID id) {
        return billRepo.findByIdAndTenantId(id, tenantId)
                .orElseThrow(() -> new ResourceNotFoundException("Bill", id.toString()));
    }

    private ApEftBatch findBatch(TenantId tenantId, UUID id) {
        return batchRepo.findByIdAndTenantId(id, tenantId)
                .orElseThrow(() -> new ResourceNotFoundException("EFT Batch", id.toString()));
    }

    private UUID postApprovalJournal(TenantId tenantId, ApBill bill, String expenseCode) {
        if (seams != null && seams.skip(tenantId, "accounting", "ap:bill-approved")) return null;
        UUID expenseAccountId = findAccountByCode(tenantId, expenseCode);
        if (expenseAccountId == null) {
            throw new HandyFlowException(
                    "Chart of Accounts is missing expense account " + expenseCode
                            + " for category '" + bill.getCategory() + "' — cannot post approval journal",
                    HttpStatus.BAD_REQUEST, "ACCOUNT_NOT_SEEDED");
        }
        UUID apAccountId = findAccountByCode(tenantId, "2010");
        if (apAccountId == null) {
            throw new HandyFlowException(
                    "Chart of Accounts is missing the Accounts Payable account (2010) — cannot post approval journal",
                    HttpStatus.BAD_REQUEST, "ACCOUNT_NOT_SEEDED");
        }

        boolean hasVat = bill.getVatAmount() != null && bill.getVatAmount().compareTo(BigDecimal.ZERO) > 0;
        UUID vatAccountId = null;
        if (hasVat) {
            vatAccountId = findAccountByCode(tenantId, VAT_INPUT_ACCOUNT_CODE);
            if (vatAccountId == null) {
                throw new HandyFlowException(
                        "Chart of Accounts is missing the VAT Input account (" + VAT_INPUT_ACCOUNT_CODE
                                + ") — cannot post a VAT-inclusive bill without it",
                        HttpStatus.BAD_REQUEST, "ACCOUNT_NOT_SEEDED");
            }
        }

        List<CreateJournalEntryRequest.JournalLineRequest> lines = new ArrayList<>();
        lines.add(new CreateJournalEntryRequest.JournalLineRequest(
                expenseAccountId, bill.getCategory() + " expense — " + bill.getSupplierName(),
                bill.getAmount(), null));
        if (hasVat) {
            lines.add(new CreateJournalEntryRequest.JournalLineRequest(
                    vatAccountId, "VAT input — " + bill.getSupplierName(),
                    bill.getVatAmount(), null));
        }
        lines.add(new CreateJournalEntryRequest.JournalLineRequest(
                apAccountId, "Accounts payable — " + bill.getSupplierName(),
                null, bill.getTotalAmount()));

        CreateJournalEntryRequest req = new CreateJournalEntryRequest(
                bill.getBillDate(),
                "AP bill approved: " + bill.getBillNumber() + " — " + bill.getSupplierName(),
                bill.getBillNumber(), "MANUAL", lines);

        // Finance patch F3: posted once per business event, so a retry or redelivery cannot post it twice.
        JournalEntryResponse created = accountingFacade.postOnce(tenantId, PostingKeys.of("ap", "bill-approved", bill.getId()), req);
        JournalEntryResponse posted  = created;
        return posted.id();
    }

    private UUID postPaymentJournal(TenantId tenantId, ApBill bill, ApBillPayment payment,
                                    UUID bankAccountId, String ref) {
        if (seams != null && seams.skip(tenantId, "accounting", "ap:payment")) return null;
        if (bankAccountId == null) {
            throw new HandyFlowException(
                    "A bank account is required to record this payment — cannot post a balanced payment journal without one",
                    HttpStatus.BAD_REQUEST, "BANK_ACCOUNT_REQUIRED");
        }
        UUID bankAccountGL = findBankAccountGL(tenantId, bankAccountId);
        if (bankAccountGL == null) {
            throw new HandyFlowException(
                    "Bank account " + bankAccountId + " is closed, not yours, or does not resolve to a Chart of Accounts entry — cannot post a balanced payment journal",
                    HttpStatus.BAD_REQUEST, "BANK_ACCOUNT_NOT_LINKED");
        }
        UUID apAccountId = findAccountByCode(tenantId, "2010");
        if (apAccountId == null) {
            throw new HandyFlowException(
                    "Chart of Accounts is missing the Accounts Payable account (2010) — cannot post payment journal",
                    HttpStatus.BAD_REQUEST, "ACCOUNT_NOT_SEEDED");
        }

        List<CreateJournalEntryRequest.JournalLineRequest> lines = List.of(
                new CreateJournalEntryRequest.JournalLineRequest(
                        apAccountId, "Payment to " + bill.getSupplierName(), payment.getAmount(), null),
                new CreateJournalEntryRequest.JournalLineRequest(
                        bankAccountGL, "Payment ref: " + ref, null, payment.getAmount()));

        CreateJournalEntryRequest req = new CreateJournalEntryRequest(
                payment.getPaidOn(), "Payment: " + bill.getBillNumber() + " ref:" + ref,
                ref, "PAYMENT", lines);

        // Finance patch F3/F10: posted once per payment (each payment has its own id), so a retry cannot pay twice.
        JournalEntryResponse created = accountingFacade.postOnce(tenantId, PostingKeys.of("ap", "bill-payment", payment.getId()), req);
        JournalEntryResponse posted  = created;
        return posted.id();
    }

    private UUID findAccountByCode(TenantId tenantId, String code) {
        try {
            return jdbc.queryForObject(
                    "SELECT id FROM acc_accounts WHERE tenant_id = ? AND account_code = ? AND active = true LIMIT 1",
                    UUID.class, tenantId.getValue(), code);
        } catch (Exception e) { return null; }
    }

    /** The ledger account of one of this company's open bank accounts; null for another company's, a closed or a deleted one. */
    private UUID findBankAccountGL(TenantId tenantId, UUID bankAccountId) {
        if (bankAccountId == null) return null;
        try {
            return jdbc.queryForObject(
                    "SELECT account_id FROM acc_bank_accounts WHERE id = ? AND tenant_id = ? AND active = true AND deleted_at IS NULL",
                    UUID.class, bankAccountId, tenantId.getValue());
        } catch (Exception e) { return null; }
    }

    /**
     * What the approval engine sees for a bill. Finance patch F6: names the person who captured it in "excludedActors" so
     * they cannot approve any step, including from the general Approvals inbox, unless nobody else can approve bills.
     */
    private Map<String, Object> approvalMetadata(TenantId tenantId, ApBill bill) {
        Map<String, Object> m = new java.util.HashMap<>();
        m.put("totalAmount", bill.getTotalAmount());
        if (bill.getCreatedBy() != null && duties.otherHolders(tenantId, "AP_APPROVE", bill.getCreatedBy()) > 0) {
            m.put("excludedActors", List.of(bill.getCreatedBy().toString()));
        }
        return m;
    }

    private String[] fetchSupplierBanking(TenantId tenantId, String supplierName) {
        if (supplierName == null || supplierName.isBlank()) return new String[]{"", ""};
        return supplierBankingRepo.findByTenantIdAndSupplierName(tenantId, supplierName)
                .map(b -> new String[]{b.getAccountNumber(), b.getBranchCode()})
                .orElse(new String[]{"", ""});
    }

    private String escapeCsv(String s) {
        if (s == null) return "";
        if (s.contains(",") || s.contains("\"") || s.contains("\n"))
            return "\"" + s.replace("\"", "\"\"") + "\"";
        return s;
    }

    private BillResponse toBillResponse(ApBill b) {
        return toBillResponse(b, null);
    }

    // ── Job costing: charge a bill to a project ───────────────────────────────

    @org.springframework.beans.factory.annotation.Autowired(required = false)
    private za.co.handyflow.platform.projects.ProjectCosting projectCosting;

    private za.co.handyflow.platform.projects.ProjectCosting requireProjects() {
        if (projectCosting == null) throw new HandyFlowException("Projects is not available", HttpStatus.CONFLICT, "PROJECTS_UNAVAILABLE");
        return projectCosting;
    }

    /** Add (or, negative, take off) the bill's cost, ex VAT, on its project. The key makes a repeat do nothing. */
    private void postToProject(TenantId tenantId, ApBill bill, BigDecimal amountExVat, String event) {
        if (bill.getProjectId() == null || bill.getProjectBudgetLineId() == null || projectCosting == null) return;
        projectCosting.postActual(tenantId, bill.getProjectId(), bill.getProjectBudgetLineId(), amountExVat,
                "AP_BILL", bill.getBillNumber(), bill.getSupplierName() + " — " + bill.getDescription(),
                "cancelled".equals(event) ? today(tenantId) : bill.getBillDate(),
                "AP-BILL:" + bill.getId() + ":" + event, null, "Accounts payable");
    }

    /** Change which project a bill is charged to. Only while the bill can still be edited. Both null removes the link. */
    @Transactional
    public BillResponse setBillProject(TenantId tenantId, UUID id, UUID projectId, UUID budgetLineId, UUID by) {
        ApBill bill = findBillForChange(tenantId, id);
        if (!"DRAFT".equals(bill.getStatus()) && !"REJECTED".equals(bill.getStatus())) {
            throw new HandyFlowException("The project can only be changed while the bill is a draft or rejected",
                    HttpStatus.CONFLICT, "BILL_NOT_EDITABLE");
        }
        if (projectId != null || budgetLineId != null) requireProjects().requireCostAllowed(tenantId, projectId, budgetLineId);
        Map<String, List<String>> changes = new LinkedHashMap<>();
        if (!Objects.equals(bill.getProjectId(), projectId)) changes.put("projectId", Arrays.asList(Objects.toString(bill.getProjectId(), null), Objects.toString(projectId, null)));
        if (!Objects.equals(bill.getProjectBudgetLineId(), budgetLineId)) changes.put("projectBudgetLineId", Arrays.asList(Objects.toString(bill.getProjectBudgetLineId(), null), Objects.toString(budgetLineId, null)));
        bill.assignProject(projectId, budgetLineId);
        billRepo.save(bill);
        if (!changes.isEmpty()) events.add(tenantId, id, ApBillEvents.PROJECT, by, null, changes);
        return toBillResponse(bill);
    }

    private BillResponse toBillResponse(ApBill b, String possibleDuplicateWarning) {
        return new BillResponse(
                b.getId(), b.getSupplierId(), b.getSupplierName(),
                b.getBillNumber(), b.getBillDate(), b.getDueDate(),
                b.getCategory(), b.getDescription(),
                b.getAmount(), b.getVatAmount(), b.getTotalAmount(), b.getCurrency(),
                b.getStatus(), b.isOverdue(today(b.getTenantId())), b.daysUntilDue(today(b.getTenantId())),
                b.getAttachmentUrl() != null, b.getPopUrl() != null,
                b.getPaymentRef(), b.getBatchId(), b.getNotes(),
                b.getJournalEntryId(), b.getPaymentJournalId(),
                b.getFirstApprovedBy(), b.getFirstApprovedAt(),
                b.getPaidAt(), b.getCreatedAt(), possibleDuplicateWarning,
                b.getRejectionReason(),
                b.getPaidAmount(), b.getCreditedAmount(), b.getBalance(),
                b.getProjectId(), b.getProjectBudgetLineId(),
                b.getCancelReason(), b.isCancelWaiting(), b.getCancelAskedBy(), b.getCancelAskedAt(), b.getCancelledAt(), b.getCancelJournalId());
    }

    private BatchResponse toBatchResponse(ApEftBatch b, List<BillResponse> bills) {
        String bankName = b.getBankAccountId() != null
                ? fetchBankAccountName(b.getBankAccountId()) : null;
        return new BatchResponse(
                b.getId(), b.getBatchNumber(), b.getBankAccountId(), bankName,
                b.getDescription(), b.getTotalAmount(), b.getBillCount(),
                b.getStatus(), b.getPaymentDate(), b.getPaymentRef(),
                b.getPopUrl() != null, bills,
                b.getSubmittedAt(), b.getPaidAt(), b.getCreatedAt(),
                fetchUserName(b.getCreatedBy()), fetchUserName(b.getReleasedBy()), fetchUserName(b.getPaidBy()),
                fetchUserName(b.getExportedBy()), b.getExportedAt(), b.getExportSha256(), b.getExportCount());
    }

    private String fetchBankAccountName(UUID bankAccountId) {
        try {
            return jdbc.queryForObject(
                    "SELECT account_name FROM acc_bank_accounts WHERE id = ?",
                    String.class, bankAccountId);
        } catch (Exception e) { return null; }
    }
}