package za.co.handyflow.platform.desk.application.internal;

import za.co.handyflow.platform.shared.TenantId;

import java.util.UUID;

/** Something happened to a ticket that automation rules may react to. Handled only after the change is committed. */
public record DeskAutomationEvent(TenantId tenantId, UUID ticketId, String trigger, String newStatus) {}
