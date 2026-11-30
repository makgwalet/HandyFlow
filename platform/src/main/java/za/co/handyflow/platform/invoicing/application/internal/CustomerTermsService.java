package za.co.handyflow.platform.invoicing.application.internal;

import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import za.co.handyflow.platform.invoicing.domain.model.PaymentTermsRules;
import za.co.handyflow.platform.shared.HandyFlowException;
import za.co.handyflow.platform.shared.TenantId;

import java.util.List;
import java.util.UUID;

/** Payment terms agreed with one customer. Blank terms remove the agreement, so the company's terms apply again. */
@Service
@RequiredArgsConstructor
public class CustomerTermsService {

    private final JdbcTemplate jdbc;

    @Transactional(readOnly = true)
    public String get(TenantId tenantId, UUID customerId) {
        List<String> rows = jdbc.queryForList("SELECT terms FROM inv_customer_terms WHERE tenant_id = ? AND customer_id = ?",
                String.class, tenantId.getValue(), customerId);
        return rows.isEmpty() ? null : rows.get(0);
    }

    @Transactional
    public String save(TenantId tenantId, UUID customerId, String terms, UUID userId) {
        String problem = PaymentTermsRules.problem(terms);
        if (problem != null) throw new HandyFlowException(problem, HttpStatus.BAD_REQUEST, "INVALID_PAYMENT_TERMS");
        if (terms == null || terms.isBlank()) {
            jdbc.update("DELETE FROM inv_customer_terms WHERE tenant_id = ? AND customer_id = ?", tenantId.getValue(), customerId);
            return null;
        }
        String clean = terms.trim();
        jdbc.update("""
                INSERT INTO inv_customer_terms (tenant_id, customer_id, terms, updated_by) VALUES (?,?,?,?)
                ON CONFLICT (tenant_id, customer_id) DO UPDATE SET terms = EXCLUDED.terms, updated_at = NOW(), updated_by = EXCLUDED.updated_by
                """, tenantId.getValue(), customerId, clean, userId);
        return clean;
    }
}
