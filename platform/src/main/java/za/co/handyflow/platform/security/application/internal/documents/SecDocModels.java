package za.co.handyflow.platform.security.application.internal.documents;

import za.co.handyflow.platform.shared.document.DocumentBranding;

import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;

/**
 * Plain inputs for the Security documents. Services map entities and DTOs into these, so the builders in
 * {@link SecurityDocuments} never touch a repository and can be tested without Spring.
 */
public final class SecDocModels {

    private SecDocModels() {}

    /** Everything about the issuing company and the moment of issue, shared by every document. */
    public record Ctx(DocumentBranding brand, Company company, ZoneId zone, Instant issuedAt, LocalDate today) {}

    /** The issuing company as it appears in the letterhead. */
    public record Company(String name, List<String> addressLines, List<String> contactLines, List<String> registrationLines) {
        public Company {
            addressLines = addressLines == null ? List.of() : List.copyOf(addressLines);
            contactLines = contactLines == null ? List.of() : List.copyOf(contactLines);
            registrationLines = registrationLines == null ? List.of() : List.copyOf(registrationLines);
        }
    }

    /** A label and a value. */
    public record Fact(String label, String value) {}

    /** tone: ok, warn, bad, critical, info, neutral, accent. */
    public record Chip(String text, String tone) {}

    /** A headline number with a small caption under it. */
    public record Tile(String label, String value, String sub, String tone) {}

    /** One step in a timeline. */
    public record Step(String at, String what, String by, String note, String tone) {}

    /** A labelled share of a whole, drawn as a bar. */
    public record Share(String label, long count, String tone) {}

    // \u2500\u2500 firearm register \u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500

    public record Firearm(String serial, String type, String makeModel, String calibre, String licenceNumber,
                          LocalDate licenceIssued, LocalDate licenceExpiry, boolean licenceExpired, String status,
                          String assignedTo, LocalDate lastService, LocalDate nextServiceDue, String sapsCaseNumber,
                          Instant lostReportedAt, Instant sapsReportDueAt, boolean sapsReportOverdue, String notes) {}

    /** One issue or return. {@code ammo} is already worded ("9mm \u00d7 15"), {@code shortReason} only when rounds were missing. */
    public record Custody(Instant at, String action, String guard, String guardPsira, String witness, String ammo,
                          String shortReason, String condition) {}

    // \u2500\u2500 pay statement \u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500

    public record PayGuard(String name, String employeeCode, String grade, String psiraNumber) {}

    public record PayPeriod(String name, LocalDate start, LocalDate end, String status) {}

    /** One paid line: the business date of the shift, the line type code and label, hours, rate and amount in cents. */
    public record PayLine(LocalDate date, String typeCode, String typeLabel, java.math.BigDecimal hours, long rateCents, long grossCents) {}

    // \u2500\u2500 checkpoint labels \u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500

    /** {@code qrDataUri} is a PNG data URI made by {@link QrCodes}. */
    public record QrLabel(int number, String checkpointName, String description, String siteName, String qrDataUri, boolean hasNfc) {}

    // \u2500\u2500 close protection vetting \u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500

    public record Principal(String fullName, String codename, String threatLevel, String vettingStatus, boolean active) {}

    public record Vetting(String type, String result, String conductedBy, LocalDate conductedAt, LocalDate nextReview, String reportRef) {}

    public record Declined(LocalDate declinedAt, String reason) {}
}
