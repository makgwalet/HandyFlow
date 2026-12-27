package za.co.handyflow.platform.shared;

import java.util.List;
import java.util.Set;

/** An app for field workers. A module declares one as a bean without dependencies; everything else about signing in and sending comes from the platform. */
public interface WorkerApp {

    /** An existing endpoint that the app uses as well. {} stands for one ID. */
    record Route(String method, String path) {}

    /** Also in the address, /sync/{key}, and in the token, aud = app:{key}. Never changes. */
    String key();

    String name();

    /** The module that a company needs for it. */
    String moduleKey();

    /** All that a token of this app can carry, whatever else the person may do on the web. */
    Set<String> permissions();

    List<Route> routes();

    default String audience() { return WorkerApps.AUDIENCE + key(); }
}
