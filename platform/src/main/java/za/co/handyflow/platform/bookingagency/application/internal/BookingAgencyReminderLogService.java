package za.co.handyflow.platform.bookingagency.application.internal;

import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import za.co.handyflow.platform.bookingagency.domain.model.ReminderLogRules;
import za.co.handyflow.platform.bookingagency.dto.ReminderLogResponse;
import za.co.handyflow.platform.bookingagency.dto.ReminderLogResponse.Sent;
import za.co.handyflow.platform.bookingagency.dto.ReminderLogResponse.Upcoming;
import za.co.handyflow.platform.shared.TenantId;

import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

/**
 * A read-only view of the reminder emails: what went out in the last few days, and what the next two days hold, with the reason when a
 * booking will not get one. It reads the same columns the hourly job writes, so it cannot disagree with it. Every query carries the tenant.
 */
@Service
@RequiredArgsConstructor
public class BookingAgencyReminderLogService {

    public static final int DEFAULT_DAYS = 14;
    public static final int MAX_DAYS = 30;
    private static final int LIMIT = 200;
    private static final ZoneId SA = ZoneId.of("Africa/Johannesburg");

    private final JdbcTemplate jdbc;
    private final AccessLogService accessLog;

    @Transactional(readOnly = true)
    public ReminderLogResponse log(TenantId tenantId, Integer daysParam) {
        int days = daysParam == null ? DEFAULT_DAYS : Math.max(1, Math.min(MAX_DAYS, daysParam));
        Instant now = Instant.now();
        Instant since = now.minusSeconds(days * 86_400L);
        UUID tenant = tenantId.getValue();
        List<Sent> sent = new ArrayList<>();
        Set<UUID> clientsShown = new LinkedHashSet<>();

        // Booking reminders. The upgrade that added the column marked every past booking as "sent" at that moment; a real reminder is always
        // sent before the booking starts, so rows stamped after their start are left out.
        jdbc.query("""
                SELECT b.reminder_sent_at AS at, b.client_id, c.trading_name, b.booking_number, b.customer_name, b.customer_email, b.start_datetime
                FROM booka_bookings b JOIN booka_agency_clients c ON c.id = b.client_id AND c.tenant_id = b.tenant_id
                WHERE b.tenant_id = ? AND b.reminder_sent_at >= ?
                  AND b.reminder_sent_at <= (b.start_datetime AT TIME ZONE 'Africa/Johannesburg')
                ORDER BY b.reminder_sent_at DESC LIMIT ?
                """, rs -> {
            UUID client = UUID.fromString(rs.getString("client_id"));
            clientsShown.add(client);
            sent.add(new Sent("BOOKING", rs.getTimestamp("at").toInstant(), client, rs.getString("trading_name"), rs.getString("booking_number"),
                    rs.getString("customer_name"), "Reminder for " + start(rs.getObject("start_datetime", LocalDateTime.class)) + " to " + rs.getString("customer_email")));
        }, tenant, java.sql.Timestamp.from(since), LIMIT);

        jdbc.query("""
                SELECT b.approval_nudged_at AS at, b.client_id, c.trading_name, b.booking_number, b.customer_name, b.approval_nudge_count, c.contact_email
                FROM booka_bookings b JOIN booka_agency_clients c ON c.id = b.client_id AND c.tenant_id = b.tenant_id
                WHERE b.tenant_id = ? AND b.approval_nudge_count > 0 AND b.approval_nudged_at >= ?
                ORDER BY b.approval_nudged_at DESC LIMIT ?
                """, rs -> {
            UUID client = UUID.fromString(rs.getString("client_id"));
            clientsShown.add(client);
            sent.add(new Sent("APPROVAL", rs.getTimestamp("at").toInstant(), client, rs.getString("trading_name"), rs.getString("booking_number"),
                    rs.getString("customer_name"), "Approval reminder " + rs.getInt("approval_nudge_count") + " of 2 to " + rs.getString("contact_email")));
        }, tenant, java.sql.Timestamp.from(since), LIMIT);

        jdbc.query("""
                SELECT i.last_reminder_at AS at, i.client_id, c.trading_name, i.invoice_number, i.reminder_count, c.contact_email
                FROM booka_invoices i JOIN booka_agency_clients c ON c.id = i.client_id AND c.tenant_id = i.tenant_id
                WHERE i.tenant_id = ? AND i.reminder_count > 0 AND i.last_reminder_at >= ?
                ORDER BY i.last_reminder_at DESC LIMIT ?
                """, rs -> {
            UUID client = UUID.fromString(rs.getString("client_id"));
            clientsShown.add(client);
            sent.add(new Sent("INVOICE", rs.getTimestamp("at").toInstant(), client, rs.getString("trading_name"), rs.getString("invoice_number"),
                    null, "Payment reminder " + rs.getInt("reminder_count") + " of 3 to " + rs.getString("contact_email")));
        }, tenant, java.sql.Timestamp.from(since), LIMIT);
        sent.sort(Comparator.comparing(Sent::at).reversed());

        // The next two days: confirmed bookings that have not started.
        List<Upcoming> upcoming = new ArrayList<>();
        LocalDateTime saNow = LocalDateTime.ofInstant(now, SA);
        jdbc.query("""
                SELECT b.client_id, c.trading_name, c.timezone, c.customer_reminders, b.booking_number, b.customer_name, b.customer_email,
                       b.start_datetime, b.created_at, b.reminder_sent_at, o.name AS offering
                FROM booka_bookings b
                JOIN booka_agency_clients c ON c.id = b.client_id AND c.tenant_id = b.tenant_id AND c.status = 'ACTIVE'
                LEFT JOIN booka_offerings o ON o.id = b.offering_id
                WHERE b.tenant_id = ? AND b.status = 'CONFIRMED' AND b.start_datetime >= ? AND b.start_datetime <= ?
                ORDER BY b.start_datetime LIMIT ?
                """, rs -> {
            LocalDateTime start = rs.getObject("start_datetime", LocalDateTime.class);
            String tz = rs.getString("timezone");
            // A client in another time zone: "has it started" is judged on their clock.
            if (!start.isAfter(LocalDateTime.ofInstant(now, za.co.handyflow.platform.bookingagency.domain.model.ReminderRules.zone(tz)))) return;
            var created = rs.getTimestamp("created_at");
            var sentAt = rs.getTimestamp("reminder_sent_at");
            var f = ReminderLogRules.forecast(rs.getBoolean("customer_reminders"), rs.getString("customer_email"),
                    sentAt == null ? null : sentAt.toInstant(), start, created == null ? null : created.toInstant(), tz, now);
            UUID client = UUID.fromString(rs.getString("client_id"));
            clientsShown.add(client);
            upcoming.add(new Upcoming(client, rs.getString("trading_name"), rs.getString("booking_number"), rs.getString("customer_name"), rs.getString("customer_email"),
                    rs.getString("offering"), start, f.state().name(), f.reason(), f.goesOutFrom(), f.willSend()));
        }, tenant, saNow.minusDays(1), saNow.plusDays(3), LIMIT);

        // Customer emails are shown, so this is a look at customer details: written once per person and client in ten minutes, like the diary.
        for (UUID client : clientsShown) accessLog.viewed(tenantId, client, AccessLogService.REMINDERS_VIEW, "Reminder log");
        return new ReminderLogResponse(days, sent, upcoming);
    }

    private static String start(LocalDateTime t) {
        return t == null ? "" : t.toLocalDate() + " " + t.toLocalTime().toString().substring(0, 5);
    }
}
