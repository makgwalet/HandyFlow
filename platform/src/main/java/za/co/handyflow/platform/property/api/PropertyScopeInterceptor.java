package za.co.handyflow.platform.property.api;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import lombok.RequiredArgsConstructor;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import org.springframework.web.servlet.HandlerInterceptor;
import org.springframework.web.servlet.config.annotation.InterceptorRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;
import za.co.handyflow.platform.shared.HandyFlowException;
import za.co.handyflow.platform.shared.TenantContext;

import java.util.List;
import java.util.UUID;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Property scope (PR-8). A staff user with rows in property_user_scope may only open the properties listed there, and the units
 * and leases inside them. A user with no rows sees everything. It checks any address that carries a property, unit or lease id.
 * A list that asks for one property (?propertyId=) is checked too. The unfiltered lists (properties, units, leases, arrears, maintenance) are cut down to the user's properties in their services (PR-19).
 */
@Component
@RequiredArgsConstructor
public class PropertyScopeInterceptor implements HandlerInterceptor {

    private static final Pattern TARGET = Pattern.compile("^/api/v1/property/(properties|units|leases|maintenance)/([0-9a-fA-F-]{36})(?:/|$)");
    private final JdbcTemplate jdbc;

    @Override
    public boolean preHandle(HttpServletRequest req, HttpServletResponse res, Object handler) {
        Matcher m = TARGET.matcher(req.getRequestURI());
        String propertyParam = req.getParameter("propertyId");
        boolean matched = m.find();
        if (!matched && propertyParam == null) return true;
        UUID user, tenant;
        try {
            user = TenantContext.getCurrentUserId();
            tenant = TenantContext.getTenantIdAsObject().getValue();
        } catch (RuntimeException e) {
            return true;   // not a signed-in staff request; the endpoint's own security decides
        }
        if (user == null) return true;
        List<UUID> allowed = jdbc.queryForList("SELECT property_id FROM property_user_scope WHERE tenant_id = ? AND user_id = ?", UUID.class, tenant, user);
        if (allowed.isEmpty()) return true;
        if (propertyParam != null) {
            // A list asked for one property (for example /units?propertyId=...): that property must be one of theirs.
            try {
                if (!allowed.contains(UUID.fromString(propertyParam))) throw new HandyFlowException("You do not have access to this property", HttpStatus.FORBIDDEN, "PROPERTY_SCOPE");
            } catch (IllegalArgumentException e) { /* not an id: the endpoint reports it */ }
        }
        if (!matched) return true;
        UUID id = UUID.fromString(m.group(2));
        String sql = switch (m.group(1)) {
            case "properties" -> "SELECT ? ::uuid";
            case "units" -> "SELECT property_id FROM property_units WHERE id = ? AND tenant_id = ?";
            case "maintenance" -> "SELECT u.property_id FROM maintenance_requests m JOIN leases l ON l.id = m.lease_id JOIN property_units u ON u.id = l.unit_id WHERE m.id = ? AND m.tenant_id = ?";
            default -> "SELECT u.property_id FROM leases l JOIN property_units u ON u.id = l.unit_id WHERE l.id = ? AND l.tenant_id = ?";
        };
        List<UUID> found = m.group(1).equals("properties") ? List.of(id) : jdbc.queryForList(sql, UUID.class, id, tenant);
        if (found.isEmpty()) return true;   // unknown id: the endpoint answers 404
        if (!allowed.contains(found.get(0))) throw new HandyFlowException("You do not have access to this property", HttpStatus.FORBIDDEN, "PROPERTY_SCOPE");
        return true;
    }

    @Configuration
    @RequiredArgsConstructor
    static class Registration implements WebMvcConfigurer {
        private final PropertyScopeInterceptor interceptor;
        @Override public void addInterceptors(InterceptorRegistry registry) {
            registry.addInterceptor(interceptor).addPathPatterns("/api/v1/property/**").excludePathPatterns("/api/v1/property/portal/**");
        }
    }
}
