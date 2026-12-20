package za.co.handyflow.platform.insurance.application.internal;

import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import za.co.handyflow.platform.insurance.domain.model.CertificateRules;
import za.co.handyflow.platform.insurance.domain.model.InsuranceRules;
import za.co.handyflow.platform.notifications.application.NotificationRequest;
import za.co.handyflow.platform.notifications.application.Recipient;
import za.co.handyflow.platform.notifications.application.TenantAdminRecipients;
import za.co.handyflow.platform.notifications.application.internal.NotificationService;
import za.co.handyflow.platform.notifications.domain.model.NotificationType;
import za.co.handyflow.platform.shared.TenantId;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Reminders before a contractor's certificate ends, at the same stages as policies (60, 30, 14, 7 and 1 days), each sent once,
 * as one message per company. Run by the nightly sweep; each company is its own transaction so one failure never undoes the rest.
 */
@Service
@RequiredArgsConstructor
public class InsCertificateReminderService {

    public record Candidate(UUID id, UUID tenantId, String contractor, String type, LocalDate expiry, Integer stage) {}

    private final JdbcTemplate jdbc;
    private final NotificationService notificationService;
    private final TenantAdminRecipients tenantAdminRecipients;

    /** Certificates ending within the first reminder stage, grouped by company. */
    @Transactional(readOnly = true)
    public Map<UUID, List<Candidate>> candidates(LocalDate today) {
        List<Candidate> rows = jdbc.query("SELECT id, tenant_id, contractor_name, cert_type, expiry_date, reminder_stage FROM ins_certificates WHERE expiry_date BETWEEN ? AND ? ORDER BY tenant_id, expiry_date",
                (rs, n) -> new Candidate(rs.getObject(1, UUID.class), rs.getObject(2, UUID.class), rs.getString(3), rs.getString(4), rs.getObject(5, LocalDate.class), (Integer) rs.getObject(6)),
                today, today.plusDays(InsuranceRules.REMINDER_STAGES[0]));
        Map<UUID, List<Candidate>> by = new LinkedHashMap<>();
        for (Candidate c : rows) by.computeIfAbsent(c.tenantId(), k -> new ArrayList<>()).add(c);
        return by;
    }

    private static String typeLabel(String type) {
        return switch (type) {
            case "PUBLIC_LIABILITY" -> "public liability";
            case "COID" -> "workers' compensation (COID)";
            case "PROFESSIONAL_INDEMNITY" -> "professional indemnity";
            case "CONTRACT_WORKS" -> "contract works";
            case "MOTOR" -> "motor";
            default -> "insurance";
        };
    }

    /** @return how many certificates were in the message */
    @Transactional
    public int remindTenant(UUID tenant, List<Candidate> all, LocalDate today) {
        List<Candidate> due = new ArrayList<>();
        for (Candidate c : all) if (InsuranceRules.reminderStageDue(c.expiry(), today, c.stage()) != null) due.add(c);
        if (due.isEmpty()) return 0;
        due.sort(Comparator.comparing(Candidate::expiry));
        StringBuilder text = new StringBuilder();
        for (Candidate c : due) text.append(CertificateRules.reminderLine(c.contractor(), typeLabel(c.type()), c.expiry(), today)).append('\n');
        TenantId tenantId = TenantId.of(tenant);
        List<Recipient> admins = tenantAdminRecipients.resolveTenantAdmins(tenantId);
        if (!admins.isEmpty()) {
            notificationService.send(NotificationRequest.builder()
                    .tenantId(tenantId)
                    .type(NotificationType.INSURANCE_POLICY_EXPIRING)
                    .recipients(admins)
                    .title(due.size() == 1 ? "1 contractor certificate ending soon" : due.size() + " contractor certificates ending soon")
                    .message(text.toString().trim())
                    .actionUrl("/insurance/certificates")
                    .sourceModule("insurance")
                    .build());
        }
        for (Candidate c : due) jdbc.update("UPDATE ins_certificates SET reminder_stage = ? WHERE tenant_id = ? AND id = ?",
                InsuranceRules.reminderStageDue(c.expiry(), today, c.stage()), tenant, c.id());
        return due.size();
    }
}
