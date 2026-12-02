package za.co.handyflow.platform.desk.application.internal;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.dao.EmptyResultDataAccessException;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import za.co.handyflow.platform.audittrail.application.AuditTrailFacade;
import za.co.handyflow.platform.desk.domain.model.DeskKbRules;
import za.co.handyflow.platform.desk.domain.model.DeskTicket;
import za.co.handyflow.platform.desk.domain.repository.DeskTicketRepository;
import za.co.handyflow.platform.desk.dto.*;
import za.co.handyflow.platform.shared.HandyFlowException;
import za.co.handyflow.platform.shared.ResourceNotFoundException;
import za.co.handyflow.platform.shared.TenantId;

import java.time.Instant;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Knowledge base: articles staff write, search, suggestions for a ticket, and the public read-only view for customers.
 * Only PUBLISHED articles with a PUBLIC audience ever reach the portal. Article text is plain text and is shown as text.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class DeskKbService {

    private static final int FETCH_LIMIT = 500;
    private static final int PORTAL_LIST_LIMIT = 50;

    private final JdbcTemplate jdbc;
    private final DeskService deskService;
    private final DeskTicketRepository ticketRepo;
    private final AuditTrailFacade auditTrail;

    private static HandyFlowException bad(String message, String code) {
        return new HandyFlowException(message, HttpStatus.BAD_REQUEST, code);
    }

    private record Row(UUID id, String title, String summary, String body, UUID categoryId, String status, String audience,
                       String authorName, int yes, int no, int views, Instant publishedAt, Instant updatedAt) {}

    private static final String COLS = "id, title, summary, body, category_id, status, audience, author_name, helpful_yes, helpful_no, "
            + "view_count, published_at, updated_at";

    private static Row mapRow(java.sql.ResultSet rs, int i) throws java.sql.SQLException {
        java.sql.Timestamp pub = rs.getTimestamp("published_at");
        return new Row(rs.getObject("id", UUID.class), rs.getString("title"), rs.getString("summary"), rs.getString("body"),
                rs.getObject("category_id", UUID.class), rs.getString("status"), rs.getString("audience"), rs.getString("author_name"),
                rs.getInt("helpful_yes"), rs.getInt("helpful_no"), rs.getInt("view_count"),
                pub == null ? null : pub.toInstant(), rs.getTimestamp("updated_at").toInstant());
    }

    private KbArticleDto toDto(Row r) {
        return new KbArticleDto(r.id(), r.title(), r.summary(), r.body(), r.categoryId(), r.status(), r.audience(), r.authorName(),
                r.yes(), r.no(), r.views(), r.publishedAt(), r.updatedAt());
    }

    private KbListItem toItem(Row r) {
        return new KbListItem(r.id(), r.title(), DeskKbRules.snippet(r.summary(), r.body(), 160), r.status(), r.audience(), r.yes(), r.no(), r.updatedAt());
    }

    private Row load(TenantId tenantId, UUID id) {
        try {
            return jdbc.queryForObject("SELECT " + COLS + " FROM desk_kb_articles WHERE id = ? AND tenant_id = ?",
                    DeskKbService::mapRow, id, tenantId.getValue());
        } catch (EmptyResultDataAccessException e) {
            throw new HandyFlowException("Article not found", HttpStatus.NOT_FOUND, "NOT_FOUND");
        }
    }

    /** Ranks rows against the words (best first, ties newest first); with no words, newest first. */
    private static List<Row> rank(List<Row> rows, List<String> terms) {
        if (terms.isEmpty()) return rows.stream().sorted(Comparator.comparing(Row::updatedAt).reversed()).toList();
        return rows.stream()
                .map(r -> Map.entry(r, DeskKbRules.score(terms, r.title(), r.summary(), r.body())))
                .filter(e -> e.getValue() > 0)
                .sorted(Comparator.<Map.Entry<Row, Integer>>comparingInt(Map.Entry::getValue).reversed()
                        .thenComparing(e -> e.getKey().updatedAt(), Comparator.reverseOrder()))
                .map(Map.Entry::getKey).toList();
    }

    // ── Staff ─────────────────────────────────────────────────────────────────

    @Transactional(readOnly = true)
    public List<KbListItem> list(TenantId tenantId, String q, String status) {
        String st = status == null || status.isBlank() ? null : status.toUpperCase();
        if (st != null && !DeskKbRules.STATUSES.contains(st)) throw bad("Unknown status", "DESK_INVALID_INPUT");
        List<Row> rows = jdbc.query("SELECT " + COLS + " FROM desk_kb_articles WHERE tenant_id = ? "
                + (st == null ? "" : "AND status = '" + st + "' ") + "ORDER BY updated_at DESC LIMIT " + FETCH_LIMIT,
                DeskKbService::mapRow, tenantId.getValue());
        return rank(rows, DeskKbRules.terms(q)).stream().map(this::toItem).toList();
    }

    @Transactional(readOnly = true)
    public KbArticleDto get(TenantId tenantId, UUID id) {
        return toDto(load(tenantId, id));
    }

    @Transactional
    public KbArticleDto create(TenantId tenantId, UUID userId, KbArticleRequest req) {
        String audience = req.audience() == null || req.audience().isBlank() ? "INTERNAL" : req.audience().toUpperCase();
        String problem = DeskKbRules.problem(req.title(), req.summary(), req.body(), audience);
        if (problem != null) throw bad(problem, "DESK_INVALID_INPUT");
        requireCategory(tenantId, req.categoryId());
        UUID id = UUID.randomUUID();
        jdbc.update("INSERT INTO desk_kb_articles (id, tenant_id, title, summary, body, category_id, audience, author_id, author_name) "
                        + "VALUES (?,?,?,?,?,?,?,?,?)",
                id, tenantId.getValue(), req.title().strip(), blankToNull(req.summary()), req.body().strip(), req.categoryId(), audience,
                userId, deskService.currentUserName(userId));
        auditTrail.record(tenantId, "DESK_KB_ARTICLE_CREATED", "DESK_KB_ARTICLE", id, null, Map.of("title", req.title().strip(), "audience", audience));
        return get(tenantId, id);
    }

    @Transactional
    public KbArticleDto update(TenantId tenantId, UUID id, KbArticleRequest req) {
        Row before = load(tenantId, id);
        String audience = req.audience() == null || req.audience().isBlank() ? before.audience() : req.audience().toUpperCase();
        String problem = DeskKbRules.problem(req.title(), req.summary(), req.body(), audience);
        if (problem != null) throw bad(problem, "DESK_INVALID_INPUT");
        requireCategory(tenantId, req.categoryId());
        jdbc.update("UPDATE desk_kb_articles SET title = ?, summary = ?, body = ?, category_id = ?, audience = ?, updated_at = NOW() "
                        + "WHERE id = ? AND tenant_id = ?",
                req.title().strip(), blankToNull(req.summary()), req.body().strip(), req.categoryId(), audience, id, tenantId.getValue());
        auditTrail.record(tenantId, "DESK_KB_ARTICLE_CHANGED", "DESK_KB_ARTICLE", id,
                Map.of("title", before.title(), "audience", before.audience()), Map.of("title", req.title().strip(), "audience", audience));
        return get(tenantId, id);
    }

    @Transactional
    public KbArticleDto setStatus(TenantId tenantId, UUID id, String statusIn) {
        String to = statusIn == null ? "" : statusIn.toUpperCase();
        if (!DeskKbRules.STATUSES.contains(to)) throw bad("Status must be DRAFT, PUBLISHED or ARCHIVED", "DESK_INVALID_INPUT");
        Row r = load(tenantId, id);
        if (!DeskKbRules.canMove(r.status(), to)) {
            throw new HandyFlowException("An article that is " + r.status() + " cannot be moved to " + to, HttpStatus.CONFLICT, "DESK_KB_INVALID_MOVE");
        }
        jdbc.update("UPDATE desk_kb_articles SET status = ?, published_at = CASE WHEN ? = 'PUBLISHED' THEN NOW() ELSE published_at END, "
                + "updated_at = NOW() WHERE id = ? AND tenant_id = ?", to, to, id, tenantId.getValue());
        auditTrail.record(tenantId, "DESK_KB_ARTICLE_" + to, "DESK_KB_ARTICLE", id, Map.of("status", r.status()),
                Map.of("status", to, "title", r.title(), "audience", r.audience()));
        return get(tenantId, id);
    }

    /** Published articles that look relevant to a ticket (its subject and the start of its description), best first. */
    @Transactional(readOnly = true)
    public List<KbListItem> suggestionsForTicket(TenantId tenantId, UUID ticketId) {
        DeskTicket t = ticketRepo.findByIdAndTenantId(ticketId, tenantId)
                .orElseThrow(() -> new ResourceNotFoundException("Ticket", ticketId.toString()));
        DeskAccess.requireVisible(jdbc, tenantId, t);
        String d = t.getDescription() == null ? "" : t.getDescription();
        List<String> terms = DeskKbRules.terms(t.getSubject() + " " + d.substring(0, Math.min(d.length(), 300)));
        List<Row> rows = jdbc.query("SELECT " + COLS + " FROM desk_kb_articles WHERE tenant_id = ? AND status = 'PUBLISHED' "
                + "ORDER BY updated_at DESC LIMIT " + FETCH_LIMIT, DeskKbService::mapRow, tenantId.getValue());
        return rank(rows, terms).stream().limit(3).map(this::toItem).toList();
    }

    private void requireCategory(TenantId tenantId, UUID categoryId) {
        if (categoryId == null) return;
        Integer n = jdbc.queryForObject("SELECT COUNT(*) FROM desk_categories WHERE id = ? AND tenant_id = ?", Integer.class, categoryId, tenantId.getValue());
        if (n == null || n == 0) throw bad("Category not found", "DESK_CATEGORY_INVALID");
    }

    private static String blankToNull(String v) { return v == null || v.isBlank() ? null : v.strip(); }

    // ── Customer portal ───────────────────────────────────────────────────────

    private TenantId tenantBySlug(String slug) {
        try {
            return TenantId.of(jdbc.queryForObject("SELECT id::text FROM tenants WHERE slug = ?", String.class, slug));
        } catch (EmptyResultDataAccessException e) {
            throw new HandyFlowException("Company not found", HttpStatus.NOT_FOUND, "NOT_FOUND");
        }
    }

    private List<Row> publicRows(TenantId tenantId) {
        return jdbc.query("SELECT " + COLS + " FROM desk_kb_articles WHERE tenant_id = ? AND status = 'PUBLISHED' AND audience = 'PUBLIC' "
                + "ORDER BY updated_at DESC LIMIT " + FETCH_LIMIT, DeskKbService::mapRow, tenantId.getValue());
    }

    /** Search the public articles; with no usable words returns the newest ones. */
    @Transactional(readOnly = true)
    public List<PortalKbItem> portalSearch(String slug, String q, int limit) {
        TenantId tenantId = tenantBySlug(slug);
        int cap = Math.max(1, Math.min(limit, PORTAL_LIST_LIMIT));
        return rank(publicRows(tenantId), DeskKbRules.terms(q)).stream().limit(cap)
                .map(r -> new PortalKbItem(r.id(), r.title(), DeskKbRules.snippet(r.summary(), r.body(), 160))).toList();
    }

    @Transactional
    public PortalKbArticle portalRead(String slug, UUID id) {
        TenantId tenantId = tenantBySlug(slug);
        Row r = publicRow(tenantId, id);
        jdbc.update("UPDATE desk_kb_articles SET view_count = view_count + 1 WHERE id = ? AND tenant_id = ?", id, tenantId.getValue());
        return new PortalKbArticle(r.id(), r.title(), r.summary(), r.body(), r.updatedAt());
    }

    @Transactional
    public void portalFeedback(String slug, UUID id, boolean helpful) {
        TenantId tenantId = tenantBySlug(slug);
        publicRow(tenantId, id);
        jdbc.update(helpful
                        ? "UPDATE desk_kb_articles SET helpful_yes = helpful_yes + 1 WHERE id = ? AND tenant_id = ?"
                        : "UPDATE desk_kb_articles SET helpful_no = helpful_no + 1 WHERE id = ? AND tenant_id = ?",
                id, tenantId.getValue());
    }

    /** A draft, archived or internal article looks exactly like one that does not exist. */
    private Row publicRow(TenantId tenantId, UUID id) {
        Row r = load(tenantId, id);
        if (!"PUBLISHED".equals(r.status()) || !"PUBLIC".equals(r.audience())) {
            throw new HandyFlowException("Article not found", HttpStatus.NOT_FOUND, "NOT_FOUND");
        }
        return r;
    }
}
