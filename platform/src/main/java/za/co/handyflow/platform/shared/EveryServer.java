package za.co.handyflow.platform.shared;

import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/** On a scheduled method that must run on every server and so takes no {@link SchedulerLease}. Only for work on what this server itself holds in memory. */
@Target(ElementType.METHOD)
@Retention(RetentionPolicy.RUNTIME)
public @interface EveryServer {
    /** Why one server doing it is not enough. */
    String value();
}
