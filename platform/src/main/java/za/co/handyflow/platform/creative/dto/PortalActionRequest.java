package za.co.handyflow.platform.creative.dto;

import jakarta.validation.constraints.Size;

/** The client's answer from the portal: their name (to approve) or what to change (to ask for changes). */
public record PortalActionRequest(@Size(max = 255) String clientName, @Size(max = 255) String clientEmail, @Size(max = 2000) String reason) {}
