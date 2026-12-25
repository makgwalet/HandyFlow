package za.co.handyflow.platform.clinic.application.internal;

/**
 * The queries behind the Clinic reports (patch 1003). Plain text, each with its parameters in the order listed, so they can be run
 * on their own. Every statement filters on the practice. A day is the date as stored; no query returns a patient's name.
 */
final class ClinicReportSql {

    private ClinicReportSql() {}

    /** Parameters: from, to, tenant, from, to, tenant, from, to, tenant, from, to, tenant, from, to. */
    static final String TAKINGS = """
            WITH days AS (SELECT d::date AS day FROM generate_series(?::date, ?::date, interval '1 day') d),
            pay AS (SELECT recorded_at::date AS day,
                           SUM(amount) FILTER (WHERE payment_method = 'CASH') AS cash,
                           SUM(amount) FILTER (WHERE payment_method = 'CARD') AS card,
                           SUM(amount) FILTER (WHERE payment_method = 'EFT')  AS eft
                    FROM clinic_payments
                    WHERE tenant_id = ? AND payment_method IN ('CASH','CARD','EFT') AND recorded_at::date BETWEEN ?::date AND ?::date
                    GROUP BY 1),
            sch AS (SELECT received_on AS day, SUM(amount) AS amt FROM clinic_claim_scheme_payments
                    WHERE tenant_id = ? AND received_on BETWEEN ?::date AND ?::date GROUP BY 1),
            rev AS (SELECT reversed_on AS day, SUM(amount) AS amt FROM clinic_claim_payment_reversals
                    WHERE tenant_id = ? AND reversed_on BETWEEN ?::date AND ?::date GROUP BY 1),
            ref AS (SELECT refunded_at::date AS day, SUM(amount) AS amt FROM clinic_patient_refunds
                    WHERE tenant_id = ? AND refunded_at::date BETWEEN ?::date AND ?::date GROUP BY 1)
            SELECT days.day,
                   COALESCE(pay.cash, 0), COALESCE(pay.card, 0), COALESCE(pay.eft, 0),
                   COALESCE(sch.amt, 0), COALESCE(rev.amt, 0), COALESCE(ref.amt, 0)
            FROM days
            LEFT JOIN pay ON pay.day = days.day LEFT JOIN sch ON sch.day = days.day
            LEFT JOIN rev ON rev.day = days.day LEFT JOIN ref ON ref.day = days.day
            WHERE pay.day IS NOT NULL OR sch.day IS NOT NULL OR rev.day IS NOT NULL OR ref.day IS NOT NULL
            ORDER BY days.day
            """;

    /** Parameters: tenant (payments), tenant (adjustments), tenant (claims), as-at date. */
    static final String DEBTORS = """
            SELECT COALESCE(NULLIF(btrim(c.scheme_name), ''), 'No scheme') AS scheme,
                   COUNT(*) AS claims,
                   SUM(c.scheme_portion) AS billed,
                   SUM(COALESCE(p.paid, 0)) AS paid,
                   SUM(COALESCE(a.written_off, 0)) AS written_off,
                   SUM(COALESCE(a.credited, 0)) AS credited,
                   SUM(c.scheme_portion - COALESCE(p.paid, 0) - COALESCE(a.written_off, 0) - COALESCE(a.credited, 0)) AS outstanding,
                   (?::date - MIN(COALESCE(c.submitted_at::date, c.created_at::date)))::int AS oldest_days
            FROM clinic_claims c
            LEFT JOIN (SELECT claim_id, SUM(amount) AS paid FROM clinic_claim_net_payments WHERE tenant_id = ? GROUP BY claim_id) p ON p.claim_id = c.id
            LEFT JOIN (SELECT claim_id,
                              SUM(amount) FILTER (WHERE kind = 'WRITE_OFF')   AS written_off,
                              SUM(amount) FILTER (WHERE kind = 'CREDIT_NOTE') AS credited
                       FROM clinic_claim_adjustments WHERE tenant_id = ? GROUP BY claim_id) a ON a.claim_id = c.id
            WHERE c.tenant_id = ? AND c.status IN ('SUBMITTED', 'ACCEPTED', 'PARTIAL')
            GROUP BY 1
            ORDER BY outstanding DESC, scheme
            """;

    /** Parameters: tenant, from, to. */
    static final String CLAIM_OUTCOMES = """
            SELECT COALESCE(NULLIF(btrim(scheme_name), ''), 'No scheme') AS scheme,
                   COUNT(*) AS submitted,
                   COUNT(*) FILTER (WHERE status = 'SUBMITTED') AS awaiting,
                   COUNT(*) FILTER (WHERE status = 'ACCEPTED')  AS accepted,
                   COUNT(*) FILTER (WHERE status = 'PARTIAL')   AS part_paid,
                   COUNT(*) FILTER (WHERE status IN ('PAID', 'CLOSED')) AS paid,
                   COUNT(*) FILTER (WHERE status = 'REJECTED')  AS rejected,
                   COUNT(*) FILTER (WHERE status = 'VOIDED')    AS voided,
                   SUM(scheme_portion) AS value
            FROM clinic_claims
            WHERE tenant_id = ? AND submitted_at::date BETWEEN ?::date AND ?::date
            GROUP BY 1
            ORDER BY 1
            """;

    /** Parameters: tenant, from, to (appointments), tenant, from, to (visits), tenant (practitioners). */
    static final String ACTIVITY = """
            WITH ap AS (SELECT practitioner_id,
                               COUNT(*) AS booked,
                               COUNT(*) FILTER (WHERE status = 'COMPLETED') AS completed,
                               COUNT(*) FILTER (WHERE status = 'CANCELLED') AS cancelled,
                               COUNT(*) FILTER (WHERE status IN ('NO_SHOW', 'NOT_SEEN')) AS missed
                        FROM clinic_appointments
                        WHERE tenant_id = ? AND deleted_at IS NULL AND scheduled_at::date BETWEEN ?::date AND ?::date
                        GROUP BY practitioner_id),
                 cs AS (SELECT practitioner_id, COUNT(*) AS signed
                        FROM clinic_consultations
                        WHERE tenant_id = ? AND deleted_at IS NULL AND status IN ('SIGNED', 'LOCKED') AND signed_at::date BETWEEN ?::date AND ?::date
                        GROUP BY practitioner_id)
            SELECT COALESCE(NULLIF(btrim(pr.full_name), ''), 'No practitioner') AS practitioner,
                   COALESCE(ap.booked, 0), COALESCE(ap.completed, 0), COALESCE(ap.cancelled, 0), COALESCE(ap.missed, 0), COALESCE(cs.signed, 0)
            FROM (SELECT practitioner_id FROM ap UNION SELECT practitioner_id FROM cs) k
            LEFT JOIN ap ON ap.practitioner_id IS NOT DISTINCT FROM k.practitioner_id
            LEFT JOIN cs ON cs.practitioner_id IS NOT DISTINCT FROM k.practitioner_id
            LEFT JOIN clinic_practitioners pr ON pr.id = k.practitioner_id AND pr.tenant_id = ?
            ORDER BY 1
            """;

    /** Parameters: tenant, from, to. */
    static final String NEW_PATIENTS = """
            SELECT COUNT(*) FROM clinic_patients WHERE tenant_id = ? AND deleted_at IS NULL AND created_at::date BETWEEN ?::date AND ?::date
            """;
}
