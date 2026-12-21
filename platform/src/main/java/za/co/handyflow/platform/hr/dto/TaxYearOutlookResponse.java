package za.co.handyflow.platform.hr.dto;

import java.time.LocalDate;

/** Whether payroll has approved tax tables for the current year and the next one. {@code warn} is true when someone needs to act. */
public record TaxYearOutlookResponse(int currentYear, boolean currentReady, int nextYear, boolean nextReady,
                                     LocalDate nextStarts, long daysUntilNextStarts, boolean warn) {}
