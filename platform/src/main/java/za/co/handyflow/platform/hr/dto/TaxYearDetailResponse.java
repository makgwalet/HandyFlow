package za.co.handyflow.platform.hr.dto;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

/** Everything about a tax year, for entering, reviewing and approving it. */
public record TaxYearDetailResponse(
        int taxYear, String label, LocalDate effectiveFrom, LocalDate effectiveTo, String status,
        List<Bracket> brackets, BigDecimal primaryRebate, BigDecimal secondaryRebate, BigDecimal tertiaryRebate,
        BigDecimal uifMonthlyCeiling, BigDecimal uifRateEmployee, BigDecimal uifRateEmployer, BigDecimal sdlRate, BigDecimal sdlThreshold,
        BigDecimal retirementCapAmount, BigDecimal retirementCapPct, BigDecimal travelTaxablePct,
        BigDecimal mtcTaxpayer, BigDecimal mtcFirstDependant, BigDecimal mtcAdditional,
        String sourceNote, UUID preparedBy, Instant preparedAt, UUID approvedBy, Instant approvedAt, String approvalNote,
        List<String> problems) {
    public record Bracket(BigDecimal from, BigDecimal to, BigDecimal baseTax, BigDecimal ratePercent) {}
}
