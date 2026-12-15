// src/pages/booking-agency/RemindersPage.tsx
// The reminder log: which reminder emails went out, which are coming in the next two days, and why a booking will not get one.
import { useEffect, useState } from "react"
import { ArrowLeft } from "lucide-react"
import { bookingAgencyApi } from "../../api/bookingAgency.api"
import { Alert, Badge, Button, Chip, EmptyState, Skeleton, errorText, fmtDT } from "./agencyUi"
import { DAY_CHOICES, headline, kindLabel, ofKind, problems, stateLabel, stateTone } from "./reminders.logic"
import type { ReminderLog, ReminderSent } from "../../types/bookingAgency.types"

export function RemindersPage({ onBack, onOpenClient }: { onBack: () => void; onOpenClient: (clientId: string) => void }) {
  const [days, setDays] = useState<number>(14)
  const [kind, setKind] = useState<ReminderSent["kind"] | "ALL">("ALL")
  const [log, setLog] = useState<ReminderLog | null>(null)
  const [error, setError] = useState("")
  const [loading, setLoading] = useState(true)

  useEffect(() => {
    let live = true
    setLoading(true); setError("")
    bookingAgencyApi.getReminderLog(days)
      .then(l => { if (live) setLog(l) })
      .catch(e => { if (live) setError(errorText(e, "Could not load the reminder log")) })
      .finally(() => { if (live) setLoading(false) })
    return () => { live = false }
  }, [days])

  const sent = log ? ofKind(log.sent, kind) : []
  const missing = log ? problems(log.upcoming) : []

  return (
    <div className="ba-page">
      <div className="ba-head">
        <Button variant="ghost" onClick={onBack}><ArrowLeft size={15} />All clients</Button>
        <div><h1 className="ba-h1">Reminders</h1><p className="ba-sub">What the hourly reminder job has done, and what it will do next.</p></div>
      </div>

      {error && <Alert>{error}</Alert>}
      {loading && !log && <Skeleton rows={5} />}

      {log && (
        <>
          <section className="ba-card ba-card-pad" aria-label="Next two days">
            <h2 className="ba-h2">Next two days</h2>
            <Alert tone={missing.length ? "warning" : "info"}>{headline(log.upcoming)}</Alert>
            {log.upcoming.length > 0 && (
              <table className="ba-table" aria-label="Upcoming bookings">
                <thead><tr><th>Booking</th><th>Client</th><th>Customer</th><th>Starts</th><th>Reminder</th></tr></thead>
                <tbody>
                  {log.upcoming.map(r => (
                    <tr key={r.bookingNumber + r.clientId}>
                      <td>{r.bookingNumber}{r.offering ? <div className="ba-muted">{r.offering}</div> : null}</td>
                      <td><button type="button" className="ba-btn ba-btn-ghost ba-btn-sm" onClick={() => onOpenClient(r.clientId)}>{r.clientName}</button></td>
                      <td>{r.customerName}<div className="ba-muted">{r.customerEmail ?? "no email"}</div></td>
                      <td>{fmtDT(r.start)}</td>
                      <td><Badge tone={stateTone(r.state)}>{stateLabel(r.state)}</Badge><div className="ba-muted">{r.reason}{r.goesOutFrom && r.state === "WAITING" ? ` From ${fmtDT(r.goesOutFrom)}.` : ""}</div></td>
                    </tr>
                  ))}
                </tbody>
              </table>
            )}
          </section>

          <section className="ba-card ba-card-pad" aria-label="Sent">
            <div className="ba-row-flex">
              <h2 className="ba-h2" style={{ marginRight: "auto" }}>Sent in the last {log.days} days</h2>
              {DAY_CHOICES.map(d => <Chip key={d} pressed={days === d} onClick={() => setDays(d)}>{d} days</Chip>)}
            </div>
            <div className="ba-row-flex">
              {(["ALL", "BOOKING", "APPROVAL", "INVOICE"] as const).map(k => (
                <Chip key={k} pressed={kind === k} onClick={() => setKind(k)}>{k === "ALL" ? "All" : kindLabel(k)}</Chip>
              ))}
            </div>
            {sent.length === 0 ? <EmptyState title="Nothing sent in this time" text="Reminders go out at five past each hour for bookings in the next 24 hours." /> : (
              <table className="ba-table" aria-label="Reminders sent">
                <thead><tr><th>Sent</th><th>Kind</th><th>Client</th><th>Reference</th><th>Detail</th></tr></thead>
                <tbody>
                  {sent.map((s, i) => (
                    <tr key={i}>
                      <td>{fmtDT(s.at)}</td>
                      <td>{kindLabel(s.kind)}</td>
                      <td><button type="button" className="ba-btn ba-btn-ghost ba-btn-sm" onClick={() => onOpenClient(s.clientId)}>{s.clientName}</button></td>
                      <td>{s.reference}{s.who ? <div className="ba-muted">{s.who}</div> : null}</td>
                      <td>{s.detail}</td>
                    </tr>
                  ))}
                </tbody>
              </table>
            )}
            <p className="ba-muted">A reminder is sent once. If the email could not be delivered it is not tried again, so a missing reply may still mean a bounced address.</p>
          </section>
        </>
      )}
    </div>
  )
}
