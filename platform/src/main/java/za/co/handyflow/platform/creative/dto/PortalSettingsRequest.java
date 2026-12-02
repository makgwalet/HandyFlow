package za.co.handyflow.platform.creative.dto;

/**
 * Making or changing a client link. {@code days} is how long it works from now (1 to 365, 30 when empty on a new link; on a change, empty keeps the
 * current expiry). {@code allowActions}: the client may approve a proof or ask for changes from the page. {@code showComments}: the comment history is shown.
 */
public record PortalSettingsRequest(Integer days, Boolean allowActions, Boolean showComments) {}
