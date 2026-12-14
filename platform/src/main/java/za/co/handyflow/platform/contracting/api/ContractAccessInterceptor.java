package za.co.handyflow.platform.contracting.api;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.context.annotation.Lazy;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import org.springframework.web.servlet.HandlerInterceptor;
import za.co.handyflow.platform.contracting.application.internal.ContractApprovalService;
import za.co.handyflow.platform.contracting.application.internal.ContractConfidentiality;
import za.co.handyflow.platform.contracting.application.internal.ContractFeatures;
import za.co.handyflow.platform.contracting.domain.model.ContractFeatureRules;
import za.co.handyflow.platform.contracting.domain.model.ContractFeatureRules.Feature;
import za.co.handyflow.platform.shared.HandyFlowException;
import za.co.handyflow.platform.shared.TenantContext;
import za.co.handyflow.platform.shared.TenantId;

import java.util.UUID;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * One check in front of every /api/v1/contracts/{contractId}/** route: a confidential contract is answered with 404 (exactly as a
 * missing one) to anyone who is not its creator, named on it, or holding CONTRACTS_CONFIDENTIAL. Routes that do not carry a
 * contract id in the first path segment (templates, clauses, approvals ...) pass through.
 */
@Component
public class ContractAccessInterceptor implements HandlerInterceptor {

    private static final Pattern ROUTE = Pattern.compile("^/api/v1/contracts/([0-9a-fA-F]{8}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{12})(/.*)?$");

    private static final String UUID_RE = "[0-9a-fA-F]{8}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{12}";
    private static final Pattern OBLIGATION = Pattern.compile("^/api/v1/contracts/obligations/(" + UUID_RE + ")(/.*)?$");
    private static final Pattern APPROVAL = Pattern.compile("^/api/v1/contracts/approvals/(" + UUID_RE + ")(/.*)?$");

    private final ContractConfidentiality confidentiality;
    private final ContractApprovalService approvals;
    private final ContractFeatures features;

    /** Lazy so a controller slice test, which does not contain the service, still loads. */
    public ContractAccessInterceptor(@Lazy ContractConfidentiality confidentiality, @Lazy ContractFeatures features, @Lazy ContractApprovalService approvals) {
        this.confidentiality = confidentiality;
        this.approvals = approvals;
        this.features = features;
    }

    @Override
    public boolean preHandle(HttpServletRequest request, HttpServletResponse response, Object handler) {
        if ("OPTIONS".equalsIgnoreCase(request.getMethod())) return true;
        String tenant = TenantContext.getTenantId();
        String user = TenantContext.getUserId();
        if (tenant == null || user == null) return true;      // not a signed-in person: the security chain decides

        String path = request.getRequestURI();
        String ctx = request.getContextPath();
        if (ctx != null && !ctx.isEmpty() && path.startsWith(ctx)) path = path.substring(ctx.length());
        Feature needed = ContractFeatureRules.featureFor(path);
        if (needed != null && !features.enabled(TenantId.of(UUID.fromString(tenant)), needed))
            throw new HandyFlowException("This feature is not included for your organisation", HttpStatus.FORBIDDEN, "FEATURE_NOT_INCLUDED");

        TenantId tid = TenantId.of(UUID.fromString(tenant));
        Matcher m = ROUTE.matcher(path);
        UUID contractId = null;
        if (m.matches()) contractId = UUID.fromString(m.group(1));
        else if ((m = OBLIGATION.matcher(path)).matches()) contractId = confidentiality.contractOfObligation(tid, UUID.fromString(m.group(1))).orElse(null);
        else if ((m = APPROVAL.matcher(path)).matches()) contractId = approvals.contractIdForApproval(tid, UUID.fromString(m.group(1))).orElse(null);
        if (contractId == null) return true;

        boolean override = ContractConfidentiality.holdsOverride();
        if (!confidentiality.canOpen(tid, contractId, UUID.fromString(user), override))
            throw new HandyFlowException("Contract not found", HttpStatus.NOT_FOUND, "NOT_FOUND");
        return true;
    }
}
