package za.co.handyflow.platform.bookingagency.dto;

import java.time.Instant;
import java.util.UUID;

public record AgencyMessageResponse(UUID id, UUID clientId, String callerName, String callerPhone, String callerEmail, String body, String urgency,
                                    String status, String takenByName, Instant takenAt, Instant emailedAt, Instant readAt, String readBy,
                                    int nudgeCount, Instant closedAt, String closedByName) {}
