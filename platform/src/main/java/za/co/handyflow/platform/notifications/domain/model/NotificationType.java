package za.co.handyflow.platform.notifications.domain.model;

import java.util.Set;

import static za.co.handyflow.platform.notifications.domain.model.NotificationChannel.EMAIL;
import static za.co.handyflow.platform.notifications.domain.model.NotificationChannel.IN_APP;
import static za.co.handyflow.platform.notifications.domain.model.NotificationChannel.SMS;
import static za.co.handyflow.platform.notifications.domain.model.NotificationSeverity.CRITICAL;
import static za.co.handyflow.platform.notifications.domain.model.NotificationSeverity.INFO;
import static za.co.handyflow.platform.notifications.domain.model.NotificationSeverity.WARNING;

/**
 * NotificationType — the full catalogue of events any module can raise via
 * {@code NotificationService.send()}.
 *
 * NOTE ON THIS FILE: this reproduces the existing constant (INCIDENT_REPORTED,
 * used by earthmoving.IncidentService) plus every new type identified in the
 * platform-wide notification review. Merge this into your real
 * NotificationType.java rather than replacing it wholesale — if any other
 * constants already exist beyond INCIDENT_REPORTED, keep them and just add
 * the ones below that are missing.
 *
 * Each constant carries a sane default so most call sites only need to set
 * .type(...), .title(...), .message(...), .recipients(...) and can omit
 * .severity()/.channels() entirely (NotificationRequest falls back to these).
 *
 * Conventions used below:
 *   - IN_APP is always included — every notification should be visible in the bell.
 *   - EMAIL is added for anything the recipient should see even if they're not
 *     logged in (deadlines, compliance, money).
 *   - SMS is reserved for CRITICAL, time-sensitive, or safety-relevant events
 *     only — it costs money per message and should not be default-on for
 *     routine INFO-level events.
 *
 * FIX: Gate Access & Registry (Security sub-module) — added GATE_OVERSTAY.
 * WARNING, not CRITICAL, and no SMS — the plan's own §9 is explicit that an
 * overstay is deliberately kept as a quieter, separate path from a real
 * Incident: "most overstays are someone forgetting to sign out, not a
 * security event." Same tone as GUARD_LATE/PATROL_ROUND_MISSED in this same
 * section, not GUARD_NO_SHOW/DURESS_TRIGGERED.
 *
 * FIX: Track 7 Module 5a (Facilities & Maintenance, internal) — added the
 * FACILITY_* constants. FACILITY_COMPLIANCE_EXPIRED is CRITICAL but not
 * SMS'd — an expired electrical COC/fire/elevator/gas certificate is a real
 * regulatory and insurance risk, but it's a paperwork lapse discovered on a
 * daily sweep, not an active safety emergency in progress, so it follows
 * the same {IN_APP, EMAIL}-only CRITICAL treatment as
 * SARS_DEADLINE_OVERDUE/TRAININGPROVIDER_CERTIFICATE_EXPIRED rather than
 * the SMS-included tier reserved for ASSET_BREAKDOWN/VEHICLE_BREAKDOWN/
 * DURESS_TRIGGERED/GUARD_NO_SHOW/FUEL_NEGATIVE_VARIANCE.
 *
 * FIX: Track 7 Module 5b (Facilities Management, provider) — added the
 * FM_* constants. Same severity reasoning as the 5a FACILITY_* set above,
 * applied to the outsourced-provider sibling (client-billed work orders,
 * per-client service agreements, and the practice's own invoices rather
 * than compliance certificates).
 *
 * FIX: Track 7 Module 6 (Bookkeeping Services) — added the BK_* constants.
 * BK_TRANSACTION_UNRECONCILED is WARNING, not CRITICAL — a stale
 * reconciliation is a practice-hygiene risk worth surfacing daily, not an
 * emergency, matching the tone of AR_AGING_ALERT/STOCK_LOW rather than
 * SARS_DEADLINE_OVERDUE.
 */
public enum NotificationType {

    // ── CRM ──────────────────────────────────────────────────────────────────
    // FIX: backlog 4.1 — new-lead notifications previously used raw
    // EmailService.send() directly from CustomerService, bypassing the
    // notification pipeline entirely (no in-app bell entry, no per-user
    // channel-preference opt-out). INFO, not WARNING — a new lead is a
    // routine, positive event, not something requiring urgent attention.
    NEW_LEAD_ASSIGNED(INFO, Set.of(IN_APP, EMAIL)),

    // Tasks left undone for days. WARNING: a customer is waiting on someone, but it is
    // a daily digest to managers, not an emergency.
    CRM_TASK_ESCALATED(WARNING, Set.of(IN_APP, EMAIL)),

    // A message written into a CRM workflow, and the scheduled CRM report digests.
    CRM_WORKFLOW_MESSAGE(INFO, Set.of(IN_APP, EMAIL)),
    CRM_REPORT_DIGEST(INFO, Set.of(IN_APP, EMAIL)),

    // ── Existing ─────────────────────────────────────────────────────────────
    INCIDENT_REPORTED(WARNING, Set.of(IN_APP, EMAIL)),

    // ── Billing / Subscription ─────────────────────────────────────────────
    SUBSCRIPTION_TRIAL_ENDING_SOON(INFO, Set.of(IN_APP, EMAIL)),
    MODULE_TRIAL_ENDING_SOON(INFO, Set.of(IN_APP, EMAIL)),
    SUBSCRIPTION_PAST_DUE(WARNING, Set.of(IN_APP, EMAIL)),
    SUBSCRIPTION_SUSPENDED(CRITICAL, Set.of(IN_APP, EMAIL)),
    SUBSCRIPTION_REINSTATED(INFO, Set.of(IN_APP, EMAIL)),

    // ── Accounting ───────────────────────────────────────────────────────────
    SARS_DEADLINE_DUE_30D(INFO, Set.of(IN_APP, EMAIL)),
    SARS_DEADLINE_DUE_7D(WARNING, Set.of(IN_APP, EMAIL)),
    SARS_DEADLINE_DUE_1D(CRITICAL, Set.of(IN_APP, EMAIL)),
    SARS_DEADLINE_OVERDUE(CRITICAL, Set.of(IN_APP, EMAIL)),
    FEE_NOTE_OVERDUE(WARNING, Set.of(IN_APP, EMAIL)),
    JOURNAL_SUBMITTED_FOR_REVIEW(INFO, Set.of(IN_APP)),
    JOURNAL_POSTED(INFO, Set.of(IN_APP)),
    VAT_PERIOD_CLOSING_SOON(WARNING, Set.of(IN_APP, EMAIL)),
    AR_AGING_ALERT(WARNING, Set.of(IN_APP, EMAIL)),

    // ── Accounts Payable ────────────────────────────────────────────────────
    BILL_DUE_SOON(INFO, Set.of(IN_APP, EMAIL)),
    BILL_OVERDUE(WARNING, Set.of(IN_APP, EMAIL)),
    BILL_PENDING_APPROVAL(INFO, Set.of(IN_APP, EMAIL)),
    EFT_BATCH_SUBMITTED(INFO, Set.of(IN_APP)),
    EFT_BATCH_PAID(INFO, Set.of(IN_APP)),

    // ── Bookings ─────────────────────────────────────────────────────────────
    BOOKING_CONFIRMED(INFO, Set.of(IN_APP, EMAIL)),
    BOOKING_REMINDER(INFO, Set.of(IN_APP, EMAIL)),
    BOOKING_CANCELLED(INFO, Set.of(IN_APP, EMAIL)),
    BOOKING_RESCHEDULED(INFO, Set.of(IN_APP, EMAIL)),

    // ── Clinic ───────────────────────────────────────────────────────────────
    LAB_RESULT_RECEIVED(INFO, Set.of(IN_APP)),
    LAB_RESULT_ABNORMAL(WARNING, Set.of(IN_APP, EMAIL)),
    CLAIM_SUBMITTED(INFO, Set.of(IN_APP)),
    CLAIM_PAID(INFO, Set.of(IN_APP, EMAIL)),
    CLAIM_REJECTED(WARNING, Set.of(IN_APP, EMAIL)),

    // ── Contracting ──────────────────────────────────────────────────────────
    CONTRACT_SENT_FOR_SIGNING(INFO, Set.of(IN_APP, EMAIL)),
    CONTRACT_PARTY_SIGNED(INFO, Set.of(IN_APP, EMAIL)),
    CONTRACT_FULLY_SIGNED(INFO, Set.of(IN_APP, EMAIL)),
    CONTRACT_DECLINED(WARNING, Set.of(IN_APP, EMAIL)),
    CONTRACT_COMMENT_POSTED(INFO, Set.of(IN_APP, EMAIL)),

    // ── Creative ─────────────────────────────────────────────────────────────
    PROOF_READY_FOR_APPROVAL(INFO, Set.of(IN_APP, EMAIL)),
    PROOF_APPROVED(INFO, Set.of(IN_APP, EMAIL)),
    PROOF_REJECTED(WARNING, Set.of(IN_APP, EMAIL)),

    // ── Earthmoving / Fleet-of-heavy-plant ──────────────────────────────────
    ASSET_BREAKDOWN(CRITICAL, Set.of(IN_APP, EMAIL, SMS)),
    ASSET_SERVICE_DUE(WARNING, Set.of(IN_APP, EMAIL)),
    ASSET_MAINTENANCE_RECORDED(INFO, Set.of(IN_APP)),
    ASSET_DEPLOYED(INFO, Set.of(IN_APP)),
    ASSET_HIRE_ENDING_SOON(INFO, Set.of(IN_APP, EMAIL)),
    // One type per alert so a person can mute service-due notices without losing insurance-expiry or disposal approvals.
    ASSET_WORK_ORDER_OVERDUE(WARNING, Set.of(IN_APP, EMAIL)),
    ASSET_DOCUMENT_EXPIRY(WARNING, Set.of(IN_APP, EMAIL)),
    ASSET_DISPOSAL_APPROVAL(WARNING, Set.of(IN_APP, EMAIL)),

    // ── Events ───────────────────────────────────────────────────────────────
    EVENT_LIVE(INFO, Set.of(IN_APP)),
    EVENT_VENDOR_CONFIRMED(INFO, Set.of(IN_APP)),
    EVENT_CAPACITY_MILESTONE(INFO, Set.of(IN_APP)),

    // ── Expenses ─────────────────────────────────────────────────────────────
    EXPENSE_CLAIM_SUBMITTED(INFO, Set.of(IN_APP, EMAIL)),
    EXPENSE_CLAIM_APPROVED(INFO, Set.of(IN_APP, EMAIL)),
    EXPENSE_CLAIM_REJECTED(WARNING, Set.of(IN_APP, EMAIL)),
    EXPENSE_CLAIM_REIMBURSED(INFO, Set.of(IN_APP, EMAIL)),

    // ── Fleet ────────────────────────────────────────────────────────────────
    VEHICLE_SERVICE_DUE(WARNING, Set.of(IN_APP, EMAIL)),
    VEHICLE_LICENCE_EXPIRING(WARNING, Set.of(IN_APP, EMAIL)),
    VEHICLE_ROADWORTHY_EXPIRING(WARNING, Set.of(IN_APP, EMAIL)),
    VEHICLE_INSURANCE_EXPIRING(WARNING, Set.of(IN_APP, EMAIL)),
    VEHICLE_BREAKDOWN(CRITICAL, Set.of(IN_APP, EMAIL, SMS)),
    TRIP_RUNNING_LONG(WARNING, Set.of(IN_APP, EMAIL)),
    DRIVER_LICENSE_EXPIRING(WARNING, Set.of(IN_APP, EMAIL)),
    DRIVER_PRDP_EXPIRING(WARNING, Set.of(IN_APP, EMAIL)),
    // Added with the fleet inspections, lifecycle, workshop, tyres and batteries, fuel analytics and telematics work. Severity and channels are the
    // ones the fleet code asked for, except theft, which is CRITICAL with SMS: a stolen vehicle is time-critical. An accident is a WARNING
    // by default; the accident service raises it as CRITICAL with SMS when someone was hurt.
    INSPECTION_FAILED(WARNING, Set.of(IN_APP, EMAIL)),
    VEHICLE_THEFT_REPORTED(CRITICAL, Set.of(IN_APP, EMAIL, SMS)),
    ACCIDENT_REPORTED(WARNING, Set.of(IN_APP, EMAIL)),
    WORK_ORDER_APPROVAL_REQUESTED(WARNING, Set.of(IN_APP, EMAIL)),
    TYRE_TREAD_LOW(WARNING, Set.of(IN_APP, EMAIL)),
    BATTERY_WARRANTY_EXPIRING(WARNING, Set.of(IN_APP, EMAIL)),
    FUEL_ANOMALY_DETECTED(WARNING, Set.of(IN_APP, EMAIL)),
    TELEMATICS_ALERT(WARNING, Set.of(IN_APP, EMAIL)),
    FINE_DEADLINE_APPROACHING(WARNING, Set.of(IN_APP, EMAIL)),

    // ── Fuel ─────────────────────────────────────────────────────────────────
    FUEL_TANK_LOW(WARNING, Set.of(IN_APP, EMAIL)),
    FUEL_DELIVERY_COMPLETED(INFO, Set.of(IN_APP)),
    FUEL_NEGATIVE_VARIANCE(CRITICAL, Set.of(IN_APP, EMAIL, SMS)),
    FUEL_DELIVERY_UPCOMING(INFO, Set.of(IN_APP, EMAIL)),
    FUEL_DELIVERY_OVERDUE(WARNING, Set.of(IN_APP, EMAIL)),
    FUEL_COMPLIANCE_EXPIRING(WARNING, Set.of(IN_APP, EMAIL)),
    FUEL_COMPLIANCE_EXPIRED(CRITICAL, Set.of(IN_APP, EMAIL)),
    FUEL_VARIANCE_RAISED(WARNING, Set.of(IN_APP, EMAIL)),
    FUEL_VARIANCE_OVERDUE(WARNING, Set.of(IN_APP, EMAIL)),
    FUEL_SHIFT_AUTO_ACCEPTED(INFO, Set.of(IN_APP)),
    FUEL_SHIFT_NEEDS_REVIEW(WARNING, Set.of(IN_APP, EMAIL)),
    FUEL_SHIFT_VARIANCE_REPEATED(WARNING, Set.of(IN_APP, EMAIL)),
    FUEL_PORTAL_REQUEST(INFO, Set.of(IN_APP, EMAIL)),
    /** Sent to the customer (an email-only portal user) when staff approve or decline their overnight stay request. */
    FUEL_STAY_DECIDED(INFO, Set.of(EMAIL)),
    FUEL_REORDER_DRAFTED(INFO, Set.of(IN_APP, EMAIL)),
    FUEL_PO_OVERDUE(WARNING, Set.of(IN_APP, EMAIL)),

    // ── HR / Payroll ─────────────────────────────────────────────────────────
    PAY_RUN_PROCESSED(INFO, Set.of(IN_APP, EMAIL)),
    PAYSLIP_AVAILABLE(INFO, Set.of(IN_APP, EMAIL)),
    EMP201_DUE(WARNING, Set.of(IN_APP, EMAIL)),
    LEAVE_REQUEST_SUBMITTED(INFO, Set.of(IN_APP, EMAIL)),
    LEAVE_REQUEST_APPROVED(INFO, Set.of(IN_APP, EMAIL)),
    LEAVE_REQUEST_REJECTED(WARNING, Set.of(IN_APP, EMAIL)),
    // A line manager cancelled the employee's leave. In the app only: no e-mail or text is added for it.
    LEAVE_REQUEST_CANCELLED(INFO, Set.of(IN_APP)),

    // Onboarding tasks of a new employee that are past their due date. WARNING, not CRITICAL: a missed task is paperwork that
    // is late, and the reminder repeats weekly for required tasks rather than daily.
    ONBOARDING_TASKS_OVERDUE(WARNING, Set.of(IN_APP, EMAIL)),

    // A work permit or passport is about to expire, or has. Names the person and the date, never a document number.
    WORK_PERMIT_EXPIRING(WARNING, Set.of(IN_APP, EMAIL)),

    // Performance reviews. INFO for the ordinary hand-overs (your turn, a result is ready); WARNING when a due date has passed.
    // None of them carries a rating or any comment: the message only says whose turn it is.
    PERF_SELF_REVIEW_DUE(INFO, Set.of(IN_APP, EMAIL)),
    PERF_READY_FOR_MANAGER(INFO, Set.of(IN_APP, EMAIL)),
    PERF_RESULT_RELEASED(INFO, Set.of(IN_APP, EMAIL)),
    PERF_FEEDBACK_REQUESTED(INFO, Set.of(IN_APP, EMAIL)),
    PERF_REVIEWS_OVERDUE(WARNING, Set.of(IN_APP, EMAIL)),
    PERF_GOAL_PROPOSED(INFO, Set.of(IN_APP, EMAIL)),
    PERF_GOAL_DECIDED(INFO, Set.of(IN_APP, EMAIL)),
    PERF_PLAN_CHECKIN_DUE(WARNING, Set.of(IN_APP, EMAIL)),
    PERF_PLAN_ENDED(WARNING, Set.of(IN_APP, EMAIL)),
    PERF_GOAL_OVERDUE(WARNING, Set.of(IN_APP, EMAIL)),
    PERF_GOAL_WAITING(INFO, Set.of(IN_APP, EMAIL)),

    // Annual leave that would be lost at the coming rollover under the company's carry-over limit, or a summary for HR.
    LEAVE_AT_RISK(WARNING, Set.of(IN_APP, EMAIL)),

    // A step in an employee relations case is due tomorrow or late. The message names the case number and the step, never the person,
    // the type of case or what it is about.
    ER_CASE_DUE(WARNING, Set.of(IN_APP, EMAIL)),

    // An HR letter was issued to the employee. The message never says what the letter is about: letters can concern discipline
    // or health, and an email is not a private place.
    LETTER_ISSUED(INFO, Set.of(IN_APP, EMAIL)),
    // An issued letter that asks for acknowledgement has not been acknowledged. Never says what it is about.
    LETTER_UNACKNOWLEDGED(WARNING, Set.of(IN_APP, EMAIL)),

    // A saved HR report the person asked to be reminded about is due. Carries no figures, only the report's name and period.
    HR_REPORT_DUE(INFO, Set.of(IN_APP)),

    // Recruiter approvals: someone is asked to approve a job or an offer, and the person who asked is told the outcome.
    // The message names the role, never the candidate or the salary.
    REC_APPROVAL_REQUESTED(INFO, Set.of(IN_APP, EMAIL)),
    REC_APPROVAL_DECIDED(INFO, Set.of(IN_APP, EMAIL)),
    // An approval nobody has acted on after a few days. Same wording rule: the role, never the candidate or the salary.
    REC_APPROVAL_REMINDER(INFO, Set.of(IN_APP, EMAIL)),

    // ── Invoicing ────────────────────────────────────────────────────────────
    QUOTE_SENT(INFO, Set.of(IN_APP)),
    QUOTE_ACCEPTED(INFO, Set.of(IN_APP, EMAIL)),
    QUOTE_REJECTED(WARNING, Set.of(IN_APP, EMAIL)),
    QUOTE_EXPIRING_SOON(INFO, Set.of(IN_APP, EMAIL)),
    INVOICE_ISSUED(INFO, Set.of(IN_APP)),
    INVOICE_OVERDUE(WARNING, Set.of(IN_APP, EMAIL)),
    INVOICE_PAYMENT_RECEIVED(INFO, Set.of(IN_APP, EMAIL)),
    RETAINER_HOURS_OVERAGE(WARNING, Set.of(IN_APP, EMAIL)),
    RECURRING_SCHEDULE_FAILED(CRITICAL, Set.of(IN_APP, EMAIL)),
    // A recurring invoice waiting because the business is at its hard invoice cap, and the same one waiting too long.
    RECURRING_INVOICE_DELAYED(WARNING, Set.of(IN_APP, EMAIL)),
    RECURRING_INVOICE_DELAY_ESCALATED(CRITICAL, Set.of(IN_APP, EMAIL)),
    // A recurring invoice made as a draft because its schedule is set to be reviewed before it is issued.
    RECURRING_INVOICE_READY(INFO, Set.of(IN_APP)),
    // A recurring schedule's yearly price increase has just been applied.
    RECURRING_PRICE_INCREASED(INFO, Set.of(IN_APP, EMAIL)),
    INVOICE_APPROVAL_NEEDED(INFO, Set.of(IN_APP, EMAIL)),
    INVOICE_APPROVAL_DECIDED(INFO, Set.of(IN_APP, EMAIL)),
    // ── Marketing ────────────────────────────────────────────────────────────
    CAMPAIGN_LAUNCHED(INFO, Set.of(IN_APP)),
    CAMPAIGN_COMPLETED(INFO, Set.of(IN_APP)),

    // ── POS ──────────────────────────────────────────────────────────────────
    STOCK_LOW(WARNING, Set.of(IN_APP, EMAIL)),
    PURCHASE_ORDER_PARTIALLY_RECEIVED(INFO, Set.of(IN_APP)),
    CASH_UP_VARIANCE(WARNING, Set.of(IN_APP, EMAIL)),
    REFUND_PROCESSED(INFO, Set.of(IN_APP)),

    // ── Project Management ──────────────────────────────────────────────────
    MILESTONE_OVERDUE(WARNING, Set.of(IN_APP, EMAIL)),
    RISK_ESCALATED(WARNING, Set.of(IN_APP, EMAIL)),
    RFI_SUBMITTED(INFO, Set.of(IN_APP, EMAIL)),
    RFI_RESPONDED(INFO, Set.of(IN_APP, EMAIL)),
    CHANGE_ORDER_APPROVED(INFO, Set.of(IN_APP, EMAIL)),

    // ── Property ─────────────────────────────────────────────────────────────
    RENT_OVERDUE(WARNING, Set.of(IN_APP, EMAIL)),
    LEASE_EXPIRING_SOON(INFO, Set.of(IN_APP, EMAIL)),
    INSPECTION_DUE(INFO, Set.of(IN_APP, EMAIL)),

    // ── Recruiter ────────────────────────────────────────────────────────────
    NEW_APPLICATION_RECEIVED(INFO, Set.of(IN_APP, EMAIL)),
    INTERVIEW_SCHEDULED(INFO, Set.of(IN_APP, EMAIL)),
    APPLICATION_STAGE_CHANGED(INFO, Set.of(IN_APP)),

    // ── Security ─────────────────────────────────────────────────────────────
    ALARM_EVENT_RAISED(WARNING, Set.of(IN_APP, EMAIL)),
    DURESS_TRIGGERED(CRITICAL, Set.of(IN_APP, EMAIL, SMS)),
    DISPATCH_CREATED(WARNING, Set.of(IN_APP, EMAIL)),
    DISPATCH_RESOLVED(INFO, Set.of(IN_APP)),
    GUARD_NO_SHOW(CRITICAL, Set.of(IN_APP, EMAIL, SMS)),
    GUARD_LATE(WARNING, Set.of(IN_APP, EMAIL)),
    GUARD_OVERTIME_UNCONFIRMED(WARNING, Set.of(IN_APP, EMAIL)),
    PSIRA_EXPIRED(CRITICAL, Set.of(IN_APP, EMAIL)),
    PSIRA_EXPIRING_SOON(WARNING, Set.of(IN_APP, EMAIL)),
    GUARD_SCREENING_DUE(WARNING, Set.of(IN_APP, EMAIL)),
    FIREARM_LICENSE_EXPIRED(CRITICAL, Set.of(IN_APP, EMAIL)),
    FIREARM_LICENSE_EXPIRING_SOON(WARNING, Set.of(IN_APP, EMAIL)),
    SHIFT_SWAP_REQUESTED(INFO, Set.of(IN_APP)),
    SHIFT_SWAP_APPROVED(INFO, Set.of(IN_APP, EMAIL)),
    WEBHOOK_SUBSCRIPTION_SUSPENDED(WARNING, Set.of(IN_APP, EMAIL)),
    PATROL_ROUND_MISSED(WARNING, Set.of(IN_APP, EMAIL)),
    PRINCIPAL_VETTING_HIT(CRITICAL, Set.of(IN_APP, EMAIL)),
    GATE_OVERSTAY(WARNING, Set.of(IN_APP, EMAIL)),
    GUARD_COMPETENCY_EXPIRING(WARNING, Set.of(IN_APP, EMAIL)),
    GUARD_COMPLAINT_URGENT(CRITICAL, Set.of(IN_APP, EMAIL)),
    GUARD_RISK_RECOMMENDATION(WARNING, Set.of(IN_APP, EMAIL)),
    GUARD_DEVICE_REPLACED(INFO, Set.of(IN_APP, EMAIL)),
    GUARD_ACTIVATION_LOCKED(WARNING, Set.of(IN_APP, EMAIL)),

    // ── Supply Chain ─────────────────────────────────────────────────────────
    PO_APPROVED(INFO, Set.of(IN_APP, EMAIL)),
    PO_RETURNED_FOR_REVISION(WARNING, Set.of(IN_APP, EMAIL)),
    SUPPLIER_INVOICE_DISPUTED(WARNING, Set.of(IN_APP, EMAIL)),
    SUPPLIER_INVOICE_OVERDUE(WARNING, Set.of(IN_APP, EMAIL)),
    LOW_STOCK_DIGEST(INFO, Set.of(IN_APP, EMAIL)),

    // ── Training ─────────────────────────────────────────────────────────────
    TRAINING_SESSION_UPCOMING(INFO, Set.of(IN_APP, EMAIL)),
    TRAINING_CERTIFICATE_EXPIRING(WARNING, Set.of(IN_APP, EMAIL)),
    TRAINING_CERTIFICATE_EXPIRED(CRITICAL, Set.of(IN_APP, EMAIL)),
    // Told to the employee: they were put on a session, or a session they were on was moved or cancelled.
    TRAINING_ENROLLED(INFO, Set.of(IN_APP, EMAIL)),
    TRAINING_SESSION_CHANGED(WARNING, Set.of(IN_APP, EMAIL)),

    // ── Warehousing ──────────────────────────────────────────────────────────
    WAREHOUSING_INBOUND_SHIPMENT_OVERDUE(WARNING, Set.of(IN_APP, EMAIL)),
    WAREHOUSING_OUTBOUND_ORDER_OVERDUE(WARNING, Set.of(IN_APP, EMAIL)),
    WAREHOUSING_INVOICE_OVERDUE(WARNING, Set.of(IN_APP, EMAIL)),

    // ── Legal / Compliance ──────────────────────────────────────────────────
    LEGALCOMPLIANCE_OBLIGATION_DUE_SOON(WARNING, Set.of(IN_APP, EMAIL)),
    LEGALCOMPLIANCE_OBLIGATION_OVERDUE(CRITICAL, Set.of(IN_APP, EMAIL)),
    LEGALCOMPLIANCE_DSAR_DUE_SOON(WARNING, Set.of(IN_APP, EMAIL)),
    LEGALCOMPLIANCE_DSAR_OVERDUE(CRITICAL, Set.of(IN_APP, EMAIL)),
    LEGALCOMPLIANCE_CHANGE_IMPACT_DUE_SOON(WARNING, Set.of(IN_APP, EMAIL)),
    LEGALCOMPLIANCE_CHANGE_IMPACT_OVERDUE(CRITICAL, Set.of(IN_APP, EMAIL)),
    LEGALCOMPLIANCE_RISK_REVIEW_OVERDUE(WARNING, Set.of(IN_APP, EMAIL)),
    LEGALCOMPLIANCE_RISK_ACCEPTANCE_EXPIRED(WARNING, Set.of(IN_APP, EMAIL)),
    LEGALCOMPLIANCE_CONTROL_TEST_DUE(WARNING, Set.of(IN_APP, EMAIL)),
    LEGALCOMPLIANCE_FINDING_OVERDUE(CRITICAL, Set.of(IN_APP, EMAIL)),
    LEGALCOMPLIANCE_AUDIT_OVERDUE(WARNING, Set.of(IN_APP, EMAIL)),
    LEGALCOMPLIANCE_AUDIT_FINDING_OVERDUE(CRITICAL, Set.of(IN_APP, EMAIL)),

    // ── Compliance Services ─────────────────────────────────────────────────
    COMPLIANCESERVICES_DAILY_DIGEST(INFO, Set.of(IN_APP, EMAIL)),
    COMPLIANCESERVICES_CLIENT_MESSAGE(INFO, Set.of(IN_APP, EMAIL)),
    COMPLIANCESERVICES_CLIENT_UPLOAD(INFO, Set.of(IN_APP, EMAIL)),
    COMPLIANCESERVICES_PRACTICE_REPLY(INFO, Set.of(EMAIL)),
    COMPLIANCESERVICES_TENDER_APPROVAL_DUE(INFO, Set.of(EMAIL)),
    COMPLIANCESERVICES_CLIENT_SMS(INFO, Set.of(SMS)),
    LEGALCOMPLIANCE_CAPA_OVERDUE(CRITICAL, Set.of(IN_APP, EMAIL)),
    LEGALCOMPLIANCE_POLICY_REVIEW_DUE(WARNING, Set.of(IN_APP, EMAIL)),
    LEGALCOMPLIANCE_ATTESTATION_REMINDER(WARNING, Set.of(IN_APP, EMAIL)),
    LEGALCOMPLIANCE_INCIDENT_ASSESSMENT_OVERDUE(CRITICAL, Set.of(IN_APP, EMAIL)),
    LEGALCOMPLIANCE_PAIA_REQUEST_DUE(CRITICAL, Set.of(IN_APP, EMAIL)),
    LEGALCOMPLIANCE_FILING_DUE(WARNING, Set.of(IN_APP, EMAIL)),
    LEGALCOMPLIANCE_PIA_REVIEW_DUE(WARNING, Set.of(IN_APP, EMAIL)),
    LEGALCOMPLIANCE_FICA_REVIEW_DUE(WARNING, Set.of(IN_APP, EMAIL)),
    LEGALCOMPLIANCE_THIRDPARTY_REVIEW_DUE(WARNING, Set.of(IN_APP, EMAIL)),
    LEGALCOMPLIANCE_THIRDPARTY_ITEM_EXPIRY(WARNING, Set.of(IN_APP, EMAIL)),
    LEGALCOMPLIANCE_LICENCE_EXPIRY(WARNING, Set.of(IN_APP, EMAIL)),
    LEGALCOMPLIANCE_LICENCE_CONDITION_DUE(WARNING, Set.of(IN_APP, EMAIL)),
    LEGALCOMPLIANCE_ETHICS_REVIEW_DUE(WARNING, Set.of(IN_APP, EMAIL)),
    LEGALCOMPLIANCE_COMMITTEE_ATTENTION(WARNING, Set.of(IN_APP, EMAIL)),
    LEGALCOMPLIANCE_PROVIDER_ATTENTION(WARNING, Set.of(IN_APP, EMAIL)),
    LEGALCOMPLIANCE_CONTINUITY_ATTENTION(WARNING, Set.of(IN_APP, EMAIL)),
    LEGALCOMPLIANCE_ESG_ATTENTION(WARNING, Set.of(IN_APP, EMAIL)),
    LEGALCOMPLIANCE_MONITORING_ATTENTION(WARNING, Set.of(IN_APP, EMAIL)),
    LEGALCOMPLIANCE_REPORT_SCHEDULED(INFO, Set.of(IN_APP, EMAIL)),
    LEGALCOMPLIANCE_REPORT_SCHEDULE_FAILED(WARNING, Set.of(IN_APP, EMAIL)),
    LEGALCOMPLIANCE_DECLARATION_REQUEST(INFO, Set.of(IN_APP, EMAIL)),
    LEGALCOMPLIANCE_DECLARATION_REMINDER(WARNING, Set.of(IN_APP, EMAIL)),
    LEGALCOMPLIANCE_DECLARATION_OVERDUE(WARNING, Set.of(IN_APP, EMAIL)),
    LEGALCOMPLIANCE_WRITTEN_RESOLUTION_REQUEST(INFO, Set.of(IN_APP, EMAIL)),
    LEGALCOMPLIANCE_WRITTEN_RESOLUTION_REMINDER(WARNING, Set.of(IN_APP, EMAIL)),
    LEGALCOMPLIANCE_WRITTEN_RESOLUTION_CLOSED(INFO, Set.of(IN_APP, EMAIL)),

    // ── Legal Practice ───────────────────────────────────────────────────────
// LpNotificationScheduler's daily 10:00 SAST sweep of LpMatterKeyDate rows
// (court dates, prescription deadlines, filing deadlines) that are due or
// overdue and not yet acknowledged. WARNING, not CRITICAL — same tier as
// AG_SCOUTING_FOLLOWUP_DUE/AG_HEALTH_EVENT_DUE: a real, time-sensitive
// professional obligation, but not itself a safety or fraud event. Both
// IN_APP and EMAIL — a missed prescription deadline or court date is
// something a firm needs to see even when not logged in.
    LP_MATTER_KEYDATE_DUE(WARNING, Set.of(IN_APP, EMAIL)),

    // ── Agriculture ─────────────────────────────────────────────────────────
    AG_HEALTH_EVENT_DUE(WARNING, Set.of(IN_APP, EMAIL)),
    AG_INVENTORY_LOW_STOCK(WARNING, Set.of(IN_APP, EMAIL)),
    AG_SCOUTING_FOLLOWUP_DUE(WARNING, Set.of(IN_APP, EMAIL)),

    // ── Debt Collection ──────────────────────────────────────────────────────
    DEBTCOLLECTION_CASE_ACTION_DUE_SOON(WARNING, Set.of(IN_APP, EMAIL)),
    DEBTCOLLECTION_CASE_ACTION_OVERDUE(CRITICAL, Set.of(IN_APP, EMAIL)),
    DEBTCOLLECTION_PAYMENT_PLAN_INSTALLMENT_DUE_SOON(WARNING, Set.of(IN_APP, EMAIL)),
    DEBTCOLLECTION_PAYMENT_PLAN_INSTALLMENT_OVERDUE(CRITICAL, Set.of(IN_APP, EMAIL)),


    // ── Collections Agency ───────────────────────────────────────────────────
    COLLECTIONSAGENCY_FIRM_REGISTRATION_DUE_SOON(WARNING, Set.of(IN_APP, EMAIL)),
    COLLECTIONSAGENCY_FIRM_REGISTRATION_EXPIRED(CRITICAL, Set.of(IN_APP, EMAIL)),
    COLLECTIONSAGENCY_COLLECTOR_REGISTRATION_DUE_SOON(WARNING, Set.of(IN_APP, EMAIL)),
    COLLECTIONSAGENCY_COLLECTOR_REGISTRATION_EXPIRED(CRITICAL, Set.of(IN_APP, EMAIL)),
    COLLECTIONSAGENCY_PAYMENT_PLAN_INSTALLMENT_DUE_SOON(WARNING, Set.of(IN_APP, EMAIL)),
    COLLECTIONSAGENCY_PAYMENT_PLAN_INSTALLMENT_OVERDUE(CRITICAL, Set.of(IN_APP, EMAIL)),

    // ── Training Provider ───────────────────────────────────────────────────
    TRAININGPROVIDER_ACCREDITATION_EXPIRING(CRITICAL, Set.of(IN_APP, EMAIL)),
    TRAININGPROVIDER_SESSION_UPCOMING(WARNING, Set.of(IN_APP, EMAIL)),
    TRAININGPROVIDER_CERTIFICATE_EXPIRING(WARNING, Set.of(IN_APP, EMAIL)),
    TRAININGPROVIDER_CERTIFICATE_EXPIRED(CRITICAL, Set.of(IN_APP, EMAIL)),
    TRAININGPROVIDER_INVOICE_OVERDUE(WARNING, Set.of(IN_APP, EMAIL)),

    // ── Facilities & Maintenance (Internal — Track 7 Module 5a) ─────────────
    FACILITY_PPM_DUE(INFO, Set.of(IN_APP, EMAIL)),
    FACILITY_WORKORDER_URGENT(WARNING, Set.of(IN_APP, EMAIL)),
    FACILITY_WORKORDER_OVERDUE(WARNING, Set.of(IN_APP, EMAIL)),
    FACILITY_WORKORDER_REQUESTED(INFO, Set.of(IN_APP, EMAIL)),
    FACILITY_WORKORDER_AWAITING_VERIFICATION(INFO, Set.of(IN_APP, EMAIL)),
    /** A vendor's insurance, tax or licence document is about to expire. */
    FACILITY_VENDOR_DOC_EXPIRING(WARNING, Set.of(IN_APP, EMAIL)),
    /** A vendor's required document has expired; the vendor can no longer be assigned work. */
    FACILITY_VENDOR_DOC_EXPIRED(CRITICAL, Set.of(IN_APP, EMAIL)),
    /** An inspection was completed with failed checks; corrective actions have been raised. */
    /** A stocked item has fallen to or below its reorder level. */
    FACILITY_STOCK_LOW(WARNING, Set.of(IN_APP, EMAIL)),
    FACILITY_INSPECTION_FAILED(WARNING, Set.of(IN_APP, EMAIL)),
    FACILITY_INSPECTION_DUE(INFO, Set.of(IN_APP, EMAIL)),
    FACILITY_TECHNICIAN_LICENCE_EXPIRING(WARNING, Set.of(IN_APP, EMAIL)),
    FACILITY_TECHNICIAN_LICENCE_EXPIRED(CRITICAL, Set.of(IN_APP, EMAIL)),
    FACILITY_COMPLIANCE_EXPIRING(WARNING, Set.of(IN_APP, EMAIL)),
    FACILITY_COMPLIANCE_EXPIRED(CRITICAL, Set.of(IN_APP, EMAIL)),

    // ── Facilities Management (Provider — Track 7 Module 5b) ────────────────
    /** An FM subcontractor's insurance, tax or licence document is about to expire. */
    FM_VENDOR_DOC_EXPIRING(WARNING, Set.of(IN_APP, EMAIL)),
    /** An FM subcontractor's required document has expired; it can no longer be assigned work. */
    FM_VENDOR_DOC_EXPIRED(CRITICAL, Set.of(IN_APP, EMAIL)),
    /** A client accepted a quote in the portal. */
    FM_QUOTE_ACCEPTED(INFO, Set.of(IN_APP, EMAIL)),
    /** A client declined a quote in the portal. */
    FM_QUOTE_DECLINED(WARNING, Set.of(IN_APP, EMAIL)),
    /** A sent quote passed its validity without an answer. */
    FM_QUOTE_EXPIRED(INFO, Set.of(IN_APP)),
    FM_PPM_DUE(INFO, Set.of(IN_APP, EMAIL)),
    FM_WORKORDER_URGENT(WARNING, Set.of(IN_APP, EMAIL)),
    FM_WORKORDER_OVERDUE(WARNING, Set.of(IN_APP, EMAIL)),
    FM_AGREEMENT_EXPIRING(WARNING, Set.of(IN_APP, EMAIL)),
    FM_INVOICE_OVERDUE(WARNING, Set.of(IN_APP, EMAIL)),
    /** A client or staff member has raised a work request that needs approving before it can be dispatched. */
    FM_WORKORDER_REQUESTED(INFO, Set.of(IN_APP, EMAIL)),
    /** A client withdrew a request before staff had decided it. */
    FM_WORKORDER_REQUEST_WITHDRAWN(INFO, Set.of(IN_APP)),
    /** Work has been completed and must be checked by a second person before it becomes billable. */
    FM_WORKORDER_AWAITING_VERIFICATION(INFO, Set.of(IN_APP, EMAIL)),
    /** An SLA response or resolution target is about to be missed. */
    FM_SLA_AT_RISK(WARNING, Set.of(IN_APP, EMAIL)),
    /** An SLA response or resolution target has been missed. */
    FM_SLA_BREACHED(CRITICAL, Set.of(IN_APP, EMAIL)),
    /** A prepared invoice is waiting for a second person to approve it. */
    FM_INVOICE_AWAITING_APPROVAL(INFO, Set.of(IN_APP, EMAIL)),
    /** A prepared credit note is waiting for a second person to approve it. */
    FM_CREDIT_NOTE_AWAITING_APPROVAL(INFO, Set.of(IN_APP, EMAIL)),

    // ── Bookkeeping Services (Track 7 Module 6) ──────────────────────────────
    BK_TRANSACTION_UNRECONCILED(WARNING, Set.of(IN_APP, EMAIL)),
    BK_AGREEMENT_EXPIRING(WARNING, Set.of(IN_APP, EMAIL)),
    BK_INVOICE_OVERDUE(WARNING, Set.of(IN_APP, EMAIL)),
    /** A reminder to a client's portal users that the practice is still waiting on a request. Email only: the client is not a platform user. */
    BK_CLIENT_REQUEST_REMINDER(INFO, Set.of(EMAIL)),

    // ── Insurance — Internal (Track 7 Module 8a) ─────────────────────────────
    // WARNING for the 30-day-out reminder, CRITICAL for auto-EXPIRED —
    // same tier split as FACILITY_COMPLIANCE_EXPIRING/EXPIRED and
    // TRAININGPROVIDER_CERTIFICATE_EXPIRING/EXPIRED: a lapsed cover
    // policy is a real financial/compliance risk discovered on a daily
    // sweep, not an active emergency, so no SMS — same {IN_APP, EMAIL}
    // -only CRITICAL treatment as those two precedents.
    INSURANCE_POLICY_EXPIRING(WARNING, Set.of(IN_APP, EMAIL)),
    INSURANCE_POLICY_EXPIRED(CRITICAL, Set.of(IN_APP, EMAIL)),

    // ── Insurance Brokerage — Provider (Track 7 Module 8b) ───────────────────
    // Deliberately separate constants from the INSURANCE_* pair above,
    // not reused — `insurance` and `insurancebrokerage` are independent,
    // separately-subscribable modules (see insurancebrokerage's own
    // package-info.java), so their notification streams stay
    // distinguishable. Same WARNING/CRITICAL split and same reasoning
    // as the internal pair.
    INSURANCEBROKERAGE_POLICY_EXPIRING(WARNING, Set.of(IN_APP, EMAIL)),
    INSURANCEBROKERAGE_POLICY_EXPIRED(CRITICAL, Set.of(IN_APP, EMAIL)),

    // ── Tasks ────────────────────────────────────────────────────────────────
    TASK_ASSIGNED(INFO, Set.of(IN_APP, EMAIL)),
    TASK_COMMENT_ADDED(INFO, Set.of(IN_APP)),
    TASK_DUE_SOON(INFO, Set.of(IN_APP, EMAIL)),
    TASK_OVERDUE(WARNING, Set.of(IN_APP, EMAIL)),
    TASK_DIGEST(INFO, Set.of(IN_APP, EMAIL)),
    // Sign-off asked of an approver, and a task sent back with comments. In-app only (owner choice, 23 Dec 2026).
    TASK_APPROVAL_REQUESTED(INFO, Set.of(IN_APP)),
    TASK_APPROVAL_RETURNED(INFO, Set.of(IN_APP)),

    // ── Business Compliance & Tender (compliancetender module, Phase 1) ─────
    // Same tier split as FACILITY_COMPLIANCE_EXPIRING/EXPIRED and
    // PSIRA_EXPIRED/EXPIRING_SOON above — CRITICAL once actually expired
    // (a live regulatory gap, not just a warning), WARNING while there's
    // still time to renew. COMPLIANCE_DEADLINE_DUE covers deadlines not
    // tied to any one registration's own expiry (e.g. an annual return
    // filing date) — see ComplianceDeadline's own Javadoc for why that's a
    // separate concept from a registration's expiryDate.
    COMPLIANCE_REGISTRATION_EXPIRING(WARNING, Set.of(IN_APP, EMAIL)),
    COMPLIANCE_REGISTRATION_EXPIRED(CRITICAL, Set.of(IN_APP, EMAIL)),
    COMPLIANCE_DEADLINE_DUE(WARNING, Set.of(IN_APP, EMAIL)),
    // Tender dates (7/3/1/0 days before closing, 3/1/0 before a briefing or site inspection; CRITICAL on the day and the day after a missed closing).
    TENDER_DATE_APPROACHING(WARNING, Set.of(IN_APP, EMAIL)),
    TENDER_DATE_CRITICAL(CRITICAL, Set.of(IN_APP, EMAIL)),

    // ── Internal audit reports and follow-up (A18) ───────────────────────────
    AUDIT_REPORT_REVIEW_REQUESTED(INFO, Set.of(IN_APP, EMAIL)),
    AUDIT_REPORT_ISSUED(INFO, Set.of(IN_APP, EMAIL)),
    AUDIT_ACTION_OVERDUE(WARNING, Set.of(IN_APP, EMAIL)),
    AUDIT_ACTION_ESCALATED(CRITICAL, Set.of(IN_APP, EMAIL)),
    AUDIT_APPROVAL_REQUESTED(INFO, Set.of(IN_APP, EMAIL)),
    AUDIT_APPROVAL_DECIDED(INFO, Set.of(IN_APP, EMAIL)),
    AUDIT_RISK_ACCEPTANCE_ENDING(WARNING, Set.of(IN_APP, EMAIL)),
    AUDIT_COMMITTEE_NOTICE(INFO, Set.of(IN_APP, EMAIL)),
    AUDIT_COMMITTEE_QUESTION(INFO, Set.of(IN_APP, EMAIL)),

    // ── Catalogue approvals ──────────────────────────────────────────────────────
    CATALOGUE_PRICE_PENDING(INFO, Set.of(IN_APP, EMAIL)),
    CATALOGUE_PRICE_DECIDED(INFO, Set.of(IN_APP, EMAIL)),
    CATALOGUE_ITEM_PENDING(INFO, Set.of(IN_APP, EMAIL)),
    CATALOGUE_ITEM_DECIDED(INFO, Set.of(IN_APP, EMAIL)),
    CATALOGUE_PRICES_APPLIED(INFO, Set.of(IN_APP, EMAIL)),
    CATALOGUE_IMPORT_DONE(INFO, Set.of(IN_APP, EMAIL)),

    // ── Projects (patch 0571). Email is decided per person by the Projects module (see projects PmEvent). ──
    PM_TASK_ASSIGNED(INFO, Set.of(IN_APP, EMAIL)),
    PM_TASK_REVIEW_REQUESTED(INFO, Set.of(IN_APP, EMAIL)),
    PM_TASK_RETURNED(WARNING, Set.of(IN_APP, EMAIL)),
    PM_TASK_OVERDUE(WARNING, Set.of(IN_APP, EMAIL)),
    PM_MILESTONE_DUE_SOON(INFO, Set.of(IN_APP, EMAIL)),
    PM_CHANGE_ORDER_SUBMITTED(INFO, Set.of(IN_APP, EMAIL)),
    PM_CHANGE_ORDER_DECIDED(INFO, Set.of(IN_APP, EMAIL)),
    PM_RFI_ANSWERED(INFO, Set.of(IN_APP, EMAIL)),
    PM_TIME_REJECTED(WARNING, Set.of(IN_APP, EMAIL)),
    PM_ISSUE_ASSIGNED(WARNING, Set.of(IN_APP, EMAIL)),
    PM_ACTION_ASSIGNED(INFO, Set.of(IN_APP, EMAIL)),
    PM_ACTION_OVERDUE(WARNING, Set.of(IN_APP, EMAIL)),
    PM_PROJECT_PROPOSED(INFO, Set.of(IN_APP, EMAIL)),
    PM_PROJECT_DECIDED(INFO, Set.of(IN_APP, EMAIL)),
    // Projects client portal (patch 0573)
    PM_CLIENT_REQUEST(INFO, Set.of(IN_APP, EMAIL)),
    PM_CLIENT_CO_DECISION(WARNING, Set.of(IN_APP, EMAIL)),
    PM_CLIENT_UPLOAD(INFO, Set.of(IN_APP, EMAIL)),
    // Reports from the measures module: made in the background, or on a schedule
    MEASURE_REPORT_READY(INFO, Set.of(IN_APP, EMAIL)),
    MEASURE_REPORT_FAILED(WARNING, Set.of(IN_APP));

    private final NotificationSeverity defaultSeverity;
    private final Set<NotificationChannel> defaultChannels;

    NotificationType(NotificationSeverity defaultSeverity, Set<NotificationChannel> defaultChannels) {
        this.defaultSeverity = defaultSeverity;
        this.defaultChannels = defaultChannels;
    }

    public NotificationSeverity defaultSeverity() {
        return defaultSeverity;
    }

    public Set<NotificationChannel> defaultChannels() {
        return defaultChannels;
    }
}