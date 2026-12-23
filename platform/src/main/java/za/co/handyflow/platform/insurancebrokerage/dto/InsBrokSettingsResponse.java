package za.co.handyflow.platform.insurancebrokerage.dto;

import java.math.BigDecimal;

public record InsBrokSettingsResponse(BigDecimal vatRatePct, boolean clientInvoiceOnActivation, boolean adviserScopeOn, int unassignedClients, boolean creditOnCancel) {}
