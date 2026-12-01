-- =============================================================================
-- V1016: Customer 360 figures that add up.
--
-- What was wrong in V93:
--   * It filtered on invoice status 'SENT', which invoices never have (they are
--     ISSUED, PARTIALLY_PAID, OVERDUE ...), so "outstanding" was only ever the
--     overdue invoices.
--   * It summed the invoice TOTAL, not what is still owed, and counted drafts and
--     cancelled invoices as billed.
--   * It joined bookings and invoices in one query, so every invoice row repeated
--     once per booking: a customer with 10 bookings showed ten times the invoiced
--     amount. COUNT(DISTINCT ...) hid it in the counts.
--
-- Now each source is summed on its own and joined to the customer once.
-- Same columns, same order, so the application code does not change.
--   Billed      = every invoice except DRAFT and CANCELLED
--   Outstanding = what is still owed (total - paid - credited - written off, never below 0)
--                 on ISSUED, PARTIALLY_PAID and OVERDUE invoices
-- The lists mirror InvoiceBalanceRules; Crm360WiringTest keeps them in step.
-- =============================================================================

DROP VIEW IF EXISTS customer_360_summary;

CREATE VIEW customer_360_summary AS
SELECT
    c.id                                   AS customer_id,
    c.tenant_id,
    c.name,
    c.email,
    c.customer_type,
    c.status,

    COALESCE(b.total_bookings, 0)          AS total_bookings,
    COALESCE(b.bookings_last_90_days, 0)   AS bookings_last_90_days,
    b.last_booking_at                      AS last_booking_at,

    COALESCE(i.total_invoices, 0)          AS total_invoices,
    COALESCE(i.invoiced, 0)                AS total_invoiced_amount,
    COALESCE(i.overdue, 0)                 AS overdue_invoices,
    COALESCE(i.outstanding, 0)             AS outstanding_amount
FROM customers c

LEFT JOIN (
    SELECT customer_id, tenant_id,
           COUNT(*)                                                         AS total_bookings,
           COUNT(*) FILTER (WHERE booked_at >= now() - interval '90 days')  AS bookings_last_90_days,
           MAX(booked_at)                                                   AS last_booking_at
    FROM (
        SELECT customer_id, tenant_id, (booking_date + start_time)::timestamp AS booked_at
        FROM bookings
        WHERE cancelled_at IS NULL
          AND status NOT IN ('CANCELLED', 'NO_SHOW')
    ) active_bookings
    GROUP BY customer_id, tenant_id
) b ON b.customer_id = c.id AND b.tenant_id = c.tenant_id

LEFT JOIN (
    SELECT customer_id, tenant_id,
           COUNT(*)                                                                         AS total_invoices,
           SUM(total)                                                                       AS invoiced,
           COUNT(*) FILTER (WHERE status = 'OVERDUE' AND balance > 0)                       AS overdue,
           SUM(balance) FILTER (WHERE status IN ('ISSUED', 'PARTIALLY_PAID', 'OVERDUE'))    AS outstanding
    FROM (
        SELECT customer_id, tenant_id, status, total,
               GREATEST(total - amount_paid - credited_amount - written_off_amount, 0) AS balance
        FROM invoices
        WHERE deleted_at IS NULL
          AND status NOT IN ('DRAFT', 'CANCELLED')
    ) billed_invoices
    GROUP BY customer_id, tenant_id
) i ON i.customer_id = c.id AND i.tenant_id = c.tenant_id

WHERE c.deleted_at IS NULL;

COMMENT ON VIEW customer_360_summary IS
    'Cross-module read-only view: bookings and invoices summed separately, then joined once per customer. '
    'Billed = not DRAFT/CANCELLED. Outstanding = balance owed on ISSUED/PARTIALLY_PAID/OVERDUE invoices. '
    'Never write to this view directly.';
