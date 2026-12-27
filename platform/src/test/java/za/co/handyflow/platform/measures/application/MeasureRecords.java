package za.co.handyflow.platform.measures.application;

import org.springframework.jdbc.core.JdbcTemplate;
import za.co.handyflow.platform.shared.TenantId;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.HashSet;
import java.util.Set;
import java.util.UUID;

/** Two depots, two branches, and records in each of the four modules, for one company. Every day is counted back from today, so the tests hold on any day. */
final class MeasureRecords {

    final JdbcTemplate jdbc;
    final UUID tenant = UUID.randomUUID();
    final LocalDate today;
    UUID north, south, tankNorth, tankSouth, unitNorth, unitSouth, branchA, branchB, unitA, unitB, customer;

    MeasureRecords(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
        jdbc.update("INSERT INTO tenants (id, tenant_id, name, slug, status, email) VALUES (?, ?, 'Ndlovu Fuels', ?, 'ACTIVE', gen_random_uuid() || '@example.com')", tenant, tenant, "m" + tenant.toString().substring(0, 12));
        today = jdbc.queryForObject("SELECT (now() AT TIME ZONE 'Africa/Johannesburg')::date", LocalDate.class);
        for (String m : new String[]{"fuel", "hr", "invoicing", "accounting"}) jdbc.update("INSERT INTO tenant_modules (id, tenant_id, module_key, status) SELECT gen_random_uuid(), ?, ?, 'ACTIVE' ON CONFLICT DO NOTHING", tenant, m);
        jdbc.update("INSERT INTO fuel_operating_profiles (id, tenant_id, status, legacy_mode) VALUES (gen_random_uuid(), ?, 'ACTIVE', TRUE) ON CONFLICT DO NOTHING", tenant);
    }

    TenantId id() { return TenantId.of(tenant); }

    UUID insert(String table, String columns, Object... values) {
        UUID id = UUID.randomUUID();
        Object[] all = new Object[values.length + 2];
        all[0] = id; all[1] = tenant;
        System.arraycopy(values, 0, all, 2, values.length);
        jdbc.update("INSERT INTO " + table + " (id, tenant_id, " + columns + ") VALUES (?, ?" + ", ?".repeat(values.length) + ")", all);
        return id;
    }

    /** The unit of the organisation that the database made for a depot or branch. */
    UUID unit(UUID source) { return jdbc.queryForObject("SELECT org_unit_id FROM org_unit_sources WHERE source_id = ?", UUID.class, source); }

    void places() {
        north = insert("fuel_depots", "name, code", "North", "N"); south = insert("fuel_depots", "name, code", "South", "S");
        tankNorth = insert("fuel_tanks", "name, fuel_type, capacity_litres, current_litres, depot_id", "Tank 1", "DIESEL", bd("50000"), bd("9000"), north);
        tankSouth = insert("fuel_tanks", "name, fuel_type, capacity_litres, current_litres, depot_id", "Tank 2", "PETROL", bd("50000"), bd("2000"), south);
        branchA = insert("inv_branch", "code, name", "A", "Durban"); branchB = insert("inv_branch", "code, name", "B", "Pretoria");
        customer = insert("customers", "name", "=Mkhize, \"Farm\"");
        unitNorth = unit(north); unitSouth = unit(south); unitA = unit(branchA); unitB = unit(branchB);
    }

    /** Noon of a day, in the time of the company, as the plain columns keep it. */
    java.sql.Timestamp at(LocalDate day) { return java.sql.Timestamp.from(day.atTime(12, 0).atZone(java.time.ZoneId.of("Africa/Johannesburg")).toInstant()); }

    static BigDecimal bd(String s) { return new BigDecimal(s); }

    void fuel() {
        for (int i = 0; i < 6; i++) {
            UUID tank = i % 2 == 0 ? tankNorth : tankSouth;
            LocalDate d = today.minusDays(i + 1);
            insert("fuel_deliveries", "tank_id, customer_id, fuel_type, litres_ordered, litres_delivered, price_per_litre, total_amount, status, scheduled_at, delivered_at, cost_per_litre_at_sale, loaded_litres", tank, customer, i % 2 == 0 ? "DIESEL" : "PETROL", bd("1000"), bd("990.5"), bd("21.35"), bd("21147.18"), "DELIVERED", at(d), at(d), bd("18.2010"), bd("1000"));
            insert("fuel_dispatches", "tank_id, litres_dispensed, price_per_litre, cost_per_litre_at_sale, dispatched_at", tank, bd("150.25"), i == 5 ? null : bd("22.10"), i == 4 ? null : bd("18.9"), at(d));
            insert("fuel_dip_readings", "tank_id, read_at, actual_litres, calculated_litres, variance_litres", tank, at(d), bd("5000"), bd("5012.5"), bd(i % 2 == 0 ? "-12.5" : "3.25"));
        }
        // Late by a day at each depot, one that is not late yet, one that was cancelled.
        insert("fuel_deliveries", "tank_id, customer_id, fuel_type, litres_ordered, price_per_litre, status, scheduled_at", tankNorth, customer, "DIESEL", bd("500"), bd("21"), "SCHEDULED", at(today.minusDays(1)));
        insert("fuel_deliveries", "tank_id, customer_id, fuel_type, litres_ordered, price_per_litre, status, scheduled_at", tankNorth, customer, "DIESEL", bd("500"), bd("21"), "IN_TRANSIT", at(today.minusDays(2)));
        insert("fuel_deliveries", "tank_id, customer_id, fuel_type, litres_ordered, price_per_litre, status, scheduled_at", tankSouth, customer, "PETROL", bd("700"), bd("21"), "SCHEDULED", at(today.minusDays(3)));
        insert("fuel_deliveries", "tank_id, customer_id, fuel_type, litres_ordered, price_per_litre, status, scheduled_at", tankSouth, customer, "PETROL", bd("700"), bd("21"), "SCHEDULED", at(today.plusDays(1)));
        insert("fuel_deliveries", "tank_id, customer_id, fuel_type, litres_ordered, price_per_litre, status, scheduled_at", tankSouth, customer, "PETROL", bd("700"), bd("21"), "CANCELLED", at(today.minusDays(3)));
        int i = 0;
        for (UUID d : jdbc.queryForList("SELECT id FROM fuel_deliveries WHERE tenant_id = ? AND status = 'DELIVERED' ORDER BY delivered_at", UUID.class, tenant))
            insert("fuel_delivery_variances", "delivery_id, loaded_litres, delivered_litres, variance_litres, variance_pct, tolerance_pct, status, decision, note, reviewed_by", d, bd("1000"), bd("990.5"), bd("-9.5"), bd("0.95"), bd("0.5"), i < 3 ? "OPEN" : i == 3 ? "INVESTIGATING" : "CLOSED", i > 3 ? "EXPLAINED" : null, i++ > 3 ? "Hot day" : null, UUID.randomUUID());
        insert("fuel_compliance_items", "item_type, title, subject_type, subject_id, subject_label, expires_on, depot_id", "LICENCE", "Site licence", "DEPOT", north, "North", today.plusDays(10), north);
        insert("fuel_compliance_items", "item_type, title, subject_type, subject_id, subject_label, expires_on", "CALIBRATION", "Tank test", "TANK", tankSouth, "Tank 2", today.minusDays(4));
        insert("fuel_compliance_items", "item_type, title, subject_type, expires_on", "INSURANCE", "Company cover", "COMPANY", today.plusDays(30));
        insert("fuel_compliance_items", "item_type, title, subject_type, expires_on", "INSURANCE", "Far away", "COMPANY", today.plusDays(31));
        for (UUID tank : new UUID[]{tankNorth, tankSouth}) for (int k = 1; k <= 10; k++)
            jdbc.update("INSERT INTO fuel_stock_movements (id, tenant_id, tank_id, movement_type, litres_delta, balance_after, created_at) VALUES (gen_random_uuid(), ?, ?, 'DISPATCH', ?, 0, now() - make_interval(days => ?))", tenant, tank, bd("-300"), k);
    }

    void invoices() {
        int n = 0;
        for (UUID branch : new UUID[]{branchA, branchB, null}) for (int i = 0; i < 4; i++) {
            n++;
            LocalDate sent = today.minusDays(i * 25L + 1);
            String status = i == 0 ? "ISSUED" : i == 1 ? "PARTIALLY_PAID" : i == 2 ? "OVERDUE" : "PAID";
            UUID inv = insert("invoices", "invoice_number, status, customer_id, subtotal, vat_total, total, amount_paid, credited_amount, due_date, issued_at, paid_at, branch_id", "INV-" + n, status, customer, bd("1000.10").add(bd(String.valueOf(n))), bd("150"), bd("1150.10").add(bd(String.valueOf(n))),
                    i == 1 ? bd("100") : i == 3 ? bd("1150.10").add(bd(String.valueOf(n))) : bd("0"), i == 2 ? bd("57.50") : bd("0"), i == 0 ? today.plusDays(20) : today.minusDays(i * 20L), at(sent), i == 3 ? at(today.minusDays(5)) : null, branch);
            if (i == 2) insert("credit_notes", "invoice_id, credit_note_number, subtotal, vat_total, total, status, issued_at", inv, "CN-" + n, bd("50"), bd("7.50"), bd("57.50"), "ISSUED", at(today.minusDays(3)));
            if (i == 2) insert("credit_notes", "invoice_id, credit_note_number, subtotal, vat_total, total, status", inv, "CP-" + n, bd("10"), bd("1.50"), bd("11.50"), "PENDING_APPROVAL");
            if (i == 1) insert("invoice_write_offs", "invoice_id, seq, amount, vat_amount, reason, status, written_off_on", inv, 1, bd("23"), bd("3"), "Gone", "APPROVED", today.minusDays(2));
            if (i == 1) insert("invoice_write_offs", "invoice_id, seq, amount, reason, status", inv, 2, bd("5"), "Gone", "REQUESTED");
            insert("quotes", "quote_number, status, customer_id, subtotal, total, sent_at, expires_at, branch_id", "Q-" + n, i < 2 ? "SENT" : i == 2 ? "ACCEPTED" : "DRAFT", customer, bd("300"), bd("345"), at(today.minusDays(i)), i == 1 ? at(today.minusDays(1)) : at(today.plusDays(9)), branch);
        }
        insert("invoices", "invoice_number, status, subtotal, vat_total, total, issued_at, branch_id", "INV-X", "CANCELLED", bd("9999"), bd("0"), bd("9999"), at(today.minusDays(2)), branchA);
        UUID draft = insert("invoices", "invoice_number, status, subtotal, vat_total, total, branch_id", "INV-D", "DRAFT", bd("8000"), bd("0"), bd("8000"), branchA);
        jdbc.update("INSERT INTO inv_invoice_approval (tenant_id, invoice_id, total, status) VALUES (?, ?, 8000, 'PENDING')", tenant, draft);
    }

    void people() {
        UUID run = insert("hr_pay_runs", "pay_run_number, period_start, period_end, pay_date, tax_year, status", "R1", today.minusDays(35), today.minusDays(5), today.minusDays(5), today.getYear(), "FINALISED");
        UUID draft = insert("hr_pay_runs", "pay_run_number, period_start, period_end, pay_date, tax_year, status", "R2", today.minusDays(4), today, today, today.getYear(), "PREPARED");
        for (int i = 0; i < 8; i++) {
            UUID e = insert("hr_employees", "employee_number, first_name, last_name, start_date, end_date, termination_reason, department, gross_salary, status, work_permit_type, work_permit_expiry", "E" + i, "Zanele " + i, "Dube", today.minusYears(2), i == 7 ? today.minusDays(6) : null, i == 7 ? "RESIGNATION" : null, i % 2 == 0 ? "Drivers" : null, bd("20000"),
                    i == 7 ? "TERMINATED" : "ACTIVE", i < 3 ? "General work" : null, i == 0 ? today.minusDays(1) : i == 1 ? today.plusDays(60) : i == 2 ? today.plusDays(61) : null);
            insert("hr_payslips", "pay_run_id, employee_id, gross_salary, total_earnings, total_deductions, net_pay, uif_employer, sdl_amount", run, e, bd("20000"), bd("20500.55"), bd("4000"), bd("16500.55"), bd("177.12"), bd("205.01"));
            insert("hr_payslips", "pay_run_id, employee_id, gross_salary, total_earnings, total_deductions, net_pay, uif_employer, sdl_amount", draft, e, bd("1"), bd("1"), bd("0"), bd("1"), bd("0"), bd("0"));
            insert("hr_leave_requests", "employee_id, leave_type, start_date, end_date, days_requested, status", e, i < 4 ? "SICK" : "ANNUAL", today.minusDays(i + 1), today.minusDays(i + 1), bd(i == 0 ? "0.5" : "1"), i == 3 || i == 5 ? "PENDING" : "APPROVED");
        }
        insert("hr_emp201", "period_start, period_end, due_date, total_paye, total_uif, total_sdl, total_payable, status", today.minusDays(60), today.minusDays(31), today.minusDays(20), bd("100"), bd("20"), bd("10"), bd("130.40"), "SUBMITTED");
        insert("hr_emp201", "period_start, period_end, due_date, total_paye, total_uif, total_sdl, total_payable, status", today.minusDays(30), today.minusDays(1), today.plusDays(7), bd("200"), bd("20"), bd("10"), bd("230"), "DRAFT");
        insert("hr_emp201", "period_start, period_end, due_date, total_paye, total_uif, total_sdl, total_payable, status", today.minusDays(90), today.minusDays(61), today.minusDays(50), bd("900"), bd("20"), bd("10"), bd("930"), "PAID");
    }

    UUID sales, rent, vatOut, vatIn, bank;

    void books() {
        sales = insert("acc_accounts", "account_code, account_name, account_type", "4000", "Sales", "INCOME");
        rent = insert("acc_accounts", "account_code, account_name, account_type", "6000", "Rent", "EXPENSE");
        vatOut = insert("acc_accounts", "account_code, account_name, account_type, opening_balance", "2100", "VAT output", "LIABILITY", bd("-40"));
        vatIn = insert("acc_accounts", "account_code, account_name, account_type, opening_balance", "1300", "VAT input", "ASSET", bd("15"));
        bank = insert("acc_accounts", "account_code, account_name, account_type, account_subtype, opening_balance", "1100", "Bank", "ASSET", "BANK", bd("5000"));
        for (int i = 0; i < 5; i++) {
            entry(today.minusDays(i * 20L + 1), "POSTED", bank, bd("1150"), null, sales, null, bd("1000"), vatOut, null, bd("150"));
            entry(today.minusDays(i * 20L + 2), "POSTED", rent, bd("400"), null, vatIn, bd("60"), null, bank, null, bd("460"));
        }
        entry(today.minusDays(1), "DRAFT", bank, bd("9999"), null, sales, null, bd("9999"));
        UUID budget = insert("acc_budgets", "name, start_date, status", "Plan", today.withDayOfMonth(1).minusMonths(3), "ACTIVE");
        for (int m = 0; m < 12; m++) {
            jdbc.update("INSERT INTO acc_budget_lines (budget_id, tenant_id, account_id, month_index, amount) VALUES (?, ?, ?, ?, 1200)", budget, tenant, sales, m);
            jdbc.update("INSERT INTO acc_budget_lines (budget_id, tenant_id, account_id, month_index, amount) VALUES (?, ?, ?, ?, 450.50)", budget, tenant, rent, m);
        }
        UUID account = insert("acc_bank_accounts", "bank_name, account_name, account_number, account_id", "FNB", "Main account", "62000000000", bank);
        for (int i = 0; i < 7; i++) insert("acc_bank_transactions", "bank_account_id, transaction_date, description, amount, transaction_type, reconciled", account, today.minusDays(i), "Line " + i, bd(i % 2 == 0 ? "10.10" : "-4"), "CREDIT", i > 4);
        insert("acc_vat_periods", "period_start, period_end, status", today.minusDays(90), today.minusDays(31), "OPEN");
        insert("acc_vat_periods", "period_start, period_end, status", today.minusDays(150), today.minusDays(91), "SUBMITTED");
        insert("acc_vat_periods", "period_start, period_end, status", today.minusDays(30), today.plusDays(29), "OPEN");
    }

    private int entries;

    UUID entry(LocalDate day, String status, Object... lines) {
        UUID e = insert("acc_journal_entries", "entry_number, entry_date, description, status", "J" + ++entries, day, "Entry", status);
        for (int i = 0; i < lines.length; i += 3) insert("acc_journal_lines", "journal_entry_id, account_id, debit_amount, credit_amount", e, lines[i], lines[i + 1] == null ? bd("0") : lines[i + 1], lines[i + 2] == null ? bd("0") : lines[i + 2]);
        return e;
    }

    /** An active person with one role that gives these rights: for the whole company, or for some units. */
    UUID person(Set<String> rights, UUID... units) {
        UUID user = insert("users", "email, password_hash, first_name, last_name, status, email_verified", UUID.randomUUID() + "@example.com", "x", "Sipho", "Dlamini", "ACTIVE", true);
        give(user, rights, units);
        return user;
    }

    UUID give(UUID user, Set<String> rights, UUID... units) {
        UUID role = insert("roles", "name", "R" + UUID.randomUUID().toString().substring(0, 8));
        for (String r : rights) jdbc.update("INSERT INTO role_permissions (role_id, permission_id) SELECT ?, id FROM permissions WHERE name = ?", role, r);
        UUID a = insert("role_assignments", "membership_id, role_id, scope", user, role, units.length == 0 ? "ALL" : "UNITS");
        for (UUID u : units) jdbc.update("INSERT INTO assignment_scopes (assignment_id, tenant_id, org_unit_id) VALUES (?, ?, ?)", a, tenant, u);
        return role;
    }

    Viewer viewer(UUID person) {
        return new Viewer(id(), person, new HashSet<>(jdbc.queryForList("SELECT DISTINCT p.name FROM user_roles ur JOIN role_permissions rp ON rp.role_id = ur.role_id JOIN permissions p ON p.id = rp.permission_id WHERE ur.user_id = ?", String.class, person)));
    }

    static final Set<String> ALL = Set.of("FUEL_READ", "FUEL_MARGIN_READ", "HR_REPORT_READ", "HR_READ", "HR_COMPENSATION_READ", "INVOICE_READ", "ACCOUNTING_READ");
}
