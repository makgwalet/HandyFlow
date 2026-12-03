package za.co.handyflow.platform.accountant.application.internal;

import java.util.Collection;

/** Naming rules for branches. Pure, so it is tested without Spring. */
public final class BranchRules {
    private BranchRules() {}

    public static final int MAX_NAME = 120, MAX_CODE = 10, MAX_CITY = 100;

    public static String nameProblem(String name, Collection<String> otherNames) {
        if (name == null || name.trim().isEmpty()) return "Give the branch a name";
        String n = name.trim();
        if (n.length() > MAX_NAME) return "Keep the name to " + MAX_NAME + " characters";
        for (String o : otherNames) if (o != null && o.trim().equalsIgnoreCase(n)) return "A branch called \"" + o.trim() + "\" already exists";
        return null;
    }

    /** A short code such as JHB or CPT: letters and digits only, optional. */
    public static String codeProblem(String code, Collection<String> otherCodes) {
        if (code == null || code.isBlank()) return null;
        String c = code.trim();
        if (c.length() > MAX_CODE) return "Keep the code to " + MAX_CODE + " characters";
        if (!c.matches("[A-Za-z0-9]+")) return "Use letters and numbers only in the code";
        for (String o : otherCodes) if (o != null && o.trim().equalsIgnoreCase(c)) return "The code " + c.toUpperCase() + " is already used by another branch";
        return null;
    }

    public static String cityProblem(String city) {
        return city != null && city.trim().length() > MAX_CITY ? "Keep the city to " + MAX_CITY + " characters" : null;
    }

    /** A branch can be deleted only when no client is in it, whether or not the caller can see that client. */
    public static String deleteProblem(long clients) {
        return clients > 0 ? "This branch still has " + clients + (clients == 1 ? " client" : " clients") + ". Move them to another branch first" : null;
    }

    /** A client cannot be put into a branch that has been switched off. */
    public static String assignProblem(boolean branchActive) {
        return branchActive ? null : "This branch is switched off. Switch it on or choose another branch";
    }
}
