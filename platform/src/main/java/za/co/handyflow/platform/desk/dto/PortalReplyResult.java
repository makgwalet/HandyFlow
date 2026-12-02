package za.co.handyflow.platform.desk.dto;

/**
 * What happened to a customer's reply. followUpToken/followUpNumber are set when the old ticket could not be
 * reopened (closed, or resolved too long ago) and a linked follow-up ticket was created instead.
 */
public record PortalReplyResult(boolean reopened, boolean followUpCreated, String followUpToken, String followUpNumber) {
    public static PortalReplyResult plain() { return new PortalReplyResult(false, false, null, null); }
}
