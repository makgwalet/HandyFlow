package za.co.handyflow.platform.fleet.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/** Where to send a purchase order. The address is typed each time; Fleet does not keep supplier addresses. */
public record EmailPurchaseOrderRequest(@NotBlank @Size(max = 254) String to) {}
