package za.co.handyflow.platform.bookkeeping.application.internal;

import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import za.co.handyflow.platform.audittrail.application.AuditTrailFacade;
import za.co.handyflow.platform.bookkeeping.application.internal.BkChartRules.Item;
import za.co.handyflow.platform.bookkeeping.application.internal.BkChartRules.Result;
import za.co.handyflow.platform.bookkeeping.application.internal.BkChartRules.Row;
import za.co.handyflow.platform.bookkeeping.domain.model.BkAccount;
import za.co.handyflow.platform.bookkeeping.domain.repository.BkAccountRepository;
import za.co.handyflow.platform.shared.HandyFlowException;
import za.co.handyflow.platform.shared.TenantId;

import java.util.*;

/**
 * Add accounts to a client's chart from a starter template or an imported list. Add-only: an account that already exists is never renamed, retyped or removed,
 * so nothing already posted to can change meaning. The standard chart is made first if the client has none yet, exactly as opening the chart does.
 */
@Service
@RequiredArgsConstructor
public class BkChartService {
    public record TemplateInfo(String id, String name, int accounts) {}
    public record Request(String templateId, List<Row> rows) {}
    public record Applied(int added, List<String> alreadyThere) {}

    private final BkAccountRepository accounts;
    private final BkAccountService accountService;
    private final BkClientAccessService access;
    private final AuditTrailFacade trail;

    public List<TemplateInfo> templates() {
        return BkChartTemplates.ALL.stream().map(t -> new TemplateInfo(t.id(), t.name(), t.rows().size())).toList();
    }

    @Transactional
    public Result preview(TenantId tenant, UUID clientId, Request req) {
        access.require(tenant, clientId);
        return check(tenant, clientId, req);
    }

    @Transactional
    public Applied apply(TenantId tenant, UUID clientId, Request req) {
        access.require(tenant, clientId);
        Result r = check(tenant, clientId, req);
        if (!r.ready()) throw new HandyFlowException(String.join(" ", r.problems()), HttpStatus.BAD_REQUEST, "BK_CHART_NOT_READY");
        for (Item i : r.toAdd()) accounts.save(BkAccount.create(tenant, clientId, i.code(), i.name(), i.type(), i.subtype(), false, null));
        trail.record(tenant, "BK_CHART_ACCOUNTS_ADDED", "BK_CHART", clientId, Map.of(),
                Map.of("added", r.toAdd().size(), "alreadyThere", r.alreadyThere().size(), "source", req.templateId() != null && !req.templateId().isBlank() ? req.templateId().toUpperCase() : "IMPORT"));
        return new Applied(r.toAdd().size(), r.alreadyThere());
    }

    private Result check(TenantId tenant, UUID clientId, Request req) {
        List<Row> rows;
        if (req.templateId() != null && !req.templateId().isBlank()) {
            rows = BkChartTemplates.find(req.templateId()).orElseThrow(() -> new HandyFlowException("There is no chart template called " + req.templateId() + ".", HttpStatus.BAD_REQUEST, "BK_CHART_TEMPLATE")).rows();
        } else rows = req.rows();
        accountService.getAccounts(tenant, clientId); // makes the standard chart first if the client has none, and confirms the client exists
        Set<String> existing = new HashSet<>();
        for (BkAccount a : accounts.findAllForClient(tenant, clientId)) existing.add(a.getAccountCode());
        return BkChartRules.check(rows, existing);
    }
}
