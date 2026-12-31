package za.co.handyflow.platform.billing.invoicing;

import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;
import za.co.handyflow.platform.admin.PlatformStaffFacade;
import za.co.handyflow.platform.billing.invoicing.InvoiceEngine.Actor;
import za.co.handyflow.platform.shared.EmailService;
import za.co.handyflow.platform.shared.EmailTemplates;
import za.co.handyflow.platform.shared.HandyFlowException;

import java.math.BigDecimal;
import java.sql.Timestamp;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;

/**
 * Companies that keep an old module price (V1546). The database makes the hold when a catalogue price goes up; here staff see them and end them, with a
 * written notice first. A date is only stored when the mail server took that company's notice, so nobody pays more without having been told.
 */
@Slf4j
@Service
public class PriceHolds {

    private static final DateTimeFormatter DAY = DateTimeFormatter.ofPattern("d MMMM yyyy", Locale.ENGLISH);

    /** @param price what it pays now @param until first day at the new price, or null @param announced the new price it was told about */
    public record Company(UUID tenantId, String name, String email, BigDecimal price, LocalDate until, BigDecimal announced, Instant noticeSentAt) {}

    /** @param newPrice the catalogue price */
    public record ModuleHolds(String moduleKey, String name, BigDecimal newPrice, List<Company> companies) {}

    /** @param companies how many would be told @param firstDate the earliest day that may be chosen */
    public record Notice(String subject, String text, int companies, String firstDate, int noticeDays) {}

    public record Outcome(int told, List<String> notTold) {}

    private record Row(UUID id, String moduleKey, String moduleName, BigDecimal catalogue, Company company) {}

    private static final String SQL = """
            SELECT h.id, h.module_key, COALESCE(c.short_name, c.name) AS module_name, c.monthly_price, h.tenant_id, t.name, COALESCE(NULLIF(t.billing_email, ''), t.email) AS email, h.price, h.until_date, h.announced, h.notice_sent_at
              FROM module_price_holds h JOIN module_catalogue c ON c.key = h.module_key JOIN tenants t ON t.id = h.tenant_id
              JOIN tenant_modules m ON m.tenant_id = h.tenant_id AND m.module_key = h.module_key AND (m.status = 'ACTIVE' OR (m.status = 'CANCELLED' AND m.access_until > ?))
             WHERE (h.until_date IS NULL OR (h.ended = 'NOTICE' AND h.until_date > ?)) AND h.price < c.monthly_price AND h.from_date <= ?
            """;

    private final JdbcTemplate jdbc;
    private final TransactionTemplate tx;
    private final BillingStateReader reader;
    private final SubscriptionEvents events;
    private final PlatformStaffFacade staff;
    private final EmailService email;
    private final InvoiceEngine engine;
    private final Clock clock;
    private final int noticeDays;

    public PriceHolds(JdbcTemplate jdbc, TransactionTemplate tx, BillingStateReader reader, SubscriptionEvents events, PlatformStaffFacade staff, EmailService email, InvoiceEngine engine, Clock clock,
                      @Value("${handyflow.billing.price-notice-days:60}") int noticeDays) {
        if (noticeDays < 30 || noticeDays > 365) throw new IllegalArgumentException("handyflow.billing.price-notice-days must be 30 to 365, not " + noticeDays);
        this.jdbc = jdbc; this.tx = tx; this.reader = reader; this.events = events; this.staff = staff; this.email = email; this.engine = engine; this.clock = clock; this.noticeDays = noticeDays;
    }

    @Transactional(readOnly = true)
    public List<ModuleHolds> list() {
        List<ModuleHolds> out = new ArrayList<>();
        for (Row r : rows(" ORDER BY c.sort_order, h.module_key, t.name, h.from_date")) {
            if (out.isEmpty() || !out.get(out.size() - 1).moduleKey().equals(r.moduleKey())) out.add(new ModuleHolds(r.moduleKey(), r.moduleName(), r.catalogue(), new ArrayList<>()));
            out.get(out.size() - 1).companies().add(r.company());
        }
        return out;
    }

    /** What the first company would get. The text is the same for the others, with their own name and price. */
    @Transactional(readOnly = true)
    public Notice preview(String module, LocalDate from) {
        List<Row> open = open(module);
        if (open.isEmpty()) throw nothing();
        LocalDate day = from == null ? firstDate() : checked(from);
        Row r = open.get(0);
        return new Notice(subject(r, day), text(r, day), open.size(), firstDate().toString(), noticeDays);
    }

    /**
     * Tells every company that keeps an old price of this module, and ends its hold on that day. One company at a time: where the mail is refused, nothing changes
     * and it can be tried again; whoever was told already is not told twice.
     *
     * @param newPrice the price on the screen, so that nobody announces a price that was changed in the meantime
     */
    public Outcome end(String module, LocalDate from, BigDecimal newPrice, Actor by) {
        LocalDate day = checked(from);
        List<Row> open = open(module);
        if (open.isEmpty()) throw nothing();
        if (newPrice == null || open.get(0).catalogue().compareTo(newPrice) != 0) throw new HandyFlowException("The price was changed in the meantime. Look at the notice again.", HttpStatus.CONFLICT, "PRICE_CHANGED");
        int told = 0;
        List<String> notTold = new ArrayList<>();
        for (Row r : open) {
            try {
                if (Boolean.TRUE.equals(tx.execute(s -> tell(r, day, by)))) told++;
            } catch (RuntimeException e) {
                notTold.add(r.company().name());
                log.error("[BILLING] price notice for {} not sent to tenant={}", module, r.company().tenantId(), e);
            }
        }
        staff.audit(by.id(), by.email(), "PRICE_CHANGE_ANNOUNCED", "MODULE", module, module, Map.of("from", day.toString(), "newPrice", newPrice.toPlainString(), "told", told, "notTold", notTold.size()));
        return new Outcome(told, notTold);
    }

    private boolean tell(Row r, LocalDate day, Actor by) {
        Company c = r.company();
        engine.lock(c.tenantId());
        String text = text(r, day);
        int n = jdbc.update("UPDATE module_price_holds SET until_date = ?, ended = 'NOTICE', announced = ?, notice_sent_at = ?, notice_to = ?, notice_text = ?, notice_by = ? WHERE id = ? AND until_date IS NULL",
                day, r.catalogue(), Timestamp.from(clock.instant()), c.email(), text, by.id(), r.id());
        if (n == 0) return false;   // somebody else was first
        events.write(c.tenantId(), "PRICE_CHANGE_ANNOUNCED", r.moduleKey(), SubscriptionEvents.Actor.STAFF, by.id(), null, Map.of("price", c.price().toPlainString()), Map.of("price", r.catalogue().toPlainString(), "effectiveOn", day.toString()), null);
        mail(c.email(), subject(r, day), text);   // last: when it fails, all of the above is undone
        return true;
    }

    /** Takes an announced change back for every company, and tells them. They keep the old price again. */
    public Outcome withdraw(String module, Actor by) {
        List<Row> announced = rows(" AND h.until_date IS NOT NULL AND h.module_key = ? ORDER BY t.name", module);
        if (announced.isEmpty()) throw new HandyFlowException("No price change of this module is waiting to start.", HttpStatus.CONFLICT, "NOTHING_ANNOUNCED");
        int told = 0;
        List<String> notTold = new ArrayList<>();
        for (Row r : announced) {
            Company c = r.company();
            try {
                tx.executeWithoutResult(s -> {
                    engine.lock(c.tenantId());
                    // A later price rise made a line that begins on the announced day; the old price now simply goes on.
                    jdbc.update("DELETE FROM module_price_holds WHERE tenant_id = ? AND module_key = ? AND from_date = ? AND until_date IS NULL", c.tenantId(), module, c.until());
                    if (jdbc.update("UPDATE module_price_holds SET until_date = NULL, ended = NULL, announced = NULL WHERE id = ? AND ended = 'NOTICE' AND until_date > ?", r.id(), engine.today()) == 0) return;
                    events.write(c.tenantId(), "PRICE_CHANGE_WITHDRAWN", module, SubscriptionEvents.Actor.STAFF, by.id(), null, null, Map.of("price", c.price().toPlainString()), null);
                    mail(c.email(), "The price of " + r.moduleName() + " stays the same",
                            "Hi,\n\nWe told " + c.name() + " that the price of " + r.moduleName() + " would change on " + DAY.format(c.until()) + ". That will not happen. You keep paying " + money(c.price()) + ".\n\nYou do not need to do anything.");
                });
                told++;
            } catch (RuntimeException e) {
                notTold.add(c.name());
                log.error("[BILLING] price change of {} not withdrawn for tenant={}", module, c.tenantId(), e);
            }
        }
        staff.audit(by.id(), by.email(), "PRICE_CHANGE_WITHDRAWN", "MODULE", module, module, Map.of("told", told, "notTold", notTold.size()));
        return new Outcome(told, notTold);
    }

    // ── Helpers ──────────────────────────────────────────────────────────────────

    /** Invoices are for whole months, so a new price begins on the 1st. */
    LocalDate firstDate() {
        LocalDate d = engine.today().plusDays(noticeDays);
        return d.getDayOfMonth() == 1 ? d : d.withDayOfMonth(1).plusMonths(1);
    }

    private LocalDate checked(LocalDate day) {
        if (day == null || day.getDayOfMonth() != 1) throw bad("A new price starts on the 1st of a month.", "DATE_NOT_FIRST");
        if (day.isBefore(firstDate())) throw bad("Give at least " + noticeDays + " days' notice. The earliest date is " + DAY.format(firstDate()) + ".", "DATE_TOO_EARLY");
        if (day.isAfter(engine.today().plusYears(3))) throw bad("Choose a date within three years.", "DATE_TOO_FAR");
        return day;
    }

    private List<Row> open(String module) { return rows(" AND h.until_date IS NULL AND h.module_key = ? ORDER BY t.name", module); }

    private List<Row> rows(String more, Object... args) {
        List<Object> all = new ArrayList<>(List.of(Timestamp.from(clock.instant()), engine.today(), engine.today()));
        all.addAll(List.of(args));
        return jdbc.query(SQL + more, (rs, i) -> new Row(rs.getObject("id", UUID.class), rs.getString("module_key"), rs.getString("module_name"), rs.getBigDecimal("monthly_price"),
                new Company(rs.getObject("tenant_id", UUID.class), rs.getString("name"), rs.getString("email"), rs.getBigDecimal("price"), rs.getObject("until_date", LocalDate.class), rs.getBigDecimal("announced"),
                        rs.getTimestamp("notice_sent_at") == null ? null : rs.getTimestamp("notice_sent_at").toInstant())), all.toArray());
    }

    private static String subject(Row r, LocalDate day) { return "The price of " + r.moduleName() + " changes on " + DAY.format(day); }

    private String text(Row r, LocalDate day) {
        return "Hi,\n\nThe price that " + r.company().name() + " pays for " + r.moduleName() + " in HandyFlow changes on " + DAY.format(day) + ".\n\n"
                + "Until then: " + money(r.company().price()) + ".\nFrom " + DAY.format(day) + ": " + money(r.catalogue()) + ".\n\n"
                + "A discount that you have still comes off these amounts. Nothing else about the module changes.\n\n"
                + "To keep the module you do not need to do anything. If you do not want it at the new price, remove it in HandyFlow under Billing, Applications before " + DAY.format(day) + ". Your records are kept.\n\n"
                + "Questions? Write to support@handyflow.co.za.";
    }

    private String money(BigDecimal exVat) {
        InvoiceMath.Totals t = InvoiceMath.totals(exVat, reader.vatFraction());
        return "R" + t.exVat().toPlainString() + " a month excl. VAT (R" + t.incVat().toPlainString() + " incl. VAT)";
    }

    private void mail(String to, String subject, String text) {
        if (to == null || to.isBlank()) throw new IllegalStateException("No email address");
        try { email.sendMessageNow(new EmailService.Outgoing(to, subject, EmailTemplates.plain(text), text, null, null, null, null)); }
        catch (Exception e) { throw new IllegalStateException("The mail server did not take the notice", e); }
    }

    private static HandyFlowException nothing() { return new HandyFlowException("No company keeps an old price of this module, or all of them were told already.", HttpStatus.CONFLICT, "NOTHING_HELD"); }

    private static HandyFlowException bad(String message, String code) { return new HandyFlowException(message, HttpStatus.UNPROCESSABLE_ENTITY, code); }
}
