package za.co.handyflow.platform.hr.dto;

import java.math.BigDecimal;
import java.util.List;

/** The figures of a tax year, as typed from the SARS pages. The dates and the label follow from {@code taxYear}. */
public record TaxYearDraftRequest(
        int taxYear, List<TaxYearDetailResponse.Bracket> brackets,
        BigDecimal primaryRebate, BigDecimal secondaryRebate, BigDecimal tertiaryRebate,
        BigDecimal uifMonthlyCeiling, BigDecimal uifRateEmployee, BigDecimal uifRateEmployer, BigDecimal sdlRate, BigDecimal sdlThreshold,
        BigDecimal retirementCapAmount, BigDecimal retirementCapPct, BigDecimal travelTaxablePct,
        BigDecimal mtcTaxpayer, BigDecimal mtcFirstDependant, BigDecimal mtcAdditional, String sourceNote) {}
