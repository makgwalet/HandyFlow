package za.co.handyflow.platform.identity.onboarding;

import za.co.handyflow.platform.identity.onboarding.SizeBand.Journey;

import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static za.co.handyflow.platform.identity.onboarding.SetupStep.Need.*;

/**
 * The steps of the setup checklist that are not a module's own, with who gets which. One row of the table "Which steps apply to whom" in tab 2 each.
 * What a person did when they signed up is not repeated here. A step that appears only when it is needed ("later" in the table) is not on the list
 * either: the notice about an unverified address, and Billing for the card.
 */
public enum SetupStep {
    //            sole     small    medium   enterprise
    VERIFY_EMAIL (NO,      MUST,    MUST,    MUST,    "Confirm your email address", "Needed before you invite people, send documents to customers or pay.", "/profile", null, false),
    BUSINESS_DETAILS(NO,   OFFERED, MUST,    MUST,    "Add your business details", "Address, VAT number and phone, as they are printed on your documents.", "/settings", "SETTINGS_MANAGE", true),
    LOGO         (NO,      OFFERED, OFFERED, OFFERED, "Add your logo", "It goes on quotes, invoices and other documents.", "/settings", "SETTINGS_MANAGE", true),
    BRANCHES     (NO,      OFFERED, MUST,    MUST,    "Add your branches", "Skip this if everyone works from one place.", "/settings", "SETTINGS_MANAGE", true),
    DEPARTMENTS  (NO,      OFFERED, MUST,    MUST,    "Decide on your departments", "Use the same names when you invite or import people.", "/settings?tab=team", "USER_UPDATE", true),
    ROLES        (NO,      MUST,    MUST,    MUST,    "Choose roles from the templates", "A role decides what a person may see and do.", "/settings?tab=team", "ROLE_MANAGE", true),
    INVITE_TEAM  (NO,      MUST,    OFFERED, NO,      "Invite your team", "Each person gets an email with a link.", "/settings?tab=team", "USER_INVITE", true),
    IMPORT_PEOPLE(NO,      OFFERED, MUST,    MUST,    "Import people from a file", "Check the file first. Nobody is invited until you say so.", "/settings/people-import", "USER_INVITE", true),
    APPROVAL_RULES(NO,     OFFERED, MUST,    MUST,    "Set approval rules", "Who must agree before money is spent.", "/settings", "APPROVALS_MANAGE", true),
    BANK_ACCOUNT (NO,      OFFERED, OFFERED, OFFERED, "Add your bank account", "Printed on invoices, so that customers can pay you.", "/settings", "SETTINGS_MANAGE", true),
    OPENING_BALANCES(NO,   OFFERED, OFFERED, MUST,    "Bring in what customers owe you", "Opening balances from the system you used before.", "/settings", "SETTINGS_MANAGE", true),
    SINGLE_SIGN_ON(NO,     NO,      OFFERED, MUST,    "Connect single sign-on", "People sign in with the company account they already have. HandyFlow helps you with this one.", "/settings?tab=team", "SETTINGS_MANAGE", true),
    SETUP_CALL   (NO,      NO,      NO,      OFFERED, "Plan the setup with HandyFlow", "Structure, data from your old system, a test company and training.", "/settings", "SETTINGS_MANAGE", true),
    TWO_FACTOR   (OFFERED, MUST,    MUST,    MUST,    "Turn on two-step sign-in", "A code from an app on your phone, next to your password.", "/profile", null, false);

    public enum Need { MUST, OFFERED, NO }

    private final Need[] byJourney;
    public final String title, why, path;
    /** Who may do it; null: everyone, for themselves. */
    public final String permission;
    /** Signing in later asks for the others anyway, so putting them off here would mislead. */
    public final boolean canSkip;

    SetupStep(Need sole, Need small, Need medium, Need enterprise, String title, String why, String path, String permission, boolean canSkip) {
        this.byJourney = new Need[]{sole, small, medium, enterprise};
        this.title = title;
        this.why = why;
        this.path = path;
        this.permission = permission;
        this.canSkip = canSkip;
    }

    public Need need(Journey journey) { return byJourney[journey.ordinal()]; }

    /** The key on the checklist of a module's first task. */
    public static String moduleKey(String module) { return "MODULE:" + module; }

    /** What goes on the list, in the order it is shown: the first task of each module, then the company's own steps. */
    public static Map<String, Need> plan(SizeBand band, List<String> modules) {
        Map<String, Need> out = new LinkedHashMap<>();
        modules.forEach(m -> out.put(moduleKey(m), MUST));
        Arrays.stream(values()).filter(s -> s.need(band.journey()) != NO).forEach(s -> out.put(s.name(), s.need(band.journey())));
        return out;
    }
}
