package za.co.handyflow.platform.crm.application.internal;

import za.co.handyflow.platform.notifications.application.internal.channel.EmailLinkRules;
import za.co.handyflow.platform.shared.EmailTemplates;

/** The one layout for CRM mail to the business's own users. Pure. */
public final class CrmMail {
    private CrmMail() {}

    /** A CRM email: shared layout, plus a button to a CRM section opened from the site address {@code base}. */
    public static String layout(String base, String heading, String bodyHtml, String buttonLabel, String sectionId) {
        return EmailTemplates.internalMessage(heading, bodyHtml, buttonLabel,
                sectionId == null ? null : EmailLinkRules.absoluteUrl(base, CrmLinks.section(sectionId)));
    }
}
