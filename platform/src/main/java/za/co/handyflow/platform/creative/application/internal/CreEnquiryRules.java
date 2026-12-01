package za.co.handyflow.platform.creative.application.internal;

import java.util.Set;

/** Which moves an enquiry allows. Pure. NEW can become CONVERTED or LOST; LOST can be reopened to NEW; CONVERTED is final (the job carries on from there). */
public final class CreEnquiryRules {

    private CreEnquiryRules() {}

    public static final Set<String> JOB_TYPES = Set.of("LOGO", "SOCIAL_MEDIA", "VIDEO", "PHOTOGRAPHY", "PRINT", "WEB_DESIGN", "ANIMATION",
            "COPYWRITING", "BRANDING", "ILLUSTRATION", "PACKAGING", "PRESENTATION", "OTHER");

    public static boolean canEdit(String status)    { return "NEW".equals(status); }
    public static boolean canConvert(String status) { return "NEW".equals(status); }
    public static boolean canMarkLost(String status){ return "NEW".equals(status); }
    public static boolean canReopen(String status)  { return "LOST".equals(status); }

    public static boolean validJobType(String t) { return t == null || JOB_TYPES.contains(t); }
}
