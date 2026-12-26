package za.co.handyflow.platform.billing;

import za.co.handyflow.platform.billing.AccessRules.Action;

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Pattern;

/**
 * The changes a company may still make while its account or a module is read-only. This is the only list. Everything else that is not a GET is refused
 * with 402 SUBSCRIPTION_READ_ONLY, so a new endpoint is refused until someone adds it here.
 *
 * One line is a method and a path under /api/v1; {} stands for one id. ReadOnlyAllowListTest fails when a line matches no endpoint.
 */
public final class ReadOnlyAllowList {

    public enum Reason { PAYMENT, CREDIT_NOTE, EXPORT, SAFETY }

    public record Entry(Reason reason, String method, String path) {}

    private static final Map<Reason, String> LINES = new EnumMap<>(Map.of(
            // Money received, paid, allocated, refunded or returned.
            Reason.PAYMENT, """
                    POST invoicing/invoices/{}/payments
                    POST invoicing/receipts
                    POST invoicing/receipts/{}/allocations
                    POST invoicing/receipts/{}/refunds
                    POST invoicing/refunds/{}/approve
                    POST invoicing/refunds/{}/reject
                    POST accountant/fee-notes/{}/payments
                    POST ap/bills/{}/pay
                    POST booking-agency/invoices/{}/payments
                    POST bookkeeping/invoices/{}/payments
                    POST clinic/billing/payments
                    POST clinic/billing/payments/{}/refund
                    POST clinic/billing/patients/{}/payments/link-on-account
                    POST clinic/billing/claims/scheme-payments
                    POST clinic/billing/claims/{}/payments/{}/reverse
                    POST collections-agency/commission-invoices/{}/payments
                    POST collections-agency/debtor-accounts/{}/trust-transactions/receipt
                    POST collections-agency/debtor-accounts/{}/refund-requests
                    POST collections-agency/refund-requests/{}/approve
                    POST collections-agency/refund-requests/{}/cancel
                    POST collections-agency/refund-requests/{}/reject
                    POST collections-agency/payment-plans/{}/installment-paid
                    POST debtcollection/cases/{}/ledger/payments
                    POST debtcollection/payment-plans/{}/mark-installment-paid
                    POST debtcollection/ptps/{}/receipts
                    POST events/{}/payments/{}/confirm
                    POST events/{}/payments/{}/refunds
                    POST events/{}/payments/refund-all
                    POST events/{}/refunds/{}/complete
                    POST events/{}/refunds/{}/fail
                    POST expenses/reimbursements/batches/{}/pay
                    POST facilitiesmanagement/invoices/{}/payments
                    POST fleet/fines/{}/pay
                    POST hr/emp201/{}/pay
                    POST hr/pay-runs/{}/payments/confirm-paid
                    POST hr/pay-runs/{}/payments/returns/apply
                    POST hr/pay-run-payments/{}/return
                    POST insurance/premiums/{}/pay
                    POST insurance-brokerage/commission-invoices/{}/payments
                    POST legal-practice/invoices/{}/record-payment
                    POST legal-practice/clients/{}/trust-transactions/receipt
                    POST payroll-bureau/fee-notes/{}/payments
                    POST payroll-bureau/filing-evidence/{}/payment
                    POST payroll-bureau/pay-runs/{}/payment-returns
                    POST payroll-bureau/payment-returns/{}/repaid
                    POST pos/laybys/{}/payments
                    POST pos/transactions/{}/refund
                    POST property/leases/{}/payments
                    POST property/leases/{}/payments/{}/record
                    POST property/leases/{}/receipts
                    POST property/owners/statements/{}/paid
                    POST property/properties/{}/scheme/{}/receipts
                    POST recruitment-agency/invoices/{}/payments
                    POST recruitment-agency/invoices/{}/refunds
                    POST supply-chain/supplier-invoices/{}/pay
                    POST training-provider/invoices/{}/payments
                    POST warehousing/billing-invoices/{}/payments
                    """,
            Reason.CREDIT_NOTE, """
                    POST invoicing/invoices/{}/credit-notes
                    POST invoicing/credit-notes/{}/approve
                    POST invoicing/credit-notes/{}/reject
                    POST accountant/tax-invoices/{}/credit-note
                    POST ap/credit-notes
                    POST ap/credit-notes/{}/allocate
                    POST ap/credit-notes/{}/approve
                    POST ap/credit-notes/{}/reject
                    POST booking-agency/invoices/{}/credit-notes
                    POST booking-agency/credit-notes/{}/email
                    POST clinic/billing/credit-notes
                    POST clinic/billing/claims/{}/credit-note
                    POST clinic/billing/credit-note-requests/{}/approve
                    POST clinic/billing/credit-note-requests/{}/reject
                    POST clinic/billing/credit-note-requests/{}/withdraw
                    POST facilitiesmanagement/invoices/{}/credit-notes
                    POST facilitiesmanagement/credit-notes/{}/approve
                    POST facilitiesmanagement/credit-notes/{}/cancel
                    POST insurance-brokerage/commission-invoices/{}/credit-notes
                    POST recruitment-agency/invoices/{}/credit-notes
                    """,
            // Exports that are not a GET. Reads that export are recognised by EXPORT_READ below.
            Reason.EXPORT, """
                    POST audit-practice/access-log/exports
                    POST bookings/privacy/export
                    POST catalogue/labels.pdf
                    """,
            // Records about people being hurt, in danger or at risk, including data breaches with a legal reporting deadline.
            Reason.SAFETY, """
                    POST guard/duress
                    POST guard/incidents
                    POST guard/incidents/by-ref/{}/evidence
                    POST guard/incidents/{}/evidence
                    POST guard/ob/entries
                    POST guard/supervisor/incidents/{}/acknowledge
                    POST guard/supervisor/incidents/{}/resolve
                    POST security/duress
                    POST security/alarm-events
                    POST security/alarm-events/{}/triage
                    POST security/alarm-events/{}/dispatch
                    POST security/alarm-events/{}/false-alarm
                    POST security/incidents
                    POST security/incidents/{}/acknowledge
                    POST security/incidents/{}/assign
                    POST security/incidents/{}/escalate
                    POST security/incidents/{}/evidence
                    POST security/incidents/{}/notes
                    POST security/incidents/{}/reopen
                    POST security/incidents/{}/resolve
                    POST security/sites/{}/occurrence-book/entries
                    POST security/sites/{}/occurrence-book/sign
                    POST clinic/patients/{}/allergies
                    PATCH clinic/patients/{}/allergies/{}
                    POST clinic/consultations/{}/prescriptions/allergy-check
                    POST clinic/patients/{}/observations
                    POST clinic/patients/{}/observations/{}/void
                    POST clinic/patients/{}/break-glass
                    POST clinic/break-glass/sessions/{}/acknowledge
                    POST earthmoving/incidents
                    PATCH earthmoving/incidents/{}/resolve
                    POST earthmoving/inspections
                    POST events/{}/incidents
                    POST events/{}/incidents/{}/acknowledge
                    POST events/{}/incidents/{}/assign
                    POST events/{}/incidents/{}/escalate
                    POST events/{}/incidents/{}/notes
                    POST events/{}/incidents/{}/reopen
                    POST events/{}/incidents/{}/resolve
                    POST events/{}/incidents/{}/close
                    POST facilities/inspections
                    POST facilities/inspections/{}/answers
                    POST facilities/inspections/{}/evidence
                    POST facilities/inspections/{}/complete
                    POST fleet/accidents
                    PUT fleet/accidents/{}
                    POST fleet/accidents/{}/evidence
                    POST fleet/accidents/{}/status
                    POST fleet/vehicles/{}/inspections
                    PUT fleet/inspections/{}/answers
                    POST fleet/inspections/{}/photos
                    POST fleet/inspections/{}/signature
                    POST fleet/inspections/{}/complete
                    POST projects/{}/safety/incidents
                    PUT projects/{}/safety/incidents/{}
                    POST projects/{}/safety/incidents/{}/investigate
                    POST projects/{}/safety/incidents/{}/close
                    POST projects/{}/safety/incidents/{}/actions
                    POST projects/{}/safety/incidents/{}/actions/{}/done
                    POST projects/{}/safety/incidents/{}/actions/{}/reopen
                    POST projects/{}/safety/inductions
                    POST projects/{}/safety/permits
                    POST projects/{}/safety/permits/{}/cancel
                    POST projects/{}/safety/permits/{}/close
                    POST projects/{}/safety/toolbox-talks
                    POST legalcompliance/incidents
                    PUT legalcompliance/incidents/{}
                    POST legalcompliance/incidents/{}/assess-notification
                    POST legalcompliance/incidents/{}/investigate
                    POST legalcompliance/incidents/{}/regulator-notified
                    POST legalcompliance/incidents/{}/subjects-notified
                    POST legalcompliance/incidents/{}/defer-subjects
                    POST legalcompliance/incidents/{}/resolve
                    POST legalcompliance/incidents/{}/close
                    POST audit-practice/security-incidents
                    POST audit-practice/security-incidents/{}/assess
                    POST audit-practice/security-incidents/{}/notified
                    POST audit-practice/security-incidents/{}/status
                    """));

    /** A GET that produces a file or an export; still allowed when everything else is closed. A statement a customer or supplier needs counts. */
    private static final Pattern EXPORT_READ = Pattern.compile(
            "(/exports?(/|$))|([./-](csv|xlsx|pdf|zip)$)|(/pdf/[^/]+$)|(/download$)|(-export$)|(/export/[^/]+$)|(/(customers|suppliers|clients|client-groups)/([^/]+/)?statement$)");

    private record Rule(Entry entry, Pattern pattern) {}

    private static final List<Rule> RULES = parse();

    private ReadOnlyAllowList() {}

    public static List<Entry> entries() { return RULES.stream().map(Rule::entry).toList(); }

    /** What a request does. An unknown method counts as a change. */
    public static Action actionOf(String method, String path) {
        String m = method == null ? "" : method.toUpperCase(Locale.ROOT);
        String p = path == null ? "" : path.endsWith("/") ? path.substring(0, path.length() - 1) : path;
        if (m.equals("GET") || m.equals("HEAD") || m.equals("OPTIONS")) return EXPORT_READ.matcher(p).find() ? Action.EXPORT : Action.READ;
        for (Rule r : RULES) {
            if (r.entry().method().equals(m) && r.pattern().matcher(p).matches()) return r.entry().reason() == Reason.EXPORT ? Action.EXPORT : Action.ALLOWED_WRITE;
        }
        return Action.WRITE;
    }

    private static List<Rule> parse() {
        List<Rule> out = new ArrayList<>();
        LINES.forEach((reason, text) -> text.lines().filter(l -> !l.isBlank()).forEach(line -> {
            String[] part = line.trim().split(" ");
            String regex = "/api/v1/" + part[1].replace(".", "\\.").replace("{}", "[^/]+");
            out.add(new Rule(new Entry(reason, part[0], "/api/v1/" + part[1]), Pattern.compile(regex)));
        }));
        return List.copyOf(out);
    }
}
