package za.co.handyflow.platform.complianceservices.domain.model;

import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.UUID;

/**
 * Turns the expiry dates of a client's registrations (CSD, tax clearance, CIDB, B-BBEE, COIDA...) into renewal deadlines, so an expiry reaches the
 * work queue, the digest and the reminders like any other deadline. The renewal is due {@link #LEAD_DAYS} days before the registration expires.
 * Pure: it says what to cancel and what to create; the service does it.
 */
public final class ExpiryDeadlineRules {
    private ExpiryDeadlineRules() {}

    public static final String TYPE = "REGISTRATION_EXPIRY";
    public static final int LEAD_DAYS = 30;
    private static final DateTimeFormatter DATE = DateTimeFormatter.ofPattern("d MMM yyyy", Locale.ENGLISH);

    public record Reg(UUID id, String label, boolean active, LocalDate expiry) {}
    public record Have(UUID deadlineId, UUID registrationId, LocalDate due, String status) {}
    public record Cancel(UUID deadlineId, String reason) {}
    public record Create(UUID registrationId, String text, LocalDate due) {}
    public record Plan(List<Cancel> cancel, List<Create> create) {}

    public static LocalDate dueFor(LocalDate expiry) { return expiry.minusDays(LEAD_DAYS); }

    public static Plan plan(List<Reg> regs, List<Have> have) {
        List<Cancel> cancel = new ArrayList<>();
        List<Create> create = new ArrayList<>();
        for (Reg r : regs) {
            LocalDate wanted = r.active() && r.expiry() != null ? dueFor(r.expiry()) : null;
            boolean present = false;
            for (Have h : have) {
                if (!r.id().equals(h.registrationId())) continue;
                boolean open = "PENDING".equals(h.status()) || "MISSED".equals(h.status());
                if (wanted != null && wanted.equals(h.due())) { present = true; continue; }   // same date, whatever became of it
                if (open) cancel.add(new Cancel(h.deadlineId(), wanted == null ? "The registration is no longer active or has no expiry date" : "The expiry date changed"));
            }
            if (wanted != null && !present) create.add(new Create(r.id(), "Renew " + r.label() + " (expires " + r.expiry().format(DATE) + ")", wanted));
        }
        return new Plan(cancel, create);
    }
}
