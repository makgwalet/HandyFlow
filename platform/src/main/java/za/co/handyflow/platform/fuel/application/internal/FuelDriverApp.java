package za.co.handyflow.platform.fuel.application.internal;

import org.springframework.stereotype.Component;
import za.co.handyflow.platform.shared.WorkerApp;

import java.util.List;
import java.util.Set;

/** The driver's part of the Fuel app. Starting, completing and failing a load and its photos are not here: they go through /sync/fuel-driver ({@link FuelDriverSync}). */
@Component
public class FuelDriverApp implements WorkerApp {

    public static final String KEY = "fuel-driver";

    @Override public String key() { return KEY; }
    @Override public String name() { return "Fuel driver"; }
    @Override public String moduleKey() { return "fuel"; }
    @Override public Set<String> permissions() { return Set.of("FUEL_DRIVER"); }

    @Override
    public List<Route> routes() {
        return List.of(
                new Route("GET", "/api/v1/fuel/driver/loads"),
                new Route("GET", "/api/v1/fuel/driver/loads/{}/arrival-check"),
                new Route("POST", "/api/v1/fuel/driver/loads/{}/arrival-check"),   // decided by the server at that moment, so only with signal
                new Route("GET", "/api/v1/fuel/driver/loads/{}/evidence"),
                new Route("GET", "/api/v1/fuel/driver/evidence/{}/file"),
                new Route("GET", "/api/v1/fuel/me/access"),
                new Route("PUT", "/api/v1/fuel/me/push-token"),
                new Route("DELETE", "/api/v1/fuel/me/push-token"),
                new Route("GET", "/api/v1/fuel/push/preferences"),
                new Route("PUT", "/api/v1/fuel/push/preferences"));
    }
}
