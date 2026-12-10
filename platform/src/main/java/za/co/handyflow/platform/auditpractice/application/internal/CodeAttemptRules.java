package za.co.handyflow.platform.auditpractice.application.internal;

/** How many wrong link codes a tenant may try within the window before it must wait. Pure, so tested without Spring or a database. */
public final class CodeAttemptRules {
    private CodeAttemptRules() {}

    public static final int MAX_FAILURES = 10;
    public static final int WINDOW_MINUTES = 60;

    public static boolean blocked(int failuresInWindow) { return failuresInWindow >= MAX_FAILURES; }

    public static String message() {
        return "Too many codes were not accepted. Please wait up to an hour and try again";
    }
}
