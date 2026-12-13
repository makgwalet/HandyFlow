package za.co.handyflow.platform.contracting.application.internal;

import org.springframework.web.util.HtmlUtils;

/** Contracting's own emails (the shared templates file is left alone). Everything typed by a person is escaped. */
final class ContractEmails {
    private ContractEmails() {}

    /** The signing code by email, for a signer with no phone or when the text could not be sent. */
    static String otpEmail(String name, String otp, String contractTitle) {
        String n = HtmlUtils.htmlEscape(name == null ? "" : name);
        String t = HtmlUtils.htmlEscape(contractTitle == null ? "" : contractTitle);
        return "<p>Hello " + n + ",</p><p>Your signing code for <strong>" + t + "</strong> is:</p>"
                + "<p style=\"font-size:24px;font-weight:700;letter-spacing:4px\">" + HtmlUtils.htmlEscape(otp == null ? "" : otp) + "</p>"
                + "<p>It is valid for 10 minutes. Do not share it with anyone.</p>";
    }
}
