package za.co.handyflow.platform.shared;

import org.springframework.stereotype.Component;

import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.TreeMap;
import java.util.regex.Pattern;

/**
 * Which token opens which address. Every address takes tokens of the web, except those only an app needs; a token of an app opens the addresses of that app and nothing
 * else. So a new endpoint is closed to workers until an app lists it. WorkerAudienceCoverageTest reads every controller and holds this to it.
 */
@Component
public class WorkerApps {

    public static final String WEB = "web", AUDIENCE = "app:";
    /** Given by the filter to a token of an app: all of the app, or only sending what was already saved. Not in the permissions catalogue, so no role can give them. */
    public static final String APP_AUTHORITY = "WORKER_APP", SEND_AUTHORITY = "WORKER_SEND";

    private static final String SYNC = "/api/v1/sync/", SELF = "/api/v1/worker/";

    private record Compiled(WorkerApp app, List<Map.Entry<String, Pattern>> routes) {}

    private final Map<String, Compiled> apps = new TreeMap<>();

    public WorkerApps(List<WorkerApp> all) {
        for (WorkerApp a : all) {
            if (!a.key().matches("[a-z][a-z0-9-]{1,28}")) throw new IllegalStateException("Not a key for an app: " + a.key());
            var routes = a.routes().stream().map(r -> Map.entry(r.method(), Pattern.compile(Pattern.quote(r.path()).replace("{}", "\\E[^/]+\\Q")))).toList();
            if (apps.put(a.key(), new Compiled(a, routes)) != null) throw new IllegalStateException("Two apps are called " + a.key());
        }
    }

    public List<WorkerApp> all() { return apps.values().stream().map(Compiled::app).toList(); }

    public Optional<WorkerApp> find(String key) { return Optional.ofNullable(apps.get(key == null ? "" : key)).map(Compiled::app); }

    public static boolean isApp(String audience) { return audience != null && audience.startsWith(AUDIENCE); }

    /** Addresses that a token of the web does not open. */
    public static boolean onlyForApps(String path) { return path.startsWith(SYNC) || path.startsWith(SELF); }

    /**
     * @param audience aud of the token; null for one from before it existed, which is one of the web
     * @param sendOnly the token may only send what was saved on the phone
     */
    public boolean opens(String audience, boolean sendOnly, String method, String path) {
        if (audience == null || WEB.equals(audience)) return !onlyForApps(path);
        if (!isApp(audience)) return false;
        String key = audience.substring(AUDIENCE.length());
        Compiled c = apps.get(key);
        if (c == null) return false;
        if (path.equals(SYNC + key + "/batches") || path.equals(SYNC + key + "/files")) return "POST".equals(method);
        if (sendOnly) return false;
        return path.startsWith(SELF) || c.routes().stream().anyMatch(r -> r.getKey().equals(method) && r.getValue().matcher(path).matches());
    }
}
