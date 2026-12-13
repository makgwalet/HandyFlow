package za.co.handyflow.platform.contracting.domain.model;

/**
 * Where a signer's one-time code goes. SMS when they have a phone; email when they have no phone, or when the text could not be sent.
 * A signer with neither cannot be sent a code at all (the sender is told to add one). Nothing here sends anything.
 */
public final class OtpChannelRules {
    private OtpChannelRules() {}

    public enum Channel { SMS, EMAIL, NONE }

    public static Channel first(String phone, String email) {
        if (phone != null && !phone.isBlank()) return Channel.SMS;
        if (email != null && !email.isBlank()) return Channel.EMAIL;
        return Channel.NONE;
    }

    /** After a text was tried: fall back to email only if the text failed and an address exists. */
    public static boolean emailFallback(boolean smsSent, String email) {
        return !smsSent && email != null && !email.isBlank();
    }

    /** "t***@acme.co.za": enough for a signer to recognise their address, not enough to read someone else's. */
    public static String maskEmail(String email) {
        if (email == null || email.isBlank()) return null;
        int at = email.indexOf('@');
        if (at < 1) return "***";
        return email.charAt(0) + "***" + email.substring(at);
    }
}
