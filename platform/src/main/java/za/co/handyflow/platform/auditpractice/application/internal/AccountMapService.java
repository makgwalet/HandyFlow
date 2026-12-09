package za.co.handyflow.platform.auditpractice.application.internal;

import lombok.RequiredArgsConstructor;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import za.co.handyflow.platform.shared.HandyFlowException;
import za.co.handyflow.platform.shared.ResourceNotFoundException;
import za.co.handyflow.platform.shared.TenantId;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/** The accounts of an engagement mapped to statement lines, with scope and risk links. Every query is limited to the firm. */
@Service
@RequiredArgsConstructor
public class AccountMapService {

    public record Account(UUID id, String accountCode, String accountName, String fsCaption, boolean inScope, String scopeReason, UUID riskId, String riskArea) {}
    public record Caption(String caption, int accounts, int inScope) {}
    public record Overview(List<Account> accounts, List<Caption> captions) {}
    public record AccountBody(String accountCode, String accountName, String fsCaption, Boolean inScope, String scopeReason, UUID riskId) {}
    public record ImportResult(int added, int skippedExisting, List<String> problems, Overview overview) {}

    private final JdbcTemplate jdbc;

    @Transactional(readOnly = true)
    public Overview overview(TenantId t, UUID engagementId) {
        status(t, engagementId);
        List<Account> rows = jdbc.query("SELECT a.id, a.account_code, a.account_name, a.fs_caption, a.in_scope, a.scope_reason, a.risk_id, r.area "
                        + "FROM ap_account_map a LEFT JOIN ap_risks r ON r.id = a.risk_id AND r.tenant_id = a.tenant_id "
                        + "WHERE a.tenant_id = ? AND a.engagement_id = ? ORDER BY a.fs_caption, a.account_code",
                (rs, i) -> new Account(rs.getObject(1, UUID.class), rs.getString(2), rs.getString(3), rs.getString(4), rs.getBoolean(5), rs.getString(6), rs.getObject(7, UUID.class), rs.getString(8)),
                t.getValue(), engagementId);
        Map<String, int[]> by = new LinkedHashMap<>();
        for (Account a : rows) {
            int[] c = by.computeIfAbsent(a.fsCaption(), k -> new int[2]);
            c[0]++;
            if (a.inScope()) c[1]++;
        }
        List<Caption> caps = new ArrayList<>();
        by.forEach((k, v) -> caps.add(new Caption(k, v[0], v[1])));
        return new Overview(rows, caps);
    }

    @Transactional
    public Overview add(TenantId t, UUID engagementId, AccountBody b, UUID by) {
        bad(PlanningRules.editableProblem(status(t, engagementId)));
        bad(AccountMapRules.rowProblem(b.accountCode(), b.accountName(), b.fsCaption(), b.inScope(), b.scopeReason()));
        checkRisk(t, engagementId, b.riskId());
        try {
            insert(t, engagementId, b, by);
        } catch (DuplicateKeyException e) {
            throw new HandyFlowException("That account code is already on the engagement", HttpStatus.CONFLICT, "DUPLICATE");
        }
        return overview(t, engagementId);
    }

    /** Adds the pasted accounts that are new. Codes already on the engagement are skipped and counted; bad lines are listed, nothing is guessed. */
    @Transactional
    public ImportResult importLines(TenantId t, UUID engagementId, String text, UUID by) {
        bad(PlanningRules.editableProblem(status(t, engagementId)));
        AccountMapRules.Parsed p = AccountMapRules.parse(text);
        int added = 0, skipped = 0;
        for (AccountMapRules.Line l : p.lines()) {
            int n = jdbc.update("INSERT INTO ap_account_map (tenant_id, engagement_id, account_code, account_name, fs_caption, created_by) VALUES (?,?,?,?,?,?) "
                    + "ON CONFLICT (engagement_id, lower(account_code)) DO NOTHING", t.getValue(), engagementId, l.code(), l.name(), l.caption(), by);
            if (n == 1) added++; else skipped++;
        }
        return new ImportResult(added, skipped, p.problems(), overview(t, engagementId));
    }

    @Transactional
    public Overview change(TenantId t, UUID engagementId, UUID id, AccountBody b) {
        bad(PlanningRules.editableProblem(status(t, engagementId)));
        bad(AccountMapRules.rowProblem(b.accountCode(), b.accountName(), b.fsCaption(), b.inScope(), b.scopeReason()));
        checkRisk(t, engagementId, b.riskId());
        boolean in = !Boolean.FALSE.equals(b.inScope());
        int n;
        try {
            n = jdbc.update("UPDATE ap_account_map SET account_code = ?, account_name = ?, fs_caption = ?, in_scope = ?, scope_reason = ?, risk_id = ? WHERE tenant_id = ? AND engagement_id = ? AND id = ?",
                    b.accountCode().trim(), b.accountName().trim(), b.fsCaption().trim(), in, in ? null : b.scopeReason().trim(), b.riskId(), t.getValue(), engagementId, id);
        } catch (DuplicateKeyException e) {
            throw new HandyFlowException("That account code is already on the engagement", HttpStatus.CONFLICT, "DUPLICATE");
        }
        if (n == 0) throw new ResourceNotFoundException("Account", id.toString());
        return overview(t, engagementId);
    }

    @Transactional
    public Overview remove(TenantId t, UUID engagementId, UUID id) {
        bad(PlanningRules.editableProblem(status(t, engagementId)));
        int n = jdbc.update("DELETE FROM ap_account_map WHERE tenant_id = ? AND engagement_id = ? AND id = ?", t.getValue(), engagementId, id);
        if (n == 0) throw new ResourceNotFoundException("Account", id.toString());
        return overview(t, engagementId);
    }

    // ---- helpers ----

    private void insert(TenantId t, UUID engagementId, AccountBody b, UUID by) {
        boolean in = !Boolean.FALSE.equals(b.inScope());
        jdbc.update("INSERT INTO ap_account_map (tenant_id, engagement_id, account_code, account_name, fs_caption, in_scope, scope_reason, risk_id, created_by) VALUES (?,?,?,?,?,?,?,?,?)",
                t.getValue(), engagementId, b.accountCode().trim(), b.accountName().trim(), b.fsCaption().trim(), in, in ? null : b.scopeReason().trim(), b.riskId(), by);
    }

    private void checkRisk(TenantId t, UUID engagementId, UUID riskId) {
        if (riskId == null) return;
        Integer n = jdbc.queryForObject("SELECT count(*) FROM ap_risks WHERE tenant_id = ? AND engagement_id = ? AND id = ?", Integer.class, t.getValue(), engagementId, riskId);
        if (n == null || n == 0) throw new HandyFlowException("That risk is not on this engagement", HttpStatus.BAD_REQUEST, "INVALID");
    }

    private String status(TenantId t, UUID engagementId) {
        List<String> s = jdbc.query("SELECT status FROM ap_engagements WHERE tenant_id = ? AND id = ?", (rs, i) -> rs.getString(1), t.getValue(), engagementId);
        if (s.isEmpty()) throw new ResourceNotFoundException("Engagement", engagementId.toString());
        return s.get(0);
    }

    private static void bad(String problem) {
        if (problem != null) throw new HandyFlowException(problem, HttpStatus.BAD_REQUEST, "INVALID");
    }
}
