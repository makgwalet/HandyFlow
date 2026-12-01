package za.co.handyflow.platform.crm.dto;

import java.time.Instant;
import java.util.UUID;
import za.co.handyflow.platform.crm.domain.model.WebhookEvent;

/** A message in the outbox that did not get through (or is waiting for another try). */
public record WebhookMessageResponse(UUID id, UUID webhookId, String webhookName, WebhookEvent event, String status, String statusLabel, int attempts,
                                     Integer lastStatusCode, String lastDetail, Instant createdAt, boolean canResend) {}
