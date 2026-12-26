package za.co.handyflow.platform.identity.application.internal;

import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;
import za.co.handyflow.platform.identity.TenantBillingDetails;
import za.co.handyflow.platform.shared.HandyFlowException;

import java.util.List;
import java.util.UUID;

@Component
@RequiredArgsConstructor
class TenantBillingDetailsImpl implements TenantBillingDetails {

    private final JdbcTemplate jdbc;

    @Override
    @Transactional(readOnly = true)
    public Details get(UUID tenantId) {
        List<Details> found = jdbc.query("SELECT name, email, vat_number, billing_contact_name, billing_email, billing_phone, purchase_order_number FROM tenants WHERE id = ?",
                (rs, i) -> new Details(rs.getString(1), rs.getString(2), rs.getString(3), rs.getString(4), rs.getString(5), rs.getString(6), rs.getString(7)), tenantId);
        if (found.isEmpty()) throw new HandyFlowException("Not found", HttpStatus.NOT_FOUND, "NOT_FOUND");
        return found.get(0);
    }

    /** version goes up as well, so that someone who has the company open in Settings does not write the old contact back. */
    @Override
    @Transactional
    public Details update(UUID tenantId, String contactName, String email, String phone, String purchaseOrderNumber) {
        jdbc.update("UPDATE tenants SET billing_contact_name = ?, billing_email = ?, billing_phone = ?, purchase_order_number = ?, updated_at = NOW(), version = version + 1 WHERE id = ?",
                clean(contactName), clean(email), clean(phone), clean(purchaseOrderNumber), tenantId);
        return get(tenantId);
    }

    private static String clean(String s) { return s == null || s.isBlank() ? null : s.strip(); }
}
