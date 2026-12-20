package za.co.handyflow.platform.insurance.domain.model;

import java.util.List;
import java.util.regex.Pattern;

/** Pure rules for emailing an Insurance PDF: one clean address, a short message, and the wording. */
public final class DocumentMailRules {
    private DocumentMailRules() {}

    public static final String SCHEDULE = "SCHEDULE", PROOF_OF_COVER = "PROOF_OF_COVER", RENEWAL_COMPARISON = "RENEWAL_COMPARISON", CLAIM_PACK = "CLAIM_PACK";
    public static final List<String> POLICY_KINDS = List.of(SCHEDULE, PROOF_OF_COVER, RENEWAL_COMPARISON);
    private static final Pattern ADDRESS = Pattern.compile("^[^@\\s,;<>\"]+@[^@\\s,;<>\"]+\\.[^@\\s,;<>\"]+$");

    /** One address only: a list, a name in angle brackets or a line break could send mail somewhere unintended. */
    public static String addressProblem(String to) {
        if (to == null || to.isBlank()) return "Enter the email address to send it to";
        String a = to.trim();
        if (a.length() > 254 || !ADDRESS.matcher(a).matches()) return "Enter one valid email address";
        return null;
    }

    public static String messageProblem(String message) {
        return message != null && message.length() > 1000 ? "The message is too long (1000 letters at most)" : null;
    }

    public static String kindLabel(String kind) {
        return switch (kind) {
            case SCHEDULE -> "Policy schedule";
            case PROOF_OF_COVER -> "Proof of cover";
            case RENEWAL_COMPARISON -> "Renewal comparison";
            case CLAIM_PACK -> "Claim pack";
            default -> "Document";
        };
    }

    public static String fileName(String kind, String reference) {
        String base = switch (kind) {
            case SCHEDULE -> "policy-schedule";
            case PROOF_OF_COVER -> "proof-of-cover";
            case RENEWAL_COMPARISON -> "renewal-comparison";
            default -> "claim-pack";
        };
        String ref = reference == null ? "" : reference.replaceAll("[^A-Za-z0-9._-]", "-").replaceAll("-{2,}", "-").replaceAll("^-|-$", "");
        if (ref.length() > 60) ref = ref.substring(0, 60);
        return ref.isBlank() ? base + ".pdf" : base + "-" + ref + ".pdf";
    }

    public static String subject(String kind, String company, String reference) {
        String co = company == null || company.isBlank() ? "" : company.trim() + ": ";
        return (co + kindLabel(kind) + (reference == null || reference.isBlank() ? "" : " " + reference.trim())).replaceAll("[\\r\\n]+", " ");
    }

    public static String esc(String s) {
        return s == null ? "" : s.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;").replace("\"", "&quot;");
    }

    /** The body of the email; everything a person typed is escaped. */
    public static String body(String kind, String company, String reference, String message) {
        StringBuilder b = new StringBuilder("<p>Please find the " + esc(kindLabel(kind).toLowerCase())
                + (reference == null || reference.isBlank() ? "" : " for " + esc(reference.trim())) + " attached as a PDF.</p>");
        if (message != null && !message.isBlank()) b.append("<p>").append(esc(message.trim()).replace("\n", "<br>")).append("</p>");
        b.append("<p>").append(esc(company == null || company.isBlank() ? "" : company.trim())).append("</p>");
        return b.toString();
    }
}
