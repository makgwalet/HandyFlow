package za.co.handyflow.platform.invoicing.application.internal;

import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import za.co.handyflow.platform.shared.HandyFlowException;
import za.co.handyflow.platform.shared.TenantId;

import java.sql.Date;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/** Issued invoices between two dates as CSV for Xero, Sage or a plain file. Only the invoices a person's branches allow. */
@Service
@RequiredArgsConstructor
public class AccountingExportService {

    private final JdbcTemplate jdbc;

    @org.springframework.beans.factory.annotation.Autowired(required = false)
    private BranchService branchService;

    @Transactional(readOnly = true)
    public String export(TenantId tenantId, UUID userId, String format, LocalDate from, LocalDate to, AccountingExportRules.Options options) {
        String problem = AccountingExportRules.problem(format, from, to);
        if (problem != null) throw new HandyFlowException(problem, org.springframework.http.HttpStatus.BAD_REQUEST, "VALIDATION");

        List<Object> args = new ArrayList<>();
        args.add(tenantId.getValue());
        args.add(Date.valueOf(from));
        args.add(Date.valueOf(to.plusDays(1)));
        String branchSql = "";
        List<UUID> allowed = branchService == null ? List.of() : branchService.allowedBranchIds(tenantId, userId);
        if (!allowed.isEmpty()) {
            branchSql = " AND i.branch_id IN (" + String.join(",", java.util.Collections.nCopies(allowed.size(), "?")) + ")";
            args.addAll(allowed);
        }
        args.add(AccountingExportRules.MAX_LINES + 1);

        List<AccountingExportRules.Row> rows = jdbc.query(
                "SELECT i.invoice_number, COALESCE(c.name, i.walkin_client_name, '') AS customer_name, COALESCE(c.email, i.walkin_client_email) AS email, "
                        + "i.customer_reference, i.issued_at, i.due_date, li.description, li.quantity, li.unit_price, li.discount_percent, li.vat_rate "
                        + "FROM invoices i JOIN invoice_line_items li ON li.invoice_id = i.id AND li.tenant_id = i.tenant_id "
                        + "LEFT JOIN customers c ON c.id = i.customer_id AND c.tenant_id = i.tenant_id "
                        + "WHERE i.tenant_id = ? AND i.deleted_at IS NULL AND i.voided_at IS NULL AND i.status NOT IN ('DRAFT','CANCELLED') "
                        + "AND i.issued_at >= ? AND i.issued_at < ?" + branchSql
                        + " ORDER BY i.issued_at, i.invoice_number, li.sort_order LIMIT ?",
                (rs, n) -> new AccountingExportRules.Row(rs.getString("invoice_number"), rs.getString("customer_name"), rs.getString("email"), rs.getString("customer_reference"),
                        rs.getTimestamp("issued_at") == null ? null : rs.getTimestamp("issued_at").toLocalDateTime().toLocalDate(),
                        rs.getDate("due_date") == null ? null : rs.getDate("due_date").toLocalDate(),
                        rs.getString("description"), rs.getBigDecimal("quantity"), rs.getBigDecimal("unit_price"), rs.getBigDecimal("discount_percent"), rs.getBigDecimal("vat_rate")),
                args.toArray());
        if (rows.size() > AccountingExportRules.MAX_LINES)
            throw new HandyFlowException("That is more than " + AccountingExportRules.MAX_LINES + " invoice lines. Narrow the dates and export again.", org.springframework.http.HttpStatus.BAD_REQUEST, "TOO_MANY");
        return AccountingExportRules.csv(format, rows, options);
    }
}
