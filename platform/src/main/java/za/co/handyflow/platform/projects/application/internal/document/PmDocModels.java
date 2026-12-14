package za.co.handyflow.platform.projects.application.internal.document;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;

/**
 * Plain inputs for the Projects documents. The service copies entities into these, so the builders in
 * {@link PmDocuments} never touch JPA and every rule can be tested with plain values.
 */
public final class PmDocModels {

    private PmDocModels() {}

    // ── shared ────────────────────────────────────────────────────────────────

    /** The issuing company: name, address and contact lines, and a VAT line. */
    public record Company(String name, List<String> lines, String taxLine, String footerLine) {}

    /** The project a document is about. */
    public record ProjectInfo(String number, String name, String clientName, String siteAddress, String contractRef,
                              String managerName, String status, LocalDate startDate, LocalDate endDate,
                              BigDecimal contractValue) {}

    public record Fact(String label, String value) {}

    public record Tile(String label, String value, String sub, PmDocKit.Tone tone) {}

    /** A sign-off box. {@code stamp} prints inside the box (e.g. "Approved in HandyFlow 3 Dec 2026"). */
    public record Signatory(String role, String name, String date, String stamp) {}

    // ── risk register ─────────────────────────────────────────────────────────

    public record Risk(String number, String title, String description, String category, int probability, int impact,
                       String rating, String status, String mitigation, String ownerName, LocalDate reviewDate,
                       boolean ohs, Instant updatedAt) {}

    // ── site diary ────────────────────────────────────────────────────────────

    public record Diary(LocalDate date, String weather, BigDecimal tempCelsius, int workersPresent, Integer workersPlanned,
                        String workDescription, String progressNotes, String issues, String incidents,
                        String toolboxTopic, String equipmentNotes, String visitorNames, String recordedBy,
                        Instant createdAt, Instant updatedAt,
                        BigDecimal lostHours, String delayCause, String labourByTrade, String deliveries, String instructions) {
        /** The diary as it was before the richer record: nothing lost, no trades, deliveries or instructions. */
        public Diary(LocalDate date, String weather, BigDecimal tempCelsius, int workersPresent, Integer workersPlanned,
                     String workDescription, String progressNotes, String issues, String incidents,
                     String toolboxTopic, String equipmentNotes, String visitorNames, String recordedBy,
                     Instant createdAt, Instant updatedAt) {
            this(date, weather, tempCelsius, workersPresent, workersPlanned, workDescription, progressNotes, issues, incidents,
                    toolboxTopic, equipmentNotes, visitorNames, recordedBy, createdAt, updatedAt, null, null, null, null, null);
        }
    }

    // ── snag list ─────────────────────────────────────────────────────────────

    public record Snag(String number, String title, String description, String location, String severity,
                       String status, String assignedTo, LocalDate dueDate, int photoCount, Instant resolvedAt,
                       Instant createdAt) {}

    // ── change order ──────────────────────────────────────────────────────────

    public record CostLine(String description, String category, BigDecimal amount) {}

    public record TaskDelay(String taskNumber, String taskTitle, int delayDays) {}

    public record ChangeOrder(String number, int revision, String title, String description, String reason,
                              String status, BigDecimal costImpact, int scheduleImpactDays,
                              String scopeImpact, String riskImpact, String procurementImpact,
                              List<CostLine> costLines, List<TaskDelay> taskDelays,
                              String raisedByName, Instant createdAt, Instant submittedAt,
                              String approvedByName, Instant approvedAt,
                              String rejectionReason, Instant rejectedAt,
                              String withdrawnReason, Instant withdrawnAt,
                              Instant clientApprovedAt, Instant clientDisputedAt, String clientDisputeReason,
                              Instant clientDisputeResolvedAt, String clientDisputeResolution,
                              Integer baselineVersion) {}
}
