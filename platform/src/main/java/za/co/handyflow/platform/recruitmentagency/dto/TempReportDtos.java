package za.co.handyflow.platform.recruitmentagency.dto;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

/** Views for the timesheet schedule on a temp invoice. Everything is already formatted text, so the template only lays it out. */
public final class TempReportDtos {
    private TempReportDtos() {}

    public record ScheduleRow(String week, List<String> days, String totalHours, String overtime, String sunday, String holiday, String amount) {}

    public record ScheduleSection(String temp, String role, List<ScheduleRow> rows, String hours, String amount) {}

    public record ScheduleModel(String agencyName, String clientName, String invoiceNumber, String invoiceDate, String description,
                                List<ScheduleSection> sections, String grandHours, String grandAmount, String vatLine) {
        public boolean hasVat() { return vatLine != null; }
    }

    /** A temp invoice, for the list with a schedule download beside each. */
    public record TempInvoiceRow(UUID invoiceId, String invoiceNumber, UUID clientId, String clientName, LocalDate invoiceDate, BigDecimal total,
                                 String status, int weeks) {}
}
