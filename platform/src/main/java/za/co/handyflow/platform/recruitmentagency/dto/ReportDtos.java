package za.co.handyflow.platform.recruitmentagency.dto;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

/** Shapes for the dashboard, the daily pipeline view, the all-roles and all-invoices lists, and the reports. */
public final class ReportDtos {

    private ReportDtos() {}

    /** One thing that needs someone's attention. {@code section} is where in the module it can be dealt with. */
    public record AttentionItem(String kind, String severity, String title, String detail, String section, UUID refId) {}

    public record Dashboard(
            int openRoles, int quietRoles, int applicationsToScreen, int activeApplications, int atClient,
            int inGuarantee, int guaranteesEndingSoon,
            int placementsThisMonth, BigDecimal feesThisMonth,
            BigDecimal outstanding, BigDecimal overdue, int invoicesNeedingCredit,
            int consentsExpiring, int agreementsExpiring, int erasureRequests, int replacementsOwed,
            List<AttentionItem> attention) {}

    public record PipelineCard(String kind, UUID id, String stage, UUID candidateId, String candidateName, UUID requisitionId,
                               String roleTitle, String clientName, long daysInStage, Integer score, String source, String warning) {}

    public record RoleRow(UUID id, String number, String title, UUID clientId, String clientName, String status, String location,
                          String employmentType, int applications, int atClient, int placed, long daysOpen, boolean shownToCandidates,
                          Instant createdAt) {}

    public record InvoiceRow(UUID id, UUID clientId, String clientName, String invoiceNumber, String description,
                             LocalDate invoiceDate, LocalDate dueDate, BigDecimal subtotal, BigDecimal vatAmount, BigDecimal total,
                             BigDecimal amountPaid, BigDecimal balance, String status, Instant sentAt, Instant paidAt,
                             BigDecimal creditedAmount, BigDecimal refundDue, boolean creditNoteRequired, String creditNoteReason,
                             boolean overdue, long daysLate) {}

    /** TEXT, NUMBER, MONEY, PERCENT or DATE: the screen and the CSV format cells by it. */
    public record Column(String key, String label, String type) {}

    /** A report as a plain table, so every report looks the same and exports the same way. */
    public record ReportTable(String type, String title, String note, List<Column> columns, List<List<Object>> rows, List<Object> totals) {}

    public record ReportInfo(String type, String title, String description, String group, boolean usesDates) {}
}
