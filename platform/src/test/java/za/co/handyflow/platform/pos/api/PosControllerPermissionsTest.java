package za.co.handyflow.platform.pos.api;

import org.junit.jupiter.api.Test;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

import java.lang.reflect.Method;
import java.util.*;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * The permission each POS route needs, written out (phase 1A-11). A change here is a change of who may do what,
 * so it must be made on purpose: edit this table in the same patch and say why in the changelog.
 */
class PosControllerPermissionsTest {

    private static final Map<String, String> EXPECTED = new TreeMap<>(Map.ofEntries(
            Map.entry("GET /summary", "POS_READ"),
            Map.entry("GET /cash-sessions/current", "POS_SELL"),
            Map.entry("GET /cash-sessions", "POS_READ"),
            Map.entry("POST /cash-sessions/open", "POS_SELL"),
            Map.entry("POST /cash-sessions/{id}/close", "POS_SELL"),
            Map.entry("POST /cash-sessions/{id}/repost-journal", "POS_MANAGE"),
            Map.entry("GET /cash-sessions/{id}/z-report", "POS_READ"),
            Map.entry("GET /attention", "POS_MANAGE"),
            Map.entry("POST /cash-sessions/{id}/movements", "POS_SELL"),
            Map.entry("GET /cash-sessions/{id}/movements", "POS_READ"),
            Map.entry("GET /cash-sessions/{id}/reconciliation", "POS_READ"),
            Map.entry("GET /reports/sales-by", "POS_READ"),
            Map.entry("GET /reports/ledger-reconciliation", "POS_MANAGE"),
            Map.entry("GET /reports/untyped-items", "POS_MANAGE"),
            Map.entry("GET /account-invoices", "POS_MANAGE"),
            Map.entry("GET /transactions/{id}/invoice", "POS_MANAGE"),
            Map.entry("POST /transactions/{id}/invoice", "POS_MANAGE"),
            Map.entry("GET /reports/tax-classes", "POS_MANAGE"),
            Map.entry("GET /reports/margin", "POS_MANAGE"),
            Map.entry("POST /sell", "POS_SELL"),
            Map.entry("POST /price-cart", "POS_SELL"),
            Map.entry("GET /transactions", "POS_READ"),
            Map.entry("GET /transactions/{id}", "POS_READ"),
            Map.entry("GET /transactions/{id}/receipt", "POS_READ"),
            Map.entry("GET /transactions/{id}/payments", "POS_READ"),
            Map.entry("POST /transactions/{id}/void", "POS_ADMIN,POS_VOID"),
            Map.entry("POST /transactions/{id}/refund", "POS_MANAGE,POS_REFUND"),
            Map.entry("POST /transactions/{id}/exchange", "POS_SELL,POS_MANAGE,POS_REFUND"),
            Map.entry("GET /customers/search", "POS_SELL"),
            Map.entry("GET /customers/{customerId}/purchases", "POS_READ"),
            Map.entry("GET /barcode/{barcode}", "POS_SELL"),
            Map.entry("GET /stock", "POS_READ"),
            Map.entry("GET /stock/low", "POS_READ"),
            Map.entry("POST /stock", "POS_MANAGE"),
            Map.entry("PUT /stock/{id}", "POS_MANAGE"),
            Map.entry("GET /stock/{id}/movements", "POS_READ"),
            Map.entry("GET /adjustments", "POS_READ"),
            Map.entry("POST /adjustments", "POS_MANAGE"),
            Map.entry("POST /adjustments/{id}/apply", "POS_MANAGE"),
            Map.entry("GET /purchase-orders", "POS_READ"),
            Map.entry("POST /purchase-orders", "POS_MANAGE"),
            Map.entry("POST /purchase-orders/{id}/receive", "POS_MANAGE"),
            Map.entry("GET /settings", "POS_READ"),
            Map.entry("PUT /settings", "POS_MANAGE")));

    private static final Pattern AUTHORITY = Pattern.compile("'([A-Z][A-Z0-9_]*)'");

    private static String authorities(Method m) {
        PreAuthorize pa = m.getAnnotation(PreAuthorize.class);
        if (pa == null) return "(none)";
        Matcher mt = AUTHORITY.matcher(pa.value());
        List<String> out = new ArrayList<>();
        while (mt.find()) out.add(mt.group(1));
        return String.join(",", out);
    }

    private static Optional<String> route(Method m) {
        String path;
        String verb;
        if (m.isAnnotationPresent(GetMapping.class))         { verb = "GET";    path = first(m.getAnnotation(GetMapping.class).value()); }
        else if (m.isAnnotationPresent(PostMapping.class))   { verb = "POST";   path = first(m.getAnnotation(PostMapping.class).value()); }
        else if (m.isAnnotationPresent(PutMapping.class))    { verb = "PUT";    path = first(m.getAnnotation(PutMapping.class).value()); }
        else if (m.isAnnotationPresent(DeleteMapping.class)) { verb = "DELETE"; path = first(m.getAnnotation(DeleteMapping.class).value()); }
        else if (m.isAnnotationPresent(PatchMapping.class))  { verb = "PATCH";  path = first(m.getAnnotation(PatchMapping.class).value()); }
        else return Optional.empty();
        return Optional.of(verb + " " + path);
    }

    private static String first(String[] v) { return v.length == 0 ? "" : v[0]; }

    @Test
    void everyRouteNeedsTheDocumentedPermission_andNoRouteIsMissingFromTheTable() {
        Map<String, String> actual = new TreeMap<>();
        for (Method m : PosController.class.getDeclaredMethods()) {
            route(m).ifPresent(r -> actual.put(r, authorities(m)));
        }
        assertThat(actual).isEqualTo(EXPECTED);
    }

    @Test
    void noRouteIsOpenToEveryoneWhoIsSignedIn() {
        for (Method m : PosController.class.getDeclaredMethods()) {
            if (route(m).isPresent()) assertThat(authorities(m)).as(m.getName()).isNotEqualTo("(none)");
        }
    }
}
