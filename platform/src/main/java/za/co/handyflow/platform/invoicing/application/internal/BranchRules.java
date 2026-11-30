package za.co.handyflow.platform.invoicing.application.internal;

import java.util.Collection;
import java.util.Locale;
import java.util.UUID;

/** Rules for branches and who may use them. Pure. */
public final class BranchRules {

    private BranchRules() {}

    public static String cleanCode(String s) {
        return s == null ? null : s.trim().toUpperCase(Locale.ROOT);
    }

    public static String codeProblem(String code) {
        if (code == null || !code.matches("[A-Z0-9]{1,6}")) return "The branch code must be 1 to 6 letters or digits, for example JHB.";
        return null;
    }

    public static String nameProblem(String name) {
        if (name == null || name.isBlank()) return "The branch needs a name.";
        if (name.trim().length() > 100) return "The branch name can be at most 100 characters.";
        return null;
    }

    /**
     * Whether a person may use or see a branch. {@code allowed} is the branches they are limited to: null or empty means they are not
     * limited and may use every branch. A document with no branch is the company's main series, visible to everyone who is not limited.
     */
    public static boolean mayUse(Collection<UUID> allowed, UUID branchId) {
        if (allowed == null || allowed.isEmpty()) return true;
        return branchId != null && allowed.contains(branchId);
    }

    /** Null when the person may pick this branch for a new document, otherwise why not. */
    public static String pickProblem(Collection<UUID> allowed, boolean exists, boolean active, UUID branchId) {
        if (!exists) return "That branch does not exist.";
        if (!active) return "That branch is switched off.";
        if (!mayUse(allowed, branchId)) return "You are not assigned to that branch.";
        return null;
    }
}
