package za.co.handyflow.platform.security.api;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;

/**
 * Reads the controller source and lists every route that has no {@code @PreAuthorize} (on the method or the class). Plain text reading, so it
 * needs no Spring context and cannot be fooled by a mock. Used by {@link SecurityRouteAuthorisationTest} to keep it true that a new route
 * cannot be added to the Security module without a permission, unless it is named on that test's short, reasoned list.
 */
final class RouteAuthScan {
    private RouteAuthScan() {}

    record Route(String controller, String method, String http, String path) {
        String key() { return controller + "." + method; }
    }

    private static final Pattern CLASS = Pattern.compile("\\n(?:public\\s+)?(?:final\\s+)?class\\s+(\\w+)");
    private static final Pattern MAPPING = Pattern.compile("@(Get|Post|Put|Delete|Patch)Mapping(?:\\(([^)]*)\\))?");
    private static final Pattern SIGNATURE = Pattern.compile("public\\s+[^\\n]*?\\s(\\w+)\\(");
    private static final Pattern FIRST_STRING = Pattern.compile("\"([^\"]*)\"");

    /** Routes with no permission rule, in every {@code *Controller.java} under the folder. */
    static List<Route> unprotected(Path folder) throws IOException {
        List<Route> out = new ArrayList<>();
        try (Stream<Path> files = Files.list(folder)) {
            for (Path f : files.filter(p -> p.getFileName().toString().endsWith("Controller.java")).sorted().toList()) {
                out.addAll(unprotectedIn(Files.readString(f)));
            }
        }
        return out;
    }

    static List<Route> unprotectedIn(String source) {
        List<Route> out = new ArrayList<>();
        Matcher c = CLASS.matcher(source);
        if (!c.find()) return out;
        String head = source.substring(0, c.start() + 1);
        boolean classRule = head.contains("@PreAuthorize");
        Matcher base = Pattern.compile("@RequestMapping\\(\"([^\"]*)\"\\)").matcher(head);
        String prefix = base.find() ? base.group(1) : "";
        String body = source.substring(c.end());
        Matcher m = MAPPING.matcher(body);
        while (m.find()) {
            Matcher sig = SIGNATURE.matcher(body);
            if (!sig.find(m.end())) continue;
            // The method's own annotations lie between the end of the previous method (a closing brace on its own line) and its signature.
            int start = Math.max(0, body.lastIndexOf("\n    }\n", m.start()));
            String region = body.substring(start, sig.start());
            boolean rule = classRule || region.contains("@PreAuthorize");
            if (rule) continue;
            Matcher p = FIRST_STRING.matcher(m.group(2) == null ? "" : m.group(2));
            out.add(new Route(c.group(1), sig.group(1), m.group(1).toUpperCase(), prefix + (p.find() ? p.group(1) : "")));
        }
        return out;
    }
}
