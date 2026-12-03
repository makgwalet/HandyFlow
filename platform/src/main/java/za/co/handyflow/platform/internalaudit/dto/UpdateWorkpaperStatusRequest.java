package za.co.handyflow.platform.internalaudit.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

// status: PREPARE | REVIEW | SIGN_OFF | REOPEN -- an action, not a raw
// status string, matching AuditWorkpaperFile's own domain methods
// (markPrepared/markReviewed/signOff/reopen) rather than letting the
// caller set reviewStatus to an arbitrary value directly.
// reason: only used to record a separation-of-duties exception on REVIEW or SIGN_OFF (audit administrators only).
public record UpdateWorkpaperStatusRequest(@NotBlank String action, @Size(max = 300) String reason) {}
