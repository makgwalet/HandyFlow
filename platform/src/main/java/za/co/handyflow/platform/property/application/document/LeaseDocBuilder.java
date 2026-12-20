package za.co.handyflow.platform.property.application.document;

import za.co.handyflow.platform.property.application.document.PropertyDocBuilder.Landlord;
import za.co.handyflow.platform.property.application.document.PropertyDocModels.*;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;

/**
 * The lease agreement as printed (PR-16): the parties, the schedule of terms, the company's own lease terms, and a signature block per party with
 * the drawn signature and the signing evidence once signed. The text printed is exactly the text that was hashed and signed.
 */
public final class LeaseDocBuilder {
    private LeaseDocBuilder() {}

    public record Term(String label, String value) {}

    /** What is signed. Stored as JSON on the document row and hashed. */
    public record LeaseContent(String kind, int version, String number, String amendmentNote, String landlordName, List<String> landlordLines,
                               String tenantName, List<String> tenantLines, String unitLabel, List<Term> terms, String clauses) {}

    /** One signer as printed. dataUri is the drawn signature as a PNG data URI; evidence is the signing line. Both are null until signed. */
    public record SignerView(String role, String name, String dataUri, String evidence) {}

    public record SignBlock(String role, String name, String dataUri, String evidence, boolean signed) {}

    public record LeaseDoc(Head head, List<Party> parties, List<Line> schedule, List<String> clauseParagraphs, String amendmentNote,
                           List<SignBlock> signatures, boolean executed, String integrityLine, String legalLine) {}

    public static LeaseDoc build(Landlord l, LeaseContent c, List<SignerView> signers, String contentHash, boolean executed, Instant now) {
        boolean amendment = "AMENDMENT".equals(c.kind());
        String title = amendment ? "Lease amendment" : "Lease agreement";
        List<Fact> facts = List.of(Fact.of("Unit", c.unitLabel()), Fact.of("Version", String.valueOf(c.version())), Fact.of("Document fingerprint", PropertyDocFormat.fingerprint(contentHash)));
        Head h = new Head(title, c.unitLabel(), c.number(), amendment ? "Replaces the earlier signed version" : null, facts,
                (l.legalName() != null ? l.legalName() : l.name()) + " · " + c.number(), PropertyDocFormat.issued(now), PropertyDocFormat.fingerprint(contentHash),
                executed ? null : "UNSIGNED", false);
        List<Party> parties = List.of(new Party("Landlord", c.landlordName(), c.landlordLines()), new Party("Tenant", c.tenantName(), c.tenantLines()));
        List<Line> schedule = new ArrayList<>();
        for (Term t : c.terms()) schedule.add(new Line(t.label(), t.value()));
        List<String> paras = new ArrayList<>();
        if (c.clauses() != null) for (String p : c.clauses().split("\\R\\s*\\R")) if (!p.isBlank()) paras.add(p.strip());
        List<SignBlock> blocks = new ArrayList<>();
        for (SignerView s : signers) blocks.add(new SignBlock(s.role(), s.name(), s.dataUri(), s.evidence(), s.dataUri() != null));
        String integrity = "Document fingerprint (SHA-256): " + contentHash + ". If a printed copy does not show this fingerprint, or the text differs, it is not the signed document.";
        return new LeaseDoc(h, parties, schedule, paras, c.amendmentNote(), blocks, executed, integrity,
                "Signed with a one-time code and a drawn signature (simple electronic signature, Electronic Communications and Transactions Act 25 of 2002). This is not an advanced electronic signature.");
    }
}
