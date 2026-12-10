package za.co.handyflow.platform.auditpractice.application.internal;

import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import za.co.handyflow.platform.shared.HandyFlowException;
import za.co.handyflow.platform.shared.ResourceNotFoundException;
import za.co.handyflow.platform.shared.TenantId;

import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

/** Facts about a client and an engagement that other rules read. Every query is limited to the firm. */
@Service("auditPracticeProfileService")
@RequiredArgsConstructor
public class ProfileService {

    public record ClientProfile(UUID clientId, boolean publicInterest, String reportingFramework, Integer yearEndMonth, Integer yearEndDay,
                                Integer firstAuditYear, String previousAuditor, String taxNo, String vatNo, String address, boolean recorded) {}
    public record ClientBody(Boolean publicInterest, String reportingFramework, Integer yearEndMonth, Integer yearEndDay,
                             Integer firstAuditYear, String previousAuditor, String taxNo, String vatNo, String address) {}
    public record EngagementProfile(UUID engagementId, Boolean publicInterest, String reportingFramework, boolean firstYear, String note,
                                    boolean effectivePublicInterest, String effectiveFramework, boolean recorded) {}
    public record EngagementBody(Boolean publicInterest, String reportingFramework, Boolean firstYear, String note) {}

    private final JdbcTemplate jdbc;

    @Transactional(readOnly = true)
    public ClientProfile client(TenantId t, UUID clientId) {
        requireClient(t, clientId);
        List<ClientProfile> r = jdbc.query("SELECT public_interest, reporting_framework, year_end_month, year_end_day, first_audit_year, previous_auditor, tax_no, vat_no, address "
                        + "FROM ap_client_profile WHERE tenant_id = ? AND client_id = ?",
                (rs, i) -> new ClientProfile(clientId, rs.getBoolean(1), rs.getString(2), (Integer) rs.getObject(3), (Integer) rs.getObject(4), (Integer) rs.getObject(5),
                        rs.getString(6), rs.getString(7), rs.getString(8), rs.getString(9), true), t.getValue(), clientId);
        return r.isEmpty() ? new ClientProfile(clientId, false, null, null, null, null, null, null, null, null, false) : r.get(0);
    }

    @Transactional
    public ClientProfile saveClient(TenantId t, UUID clientId, ClientBody b, UUID by) {
        requireClient(t, clientId);
        String fw = blank(b.reportingFramework());
        bad(ProfileRules.clientProblem(fw, b.yearEndMonth(), b.yearEndDay(), b.firstAuditYear(), LocalDate.now().getYear(),
                b.previousAuditor(), b.taxNo(), b.vatNo(), b.address()));
        jdbc.update("INSERT INTO ap_client_profile (client_id, tenant_id, public_interest, reporting_framework, year_end_month, year_end_day, first_audit_year, previous_auditor, tax_no, vat_no, address, updated_by) "
                        + "VALUES (?,?,?,?,?,?,?,?,?,?,?,?) ON CONFLICT (client_id) DO UPDATE SET public_interest = EXCLUDED.public_interest, reporting_framework = EXCLUDED.reporting_framework, "
                        + "year_end_month = EXCLUDED.year_end_month, year_end_day = EXCLUDED.year_end_day, first_audit_year = EXCLUDED.first_audit_year, previous_auditor = EXCLUDED.previous_auditor, "
                        + "tax_no = EXCLUDED.tax_no, vat_no = EXCLUDED.vat_no, address = EXCLUDED.address, updated_by = EXCLUDED.updated_by, updated_at = now() WHERE ap_client_profile.tenant_id = EXCLUDED.tenant_id",
                clientId, t.getValue(), Boolean.TRUE.equals(b.publicInterest()), fw, b.yearEndMonth(), b.yearEndDay(), b.firstAuditYear(),
                blank(b.previousAuditor()), blank(b.taxNo()), blank(b.vatNo()), blank(b.address()), by);
        return client(t, clientId);
    }

    @Transactional(readOnly = true)
    public EngagementProfile engagement(TenantId t, UUID engagementId) {
        UUID clientId = engagementClient(t, engagementId);
        ClientProfile c = client(t, clientId);
        List<EngagementProfile> r = jdbc.query("SELECT public_interest, reporting_framework, first_year, note FROM ap_engagement_profile WHERE tenant_id = ? AND engagement_id = ?",
                (rs, i) -> build(engagementId, (Boolean) rs.getObject(1), rs.getString(2), rs.getBoolean(3), rs.getString(4), c, true), t.getValue(), engagementId);
        return r.isEmpty() ? build(engagementId, null, null, false, null, c, false) : r.get(0);
    }

    @Transactional
    public EngagementProfile saveEngagement(TenantId t, UUID engagementId, EngagementBody b, UUID by) {
        engagementClient(t, engagementId);
        String fw = blank(b.reportingFramework());
        bad(ProfileRules.engagementProblem(fw, b.note()));
        jdbc.update("INSERT INTO ap_engagement_profile (engagement_id, tenant_id, public_interest, reporting_framework, first_year, note, updated_by) VALUES (?,?,?,?,?,?,?) "
                        + "ON CONFLICT (engagement_id) DO UPDATE SET public_interest = EXCLUDED.public_interest, reporting_framework = EXCLUDED.reporting_framework, first_year = EXCLUDED.first_year, "
                        + "note = EXCLUDED.note, updated_by = EXCLUDED.updated_by, updated_at = now() WHERE ap_engagement_profile.tenant_id = EXCLUDED.tenant_id",
                engagementId, t.getValue(), b.publicInterest(), fw, Boolean.TRUE.equals(b.firstYear()), blank(b.note()), by);
        return engagement(t, engagementId);
    }

    private static EngagementProfile build(UUID id, Boolean pi, String fw, boolean first, String note, ClientProfile c, boolean recorded) {
        return new EngagementProfile(id, pi, fw, first, note, ProfileRules.effective(pi, c.publicInterest()), ProfileRules.effective(fw, c.reportingFramework()), recorded);
    }

    private void requireClient(TenantId t, UUID clientId) {
        List<Integer> r = jdbc.query("SELECT 1 FROM ap_clients WHERE tenant_id = ? AND id = ?", (rs, i) -> 1, t.getValue(), clientId);
        if (r.isEmpty()) throw new ResourceNotFoundException("AuditClient", clientId.toString());
    }

    private UUID engagementClient(TenantId t, UUID engagementId) {
        List<UUID> r = jdbc.query("SELECT client_id FROM ap_engagements WHERE tenant_id = ? AND id = ?", (rs, i) -> rs.getObject(1, UUID.class), t.getValue(), engagementId);
        if (r.isEmpty()) throw new ResourceNotFoundException("AuditEngagement", engagementId.toString());
        return r.get(0);
    }

    private static String blank(String s) { return s == null || s.isBlank() ? null : s.trim(); }

    private static void bad(String problem) {
        if (problem != null) throw new HandyFlowException(problem, HttpStatus.BAD_REQUEST, "INVALID");
    }
}
