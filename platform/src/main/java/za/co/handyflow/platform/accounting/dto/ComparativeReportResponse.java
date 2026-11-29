package za.co.handyflow.platform.accounting.dto;

/** A report for a period beside the same report for an earlier one. {@code compare} is PRIOR_PERIOD or PRIOR_YEAR. */
public record ComparativeReportResponse(String compare, FinancialReportResponse current, FinancialReportResponse previous) {}
