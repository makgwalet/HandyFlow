package za.co.handyflow.platform.approvals.application.internal;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import za.co.handyflow.platform.approvals.domain.model.ApprovalRule;
import za.co.handyflow.platform.approvals.domain.repository.ApprovalRuleRepository;
import za.co.handyflow.platform.approvals.dto.AutomaticApproval;
import za.co.handyflow.platform.shared.TenantId;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

/**
 * Which kinds of documents the engine approves by itself, because no rule says who must approve them. They go through at once, or, where a module asks the engine only when somebody presses
 * Approve (supplier bills, purchase orders, change orders), with that one person.
 */
@Service
@RequiredArgsConstructor
public class AutomaticApprovals {

    /** Every kind of document that asks the engine which rule applies. DocumentTypesAreListedTest fails when a module starts to submit one that is not here. */
    static final List<AutomaticApproval> TYPES = List.of(
            type("ap", "BILL", "Supplier bills"), type("ap", "CREDIT_NOTE", "Supplier credit notes"), type("expenses", "CLAIM", "Expense claims"),
            type("invoicing", "CREDIT_NOTE", "Customer credit notes"), type("projects", "CHANGE_ORDER", "Change orders"),
            type("supplychain", "REQUISITION", "Purchase requisitions"), type("supplychain", "PURCHASE_ORDER", "Purchase orders"), type("supplychain", "PO_AMENDMENT", "Changes to purchase orders"),
            type("fuel", "REQUISITION", "Fuel requisitions"), type("fuel", "PURCHASE_ORDER", "Fuel purchase orders"), type("fuel", "PRICE", "Fuel prices"),
            type("fuel", "DISPATCH", "Fuel issued (checked afterwards)"));

    private static AutomaticApproval type(String module, String entityType, String label) { return new AutomaticApproval(module, entityType, label, true); }

    private final ApprovalRuleRepository rules;
    private final ObjectMapper json = new ObjectMapper();

    @Transactional(readOnly = true)
    public List<AutomaticApproval> of(TenantId tenant) {
        List<AutomaticApproval> out = new ArrayList<>();
        for (AutomaticApproval t : TYPES) {
            List<ApprovalRule> inOrder = new ArrayList<>(rules.findActiveTenantRules(tenant.getValue(), t.module(), t.entityType()));
            inOrder.addAll(rules.findActiveGlobalRules(t.module(), t.entityType()));
            automatic(inOrder).ifPresent(always -> out.add(new AutomaticApproval(t.module(), t.entityType(), t.label(), always)));
        }
        return out;
    }

    /** Follows the engine: the first rule that fits decides. Empty: somebody always approves. */
    private Optional<Boolean> automatic(List<ApprovalRule> inOrder) {
        boolean asks = false, sometimes = false;
        for (ApprovalRule rule : inOrder) {
            List<JsonNode> chain = chain(rule);
            if (chain.isEmpty()) continue;                                              // cannot be read, so the engine skips it
            asks = true;
            if (chain.stream().allMatch(e -> e.hasNonNull("condition"))) sometimes = true;   // no approver may be left
            if (blank(rule.getConditions())) return sometimes ? Optional.of(false) : Optional.empty();
        }
        return Optional.of(!asks);
    }

    private List<JsonNode> chain(ApprovalRule rule) {
        List<JsonNode> out = new ArrayList<>();
        try { json.readTree(rule.getApproverChain()).forEach(out::add); } catch (Exception e) { return List.of(); }
        return out;
    }

    private boolean blank(String conditions) {
        try { return conditions == null || conditions.isBlank() || json.readTree(conditions).isEmpty(); } catch (Exception e) { return false; }
    }
}
