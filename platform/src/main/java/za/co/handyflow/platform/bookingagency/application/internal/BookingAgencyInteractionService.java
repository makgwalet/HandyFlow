package za.co.handyflow.platform.bookingagency.application.internal;

import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import za.co.handyflow.platform.bookingagency.domain.model.BookAgencyClient;
import za.co.handyflow.platform.bookingagency.domain.model.InteractionRules;
import za.co.handyflow.platform.bookingagency.domain.model.ReminderRules;
import za.co.handyflow.platform.bookingagency.domain.repository.BookAgencyClientRepository;
import za.co.handyflow.platform.bookingagency.dto.InteractionResponse;
import za.co.handyflow.platform.bookingagency.dto.InteractionSummaryResponse;
import za.co.handyflow.platform.bookingagency.dto.LogInteractionRequest;
import za.co.handyflow.platform.shared.HandyFlowException;
import za.co.handyflow.platform.shared.TenantId;

import java.sql.Timestamp;
import java.time.Instant;
import java.time.YearMonth;
import java.time.format.DateTimeParseException;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * The interaction log: one row for every contact the agency handled for a client. Rows are only ever added; the database refuses to delete
 * them or change their facts. Every read and write is scoped by tenant AND client. A month is the calendar month in the client's time zone.
 */
@Service
@RequiredArgsConstructor
public class BookingAgencyInteractionService {

    private static final int LIST_LIMIT = 500;

    private final JdbcTemplate jdbc;
    private final BookAgencyClientRepository clientRepo;
    private final AccessLogService accessLog;

    private static final String COLS = "id, client_id, channel, direction, outcome, caller_name, caller_phone, started_at, duration_seconds, notes, agent_name, logged_at";

    private static final RowMapper<InteractionResponse> MAP = (rs, i) -> new InteractionResponse(
            rs.getObject("id", UUID.class), rs.getObject("client_id", UUID.class), rs.getString("channel"), rs.getString("direction"), rs.getString("outcome"),
            rs.getString("caller_name"), rs.getString("caller_phone"), rs.getTimestamp("started_at").toInstant(), rs.getInt("duration_seconds"),
            rs.getString("notes"), rs.getString("agent_name"), rs.getTimestamp("logged_at").toInstant());

    @Transactional
    public InteractionResponse log(TenantId tenantId, UUID clientId, LogInteractionRequest req, UUID userId, String userName) {
        requireClient(tenantId, clientId);
        Instant now = Instant.now();
        String problem = InteractionRules.problem(req.channel(), req.direction(), req.outcome(), req.callerName(), req.callerPhone(),
                req.startedAt(), req.durationMinutes(), req.notes(), now);
        if (problem != null) throw new HandyFlowException(problem, HttpStatus.BAD_REQUEST, "BAD_INTERACTION");
        UUID id = UUID.randomUUID();
        jdbc.update("""
                INSERT INTO booka_interactions (id, tenant_id, client_id, channel, direction, outcome, caller_name, caller_phone, started_at, duration_seconds, notes, agent_id, agent_name)
                VALUES (?,?,?,?,?,?,?,?,?,?,?,?,?)
                """, id, tenantId.getValue(), clientId, InteractionRules.upper(req.channel()), InteractionRules.upper(req.direction()), InteractionRules.upper(req.outcome()),
                blankToNull(req.callerName()), blankToNull(req.callerPhone()), Timestamp.from(req.startedAt()), InteractionRules.seconds(req.durationMinutes()),
                blankToNull(req.notes()), userId, userName);
        accessLog.did(tenantId, clientId, null, AccessLogService.INTERACTION_LOGGED, InteractionRules.upper(req.channel()) + " " + InteractionRules.upper(req.outcome()));
        return jdbc.query("SELECT " + COLS + " FROM booka_interactions WHERE id = ? AND tenant_id = ?", MAP, id, tenantId.getValue()).get(0);
    }

    /** Newest first, at most 500, for one month. */
    @Transactional(readOnly = true)
    public List<InteractionResponse> list(TenantId tenantId, UUID clientId, String month) {
        BookAgencyClient client = requireClient(tenantId, clientId);
        Instant[] range = range(client, month);
        accessLog.viewed(tenantId, clientId, AccessLogService.INTERACTIONS_VIEW, "Interaction log");
        return jdbc.query("SELECT " + COLS + " FROM booka_interactions WHERE tenant_id = ? AND client_id = ? AND started_at >= ? AND started_at < ? ORDER BY started_at DESC LIMIT " + LIST_LIMIT,
                MAP, tenantId.getValue(), clientId, Timestamp.from(range[0]), Timestamp.from(range[1]));
    }

    /** Counts and minutes for one month. The portal uses this too (after it has checked the grant). */
    @Transactional(readOnly = true)
    public InteractionSummaryResponse summary(UUID tenantId, UUID clientId, String month) {
        BookAgencyClient client = clientRepo.findActiveById(tenantId, clientId)
                .orElseThrow(() -> new HandyFlowException("Client not found", HttpStatus.NOT_FOUND, "CLIENT_NOT_FOUND"));
        Instant[] range = range(client, month);
        Map<String, Integer> byOutcome = new LinkedHashMap<>();
        Map<String, Integer> byChannel = new LinkedHashMap<>();
        int[] totals = new int[2];
        jdbc.query("SELECT outcome, channel, duration_seconds FROM booka_interactions WHERE tenant_id = ? AND client_id = ? AND started_at >= ? AND started_at < ?", rs -> {
            byOutcome.merge(rs.getString("outcome"), 1, Integer::sum);
            byChannel.merge(rs.getString("channel"), 1, Integer::sum);
            totals[0]++;
            totals[1] += rs.getInt("duration_seconds");
        }, tenantId, clientId, Timestamp.from(range[0]), Timestamp.from(range[1]));
        return new InteractionSummaryResponse(YearMonth.from(range[0].atZone(ReminderRules.zone(client.getTimezone()))).toString(), totals[0], Math.round(totals[1] / 60f), byOutcome, byChannel);
    }

    @Transactional(readOnly = true)
    public InteractionSummaryResponse summary(TenantId tenantId, UUID clientId, String month) {
        return summary(tenantId.getValue(), clientId, month);
    }

    /** The first moment of the month and of the next month, in the client's time zone. A missing month means this month. */
    private static Instant[] range(BookAgencyClient client, String month) {
        var zone = ReminderRules.zone(client.getTimezone());
        YearMonth ym;
        try {
            ym = month == null || month.isBlank() ? YearMonth.now(zone) : YearMonth.parse(month.trim());
        } catch (DateTimeParseException e) {
            throw new HandyFlowException("The month must look like 2026-12.", HttpStatus.BAD_REQUEST, "BAD_MONTH");
        }
        return new Instant[]{ym.atDay(1).atStartOfDay(zone).toInstant(), ym.plusMonths(1).atDay(1).atStartOfDay(zone).toInstant()};
    }

    private BookAgencyClient requireClient(TenantId tenantId, UUID clientId) {
        return clientRepo.findActiveById(tenantId.getValue(), clientId)
                .orElseThrow(() -> new HandyFlowException("Client not found", HttpStatus.NOT_FOUND, "CLIENT_NOT_FOUND"));
    }

    private static String blankToNull(String s) { return s == null || s.isBlank() ? null : s.trim(); }
}
