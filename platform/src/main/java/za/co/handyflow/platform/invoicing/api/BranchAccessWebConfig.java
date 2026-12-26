package za.co.handyflow.platform.invoicing.api;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.servlet.HandlerInterceptor;
import org.springframework.web.servlet.config.annotation.InterceptorRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;
import za.co.handyflow.platform.invoicing.application.internal.BranchService;
import za.co.handyflow.platform.shared.TenantContext;

import java.util.Optional;
import java.util.UUID;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * One gate for every address about one invoice or quote: its PDF, sending it, issuing it, taking a payment, and whatever is added later. A person who is limited to
 * branches gets "not found" for a document of another branch. Before, only opening the document and its extras asked.
 */
@Configuration
@RequiredArgsConstructor
public class BranchAccessWebConfig implements WebMvcConfigurer {

    record Document(String table, UUID id) {}

    private static final Pattern ONE = Pattern.compile("/api/v1/invoicing/(invoices|quotes)/([0-9a-fA-F]{8}(?:-[0-9a-fA-F]{4}){3}-[0-9a-fA-F]{12})(?:/.*)?");

    /** Not there in a test of another controller. */
    private final ObjectProvider<BranchService> branches;

    static Optional<Document> documentIn(String path) {
        Matcher m = ONE.matcher(path == null ? "" : path);
        return m.matches() ? Optional.of(new Document(m.group(1), UUID.fromString(m.group(2)))) : Optional.empty();
    }

    @Override
    public void addInterceptors(InterceptorRegistry registry) {
        registry.addInterceptor(new HandlerInterceptor() {
            @Override
            public boolean preHandle(HttpServletRequest request, HttpServletResponse response, Object handler) {
                BranchService service = branches.getIfAvailable();
                // Without a person (a support session, or nobody signed in) the usual rights decide.
                if (service == null || TenantContext.getUserId() == null || TenantContext.isImpersonation()) return true;
                documentIn(request.getRequestURI()).ifPresent(d -> service.requireAccess(TenantContext.getTenantIdAsObject(), TenantContext.getCurrentUserId(), d.table(), d.id(), "invoices".equals(d.table()) ? "Invoice" : "Quote"));
                return true;
            }
        }).addPathPatterns("/api/v1/invoicing/invoices/**", "/api/v1/invoicing/quotes/**");
    }
}
