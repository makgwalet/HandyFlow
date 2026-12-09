package za.co.handyflow.platform.auditpractice.application.internal;

import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import za.co.handyflow.platform.shared.BusinessTime;
import za.co.handyflow.platform.shared.HandyFlowException;
import za.co.handyflow.platform.shared.ResourceNotFoundException;
import za.co.handyflow.platform.shared.TenantId;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

/** The register of external confirmations of an engagement. Every query is limited to the firm. */
@Service
@RequiredArgsConstructor
public class ConfirmationService {

    public record Confirmation(UUID id, String ref, String type, String partyName, String accountRef, String currency, BigDecimal bookAmount, UUID stepId, UUID workpaperId, String status,
                               LocalDate sentOn, Boolean sentDirect, LocalDate dueOn, boolean overdue, LocalDate repliedOn, BigDecimal replyAmount, Boolean replyDirect, BigDecimal difference,
                               String differenceNote, String alternativeNote, String cancelReason) {}
    public record Summary(int total, int sent, int replied, int outstanding, int overdue, int noReply, int withDifference) {}
    public record Overview(List<Confirmation> items, Summary summary) {}
    public record Body(String type, String partyName, String accountRef, String currency, BigDecimal bookAmount, UUID stepId, UUID workpaperId) {}
    public record SendBody(LocalDate sentOn, LocalDate dueOn, Boolean sentDirect) {}
    public record ReplyBody(LocalDate repliedOn, BigDecimal replyAmount, Boolean replyDirect, String differenceNote) {}
    public record NoteBody(String note) {}

    private final JdbcTemplate jdbc;

    private static LocalDate today() { return BusinessTime.today(BusinessTime.DEFAULT_ZONE, Instant.now()); }

    @Transactional(readOnly = true)
    public Overview overview(TenantId t, UUID engagementId) {
        status(t, engagementId);
        LocalDate today = today();
        List<Confirmation> items = jdbc.query("SELECT id, seq, conf_type, party_name, account_ref, currency, book_amount, step_id, workpaper_id, status, sent_on, sent_direct, due_on, replied_on, reply_amount, "
                        + "reply_direct, difference_note, alternative_note, cancel_reason FROM ap_confirmations WHERE tenant_id = ? AND engagement_id = ? ORDER BY seq",
                (rs, i) -> {
                    String st = rs.getString(10);
                    BigDecimal book = rs.getBigDecimal(7), reply = rs.getBigDecimal(15);
                    LocalDate due = rs.getObject(13, LocalDate.class);
                    return new Confirmation(rs.getObject(1, UUID.class), String.format("CONF-%03d", rs.getInt(2)), rs.getString(3), rs.getString(4), rs.getString(5), rs.getString(6), book,
                            rs.getObject(8, UUID.class), rs.getObject(9, UUID.class), st, rs.getObject(11, LocalDate.class), (Boolean) rs.getObject(12), due, ConfirmationRules.overdue(st, due, today),
                            rs.getObject(14, LocalDate.class), reply, (Boolean) rs.getObject(16), ConfirmationRules.difference(book, reply), rs.getString(17), rs.getString(18), rs.getString(19));
                }, t.getValue(), engagementId);
        int sent = 0, replied = 0, outstanding = 0, overdue = 0, noReply = 0, diff = 0;
        for (Confirmation c : items) {
            if (!"DRAFT".equals(c.status()) && !"CANCELLED".equals(c.status())) sent++;
            if ("REPLIED".equals(c.status())) replied++;
            if ("SENT".equals(c.status())) outstanding++;
            if (c.overdue()) overdue++;
            if ("NO_REPLY".equals(c.status())) noReply++;
            if (c.difference() != null && c.difference().signum() != 0) diff++;
        }
        return new Overview(items, new Summary(items.size(), sent, replied, outstanding, overdue, noReply, diff));
    }

    @Transactional
    public Overview add(TenantId t, UUID engagementId, Body b, UUID by) {
        bad(WorkpaperRules.openProblem(status(t, engagementId)));
        bad(ConfirmationRules.detailProblem(b.type(), b.partyName(), b.currency(), b.bookAmount()));
        links(t, engagementId, b);
        jdbc.query("SELECT pg_advisory_xact_lock(hashtextextended(?, 0))", rs -> { }, t.getValue() + ":ap-conf:" + engagementId);
        Integer next = jdbc.queryForObject("SELECT COALESCE(MAX(seq), 0) + 1 FROM ap_confirmations WHERE tenant_id = ? AND engagement_id = ?", Integer.class, t.getValue(), engagementId);
        jdbc.update("INSERT INTO ap_confirmations (tenant_id, engagement_id, seq, conf_type, party_name, account_ref, currency, book_amount, step_id, workpaper_id, created_by) VALUES (?,?,?,?,?,?,?,?,?,?,?)",
                t.getValue(), engagementId, next, b.type(), b.partyName().trim(), blank(b.accountRef()), cur(b.currency()), b.bookAmount(), b.stepId(), b.workpaperId(), by);
        return overview(t, engagementId);
    }

    @Transactional
    public Overview edit(TenantId t, UUID engagementId, UUID id, Body b) {
        bad(WorkpaperRules.openProblem(status(t, engagementId)));
        bad(ConfirmationRules.editProblem(row(t, engagementId, id).status()));
        bad(ConfirmationRules.detailProblem(b.type(), b.partyName(), b.currency(), b.bookAmount()));
        links(t, engagementId, b);
        jdbc.update("UPDATE ap_confirmations SET conf_type = ?, party_name = ?, account_ref = ?, currency = ?, book_amount = ?, step_id = ?, workpaper_id = ?, updated_at = now() WHERE tenant_id = ? AND engagement_id = ? AND id = ?",
                b.type(), b.partyName().trim(), blank(b.accountRef()), cur(b.currency()), b.bookAmount(), b.stepId(), b.workpaperId(), t.getValue(), engagementId, id);
        return overview(t, engagementId);
    }

    @Transactional
    public Overview send(TenantId t, UUID engagementId, UUID id, SendBody b, UUID by) {
        bad(WorkpaperRules.openProblem(status(t, engagementId)));
        bad(ConfirmationRules.sendProblem(row(t, engagementId, id).status(), b.sentOn(), b.dueOn(), today()));
        jdbc.update("UPDATE ap_confirmations SET status = 'SENT', sent_on = ?, due_on = ?, sent_direct = ?, sent_by = ?, updated_at = now() WHERE tenant_id = ? AND engagement_id = ? AND id = ?",
                b.sentOn(), b.dueOn(), b.sentDirect(), by, t.getValue(), engagementId, id);
        return overview(t, engagementId);
    }

    @Transactional
    public Overview reply(TenantId t, UUID engagementId, UUID id, ReplyBody b) {
        bad(WorkpaperRules.openProblem(status(t, engagementId)));
        Row r = row(t, engagementId, id);
        bad(ConfirmationRules.replyProblem(r.status(), r.sentOn(), b.repliedOn(), r.bookAmount(), b.replyAmount(), b.differenceNote(), today()));
        boolean differs = ConfirmationRules.differs(r.bookAmount(), b.replyAmount());
        jdbc.update("UPDATE ap_confirmations SET status = 'REPLIED', replied_on = ?, reply_amount = ?, reply_direct = ?, difference_note = ?, updated_at = now() WHERE tenant_id = ? AND engagement_id = ? AND id = ?",
                b.repliedOn(), b.replyAmount(), b.replyDirect(), differs ? b.differenceNote().trim() : blank(b.differenceNote()), t.getValue(), engagementId, id);
        return overview(t, engagementId);
    }

    @Transactional
    public Overview noReply(TenantId t, UUID engagementId, UUID id, String note) {
        bad(WorkpaperRules.openProblem(status(t, engagementId)));
        bad(ConfirmationRules.noReplyProblem(row(t, engagementId, id).status(), note));
        jdbc.update("UPDATE ap_confirmations SET status = 'NO_REPLY', alternative_note = ?, updated_at = now() WHERE tenant_id = ? AND engagement_id = ? AND id = ?", note.trim(), t.getValue(), engagementId, id);
        return overview(t, engagementId);
    }

    @Transactional
    public Overview cancel(TenantId t, UUID engagementId, UUID id, String reason) {
        bad(WorkpaperRules.openProblem(status(t, engagementId)));
        bad(ConfirmationRules.cancelProblem(row(t, engagementId, id).status(), reason));
        jdbc.update("UPDATE ap_confirmations SET status = 'CANCELLED', cancel_reason = ?, updated_at = now() WHERE tenant_id = ? AND engagement_id = ? AND id = ?", reason.trim(), t.getValue(), engagementId, id);
        return overview(t, engagementId);
    }

    // ---- helpers ----

    private record Row(String status, LocalDate sentOn, BigDecimal bookAmount) {}

    private Row row(TenantId t, UUID engagementId, UUID id) {
        List<Row> r = jdbc.query("SELECT status, sent_on, book_amount FROM ap_confirmations WHERE tenant_id = ? AND engagement_id = ? AND id = ?",
                (rs, i) -> new Row(rs.getString(1), rs.getObject(2, LocalDate.class), rs.getBigDecimal(3)), t.getValue(), engagementId, id);
        if (r.isEmpty()) throw new ResourceNotFoundException("Confirmation", id.toString());
        return r.get(0);
    }

    private void links(TenantId t, UUID engagementId, Body b) {
        if (b.stepId() != null && count("SELECT count(*) FROM ap_programme_steps WHERE tenant_id = ? AND engagement_id = ? AND id = ?", t.getValue(), engagementId, b.stepId()) == 0)
            throw new HandyFlowException("That programme step is not on this engagement", HttpStatus.BAD_REQUEST, "INVALID");
        if (b.workpaperId() != null && count("SELECT count(*) FROM ap_workpapers WHERE tenant_id = ? AND engagement_id = ? AND id = ?", t.getValue(), engagementId, b.workpaperId()) == 0)
            throw new HandyFlowException("That workpaper is not on this engagement", HttpStatus.BAD_REQUEST, "INVALID");
    }

    private int count(String sql, Object... args) {
        Integer n = jdbc.queryForObject(sql, Integer.class, args);
        return n == null ? 0 : n;
    }

    private String status(TenantId t, UUID engagementId) {
        List<String> s = jdbc.query("SELECT status FROM ap_engagements WHERE tenant_id = ? AND id = ?", (rs, i) -> rs.getString(1), t.getValue(), engagementId);
        if (s.isEmpty()) throw new ResourceNotFoundException("Engagement", engagementId.toString());
        return s.get(0);
    }

    private static void bad(String problem) {
        if (problem != null) throw new HandyFlowException(problem, HttpStatus.BAD_REQUEST, "INVALID");
    }

    private static String blank(String s) { return s == null || s.isBlank() ? null : s.trim(); }

    private static String cur(String s) { return s == null || s.isBlank() ? null : s.trim().toUpperCase(); }
}
