package za.co.handyflow.platform.creative.dto;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

/** {@code months} and {@code jobs} are filled when one retainer is opened, and empty in the list. {@code thisMonth} is always filled. */
public record RetainerResponse(UUID id, UUID customerId, String clientName, String title, BigDecimal monthlyFee, BigDecimal includedHours,
                               BigDecimal overageRate, LocalDate startDate, LocalDate endDate, String state, String notes,
                               Month thisMonth, List<Month> months, List<LinkedJob> jobs) {

    public record Month(String period, String label, BigDecimal fee, BigDecimal includedHours, BigDecimal hoursUsed, BigDecimal overageHours,
                        BigDecimal overageAmount, boolean overageUnpriced, boolean closed, boolean billed, UUID invoiceId, String invoiceNumber, boolean canBill) {}

    public record LinkedJob(UUID id, String title, String status) {}
}
