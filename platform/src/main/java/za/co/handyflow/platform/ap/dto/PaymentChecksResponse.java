package za.co.handyflow.platform.ap.dto;

import java.util.List;

/**
 * The stricter payment checks of a company.
 *
 * @param everyone                 on for every company; nothing to switch
 * @param suppliersWithoutDetails  suppliers that are owed money now and have no bank details, so they could not be paid with the checks on
 * @param suppliersToCheck         the same, with bank details that wait for a second person
 * @param approvers                how many people can approve bills
 * @param payers                   how many people can pay
 */
public record PaymentChecksResponse(boolean on, boolean everyone, List<String> suppliersWithoutDetails, List<String> suppliersToCheck, int approvers, int payers) {}
