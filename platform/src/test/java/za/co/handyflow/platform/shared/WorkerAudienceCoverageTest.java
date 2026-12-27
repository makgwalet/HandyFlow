package za.co.handyflow.platform.shared;

import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.context.annotation.ClassPathScanningCandidateComponentProvider;
import org.springframework.core.annotation.AnnotatedElementUtils;
import org.springframework.core.type.filter.AnnotationTypeFilter;
import org.springframework.core.type.filter.AssignableTypeFilter;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestMethod;
import org.springframework.web.bind.annotation.RestController;

import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.TreeSet;
import java.util.stream.Collectors;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Walks every endpoint of the application, read from the controllers themselves, with the token of each app and with one of the web. A new endpoint is closed to field
 * workers without anybody having to think of it; opening one means changing the list below, where a reviewer sees it.
 */
class WorkerAudienceCoverageTest {

    private record Endpoint(String controller, String verb, String path, String guard) {
        String url() { return path.replaceAll("\\{[^/]*}", "7b0c1f6e-3f0f-4b7e-9d53-0f3a6f0a1b11"); }
        @Override public String toString() { return verb + " " + path; }
    }

    /** All that a phone of a field worker can reach besides signing in. */
    private static final Set<String> OPEN = new TreeSet<>(Set.of(
            "POST /api/v1/sync/{app}/batches", "POST /api/v1/sync/{app}/files", "POST /api/v1/worker/pin", "POST /api/v1/worker/sign-out",
            "GET /api/v1/fuel/driver/loads", "GET /api/v1/fuel/driver/loads/{id}/arrival-check", "POST /api/v1/fuel/driver/loads/{id}/arrival-check",
            "GET /api/v1/fuel/driver/loads/{id}/evidence", "GET /api/v1/fuel/driver/evidence/{id}/file", "GET /api/v1/fuel/me/access",
            "PUT /api/v1/fuel/me/push-token", "DELETE /api/v1/fuel/me/push-token", "GET /api/v1/fuel/push/preferences", "PUT /api/v1/fuel/push/preferences"));

    private static final List<Endpoint> ENDPOINTS = new ArrayList<>();
    private static WorkerApps apps;

    @BeforeAll static void read() throws Exception {
        var scanner = new ClassPathScanningCandidateComponentProvider(false);
        scanner.addIncludeFilter(new AnnotationTypeFilter(RestController.class));
        for (var d : scanner.findCandidateComponents("za.co.handyflow.platform")) {
            Class<?> c = Class.forName(d.getBeanClassName(), false, WorkerAudienceCoverageTest.class.getClassLoader());
            RequestMapping base = AnnotatedElementUtils.findMergedAnnotation(c, RequestMapping.class);
            for (Method m : c.getDeclaredMethods()) {
                RequestMapping on = AnnotatedElementUtils.findMergedAnnotation(m, RequestMapping.class);
                if (on == null) continue;
                PreAuthorize guard = m.getAnnotation(PreAuthorize.class) != null ? m.getAnnotation(PreAuthorize.class) : c.getAnnotation(PreAuthorize.class);
                for (String b : paths(base)) for (String p : paths(on)) for (RequestMethod v : on.method().length == 0 ? RequestMethod.values() : on.method()) {
                    String path = ("/" + b + "/" + p).replaceAll("/+", "/");
                    ENDPOINTS.add(new Endpoint(c.getSimpleName(), v.name(), path.length() > 1 && path.endsWith("/") ? path.substring(0, path.length() - 1) : path, guard == null ? "" : guard.value()));
                }
            }
        }
        // Every app that exists, without anybody listing it here. An app that a test makes is not one of them.
        var beans = new ClassPathScanningCandidateComponentProvider(false);
        beans.addIncludeFilter(new AssignableTypeFilter(WorkerApp.class));
        List<WorkerApp> all = new ArrayList<>();
        for (var d : beans.findCandidateComponents("za.co.handyflow.platform")) {
            Class<?> c = Class.forName(d.getBeanClassName());
            if (!c.isAnnotationPresent(org.springframework.stereotype.Component.class)) continue;
            var k = c.getDeclaredConstructor(); k.setAccessible(true); all.add((WorkerApp) k.newInstance());
        }
        apps = new WorkerApps(all);
    }

    private static String[] paths(RequestMapping m) { return m == null || m.path().length == 0 ? new String[]{""} : m.path(); }

    private static String url(WorkerApp a, Endpoint e) { return e.path().replace("{app}", a.key()).replaceAll("\\{[^/]*}", "7b0c1f6e-3f0f-4b7e-9d53-0f3a6f0a1b11"); }

    @Test @DisplayName("The token of an app opens the endpoints on the list and no other")
    void onlyTheList() {
        assertThat(ENDPOINTS).hasSizeGreaterThan(7000);
        assertThat(apps.all()).isNotEmpty();
        Set<String> open = new TreeSet<>();
        for (WorkerApp a : apps.all()) for (Endpoint e : ENDPOINTS) if (apps.opens(a.audience(), false, e.verb(), url(a, e))) open.add(e.toString());
        assertThat(open).isEqualTo(OPEN);
    }

    @Test @DisplayName("A token that may only send opens nothing but sending")
    void sendOnly() {
        for (WorkerApp a : apps.all())
            assertThat(ENDPOINTS.stream().filter(e -> apps.opens(a.audience(), true, e.verb(), url(a, e))).map(Endpoint::toString).collect(Collectors.toCollection(TreeSet::new)))
                    .containsExactly("POST /api/v1/sync/{app}/batches", "POST /api/v1/sync/{app}/files");
    }

    @Test @DisplayName("A token of the web opens everything except what only an app needs")
    void web() {
        for (String audience : new String[]{WorkerApps.WEB, null})
            assertThat(ENDPOINTS.stream().filter(e -> !apps.opens(audience, false, e.verb(), e.url())).map(Endpoint::toString).collect(Collectors.toCollection(TreeSet::new)))
                    .containsExactly("POST /api/v1/sync/{app}/batches", "POST /api/v1/sync/{app}/files", "POST /api/v1/worker/pin", "POST /api/v1/worker/sign-out");
    }

    @Test @DisplayName("No app opens the address of another, and an unknown audience opens nothing")
    void others() {
        for (Endpoint e : ENDPOINTS) for (String audience : new String[]{"app:unknown", "app:", "portal", "admin", "?"}) assertThat(apps.opens(audience, false, e.verb(), e.url())).as(audience + " " + e).isFalse();
        for (WorkerApp a : apps.all()) assertThat(apps.opens(a.audience(), false, "POST", "/api/v1/sync/another/batches")).isFalse();
    }

    @Test @DisplayName("Every address an app lists exists, and is guarded by a right that its token can carry")
    void routesAreReal() {
        for (WorkerApp a : apps.all()) for (WorkerApp.Route r : a.routes()) {
            List<Endpoint> hit = ENDPOINTS.stream().filter(e -> e.verb().equals(r.method()) && e.path().replaceAll("\\{[^/]*}", "{}").equals(r.path())).toList();
            assertThat(hit).as(a.key() + " lists " + r.method() + " " + r.path()).hasSize(1);
            assertThat(a.permissions()).as(hit.get(0) + " is guarded by " + hit.get(0).guard()).anyMatch(p -> hit.get(0).guard().contains("'" + p + "'"));
        }
    }

    @Test @DisplayName("What only an app needs also asks for the mark that only the token of an app gets, in case an address is written in an unusual way")
    void secondLock() {
        for (Endpoint e : ENDPOINTS) if (WorkerApps.onlyForApps(e.path())) assertThat(e.guard()).as(e.toString()).contains("WORKER_APP");
    }
}
