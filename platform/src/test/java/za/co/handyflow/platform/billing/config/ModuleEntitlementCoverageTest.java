package za.co.handyflow.platform.billing.config;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.config.BeanDefinition;
import org.springframework.beans.factory.support.StaticListableBeanFactory;
import org.springframework.context.annotation.ClassPathScanningCandidateComponentProvider;
import org.springframework.core.annotation.AnnotatedElementUtils;
import org.springframework.core.type.filter.AnnotationTypeFilter;
import org.springframework.http.HttpMethod;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestMethod;
import org.springframework.web.bind.annotation.RestController;
import za.co.handyflow.platform.billing.EntitlementSamples;
import za.co.handyflow.platform.billing.FeatureGuard;
import za.co.handyflow.platform.billing.ReadOnlyAllowList;
import za.co.handyflow.platform.shared.EntitlementSnapshot;
import za.co.handyflow.platform.shared.GlobalExceptionHandler;
import za.co.handyflow.platform.shared.TenantContext;

import java.io.IOException;
import java.lang.reflect.Method;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.TreeSet;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.request;

/** Walks every endpoint in the application, read from the controllers themselves, so a new controller cannot be forgotten. */
class ModuleEntitlementCoverageTest {

    private record Endpoint(String controller, String method, String path) {
        String url() { return path.replaceAll("\\{[^/]*}", "1"); }
    }

    private static final List<Endpoint> ENDPOINTS = new ArrayList<>();

    @BeforeAll static void readEveryController() throws ClassNotFoundException {
        var scanner = new ClassPathScanningCandidateComponentProvider(false);
        scanner.addIncludeFilter(new AnnotationTypeFilter(RestController.class));
        for (BeanDefinition d : scanner.findCandidateComponents("za.co.handyflow.platform")) {
            Class<?> c = Class.forName(d.getBeanClassName(), false, ModuleEntitlementCoverageTest.class.getClassLoader());
            RequestMapping base = AnnotatedElementUtils.findMergedAnnotation(c, RequestMapping.class);
            for (Method m : c.getDeclaredMethods()) {
                RequestMapping on = AnnotatedElementUtils.findMergedAnnotation(m, RequestMapping.class);
                if (on == null) continue;
                for (String b : paths(base)) for (String p : paths(on)) {
                    String path = ("/" + b + "/" + p).replaceAll("/+", "/");
                    if (path.length() > 1 && path.endsWith("/")) path = path.substring(0, path.length() - 1);
                    for (RequestMethod verb : on.method().length == 0 ? new RequestMethod[] {RequestMethod.GET} : on.method())
                        ENDPOINTS.add(new Endpoint(c.getSimpleName(), verb.name(), path));
                }
            }
        }
    }

    private static String[] paths(RequestMapping m) { return m == null || m.path().length == 0 ? new String[] {""} : m.path(); }

    @AfterEach void clear() { TenantContext.clear(); }

    @Test @DisplayName("Every controller belongs to a module or is a named shared service")
    void everyControllerIsClassified() {
        assertThat(ENDPOINTS).hasSizeGreaterThan(7000);
        Set<String> unknown = ENDPOINTS.stream().filter(e -> e.path().startsWith("/api/"))
                .filter(e -> ModuleEntitlementPaths.moduleFor(e.url()).isEmpty() && !ModuleEntitlementPaths.shared(e.url()))
                .map(e -> e.controller() + " " + e.path()).collect(Collectors.toCollection(TreeSet::new));
        assertThat(unknown).as("add the prefix to ModuleEntitlementPaths, as a module or as a shared service").isEmpty();
    }

    @Test @DisplayName("A company with no modules gets 403 on every endpoint of every sellable module, once it is enforced")
    void withoutAModuleEveryControllerAnswers403() throws Exception {
        EntitlementSnapshot nothing = EntitlementSamples.company(EntitlementSamples.active());
        StaticListableBeanFactory beans = new StaticListableBeanFactory();
        beans.addBean("featureGuard", new FeatureGuard(t -> nothing, EntitlementSamples.ALL_ON));
        MockMvc mvc = MockMvcBuilders.standaloneSetup(new AnyEndpoint()).setControllerAdvice(new GlobalExceptionHandler())
                .addInterceptors(new ModuleEntitlementInterceptor(beans.getBeanProvider(FeatureGuard.class), new EntitlementMode(true, ""))).build();
        TenantContext.setTenantId(EntitlementSamples.TENANT.toString());

        Set<String> controllers = new TreeSet<>(), wrong = new TreeSet<>();
        for (Endpoint e : ENDPOINTS) {
            String module = ModuleEntitlementPaths.moduleFor(e.url()).orElse(null);
            if (module == null) continue;
            int status = mvc.perform(request(HttpMethod.valueOf(e.method()), e.url())).andReturn().getResponse().getStatus();
            int expected = ModuleEntitlementPaths.enforceable(module) ? 403 : 200;   // projects, ap and auditor have no catalogue row yet
            controllers.add(e.controller());
            if (status != expected) wrong.add(status + " " + e);
        }
        assertThat(wrong).isEmpty();
        assertThat(controllers).hasSizeGreaterThan(400);
    }

    @Test @DisplayName("Every line of the read-only list is a real endpoint")
    void theReadOnlyListIsReal() {
        Set<String> real = ENDPOINTS.stream().map(e -> e.method() + " " + e.path().replaceAll("\\{[^/]*}", "{}")).collect(Collectors.toSet());
        assertThat(ReadOnlyAllowList.entries().stream().map(e -> e.method() + " " + e.path())).allMatch(real::contains);
    }

    @Test @DisplayName("GUARDED_IN_CODE lists exactly the sold modules whose own controllers ask FeatureGuard")
    void guardedInCodeIsTrue() throws IOException {
        Pattern call = Pattern.compile("requireModule\\(\"([^\"]+)\"\\)"), base = Pattern.compile("@RequestMapping\\(\\s*(?:value\\s*=\\s*|path\\s*=\\s*)?\"([^\"]+)\"");
        Set<String> found = new TreeSet<>(Set.of("clinic"));   // ClinicModuleGuardConfig
        try (Stream<Path> files = Files.walk(Path.of("src/main/java/za/co/handyflow/platform"))) {
            for (Path f : files.filter(p -> p.toString().endsWith("Controller.java")).toList()) {
                String s = Files.readString(f);
                Matcher b = base.matcher(s);
                String own = b.find() ? ModuleEntitlementPaths.moduleFor(b.group(1)).orElse(null) : null;
                for (Matcher m = call.matcher(s); m.find(); ) if (m.group(1).equals(own)) found.add(own);
            }
        }
        found.removeAll(Set.of("crm", "invoicing", "catalogue"));   // free core has its own rule
        assertThat(ModuleEntitlementPaths.GUARDED_IN_CODE).containsExactlyInAnyOrderElementsOf(found);
    }

    @RestController
    static class AnyEndpoint {
        @RequestMapping("/**") String ok() { return "ok"; }
    }
}
