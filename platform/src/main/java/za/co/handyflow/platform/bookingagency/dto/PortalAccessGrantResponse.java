package za.co.handyflow.platform.bookingagency.dto;

import java.time.Instant;
import java.util.UUID;

public record PortalAccessGrantResponse(
        UUID id, String inviteEmail, String status, Instant invitedAt, Instant acceptedAt, Instant revokedAt,
        /** WAITING, EXPIRED, ACTIVE or REMOVED. */ String state, Instant inviteExpiresAt, boolean canResend
) {}