package za.co.handyflow.platform.invoicing.application.internal;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import za.co.handyflow.platform.shared.HandyFlowException;
import za.co.handyflow.platform.shared.TenantId;

import java.math.BigDecimal;
import java.sql.Date;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/** Month-end statements: see who would get one, then queue them through the company's email outbox. */
@Slf4j
@Service
@RequiredArgsConstructor
public class StatementBatchService {

    private final JdbcTemplate jdbc;
    private final StatementOfAccountPdfService pdfService;
    private final CustomerMailer mailer;

    @org.springframework.beans.factory.annotation.Autowired(required = false)
    private BranchService branchService;

    @org.springframework.beans.factory.annotation.Autowired(required = false)
    private ReminderSettingsService reminderSettings;

    @org.springframework.beans.factory.annotation.Autowired(required = false)
    private za.co.handyflow.platform.shared.BusinessCalendar calendar;

    public record Line(UUID customerId, String name, String email, BigDecimal balance, String decision) {}
    public record Preview(LocalDate periodTo, List<Line> lines, Map<String, Integer> counts, boolean cut) {}
    public record Result(LocalDate periodTo, int queued, int failed, Map<String, Integer> counts, boolean cut) {}

    @Transactional(readOnly = true)
    public Preview preview(TenantId tenantId, UUID userId, LocalDate periodTo, Set<UUID> picked) {
        List<Line> lines = lines(tenantId, userId, periodTo, picked);
        boolean cut = lines.stream().filter(l -> StatementBatchRules.SEND.equals(l.decision())).count() > StatementBatchRules.MAX_PER_RUN;
        return new Preview(periodTo, lines, StatementBatchRules.tally(lines.stream().map(Line::decision).toList()), cut);
    }

    /** Queues a statement for each customer who should get one. At most {@link StatementBatchRules#MAX_PER_RUN} a run; run again for the rest. */
    @Transactional
    public Result send(TenantId tenantId, UUID userId, LocalDate periodTo, Set<UUID> picked) {
        String company = mailer.companyName(tenantId).orElseThrow(() -> new HandyFlowException("Company details not found", org.springframework.http.HttpStatus.BAD_REQUEST, "VALIDATION"));
        List<Line> lines = lines(tenantId, userId, periodTo, picked);
        int queued = 0, failed = 0;
        boolean cut = false;
        for (Line l : lines) {
            if (!StatementBatchRules.SEND.equals(l.decision())) continue;
            if (queued + failed >= StatementBatchRules.MAX_PER_RUN) { cut = true; break; }
            try {
                byte[] pdf = pdfService.generateStatementPdf(tenantId, l.customerId(), null, periodTo);
                boolean ok = mailer.send(tenantId, new EmailOutboxService.DocRef("CUSTOMER", l.customerId(), "STATEMENT"), l.email(),
                        StatementBatchRules.subject(company, periodTo),
                        InvoiceEmails.statement(company, l.name(), periodTo.toString(), za.co.handyflow.platform.shared.document.DocumentFormat.money(l.balance())),
                        List.of(new za.co.handyflow.platform.shared.EmailService.Attachment("statement-" + periodTo + ".pdf", pdf, "application/pdf")));
                if (ok) {
                    jdbc.update("INSERT INTO inv_statement_sent (tenant_id, customer_id, period_to, queued_by) VALUES (?,?,?,?) ON CONFLICT DO NOTHING",
                            tenantId.getValue(), l.customerId(), Date.valueOf(periodTo), userId);
                    queued++;
                } else failed++;
            } catch (RuntimeException e) {
                failed++;
                log.warn("Statement for customer {} not queued: {}", l.customerId(), e.getMessage());
            }
        }
        List<String> all = lines.stream().map(Line::decision).toList();
        return new Result(periodTo, queued, failed, StatementBatchRules.tally(all), cut);
    }

    private List<Line> lines(TenantId tenantId, UUID userId, LocalDate periodTo, Set<UUID> picked) {
        LocalDate today = za.co.handyflow.platform.shared.BusinessCalendar.todayOf(calendar, tenantId);
        String problem = StatementBatchRules.periodProblem(periodTo, today);
        if (problem != null) throw new HandyFlowException(problem, org.springframework.http.HttpStatus.BAD_REQUEST, "VALIDATION");
        if (branchService != null && !branchService.allowedBranchIds(tenantId, userId).isEmpty())
            throw new HandyFlowException("Statements cover a customer's whole account, so they can only be sent by someone who is not limited to a branch.",
                    org.springframework.http.HttpStatus.FORBIDDEN, "BRANCH_LIMITED");

        List<StatementBatchRules.Candidate> cands = jdbc.query(
                "SELECT i.customer_id, c.name, c.email, SUM(" + DebtorsRules.BALANCE + ") AS balance, "
                        + "EXISTS (SELECT 1 FROM inv_statement_sent s WHERE s.tenant_id = i.tenant_id AND s.customer_id = i.customer_id AND s.period_to = ?) AS already "
                        + "FROM invoices i JOIN customers c ON c.id = i.customer_id AND c.tenant_id = i.tenant_id "
                        + "WHERE i.tenant_id = ? AND i.customer_id IS NOT NULL AND i.deleted_at IS NULL AND i.voided_at IS NULL "
                        + "AND i.status NOT IN ('DRAFT','CANCELLED') AND i.issued_at < ? AND c.deleted_at IS NULL "
                        + "GROUP BY i.tenant_id, i.customer_id, c.name, c.email HAVING SUM(" + DebtorsRules.BALANCE + ") > 0 ORDER BY c.name",
                (rs, n) -> {
                    UUID id = rs.getObject("customer_id", UUID.class);
                    return new StatementBatchRules.Candidate(id, rs.getString("name"), rs.getString("email"), rs.getBigDecimal("balance"),
                            reminderSettings != null && reminderSettings.optedOut(tenantId, id), rs.getBoolean("already"));
                },
                Date.valueOf(periodTo), tenantId.getValue(), Date.valueOf(periodTo.plusDays(1)));

        List<Line> out = new ArrayList<>();
        for (var c : cands) out.add(new Line(c.customerId(), c.name(), c.email(), c.balance(), StatementBatchRules.decide(c, picked)));
        return out;
    }
}
