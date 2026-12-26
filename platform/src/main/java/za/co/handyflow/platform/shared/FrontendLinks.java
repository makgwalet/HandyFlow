package za.co.handyflow.platform.shared;

/** Links in emails. The address of the web app is app.frontend.url (FRONTEND_URL), so that a test server never sends people to production. */
public final class FrontendLinks {

    /** Only for a service that was built by hand, as in a unit test. */
    public static final String DEFAULT = "https://app.handyflow.co.za";

    private FrontendLinks() {}

    /** @param path starts with a slash */
    public static String to(String base, String path) { return (base == null || base.isBlank() ? DEFAULT : base.trim().replaceAll("/+$", "")) + path; }
}
