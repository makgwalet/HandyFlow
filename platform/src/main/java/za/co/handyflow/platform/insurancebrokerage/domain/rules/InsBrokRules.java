package za.co.handyflow.platform.insurancebrokerage.domain.rules;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

/**
 * Pure checks for the Insurance Brokerage module (audit findings BRK-03, BRK-08, BRK-09). These are the same rules the web screens
 * already apply, now also enforced on the server. Nothing here decides who is invoiced or how VAT works.
 */
public final class InsBrokRules {

    /** The union of the values the schema comment and the web screens use; add a value here when a new line of business is offered. */
    public static final List<String> LINES = List.of("MOTOR", "PROPERTY", "HOME", "EQUIPMENT", "COMMERCIAL_ASSET", "LIABILITY", "OTHER");
    public static final List<String> FREQUENCIES = List.of("MONTHLY", "QUARTERLY", "ANNUAL");
    public static final List<String> CLIENT_TYPES = List.of("INDIVIDUAL", "COMMERCIAL");
    public static final int MAX_CHAIN = 50;

    private InsBrokRules() {}

    /** Returns the first thing wrong with a policy's details, or null when they are fine. */
    public static String policyProblem(String line, String frequency, BigDecimal sumInsured, BigDecimal premium,
                                       BigDecimal excess, BigDecimal ratePct, LocalDate start, LocalDate expiry) {
        if (line == null || !LINES.contains(line)) return "Choose a valid type of cover";
        if (frequency != null && !FREQUENCIES.contains(frequency)) return "Choose a valid premium frequency";
        if (negative(sumInsured)) return "The sum insured must be 0 or more";
        if (negative(premium)) return "The premium must be 0 or more";
        if (negative(excess)) return "The excess must be 0 or more";
        if (ratePct != null && (ratePct.signum() < 0 || ratePct.compareTo(new BigDecimal("100")) > 0)) {
            return "Commission must be between 0 and 100%";
        }
        if (start != null && expiry != null && !expiry.isAfter(start)) return "The end date must be after the start date";
        return null;
    }

    public static void requirePolicy(String line, String frequency, BigDecimal sumInsured, BigDecimal premium,
                                     BigDecimal excess, BigDecimal ratePct, LocalDate start, LocalDate expiry) {
        String p = policyProblem(line, frequency, sumInsured, premium, excess, ratePct, start, expiry);
        if (p != null) throw new IllegalArgumentException(p);
    }

    /** A renewal's own figures: premium and sum insured not negative, and a real term. */
    public static void requireRenewal(BigDecimal sumInsured, BigDecimal premium, LocalDate start, LocalDate expiry) {
        if (negative(sumInsured)) throw new IllegalArgumentException("The sum insured must be 0 or more");
        if (negative(premium)) throw new IllegalArgumentException("The premium must be 0 or more");
        if (start != null && expiry != null && !expiry.isAfter(start)) {
            throw new IllegalArgumentException("The end date must be after the start date");
        }
    }

    public static void requireClient(String clientType, BigDecimal defaultRatePct) {
        if (clientType == null || !CLIENT_TYPES.contains(clientType)) {
            throw new IllegalArgumentException("Choose whether the client is an individual or a business");
        }
        if (defaultRatePct != null && (defaultRatePct.signum() < 0 || defaultRatePct.compareTo(new BigDecimal("100")) > 0)) {
            throw new IllegalArgumentException("Commission must be between 0 and 100%");
        }
    }

    /** A payment must be positive and no more than what is still owing. */
    public static String paymentProblem(BigDecimal balance, BigDecimal amount) {
        if (amount == null || amount.signum() <= 0) return "The payment must be more than zero";
        if (balance == null || balance.signum() <= 0) return "This invoice has nothing left to pay";
        if (amount.compareTo(balance) > 0) return "The payment is more than the balance owing";
        return null;
    }

    public static void requirePayment(BigDecimal balance, BigDecimal amount) {
        String p = paymentProblem(balance, amount);
        if (p != null) throw new IllegalArgumentException(p);
    }

    /**
     * The id at the start of a renewal chain, given each policy's "renewal of" id. Stops at a loop or after MAX_CHAIN steps,
     * so bad data cannot hang the request.
     */
    public static UUID chainRoot(UUID start, java.util.function.Function<UUID, UUID> renewalOf) {
        UUID current = start;
        java.util.Set<UUID> seen = new java.util.HashSet<>();
        for (int i = 0; i < MAX_CHAIN; i++) {
            if (!seen.add(current)) break;
            UUID previous = renewalOf.apply(current);
            if (previous == null) break;
            current = previous;
        }
        return current;
    }

    public static void requireVatRate(BigDecimal ratePct) {
        if (ratePct == null || ratePct.signum() < 0 || ratePct.compareTo(new BigDecimal("100")) > 0) {
            throw new IllegalArgumentException("The VAT rate must be between 0 and 100%");
        }
    }

    /** VAT on an amount at a percentage, to the cent. No rate (or zero) means no VAT. */
    public static BigDecimal vat(BigDecimal amount, BigDecimal ratePct) {
        if (amount == null || ratePct == null || ratePct.signum() <= 0) return BigDecimal.ZERO.setScale(2);
        return amount.multiply(ratePct).divide(new BigDecimal("100"), 2, java.math.RoundingMode.HALF_UP);
    }

    // ---- insurer commission agreements and expected commission ----

    public record AgreementRow(String line, LocalDate from, LocalDate to, BigDecimal ratePct) {}

    /** Where an expected-commission rate came from, in order of precedence: the policy's own, an agreement, the client's default. */
    public record ResolvedRate(BigDecimal ratePct, String source) {}

    public static void requireAgreement(String line, BigDecimal ratePct, LocalDate from, LocalDate to) {
        if (line != null && !LINES.contains(line)) throw new IllegalArgumentException("Choose a valid type of cover, or leave it blank for all");
        if (ratePct == null || ratePct.signum() < 0 || ratePct.compareTo(new BigDecimal("100")) > 0) {
            throw new IllegalArgumentException("Commission must be between 0 and 100%");
        }
        if (from == null) throw new IllegalArgumentException("Enter the date the agreement starts");
        if (to != null && to.isBefore(from)) throw new IllegalArgumentException("The end date cannot be before the start date");
    }

    /** True when two date ranges share a day. A missing end means open-ended. */
    public static boolean overlaps(LocalDate from1, LocalDate to1, LocalDate from2, LocalDate to2) {
        boolean firstEndsBeforeSecond = to1 != null && to1.isBefore(from2);
        boolean secondEndsBeforeFirst = to2 != null && to2.isBefore(from1);
        return !firstEndsBeforeSecond && !secondEndsBeforeFirst;
    }

    /** The agreement rate in force on a date: a rate for exactly this cover beats an all-covers rate; a later start beats an earlier one. */
    public static BigDecimal agreementRate(List<AgreementRow> rows, String line, LocalDate on) {
        AgreementRow best = null;
        for (AgreementRow r : rows) {
            if (on == null || r.from().isAfter(on) || (r.to() != null && r.to().isBefore(on))) continue;
            if (r.line() != null && !r.line().equals(line)) continue;
            if (best == null || rank(r, line) > rank(best, line)
                    || (rank(r, line) == rank(best, line) && r.from().isAfter(best.from()))) best = r;
        }
        return best == null ? null : best.ratePct();
    }

    private static int rank(AgreementRow r, String line) { return r.line() != null && r.line().equals(line) ? 1 : 0; }

    public static ResolvedRate resolveExpectedRate(BigDecimal policyRate, BigDecimal agreementRate, BigDecimal clientDefault) {
        if (policyRate != null) return new ResolvedRate(policyRate, "POLICY");
        if (agreementRate != null) return new ResolvedRate(agreementRate, "AGREEMENT");
        if (clientDefault != null) return new ResolvedRate(clientDefault, "CLIENT_DEFAULT");
        return null;
    }

    public static BigDecimal expectedAmount(BigDecimal premium, BigDecimal ratePct) {
        if (premium == null || ratePct == null) return BigDecimal.ZERO.setScale(2);
        return premium.multiply(ratePct).divide(new BigDecimal("100"), 2, java.math.RoundingMode.HALF_UP);
    }

    // ---- insurer statements ----

    /** An expected commission a statement line could be matched to; outstanding is what is still unpaid on it. */
    public record MatchCandidate(UUID id, String policyNumber, BigDecimal outstanding) {}

    public static String normalisePolicyNumber(String s) {
        return s == null ? "" : s.trim().replaceAll("\\s+", " ").toUpperCase(java.util.Locale.ROOT);
    }

    /**
     * Suggests one expected commission for a statement line, by policy number. Only a single clear answer is suggested; when
     * several policies share the number, or none does, nothing is suggested and a person chooses. If more than one candidate
     * has the same number, the one whose outstanding amount equals the line is preferred, otherwise nothing is suggested.
     */
    public static UUID suggestMatch(String linePolicyNumber, BigDecimal lineAmount, List<MatchCandidate> candidates) {
        String key = normalisePolicyNumber(linePolicyNumber);
        if (key.isEmpty()) return null;
        List<MatchCandidate> same = candidates.stream().filter(c -> key.equals(normalisePolicyNumber(c.policyNumber()))).toList();
        if (same.size() == 1) return same.get(0).id();
        if (same.size() > 1 && lineAmount != null) {
            List<MatchCandidate> exact = same.stream().filter(c -> c.outstanding() != null && c.outstanding().compareTo(lineAmount) == 0).toList();
            if (exact.size() == 1) return exact.get(0).id();
        }
        return null;
    }

    /** Received minus expected: positive means the insurer paid more than expected, negative means less. */
    public static BigDecimal difference(BigDecimal expected, BigDecimal received) {
        BigDecimal e = expected == null ? BigDecimal.ZERO : expected, r = received == null ? BigDecimal.ZERO : received;
        return r.subtract(e);
    }

    public static void requireStatement(String reference, LocalDate statementDate, LocalDate periodFrom, LocalDate periodTo) {
        if (reference == null || reference.isBlank()) throw new IllegalArgumentException("Enter the statement reference");
        if (reference.trim().length() > 60) throw new IllegalArgumentException("The reference is too long");
        if (statementDate == null) throw new IllegalArgumentException("Enter the statement date");
        if (periodFrom != null && periodTo != null && periodTo.isBefore(periodFrom)) {
            throw new IllegalArgumentException("The period end cannot be before the period start");
        }
    }

    public static void requireStatementLine(String policyNumber, String description, BigDecimal amount) {
        if (amount == null || amount.signum() == 0) throw new IllegalArgumentException("Enter an amount, not zero. A charge back is a negative amount");
        if (policyNumber != null && policyNumber.trim().length() > 60) throw new IllegalArgumentException("The policy number is too long");
        if (description != null && description.trim().length() > 200) throw new IllegalArgumentException("The description is too long");
    }

    public static final int STATEMENT_UPLOAD_MAX = 500;

    /** The lines read from a statement file: some lines, no more than the limit, and each one fine. The message names the line that is wrong. */
    public static void requireStatementUpload(List<BigDecimal> amounts, List<String> policyNumbers, List<String> descriptions) {
        if (amounts == null || amounts.isEmpty()) throw new IllegalArgumentException("The file has no lines to add");
        if (amounts.size() > STATEMENT_UPLOAD_MAX) throw new IllegalArgumentException("A file can add at most " + STATEMENT_UPLOAD_MAX + " lines at a time");
        for (int i = 0; i < amounts.size(); i++) {
            try {
                requireStatementLine(policyNumbers.get(i), descriptions.get(i), amounts.get(i));
            } catch (IllegalArgumentException e) {
                throw new IllegalArgumentException("Line " + (i + 1) + ": " + e.getMessage());
            }
        }
    }

    // ---- clawbacks ----

    /** Amount and reason for a clawback; the total taken back cannot be more than the commission that was expected. */
    public static void requireClawback(BigDecimal amount, String reason, BigDecimal alreadyClawedBack, BigDecimal expected) {
        if (amount == null || amount.signum() <= 0) throw new IllegalArgumentException("Enter the amount taken back, more than zero");
        if (reason == null || reason.isBlank()) throw new IllegalArgumentException("Enter the reason");
        if (reason.trim().length() > 200) throw new IllegalArgumentException("The reason is too long");
        BigDecimal total = (alreadyClawedBack == null ? BigDecimal.ZERO : alreadyClawedBack).add(amount);
        if (expected == null || total.compareTo(expected) > 0) {
            throw new IllegalArgumentException("The total taken back cannot be more than the commission expected");
        }
    }

    /**
     * Whether commission can be taken back on an expected commission. While it is still expected, yes. Once the policy was cancelled the row is void but stays open to
     * clawbacks (owner decision, 2026-12-23), up to what was expected. Void for any other reason, no.
     */
    public static boolean clawbackAllowed(String expectedStatus, String policyStatus) {
        return "EXPECTED".equals(expectedStatus) || ("VOID".equals(expectedStatus) && "CANCELLED".equals(policyStatus));
    }

    /** A suggested clawback and how it was worked out. {@code amount} is null when no suggestion can be made, and {@code note} says why or how. */
    public record ClawbackProposal(BigDecimal amount, long daysLeft, long termDays, String note) {}

    /**
     * Suggests a clawback as the unexpired share of the term, by days: the commission expected times the days left after {@code asOf}, over the days in the term,
     * to the cent, never more than what is still expected after earlier clawbacks. It is a suggestion for staff to accept or change, from a rule the owner chose
     * (not from any insurer's terms): nothing is recorded or posted by it.
     */
    public static ClawbackProposal clawbackProposal(BigDecimal expected, LocalDate termStart, LocalDate termEnd, LocalDate asOf, BigDecimal alreadyClawedBack) {
        if (expected == null || termStart == null || termEnd == null || asOf == null) return new ClawbackProposal(null, 0, 0, "The policy term or the date is not known, so nothing can be suggested. Enter the amount from the insurer's terms.");
        long term = java.time.temporal.ChronoUnit.DAYS.between(termStart, termEnd);
        if (term <= 0) return new ClawbackProposal(null, 0, 0, "The policy term has no length, so nothing can be suggested. Enter the amount from the insurer's terms.");
        long left = Math.max(0, Math.min(term, java.time.temporal.ChronoUnit.DAYS.between(asOf, termEnd)));
        BigDecimal remaining = expected.subtract(alreadyClawedBack == null ? BigDecimal.ZERO : alreadyClawedBack).max(BigDecimal.ZERO);
        BigDecimal share = expected.multiply(BigDecimal.valueOf(left)).divide(BigDecimal.valueOf(term), 2, java.math.RoundingMode.HALF_UP).min(remaining);
        String note = left + " of " + term + " days of the term are left after " + asOf + ", so " + share.toPlainString() + " of " + expected.toPlainString()
                + " expected (less anything already taken back). This is a suggestion only: check it against the insurer's terms.";
        return new ClawbackProposal(share.signum() > 0 ? share : null, left, term, share.signum() > 0 ? note : "Nothing is left to take back on this rule: " + note);
    }

    /** What is still expected after clawbacks. */
    public static BigDecimal netExpected(BigDecimal expected, BigDecimal clawedBack) {
        BigDecimal e = expected == null ? BigDecimal.ZERO : expected, c = clawedBack == null ? BigDecimal.ZERO : clawedBack;
        return e.subtract(c);
    }

    /** The commission invoice number for a company-wide running count: IB-CI-00001, IB-CI-00002, and so on. */
    public static String commissionInvoiceNumber(long n) {
        return "IB-CI-%05d".formatted(n);
    }

    /**
     * Whether a person may see a client's records. With the switch off everyone with a brokerage role sees everything. With it on, an
     * admin sees everything and everyone else sees only the clients where they are the adviser. No signed-in person (a scheduled job)
     * is never limited.
     */
    public static boolean canSeeClient(boolean scopeOn, boolean admin, java.util.UUID userId, java.util.UUID adviserUserId) {
        if (!scopeOn || admin || userId == null) return true;
        return userId.equals(adviserUserId);
    }

    /** Days before the end of a policy at which a reminder goes out, tightest last. */
    public static final int[] REMINDER_STAGES = {30, 14, 7};

    /**
     * The reminder that is due now, or null when none is. A policy gets a reminder when it first comes within 30, then 14, then 7 days of
     * its end; one already sent at that stage or a tighter one is not sent again. A policy first seen late gets one reminder for the
     * stage it is in, not all of them. {@code lastStage} is the tightest stage already sent, or null.
     */
    public static Integer dueReminderStage(long daysLeft, Integer lastStage) {
        if (daysLeft < 0 || daysLeft > REMINDER_STAGES[0]) return null;
        int stage = daysLeft <= 7 ? 7 : daysLeft <= 14 ? 14 : 30;
        return lastStage == null || stage < lastStage ? stage : null;
    }

    /** True when a premium is entered and above zero. Without one there is nothing to take commission on. */
    public static boolean hasPremium(BigDecimal premium) {
        return premium != null && premium.signum() > 0;
    }

    /** The message when a payment looks like the same one entered twice within a couple of minutes. */
    public static final String DUPLICATE_PAYMENT = "The same amount was recorded on this invoice a moment ago. If this really is a second payment, wait two minutes or change the amount.";

    /** Minutes within which the same amount on the same invoice is treated as a repeat click. */
    public static final int DUPLICATE_WINDOW_MINUTES = 2;

    // ---- people around a client, and client groups ----

    public static final java.util.Set<String> CONTACT_ROLES = java.util.Set.of("CONTACT", "DIRECTOR", "SHAREHOLDER", "BENEFICIAL_OWNER",
            "TRUSTEE", "PARTNER", "AUTHORISED_REPRESENTATIVE", "SPOUSE", "DEPENDANT", "OTHER");
    public static final java.util.Set<String> CONTACT_CHANNELS = java.util.Set.of("EMAIL", "PHONE", "WHATSAPP", "SMS");
    public static final java.util.Set<String> GROUP_TYPES = java.util.Set.of("FAMILY", "COMPANY_GROUP", "OTHER");
    public static final java.util.Set<String> GROUP_ROLES = java.util.Set.of("PRINCIPAL", "MEMBER", "HOLDING_COMPANY", "SUBSIDIARY");

    /** The problem with a person's details, or null. No identity number is accepted or kept. */
    public static String contactProblem(String fullName, String role, String email, String phone, String channel, String notes) {
        if (fullName == null || fullName.isBlank()) return "Enter the person's name";
        if (fullName.trim().length() > 200) return "The name is too long";
        if (role == null || !CONTACT_ROLES.contains(role)) return "Choose how this person relates to the client";
        if (email != null && !email.isBlank()) {
            String e = email.trim();
            if (e.length() > 200 || e.contains(" ") || e.indexOf('@') < 1 || e.indexOf('@') != e.lastIndexOf('@') || e.indexOf('.', e.indexOf('@')) < 0) {
                return "Enter a valid email address";
            }
        }
        if (phone != null && !phone.isBlank() && (phone.trim().length() > 30 || !phone.trim().matches("[0-9+()\\- ]+"))) return "Enter a valid phone number";
        if (channel != null && !channel.isBlank() && !CONTACT_CHANNELS.contains(channel)) return "Choose a valid way to contact them";
        if (notes != null && notes.length() > 1000) return "The notes are too long";
        return null;
    }

    public static void requireContact(String fullName, String role, String email, String phone, String channel, String notes) {
        String problem = contactProblem(fullName, role, email, phone, channel, notes);
        if (problem != null) throw new IllegalArgumentException(problem);
    }

    public static void requireGroup(String name, String type, String memberRole) {
        if (name == null || name.isBlank()) throw new IllegalArgumentException("Enter a name for the group");
        if (name.trim().length() > 120) throw new IllegalArgumentException("The group name is too long");
        if (type == null || !GROUP_TYPES.contains(type)) throw new IllegalArgumentException("Choose a type of group");
        requireGroupRole(memberRole);
    }

    public static void requireGroupRole(String memberRole) {
        if (memberRole == null || !GROUP_ROLES.contains(memberRole)) throw new IllegalArgumentException("Choose the client's role in the group");
    }

    // ---- client onboarding checklist ----

    public static final List<String> ITEM_STATUSES = List.of("REQUESTED", "RECEIVED", "VERIFIED", "WAIVED");
    public static final List<String> ONBOARDING_DECISIONS = List.of("APPROVED", "REJECTED", "ON_HOLD", "REOPENED");

    /** One checklist item as far as the sign-off rules care. */
    public record ItemRow(boolean required, String status) {}

    public static void requireTemplate(String clientType, String name) {
        if (clientType == null || !CLIENT_TYPES.contains(clientType)) throw new IllegalArgumentException("Choose the type of client this item is for");
        if (name == null || name.isBlank()) throw new IllegalArgumentException("Enter the name of the item");
        if (name.trim().length() > 120) throw new IllegalArgumentException("The item name is too long");
    }

    /** The problem with moving an item from one status to another, or null. A received item needs a note of where its evidence is kept. */
    public static String itemChangeProblem(String from, String to, String evidenceReference, String waiveReason) {
        if (to == null || !ITEM_STATUSES.contains(to)) return "Choose a valid status";
        if (to.equals(from)) return "The item is already " + to.toLowerCase();
        if ("RECEIVED".equals(to) && (evidenceReference == null || evidenceReference.isBlank())) return "Say where the evidence is kept";
        if (evidenceReference != null && evidenceReference.trim().length() > 200) return "The evidence reference is too long";
        if ("VERIFIED".equals(to) && !"RECEIVED".equals(from)) return "An item must be received before it can be verified";
        if ("WAIVED".equals(to) && (waiveReason == null || waiveReason.trim().length() < 3)) return "Give the reason for waiving this item";
        if (waiveReason != null && waiveReason.trim().length() > 500) return "The reason is too long";
        return null;
    }

    public static void requireItemChange(String from, String to, String evidenceReference, String waiveReason) {
        String problem = itemChangeProblem(from, to, evidenceReference, waiveReason);
        if (problem != null) throw new IllegalArgumentException(problem);
    }

    /** Verifying an item, or taking a verification back, is for admins. */
    public static boolean itemChangeNeedsAdmin(String from, String to) {
        return "VERIFIED".equals(to) || "VERIFIED".equals(from);
    }

    /** How many required items are neither verified nor waived. */
    public static int missingRequired(List<ItemRow> items) {
        int n = 0;
        for (ItemRow i : items) if (i.required() && !"VERIFIED".equals(i.status()) && !"WAIVED".equals(i.status())) n++;
        return n;
    }

    /** The problem with an onboarding decision, or null. Approving needs every required item verified or waived; the others need a note. */
    public static String decisionProblem(String decision, String note, int missingRequired) {
        if (decision == null || !ONBOARDING_DECISIONS.contains(decision)) return "Choose a decision";
        if (note != null && note.length() > 1000) return "The note is too long";
        if ("APPROVED".equals(decision)) return missingRequired > 0 ? missingRequired + " required item" + (missingRequired == 1 ? " is" : "s are") + " not yet verified or waived" : null;
        return note == null || note.trim().length() < 3 ? "Give the reason for this decision" : null;
    }

    public static void requireDecision(String decision, String note, int missingRequired) {
        String problem = decisionProblem(decision, note, missingRequired);
        if (problem != null) throw new IllegalArgumentException(problem);
    }

    /** Where a client's onboarding stands: not started, in progress, or the latest decision. A reopened one is in progress again. */
    public static String onboardingStatus(boolean started, String latestDecision) {
        if (!started) return "NOT_STARTED";
        if (latestDecision == null || "REOPENED".equals(latestDecision)) return "IN_PROGRESS";
        return latestDecision;
    }

    // ---- change history ----

    /**
     * What changed between two snapshots (label to value, in a fixed order). With showValues the old and new values are given
     * ("premium 1000 → 1200"); without, only the field names ("Changed: email, address"), for details that are personal.
     * Returns null when nothing changed.
     */
    public static String changeSummary(java.util.Map<String, Object> before, java.util.Map<String, Object> after, boolean showValues) {
        List<String> parts = new java.util.ArrayList<>();
        for (java.util.Map.Entry<String, Object> e : after.entrySet()) {
            Object b = before.get(e.getKey()), a = e.getValue();
            boolean same = b instanceof BigDecimal bb && a instanceof BigDecimal aa ? bb.compareTo(aa) == 0 : java.util.Objects.equals(b, a);
            if (same) continue;
            parts.add(showValues ? e.getKey() + " " + show(b) + " → " + show(a) : e.getKey());
        }
        if (parts.isEmpty()) return null;
        String out = showValues ? String.join("; ", parts) : "Changed: " + String.join(", ", parts);
        return out.length() > 480 ? out.substring(0, 477) + "..." : out;
    }

    private static String show(Object v) {
        if (v == null) return "none";
        return v instanceof BigDecimal b ? b.stripTrailingZeros().toPlainString() : v.toString();
    }

    private static boolean negative(BigDecimal v) {
        return v != null && v.signum() < 0;
    }

    // ---- client stages, segments and the contact log ----

    public static final java.util.Set<String> LABEL_KINDS = java.util.Set.of("STAGE", "SEGMENT", "LEAD_STAGE", "FEE_TYPE", "BRANCH");
    public static final java.util.Set<String> COMM_CHANNELS = java.util.Set.of("CALL", "EMAIL", "WHATSAPP", "SMS", "MEETING", "OTHER");

    public static void requireLabel(String kind, String name) {
        if (kind == null || !LABEL_KINDS.contains(kind)) throw new IllegalArgumentException("Choose whether this is a client stage, a segment, a lead stage, a fee type or a branch");
        if (name == null || name.isBlank()) throw new IllegalArgumentException("Enter a name");
        if (name.trim().length() > 60) throw new IllegalArgumentException("The name is too long");
    }

    /** True when the text holds a run of 13 digits (spaces and dashes ignored), which is how a South African identity number looks. */
    public static boolean looksLikeIdNumber(String text) {
        if (text == null) return false;
        int run = 0;
        for (char c : text.toCharArray()) {
            if (c >= '0' && c <= '9') { run++; if (run >= 13) return true; }
            else if (c != ' ' && c != '-') run = 0;
        }
        return false;
    }

    /** The problem with a contact note, or null. The note must say something, must not be dated in the future and must not hold an identity number. */
    public static String commProblem(java.time.LocalDate occurredOn, String channel, String summary, java.time.LocalDate followUpOn, java.time.LocalDate today) {
        if (occurredOn == null) return "Enter the date of the contact";
        if (occurredOn.isAfter(today)) return "The date of the contact cannot be in the future";
        if (channel == null || !COMM_CHANNELS.contains(channel)) return "Choose how you were in touch";
        if (summary == null || summary.trim().length() < 3) return "Write a short note about what was discussed";
        if (summary.trim().length() > 1000) return "The note is too long";
        if (looksLikeIdNumber(summary)) return "Do not put identity numbers in a note";
        if (followUpOn != null && followUpOn.isBefore(occurredOn)) return "The follow-up date cannot be before the contact";
        return null;
    }

    public static void requireComm(java.time.LocalDate occurredOn, String channel, String summary, java.time.LocalDate followUpOn, java.time.LocalDate today) {
        String problem = commProblem(occurredOn, channel, summary, followUpOn, today);
        if (problem != null) throw new IllegalArgumentException(problem);
    }

    // ---- the renewals work list ----

    public static final java.util.Set<String> RENEWAL_OUTCOMES = java.util.Set.of("RENEWED", "MOVED", "DECLINED", "LAPSED");
    public static final int RENEWAL_LOOKAHEAD_MIN = 14, RENEWAL_LOOKAHEAD_MAX = 365, RENEWAL_LOOKAHEAD_DEFAULT = 90;
    /** How long after expiry a policy that was never dealt with stays on the list. */
    public static final int RENEWAL_GRACE_DAYS = 60;

    public static void requireLookahead(Integer days) {
        if (days == null || days < RENEWAL_LOOKAHEAD_MIN || days > RENEWAL_LOOKAHEAD_MAX) {
            throw new IllegalArgumentException("Choose between " + RENEWAL_LOOKAHEAD_MIN + " and " + RENEWAL_LOOKAHEAD_MAX + " days");
        }
    }

    /** The problem with a renewal outcome, or null. Anything other than renewed needs a reason. */
    public static String renewalOutcomeProblem(String outcome, String note) {
        if (outcome == null || !RENEWAL_OUTCOMES.contains(outcome)) return "Choose what happened at renewal";
        String n = note == null ? "" : note.trim();
        if (n.length() > 500) return "The note is too long";
        if (!"RENEWED".equals(outcome) && n.length() < 3) return "Say why in a few words";
        if (looksLikeIdNumber(n)) return "Do not put identity numbers in a note";
        return null;
    }

    public static void requireRenewalOutcome(String outcome, String note) {
        String problem = renewalOutcomeProblem(outcome, note);
        if (problem != null) throw new IllegalArgumentException(problem);
    }

    /** Where a policy stands on the list: DONE once an outcome is recorded, else by days left to expiry. */
    public static String renewalState(long daysLeft, boolean outcomeRecorded) {
        if (outcomeRecorded) return "DONE";
        if (daysLeft < 0) return "OVERDUE";
        if (daysLeft <= 7) return "URGENT";
        if (daysLeft <= 30) return "DUE_SOON";
        return "UPCOMING";
    }

    // ---- leads ----

    /** The problem with a lead's details, or null. Contact details and a short note only: no identity number is accepted. */
    public static String leadProblem(String name, String leadType, String email, String phone, String source, String interest, String notes, java.math.BigDecimal expectedPremium) {
        if (name == null || name.isBlank()) return "Enter the name of the person or business";
        if (name.trim().length() > 200) return "The name is too long";
        if (leadType == null || !CLIENT_TYPES.contains(leadType)) return "Choose whether this is an individual or a business";
        if (email != null && !email.isBlank()) {
            String e = email.trim();
            if (e.length() > 200 || e.contains(" ") || e.indexOf('@') < 1 || e.indexOf('@') != e.lastIndexOf('@') || e.indexOf('.', e.indexOf('@')) < 0) return "Enter a valid email address";
        }
        if (phone != null && !phone.isBlank() && (phone.trim().length() > 30 || !phone.trim().matches("[0-9+()\\- ]+"))) return "Enter a valid phone number";
        if (source != null && source.trim().length() > 40) return "The source is too long";
        if (interest != null && interest.trim().length() > 200) return "What they are interested in is too long";
        if (notes != null && notes.length() > 1000) return "The notes are too long";
        if (looksLikeIdNumber(name) || looksLikeIdNumber(interest) || looksLikeIdNumber(notes)) return "Do not put identity numbers on a lead";
        if (expectedPremium != null && (expectedPremium.signum() < 0 || expectedPremium.compareTo(new java.math.BigDecimal("1000000000")) > 0)) return "Enter a premium of zero or more";
        return null;
    }

    public static void requireLead(String name, String leadType, String email, String phone, String source, String interest, String notes, java.math.BigDecimal expectedPremium) {
        String problem = leadProblem(name, leadType, email, phone, source, interest, notes, expectedPremium);
        if (problem != null) throw new IllegalArgumentException(problem);
    }

    /** A lost lead needs a reason. */
    public static void requireLostReason(String reason) {
        if (reason == null || reason.trim().length() < 3) throw new IllegalArgumentException("Say why in a few words");
        if (reason.trim().length() > 500) throw new IllegalArgumentException("The reason is too long");
        if (looksLikeIdNumber(reason)) throw new IllegalArgumentException("Do not put identity numbers in a reason");
    }

    /** Only an open lead can be changed, staged, won or lost. */
    public static void requireOpenLead(String status) {
        if (!"OPEN".equals(status)) throw new IllegalStateException("This lead is already closed");
    }

    // ---- endorsements ----

    public static final java.util.Set<String> ENDORSEMENT_TYPES = java.util.Set.of("ADD_ASSET", "REMOVE_ASSET", "CHANGE_COVER", "CHANGE_DETAILS", "OTHER");

    /** The problem with an endorsement's details, or null. */
    public static String endorsementProblem(String type, java.time.LocalDate effectiveDate, String description, java.math.BigDecimal premiumChange) {
        if (type == null || !ENDORSEMENT_TYPES.contains(type)) return "Choose what kind of change this is";
        if (effectiveDate == null) return "Enter the date the change takes effect";
        String d = description == null ? "" : description.trim();
        if (d.length() < 3) return "Describe the change in a few words";
        if (d.length() > 1000) return "The description is too long";
        if (looksLikeIdNumber(d)) return "Do not put identity numbers in a description";
        if (premiumChange != null && premiumChange.abs().compareTo(new java.math.BigDecimal("1000000000")) > 0) return "The premium change is too large";
        return null;
    }

    public static void requireEndorsement(String type, java.time.LocalDate effectiveDate, String description, java.math.BigDecimal premiumChange) {
        String problem = endorsementProblem(type, effectiveDate, description, premiumChange);
        if (problem != null) throw new IllegalArgumentException(problem);
    }

    /** Requested, then submitted to the insurer, then confirmed or declined. A request can also be declined before it is submitted. */
    public static boolean endorsementMoveAllowed(String from, String to) {
        if ("REQUESTED".equals(from)) return "SUBMITTED".equals(to) || "DECLINED".equals(to);
        if ("SUBMITTED".equals(from)) return "CONFIRMED".equals(to) || "DECLINED".equals(to);
        return false;
    }

    /** Checks a move: the order, the insurer's reference when confirming and a reason when declining. */
    public static void requireEndorsementMove(String from, String to, String insurerReference, String reason) {
        if (!endorsementMoveAllowed(from, to)) throw new IllegalStateException("An endorsement cannot go from " + from.toLowerCase() + " to " + String.valueOf(to).toLowerCase());
        if ("CONFIRMED".equals(to)) {
            String r = insurerReference == null ? "" : insurerReference.trim();
            if (r.length() < 3 || r.length() > 60) throw new IllegalArgumentException("Enter the insurer's reference for this change");
        }
        if ("DECLINED".equals(to)) {
            String r = reason == null ? "" : reason.trim();
            if (r.length() < 3) throw new IllegalArgumentException("Say why in a few words");
            if (r.length() > 500) throw new IllegalArgumentException("The reason is too long");
            if (looksLikeIdNumber(r)) throw new IllegalArgumentException("Do not put identity numbers in a reason");
        }
    }

    // ---- claims assistance ----

    public static final java.math.BigDecimal CLAIM_AMOUNT_MAX = new java.math.BigDecimal("10000000000");

    /** The problem with a claim's details, or null. */
    public static String claimProblem(java.time.LocalDate incidentDate, String description, java.math.BigDecimal amountClaimed, java.time.LocalDate today) {
        if (incidentDate == null) return "Enter the date it happened";
        if (incidentDate.isAfter(today)) return "The date it happened cannot be in the future";
        String d = description == null ? "" : description.trim();
        if (d.length() < 3) return "Describe what happened in a few words";
        if (d.length() > 1000) return "The description is too long";
        if (looksLikeIdNumber(d)) return "Do not put identity numbers in a description";
        if (amountClaimed != null && (amountClaimed.signum() < 0 || amountClaimed.compareTo(CLAIM_AMOUNT_MAX) > 0)) return "Enter an amount of zero or more";
        return null;
    }

    public static void requireClaim(java.time.LocalDate incidentDate, String description, java.math.BigDecimal amountClaimed, java.time.LocalDate today) {
        String problem = claimProblem(incidentDate, description, amountClaimed, today);
        if (problem != null) throw new IllegalArgumentException(problem);
    }

    /** Reported, sent to the insurer, in assessment, then settled or rejected, then closed. It can be closed early (withdrawn); steps never go back. */
    public static boolean claimMoveAllowed(String from, String to) {
        if (from == null || to == null) return false;
        switch (from) {
            case "REPORTED": return "SENT".equals(to) || "CLOSED".equals(to);
            case "SENT": return "ASSESSMENT".equals(to) || "SETTLED".equals(to) || "REJECTED".equals(to) || "CLOSED".equals(to);
            case "ASSESSMENT": return "SETTLED".equals(to) || "REJECTED".equals(to) || "CLOSED".equals(to);
            case "SETTLED": case "REJECTED": return "CLOSED".equals(to);
            default: return false;
        }
    }

    /** Checks a move: the order, the amount when settling, and a note when rejecting or closing a claim that was not settled or rejected. */
    public static void requireClaimMove(String from, String to, String insurerReference, java.math.BigDecimal amountSettled, String note) {
        if (!claimMoveAllowed(from, to)) throw new IllegalStateException("A claim cannot go from " + from.toLowerCase() + " to " + String.valueOf(to).toLowerCase());
        if (insurerReference != null && insurerReference.trim().length() > 60) throw new IllegalArgumentException("The insurer's reference is too long");
        String n = note == null ? "" : note.trim();
        if (n.length() > 500) throw new IllegalArgumentException("The note is too long");
        if (looksLikeIdNumber(n)) throw new IllegalArgumentException("Do not put identity numbers in a note");
        if ("SETTLED".equals(to) && (amountSettled == null || amountSettled.signum() < 0 || amountSettled.compareTo(CLAIM_AMOUNT_MAX) > 0)) {
            throw new IllegalArgumentException("Enter the amount settled");
        }
        boolean needsNote = "REJECTED".equals(to) || ("CLOSED".equals(to) && !"SETTLED".equals(from) && !"REJECTED".equals(from));
        if (needsNote && n.length() < 3) throw new IllegalArgumentException("Say why in a few words");
    }

    // ---- complaints register ----

    /** The problem with a complaint's details, or null. */
    public static String complaintProblem(java.time.LocalDate receivedOn, String subject, String details, java.time.LocalDate today) {
        if (receivedOn == null) return "Enter the date the complaint was received";
        if (receivedOn.isAfter(today)) return "The date received cannot be in the future";
        String s = subject == null ? "" : subject.trim();
        if (s.length() < 3) return "Say what the complaint is about in a few words";
        if (s.length() > 200) return "The subject is too long";
        if (details != null && details.length() > 1000) return "The details are too long";
        if (looksLikeIdNumber(s) || looksLikeIdNumber(details)) return "Do not put identity numbers in a complaint";
        return null;
    }

    public static void requireComplaint(java.time.LocalDate receivedOn, String subject, String details, java.time.LocalDate today) {
        String problem = complaintProblem(receivedOn, subject, details, today);
        if (problem != null) throw new IllegalArgumentException(problem);
    }

    /** Received, then investigating, then resolved, then closed. Steps never go back. */
    public static boolean complaintMoveAllowed(String from, String to) {
        if (from == null || to == null) return false;
        switch (from) {
            case "RECEIVED": return "INVESTIGATING".equals(to);
            case "INVESTIGATING": return "RESOLVED".equals(to);
            case "RESOLVED": return "CLOSED".equals(to);
            default: return false;
        }
    }

    /** Checks a move: the order, and an outcome note when resolving. */
    public static void requireComplaintMove(String from, String to, String note) {
        if (!complaintMoveAllowed(from, to)) throw new IllegalStateException("A complaint cannot go from " + from.toLowerCase() + " to " + String.valueOf(to).toLowerCase());
        String n = note == null ? "" : note.trim();
        if (n.length() > 500) throw new IllegalArgumentException("The note is too long");
        if (looksLikeIdNumber(n)) throw new IllegalArgumentException("Do not put identity numbers in a note");
        if ("RESOLVED".equals(to) && n.length() < 3) throw new IllegalArgumentException("Say how it was resolved in a few words");
    }

    /** Whole days a complaint has been open: to the day it was closed, or to today while it is still open. Never negative. */
    public static long complaintDaysOpen(java.time.LocalDate receivedOn, java.time.LocalDate closedOn, java.time.LocalDate today) {
        java.time.LocalDate end = closedOn != null ? closedOn : today;
        return Math.max(0, java.time.temporal.ChronoUnit.DAYS.between(receivedOn, end));
    }

    // ---- client fees ----

    public static final java.math.BigDecimal FEE_AMOUNT_MAX = new java.math.BigDecimal("1000000000");

    /** The problem with a fee's details, or null. The system supplies no price: the amount is whatever staff enter. */
    public static String feeProblem(java.math.BigDecimal amount, java.time.LocalDate chargedOn, String reference, String note, java.time.LocalDate today) {
        if (amount == null || amount.signum() <= 0) return "Enter the fee amount";
        if (amount.compareTo(FEE_AMOUNT_MAX) > 0) return "The fee amount is too large";
        if (chargedOn == null) return "Enter the date the fee was charged";
        if (chargedOn.isAfter(today)) return "The date charged cannot be in the future";
        if (reference != null && reference.trim().length() > 60) return "The reference is too long";
        if (note != null && note.trim().length() > 500) return "The note is too long";
        if (looksLikeIdNumber(note) || looksLikeIdNumber(reference)) return "Do not put identity numbers on a fee";
        return null;
    }

    public static void requireFee(java.math.BigDecimal amount, java.time.LocalDate chargedOn, String reference, String note, java.time.LocalDate today) {
        String problem = feeProblem(amount, chargedOn, reference, note, today);
        if (problem != null) throw new IllegalArgumentException(problem);
    }

    /** A charged fee is paid or waived, once. Paid and waived are final. */
    public static boolean feeMoveAllowed(String from, String to) {
        return "CHARGED".equals(from) && ("PAID".equals(to) || "WAIVED".equals(to));
    }

    /** Checks a move: paying needs a date between the charge date and today; waiving needs a reason. */
    public static void requireFeeMove(String from, String to, java.time.LocalDate chargedOn, java.time.LocalDate paidOn, String reason, java.time.LocalDate today) {
        if (!feeMoveAllowed(from, to)) throw new IllegalStateException("A fee cannot go from " + String.valueOf(from).toLowerCase() + " to " + String.valueOf(to).toLowerCase());
        if ("PAID".equals(to)) {
            if (paidOn == null) throw new IllegalArgumentException("Enter the date it was paid");
            if (paidOn.isAfter(today)) throw new IllegalArgumentException("The date paid cannot be in the future");
            if (paidOn.isBefore(chargedOn)) throw new IllegalArgumentException("The date paid cannot be before the date charged");
        }
        if ("WAIVED".equals(to)) {
            String r = reason == null ? "" : reason.trim();
            if (r.length() < 3) throw new IllegalArgumentException("Say why in a few words");
            if (r.length() > 500) throw new IllegalArgumentException("The reason is too long");
            if (looksLikeIdNumber(r)) throw new IllegalArgumentException("Do not put identity numbers in a reason");
        }
    }

    // ---- branches and see-all ----

    /** The branch id used for a person who has no branch: it matches no client, so they see none. */
    public static final java.util.UUID NO_BRANCH = new java.util.UUID(0L, 0L);

    /**
     * Whether a client is inside a person's scope. A null adviser or branch means that kind of limit is not applied. Both limits apply together,
     * so with adviser access and branch access both on, a person sees only their own clients within their branch.
     */
    public static boolean withinScope(java.util.UUID adviserLimit, java.util.UUID branchLimit, java.util.UUID clientAdviser, java.util.UUID clientBranch) {
        if (adviserLimit != null && !adviserLimit.equals(clientAdviser)) return false;
        return branchLimit == null || branchLimit.equals(clientBranch);
    }

    // ---- representatives and training ----

    public static final java.math.BigDecimal TRAINING_HOURS_MAX = new java.math.BigDecimal("1000");
    public static final int EXPIRY_WINDOW_DEFAULT = 60, EXPIRY_WINDOW_MIN = 14, EXPIRY_WINDOW_MAX = 365;

    /** The problem with a representative's details, or null. Nothing is checked against any regulator; the reference is whatever staff type. */
    public static String representativeProblem(String name, String roleTitle, String reference, java.time.LocalDate start, java.time.LocalDate end) {
        String n = name == null ? "" : name.trim();
        if (n.length() < 2) return "Enter the person's name";
        if (n.length() > 120) return "The name is too long";
        String r = roleTitle == null ? "" : roleTitle.trim();
        if (r.length() < 2) return "Enter the role";
        if (r.length() > 80) return "The role is too long";
        if (reference != null && reference.trim().length() > 60) return "The reference is too long";
        if (start == null) return "Enter the start date";
        if (end != null && end.isBefore(start)) return "The end date cannot be before the start date";
        if (looksLikeIdNumber(n) || looksLikeIdNumber(r) || looksLikeIdNumber(reference)) return "Do not put identity numbers on a representative";
        return null;
    }

    public static void requireRepresentative(String name, String roleTitle, String reference, java.time.LocalDate start, java.time.LocalDate end) {
        String problem = representativeProblem(name, roleTitle, reference, start, end);
        if (problem != null) throw new IllegalArgumentException(problem);
    }

    /** Active and suspended can swap; either can end. Ended is final. */
    public static boolean repMoveAllowed(String from, String to) {
        if ("ACTIVE".equals(from)) return "SUSPENDED".equals(to) || "ENDED".equals(to);
        if ("SUSPENDED".equals(from)) return "ACTIVE".equals(to) || "ENDED".equals(to);
        return false;
    }

    /** Checks a move; ending needs an end date that is not before the start and not in the future. */
    public static void requireRepMove(String from, String to, java.time.LocalDate start, java.time.LocalDate endDate, java.time.LocalDate today) {
        if (!repMoveAllowed(from, to)) throw new IllegalStateException("A representative cannot go from " + String.valueOf(from).toLowerCase() + " to " + String.valueOf(to).toLowerCase());
        if ("ENDED".equals(to)) {
            if (endDate == null) throw new IllegalArgumentException("Enter the end date");
            if (endDate.isBefore(start)) throw new IllegalArgumentException("The end date cannot be before the start date");
            if (endDate.isAfter(today)) throw new IllegalArgumentException("The end date cannot be in the future");
        }
    }

    /** The problem with a training entry, or null. Hours are whatever staff enter; no target or pass mark exists. */
    public static String trainingProblem(String activity, String provider, java.time.LocalDate completedOn, java.math.BigDecimal hours, java.time.LocalDate today) {
        String a = activity == null ? "" : activity.trim();
        if (a.length() < 3) return "Say what the training was in a few words";
        if (a.length() > 200) return "The activity is too long";
        if (provider != null && provider.trim().length() > 120) return "The provider is too long";
        if (completedOn == null) return "Enter the date it was completed";
        if (completedOn.isAfter(today)) return "The date completed cannot be in the future";
        if (hours == null || hours.signum() <= 0) return "Enter the hours";
        if (hours.compareTo(TRAINING_HOURS_MAX) > 0) return "The hours are too many";
        if (looksLikeIdNumber(a) || looksLikeIdNumber(provider)) return "Do not put identity numbers in a training entry";
        return null;
    }

    public static void requireTraining(String activity, String provider, java.time.LocalDate completedOn, java.math.BigDecimal hours, java.time.LocalDate today) {
        String problem = trainingProblem(activity, provider, completedOn, hours, today);
        if (problem != null) throw new IllegalArgumentException(problem);
    }

    public static void requireVoidReason(String reason) {
        String r = reason == null ? "" : reason.trim();
        if (r.length() < 3) throw new IllegalArgumentException("Say why in a few words");
        if (r.length() > 500) throw new IllegalArgumentException("The reason is too long");
        if (looksLikeIdNumber(r)) throw new IllegalArgumentException("Do not put identity numbers in a reason");
    }

    public static void requireExpiryWindow(int days) {
        if (days < EXPIRY_WINDOW_MIN || days > EXPIRY_WINDOW_MAX) throw new IllegalArgumentException("Choose between " + EXPIRY_WINDOW_MIN + " and " + EXPIRY_WINDOW_MAX + " days");
    }

    public static void requireYearlyHoursNote(java.math.BigDecimal hours) {
        if (hours != null && (hours.signum() <= 0 || hours.compareTo(TRAINING_HOURS_MAX) > 0)) throw new IllegalArgumentException("Enter hours above zero, or leave it empty");
    }

    /** "ENDED" once an active or suspended representative's end date has passed, "SOON" within the window, otherwise empty. Ended ones are not flagged. */
    public static String repExpiryState(String status, java.time.LocalDate end, java.time.LocalDate today, int windowDays) {
        if (end == null || "ENDED".equals(status)) return "";
        if (end.isBefore(today)) return "PASSED";
        return java.time.temporal.ChronoUnit.DAYS.between(today, end) <= windowDays ? "SOON" : "";
    }

    // ---- products and quotes ----

    public static final List<String> QUOTE_STEPS = List.of("REQUESTED", "SUBMITTED", "RECEIVED", "PRESENTED", "ACCEPTED", "DECLINED", "EXPIRED");
    public static final BigDecimal QUOTE_AMOUNT_MAX = new BigDecimal("1000000000");

    public static String productProblem(String name, String line, String notes) {
        String n = name == null ? "" : name.trim();
        if (n.length() < 2) return "Enter the product name";
        if (n.length() > 100) return "The product name is too long";
        if (line == null || !LINES.contains(line)) return "Choose a valid type of cover";
        if (notes != null && notes.trim().length() > 500) return "The note is too long";
        if (looksLikeIdNumber(n) || looksLikeIdNumber(notes)) return "Do not put identity numbers on a product";
        return null;
    }

    public static void requireProduct(String name, String line, String notes) {
        String p = productProblem(name, line, notes);
        if (p != null) throw new IllegalArgumentException(p);
    }

    public static String quoteRequestProblem(String line, String description) {
        if (line == null || !LINES.contains(line)) return "Choose a valid type of cover";
        String d = description == null ? "" : description.trim();
        if (d.length() < 3) return "Say what is to be insured in a few words";
        if (d.length() > 300) return "The description is too long";
        if (looksLikeIdNumber(d)) return "Do not put identity numbers in a quote request";
        return null;
    }

    public static void requireQuoteRequest(String line, String description) {
        String p = quoteRequestProblem(line, description);
        if (p != null) throw new IllegalArgumentException(p);
    }

    /** The problem with a quote's figures and notes, or null. The system supplies no price: every figure is what staff typed. */
    public static String quoteProblem(BigDecimal premium, String frequency, BigDecimal excess, BigDecimal sumInsured, LocalDate receivedOn, LocalDate validUntil,
                                      String limits, String exclusions, String conditions, String benefits, String note, LocalDate today) {
        if (premium == null || premium.signum() <= 0) return "Enter the premium";
        if (premium.compareTo(QUOTE_AMOUNT_MAX) > 0) return "The premium is too large";
        if (frequency == null || !FREQUENCIES.contains(frequency)) return "Choose a valid premium frequency";
        if (excess != null && (excess.signum() < 0 || excess.compareTo(QUOTE_AMOUNT_MAX) > 0)) return "The excess must be 0 or more";
        if (sumInsured != null && (sumInsured.signum() <= 0 || sumInsured.compareTo(QUOTE_AMOUNT_MAX) > 0)) return "The sum insured must be above 0";
        if (receivedOn == null) return "Enter the date the quote was received";
        if (receivedOn.isAfter(today)) return "The date received cannot be in the future";
        if (validUntil != null && validUntil.isBefore(receivedOn)) return "The quote cannot be valid until before it was received";
        if (tooLong(limits, 500) || tooLong(note, 500)) return "A note is too long";
        if (tooLong(exclusions, 1000) || tooLong(conditions, 1000) || tooLong(benefits, 1000)) return "A note is too long";
        for (String t : new String[]{limits, exclusions, conditions, benefits, note}) {
            if (looksLikeIdNumber(t)) return "Do not put identity numbers in a quote";
        }
        return null;
    }

    private static boolean tooLong(String t, int max) {
        return t != null && t.trim().length() > max;
    }

    public static void requireQuote(BigDecimal premium, String frequency, BigDecimal excess, BigDecimal sumInsured, LocalDate receivedOn, LocalDate validUntil,
                                    String limits, String exclusions, String conditions, String benefits, String note, LocalDate today) {
        String p = quoteProblem(premium, frequency, excess, sumInsured, receivedOn, validUntil, limits, exclusions, conditions, benefits, note, today);
        if (p != null) throw new IllegalArgumentException(p);
    }

    /** Requested, submitted, received, presented, one step at a time; accepted only from presented; declined or expired from any step that is not yet final. */
    public static boolean quoteMoveAllowed(String from, String to) {
        if (from == null || to == null) return false;
        switch (from) {
            case "REQUESTED": return "SUBMITTED".equals(to) || "DECLINED".equals(to) || "EXPIRED".equals(to);
            case "SUBMITTED": return "RECEIVED".equals(to) || "DECLINED".equals(to) || "EXPIRED".equals(to);
            case "RECEIVED": return "PRESENTED".equals(to) || "DECLINED".equals(to) || "EXPIRED".equals(to);
            case "PRESENTED": return "ACCEPTED".equals(to) || "DECLINED".equals(to) || "EXPIRED".equals(to);
            default: return false;
        }
    }

    /** Checks a move: received and presented need at least one quote, declining needs a note. Which quote is accepted is checked by the service. */
    public static void requireQuoteMove(String from, String to, int quoteCount, String note) {
        if (!quoteMoveAllowed(from, to)) throw new IllegalStateException("A quote request cannot go from " + String.valueOf(from).toLowerCase() + " to " + String.valueOf(to).toLowerCase());
        if (("RECEIVED".equals(to) || "PRESENTED".equals(to)) && quoteCount < 1) throw new IllegalArgumentException("Add at least one quote first");
        if ("DECLINED".equals(to)) {
            String n = note == null ? "" : note.trim();
            if (n.length() < 3) throw new IllegalArgumentException("Say why in a few words");
            if (n.length() > 500) throw new IllegalArgumentException("The note is too long");
            if (looksLikeIdNumber(n)) throw new IllegalArgumentException("Do not put identity numbers in a note");
        }
    }

    /** Quotes can be added or edited only while the request is submitted or received. Once presented, what the client saw is fixed. */
    public static boolean quotesEditable(String status) {
        return "SUBMITTED".equals(status) || "RECEIVED".equals(status);
    }

    /** A quote can be accepted only if it has no validity date or the date has not passed. */
    public static boolean quoteStillValid(LocalDate validUntil, LocalDate today) {
        return validUntil == null || !validUntil.isBefore(today);
    }

    // ---- Needs analysis and advice records ----

    public static final java.util.List<String> ADVICE_KINDS = java.util.List.of("NEEDS", "ADVICE");
    public static final java.util.List<String> ADVICE_DECISIONS = java.util.List.of("ACCEPTED", "DECLINED", "DEFERRED");

    /**
     * Checks a needs or advice record. A needs record needs what was discussed; an advice record needs a summary and the client's decision and
     * carries no needs text. A correction needs a note saying what it corrects. Notes refuse identity-number shapes.
     */
    public static String adviceProblem(String kind, java.time.LocalDate occurredOn, String needs, String cover, String summary, String decision,
                                       boolean isCorrection, String correctionNote, java.time.LocalDate today) {
        if (kind == null || !ADVICE_KINDS.contains(kind)) return "Choose needs analysis or advice";
        if (occurredOn == null) return "Enter the date";
        if (occurredOn.isAfter(today)) return "The date cannot be in the future";
        boolean needsKind = "NEEDS".equals(kind);
        if (needsKind) {
            if (needs == null || needs.trim().length() < 3) return "Say what was discussed";
            if (summary != null && !summary.isBlank()) return "A needs record holds no advice summary";
            if (decision != null && !decision.isBlank()) return "A needs record holds no client decision";
        } else {
            if (summary == null || summary.trim().length() < 3) return "Say what advice was given";
            if (decision == null || !ADVICE_DECISIONS.contains(decision)) return "Choose the client's decision";
            if ((needs != null && !needs.isBlank()) || (cover != null && !cover.isBlank())) return "An advice record holds no needs text";
        }
        if (needs != null && needs.trim().length() > 2000) return "The needs text is too long";
        if (cover != null && cover.trim().length() > 1000) return "The cover considered is too long";
        if (summary != null && summary.trim().length() > 2000) return "The advice summary is too long";
        if (isCorrection) {
            if (correctionNote == null || correctionNote.trim().length() < 3) return "Say what this corrects";
            if (correctionNote.trim().length() > 500) return "The correction note is too long";
        } else if (correctionNote != null && !correctionNote.isBlank()) {
            return "Only a correction carries a correction note";
        }
        if (looksLikeIdNumber(needs) || looksLikeIdNumber(cover) || looksLikeIdNumber(summary) || looksLikeIdNumber(correctionNote)) return "Do not put identity numbers in a record";
        return null;
    }

    public static void requireAdvice(String kind, java.time.LocalDate occurredOn, String needs, String cover, String summary, String decision,
                                     boolean isCorrection, String correctionNote, java.time.LocalDate today) {
        String problem = adviceProblem(kind, occurredOn, needs, cover, summary, decision, isCorrection, correctionNote, today);
        if (problem != null) throw new IllegalArgumentException(problem);
    }

    // ---- Income report (no costs, no profit figure) ----

    /** What each fact in the income report is. Every one is a sum of amounts already recorded; none is calculated from a rate or a cost. */
    public static final java.util.List<String> INCOME_KINDS = java.util.List.of(
            "INSURER_COMMISSION", "INSURER_UNMATCHED", "CLIENT_COMMISSION_PAID", "FEE_CHARGED", "FEE_PAID", "FEE_WAIVED", "CLAWBACK", "EXPECTED", "EXPECTED_RECEIVED");
    public static final java.util.List<String> INCOME_GROUPS = java.util.List.of("CLIENT", "INSURER", "ADVISER");
    public static final int INCOME_MAX_DAYS = 3660;

    /** One recorded sum for one client, insurer and adviser (any may be null: none). */
    public record IncomeFact(java.util.UUID clientId, java.util.UUID insurerId, java.util.UUID adviserId, String kind, BigDecimal amount) {}

    // ── Adviser splits (0924) ──

    /** The most advisers one policy's commission can be shared between. */
    public static final int MAX_SPLIT_ADVISERS = 5;

    /** One adviser's whole-percent share of a policy's commission. */
    public record Split(java.util.UUID adviserUserId, int percent) {}

    /** An income fact together with the policy it came from (null when it has none, such as statement lines not yet matched). */
    public record PolicyFact(IncomeFact fact, java.util.UUID policyId, LocalDate date) {
        /** A fact with no date: the split in force today applies to it. */
        public PolicyFact(IncomeFact fact, java.util.UUID policyId) { this(fact, policyId, null); }
    }

    // ── Split start dates (0932) ──

    /** Splits recorded before start dates existed are treated as in force from here. */
    public static final LocalDate SPLIT_BEGINNING = LocalDate.of(2000, 1, 1);
    private static final LocalDate SPLIT_LATEST = LocalDate.of(2100, 12, 31);

    /** The shares in force on and after {@code from}, until a later version. An empty list means "not split from this date" (back to the client's adviser). */
    public record SplitVersion(LocalDate from, java.util.List<Split> shares) {}

    /** Why a split cannot start on this date, or null. */
    public static String splitDateProblem(LocalDate from) {
        if (from == null) return "Choose the date the split starts from";
        if (from.isBefore(SPLIT_BEGINNING) || from.isAfter(SPLIT_LATEST)) return "Choose a date between 2000 and 2100";
        return null;
    }

    /** The shares in force on a date: the latest version that started on or before it. Null when none had started (credited to the client's adviser). */
    public static java.util.List<Split> sharesOn(java.util.List<SplitVersion> versions, LocalDate date) {
        if (versions == null || date == null) return null;
        SplitVersion best = null;
        for (SplitVersion v : versions) {
            if (v.from() == null || v.from().isAfter(date)) continue;
            if (best == null || v.from().isAfter(best.from())) best = v;
        }
        return best == null || best.shares() == null || best.shares().isEmpty() ? null : best.shares();
    }

    /** Why a list of shares cannot be saved, or null when it can. An empty list is not checked here: it means "no split". */
    public static String splitProblem(java.util.List<Split> shares) {
        if (shares == null || shares.isEmpty()) return null;
        if (shares.size() < 2) return "A split needs at least two advisers. To give everything to one adviser, remove the split and set that adviser on the client.";
        if (shares.size() > MAX_SPLIT_ADVISERS) return "A split can have at most " + MAX_SPLIT_ADVISERS + " advisers.";
        java.util.Set<java.util.UUID> seen = new java.util.HashSet<>();
        int total = 0;
        for (Split s : shares) {
            if (s == null || s.adviserUserId() == null) return "Choose an adviser for every line.";
            if (!seen.add(s.adviserUserId())) return "An adviser can appear only once.";
            if (s.percent() < 1 || s.percent() > 100) return "Each share must be a whole percent from 1 to 100.";
            total += s.percent();
        }
        if (total != 100) return "The shares must add up to 100 (they add up to " + total + ").";
        return null;
    }

    /**
     * Shares an amount between advisers by whole percent, to the cent (HALF_UP). Whatever rounding leaves over, positive or negative, goes to the first adviser,
     * so the shares always add up to the amount exactly.
     */
    public static java.util.List<java.util.Map.Entry<java.util.UUID, BigDecimal>> apportion(BigDecimal amount, java.util.List<Split> shares) {
        java.util.List<java.util.Map.Entry<java.util.UUID, BigDecimal>> out = new java.util.ArrayList<>();
        BigDecimal given = BigDecimal.ZERO;
        for (Split s : shares) {
            BigDecimal part = amount.multiply(BigDecimal.valueOf(s.percent())).divide(BigDecimal.valueOf(100), 2, java.math.RoundingMode.HALF_UP);
            out.add(new java.util.AbstractMap.SimpleEntry<>(s.adviserUserId(), part));
            given = given.add(part);
        }
        BigDecimal rest = amount.setScale(2, java.math.RoundingMode.HALF_UP).subtract(given);
        if (rest.signum() != 0 && !out.isEmpty()) out.get(0).setValue(out.get(0).getValue().add(rest));
        return out;
    }

    /**
     * Each fact credited to the adviser(s) who share it, keeping the policy it came from: a fact on a split policy becomes one fact per adviser for their
     * share; every other fact stays with the client's adviser. The grand total does not change.
     */
    public static java.util.List<PolicyFact> adviserShares(java.util.List<PolicyFact> facts, java.util.Map<java.util.UUID, java.util.List<Split>> splitsByPolicy) {
        java.util.Map<java.util.UUID, java.util.List<SplitVersion>> dated = new java.util.HashMap<>();
        if (splitsByPolicy != null) splitsByPolicy.forEach((k, v) -> dated.put(k, java.util.List.of(new SplitVersion(SPLIT_BEGINNING, v))));
        return adviserSharesDated(facts, dated, SPLIT_LATEST);
    }

    /**
     * As {@link #adviserShares} but each fact uses the split in force on the fact's own date (a fact with no date uses {@code today}), so changing a split
     * from a date does not restate anything before it.
     */
    public static java.util.List<PolicyFact> adviserSharesDated(java.util.List<PolicyFact> facts, java.util.Map<java.util.UUID, java.util.List<SplitVersion>> versionsByPolicy, LocalDate today) {
        java.util.List<PolicyFact> out = new java.util.ArrayList<>();
        for (PolicyFact pf : facts) {
            IncomeFact f = pf.fact();
            java.util.List<Split> shares = pf.policyId() == null || versionsByPolicy == null ? null : sharesOn(versionsByPolicy.get(pf.policyId()), pf.date() == null ? today : pf.date());
            if (f.amount() == null || shares == null || shares.isEmpty()) { out.add(pf); continue; }
            for (var e : apportion(f.amount(), shares)) out.add(new PolicyFact(new IncomeFact(f.clientId(), f.insurerId(), e.getKey(), f.kind(), e.getValue()), pf.policyId(), pf.date()));
        }
        return out;
    }

    /** The facts as the "by adviser" view should see them (see {@link #adviserShares}). */
    public static java.util.List<IncomeFact> adviserFacts(java.util.List<PolicyFact> facts, java.util.Map<java.util.UUID, java.util.List<Split>> splitsByPolicy) {
        return adviserShares(facts, splitsByPolicy).stream().map(PolicyFact::fact).toList();
    }

    /** The "by adviser" facts using each fact's own date (see {@link #adviserSharesDated}). */
    public static java.util.List<IncomeFact> adviserFactsDated(java.util.List<PolicyFact> facts, java.util.Map<java.util.UUID, java.util.List<SplitVersion>> versionsByPolicy, LocalDate today) {
        return adviserSharesDated(facts, versionsByPolicy, today).stream().map(PolicyFact::fact).toList();
    }

    // ── Adviser statement (0925) ──

    /** What an adviser statement lists. Clawbacks are shown beside commission and are not taken off it, as in the income report. */
    public static final java.util.List<String> STATEMENT_KINDS = java.util.List.of("INSURER_COMMISSION", "CLIENT_COMMISSION_PAID", "FEE_PAID", "CLAWBACK");

    /** One policy's line on an adviser statement (policyId null: income not tied to a policy, such as a client fee). Every statement kind is present, zero when none. */
    public record StatementLine(java.util.UUID policyId, java.util.Map<String, BigDecimal> amounts) {}

    /** Why a month cannot be used (it must look like 2026-12), or null. */
    public static String monthProblem(String month) {
        if (month == null || !month.matches("^\\d{4}-(0[1-9]|1[0-2])$")) return "Choose a month";
        int year = Integer.parseInt(month.substring(0, 4));
        return year < 2000 || year > 2100 ? "Choose a month between 2000 and 2100" : null;
    }

    public static void requireMonth(String month) {
        String p = monthProblem(month);
        if (p != null) throw new IllegalArgumentException(p);
    }

    public static LocalDate monthStart(String month) {
        String p = monthProblem(month);
        if (p != null) throw new IllegalArgumentException(p);
        return LocalDate.of(Integer.parseInt(month.substring(0, 4)), Integer.parseInt(month.substring(5, 7)), 1);
    }

    public static LocalDate monthEnd(String month) { return monthStart(month).with(java.time.temporal.TemporalAdjusters.lastDayOfMonth()); }

    /** One adviser's lines, one per policy, from facts already shared out by {@link #adviserShares}. Only the statement kinds count. */
    public static java.util.List<StatementLine> statementLines(java.util.List<PolicyFact> shares, java.util.UUID adviserId) {
        java.util.Map<java.util.UUID, java.util.Map<String, BigDecimal>> acc = new java.util.LinkedHashMap<>();
        for (PolicyFact pf : shares) {
            IncomeFact f = pf.fact();
            if (adviserId == null || !adviserId.equals(f.adviserId()) || f.amount() == null || !STATEMENT_KINDS.contains(f.kind())) continue;
            java.util.Map<String, BigDecimal> m = acc.computeIfAbsent(pf.policyId(), k -> {
                java.util.Map<String, BigDecimal> z = new java.util.LinkedHashMap<>();
                for (String kind : STATEMENT_KINDS) z.put(kind, BigDecimal.ZERO);
                return z;
            });
            m.merge(f.kind(), f.amount(), BigDecimal::add);
        }
        java.util.List<StatementLine> out = new java.util.ArrayList<>();
        for (var e : acc.entrySet()) out.add(new StatementLine(e.getKey(), e.getValue()));
        return out;
    }

    /** The total of each statement kind over the lines. */
    public static java.util.Map<String, BigDecimal> statementTotals(java.util.List<StatementLine> lines) {
        java.util.Map<String, BigDecimal> t = new java.util.LinkedHashMap<>();
        for (String kind : STATEMENT_KINDS) t.put(kind, BigDecimal.ZERO);
        for (StatementLine l : lines) l.amounts().forEach((k, v) -> t.merge(k, v, BigDecimal::add));
        return t;
    }

    /** One line of a roll-up: who it is for (null = none) and a total for every kind, zero where nothing was recorded. */
    public record IncomeRow(java.util.UUID key, java.util.Map<String, BigDecimal> totals) {}

    public static String incomeRangeProblem(LocalDate from, LocalDate to) {
        if (from == null || to == null) return "Choose the dates to report on";
        if (to.isBefore(from)) return "The end date cannot be before the start date";
        if (java.time.temporal.ChronoUnit.DAYS.between(from, to) >= INCOME_MAX_DAYS) return "Choose a range of ten years or less";
        return null;
    }

    public static void requireIncomeRange(LocalDate from, LocalDate to) {
        String problem = incomeRangeProblem(from, to);
        if (problem != null) throw new IllegalArgumentException(problem);
    }

    /** Adds the facts up by client, insurer or adviser. Every row carries every kind (zero when none), and rows are ordered by their largest total first. */
    public static java.util.List<IncomeRow> incomeRollup(java.util.List<IncomeFact> facts, String group) {
        if (group == null || !INCOME_GROUPS.contains(group)) throw new IllegalArgumentException("Group by client, insurer or adviser");
        java.util.Map<java.util.UUID, java.util.Map<String, BigDecimal>> acc = new java.util.LinkedHashMap<>();
        for (IncomeFact f : facts) {
            if (f.amount() == null || !INCOME_KINDS.contains(f.kind())) continue;
            java.util.UUID key = "CLIENT".equals(group) ? f.clientId() : "INSURER".equals(group) ? f.insurerId() : f.adviserId();
            java.util.Map<String, BigDecimal> t = acc.computeIfAbsent(key, k -> zeroed());
            t.merge(f.kind(), f.amount(), BigDecimal::add);
        }
        java.util.List<IncomeRow> rows = new java.util.ArrayList<>();
        for (var e : acc.entrySet()) rows.add(new IncomeRow(e.getKey(), e.getValue()));
        rows.sort((a, b) -> biggest(b.totals()).compareTo(biggest(a.totals())));
        return rows;
    }

    /**
     * The same roll-up, by the branch of each fact's client. {@code clientBranch} maps a client to its branch; a client with none, and a fact with no client
     * (statement lines not yet matched to a policy), land under a null key. A branch only groups what is already recorded: it adds nothing of its own.
     */
    public static java.util.List<IncomeRow> incomeRollupByBranch(java.util.List<IncomeFact> facts, java.util.Map<java.util.UUID, java.util.UUID> clientBranch) {
        java.util.Map<java.util.UUID, java.util.Map<String, BigDecimal>> acc = new java.util.LinkedHashMap<>();
        for (IncomeFact f : facts) {
            if (f.amount() == null || !INCOME_KINDS.contains(f.kind())) continue;
            java.util.UUID key = f.clientId() == null || clientBranch == null ? null : clientBranch.get(f.clientId());
            acc.computeIfAbsent(key, k -> zeroed()).merge(f.kind(), f.amount(), BigDecimal::add);
        }
        java.util.List<IncomeRow> rows = new java.util.ArrayList<>();
        for (var e : acc.entrySet()) rows.add(new IncomeRow(e.getKey(), e.getValue()));
        rows.sort((a, b) -> biggest(b.totals()).compareTo(biggest(a.totals())));
        return rows;
    }

    /** The total of every kind over all facts. */
    public static java.util.Map<String, BigDecimal> incomeTotals(java.util.List<IncomeFact> facts) {
        java.util.Map<String, BigDecimal> t = zeroed();
        for (IncomeFact f : facts) if (f.amount() != null && INCOME_KINDS.contains(f.kind())) t.merge(f.kind(), f.amount(), BigDecimal::add);
        return t;
    }

    /** Expected commission less what was matched to it. It can be negative when more was received than expected. */
    public static BigDecimal notYetReceived(java.util.Map<String, BigDecimal> totals) {
        return totals.getOrDefault("EXPECTED", BigDecimal.ZERO).subtract(totals.getOrDefault("EXPECTED_RECEIVED", BigDecimal.ZERO));
    }

    private static java.util.Map<String, BigDecimal> zeroed() {
        java.util.Map<String, BigDecimal> t = new java.util.LinkedHashMap<>();
        for (String k : INCOME_KINDS) t.put(k, BigDecimal.ZERO);
        return t;
    }

    private static BigDecimal biggest(java.util.Map<String, BigDecimal> totals) {
        BigDecimal m = BigDecimal.ZERO;
        for (BigDecimal v : totals.values()) if (v.abs().compareTo(m) > 0) m = v.abs();
        return m;
    }
}
