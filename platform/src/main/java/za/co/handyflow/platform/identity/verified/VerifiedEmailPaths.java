package za.co.handyflow.platform.identity.verified;

import java.util.List;
import java.util.Optional;
import java.util.regex.Pattern;

/**
 * Which requests need a verified email address: inviting people into the company, sending a document to someone outside it, and paying HandyFlow. In one
 * place, so that a new module does not have to remember it. VerifiedEmailPathsTest reads every controller and fails when an address that looks like
 * sending is neither here nor in sends-nothing-to-a-customer.txt. Starting a people import is checked in PeopleImports, because a file can be checked and
 * started in one call.
 */
public final class VerifiedEmailPaths {

    public enum Action {
        INVITE("invite people"), SEND("send documents to customers"), PAY("pay");

        public final String words;

        Action(String words) { this.words = words; }
    }

    private record Rule(Action action, Pattern path) {}

    private static Rule rule(Action action, String... paths) {
        return new Rule(action, Pattern.compile("^/api/v1/(" + String.join("|", paths).replace("{}", "[^/]+") + ")$"));
    }

    private static final List<Rule> RULES = List.of(
            rule(Action.INVITE, "identity/users/invite", "identity/invitations/{}/resend", "auditors/invite", "auditors/{}/resend"),
            rule(Action.PAY, "billing/card/session"),
            rule(Action.SEND,
                    // invoices, quotes, statements and credit notes
                    "invoicing/(invoices|quotes)/{}/send", "invoicing/invoices/{}/issue", "invoicing/statements/send", "invoicing/emails/{}/retry",
                    "(accountant/fee-notes|accountant/letters|payroll-bureau/fee-notes)/{}/send", "(booking-agency|bookkeeping|legal-practice|recruitment-agency|training-provider|facilitiesmanagement)/invoices/{}/send",
                    "facilitiesmanagement/quotes/{}/send", "booking-agency/(clients/{}/statement|credit-notes/{})/email", "booking-agency/clients/{}/(messages/{}/resend|rulebook/send)", "clinic/billing/patients/{}/statement/email",
                    "property/leases/{}/(notices/{}/send|statement/send|signing/invite)", "property/owners/statements/{}/issue", "pos/transactions/{}/pdf/email",
                    // other documents
                    "clinic/patients/{}/issued-documents/{}/email", "contracts/{}/(send-for-signing|parties/{}/resend)", "contracts/{}/emails/{}/retry", "creative/jobs/{}/proofs/{}/send", "insurance/(claims/{}/pdf|policies/{}/pdf/{})/email",
                    "payroll-bureau/pay-runs/{}/(payslips/email|send-to-client)", "audit-practice/engagements/{}/(confirmations/{}/send|communications/{}/issue|letters/{}/issue|reports/{}/issue)", "recruiter/applications/{}/offer-letter/send", "security/sites/{}/(monthly-pack/email|portal/send)",
                    // suppliers
                    "ap/(batches|bills)/{}/send-remittance", "supply-chain/purchase-orders/{}/send", "fleet/work-orders/{}/purchase-order/email"));

    private VerifiedEmailPaths() {}

    /** Only a request that does something: looking is never held back. */
    public static Optional<Action> of(String method, String path) {
        if (path == null || !(method.equalsIgnoreCase("POST") || method.equalsIgnoreCase("PUT"))) return Optional.empty();
        String p = path.endsWith("/") ? path.substring(0, path.length() - 1) : path;
        return RULES.stream().filter(r -> r.path().matcher(p).matches()).map(Rule::action).findFirst();
    }
}
