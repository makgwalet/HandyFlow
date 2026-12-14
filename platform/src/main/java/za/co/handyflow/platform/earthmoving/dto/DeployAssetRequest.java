package za.co.handyflow.platform.earthmoving.dto;

import java.time.LocalDate;

/** Give a siteId (a saved site) or a siteName (typed). A chosen site's customer and project are used unless others are given. */
public record DeployAssetRequest(
        String siteName,
        String clientName,
        String contactName,
        String contactPhone,
        LocalDate startDate,
        LocalDate expectedEndDate,
        String notes,
        java.util.UUID siteId,
        java.util.UUID customerId,
        java.util.UUID projectId,
        java.util.UUID contractId,
        /** The day the machine really went on hire, when that is not today (delivered earlier than it was captured). At most 14 days back. */
        LocalDate onHireDate,
        /** Charge the machine's own day cost to this budget line of the project when the deployment ends. Needs projectId. */
        java.util.UUID projectBudgetLineId
) {
    public DeployAssetRequest(String siteName, String clientName, String contactName, String contactPhone,
                              LocalDate startDate, LocalDate expectedEndDate, String notes,
                              java.util.UUID siteId, java.util.UUID customerId, java.util.UUID projectId, java.util.UUID contractId,
                              LocalDate onHireDate) {
        this(siteName, clientName, contactName, contactPhone, startDate, expectedEndDate, notes, siteId, customerId, projectId, contractId, onHireDate, null);
    }

    public DeployAssetRequest(String siteName, String clientName, String contactName, String contactPhone,
                              LocalDate startDate, LocalDate expectedEndDate, String notes,
                              java.util.UUID siteId, java.util.UUID customerId, java.util.UUID projectId, java.util.UUID contractId) {
        this(siteName, clientName, contactName, contactPhone, startDate, expectedEndDate, notes, siteId, customerId, projectId, contractId, null, null);
    }

    public DeployAssetRequest(String siteName, String clientName, String contactName, String contactPhone,
                              LocalDate startDate, LocalDate expectedEndDate, String notes) {
        this(siteName, clientName, contactName, contactPhone, startDate, expectedEndDate, notes, null, null, null, null, null, null);
    }

    public DeployAssetRequest(String siteName, String clientName, String contactName, String contactPhone,
                              LocalDate startDate, LocalDate expectedEndDate, String notes,
                              java.util.UUID siteId, java.util.UUID customerId, java.util.UUID projectId) {
        this(siteName, clientName, contactName, contactPhone, startDate, expectedEndDate, notes, siteId, customerId, projectId, null, null, null);
    }
}