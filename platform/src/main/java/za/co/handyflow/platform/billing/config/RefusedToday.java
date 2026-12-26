package za.co.handyflow.platform.billing.config;

/** Whether a company without the module is refused today. False while the module is only reported. */
public interface RefusedToday {
    boolean test(String moduleKey);
}
