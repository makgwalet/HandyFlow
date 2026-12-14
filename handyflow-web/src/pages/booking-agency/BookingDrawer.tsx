import { useState } from "react"
import { Calendar, Mail, Phone, User } from "lucide-react"
import { bookingAgencyApi } from "../../api/bookingAgency.api"
import { Alert, Button, Field, Sheet, StatusBadge, errorText } from "./agencyUi"
import { SlotPicker, type PickedTime } from "./SlotPicker"
import { QUICK_CANCEL_REASONS, combine, timeOf } from "./diary.logic"
import { friendlyDate } from "./grid.logic"
import { localDate } from "./bookingAgency.logic"
import type { BookAgencyBooking, BookAgencyOffering, BookAgencyResource } from "../../types/bookingAgency.types"
import { useAgencyAccess } from "./access"

interface Props {
  booking: BookAgencyBooking
  offerings: BookAgencyOffering[]
  resources: BookAgencyResource[]
  onClose: () => void
  /** Called after any change, with a short message for the toast. */
  onChanged: (message: string) => void
}

type Mode = "view" | "move" | "cancel"

/** One booking: who, when, with whom, and everything that can be done to it, without leaving the screen. */
export function BookingDrawer({ booking, offerings, resources, onClose, onChanged }: Props) {
  const { canBook } = useAgencyAccess()
  const [mode, setMode] = useState<Mode>("view")
  const [busy, setBusy] = useState(false)
  const [error, setError] = useState("")
  const [reason, setReason] = useState("")
  const today = localDate(new Date())
  const [date, setDate] = useState(booking.startDatetime.slice(0, 10))
  const [staffId, setStaffId] = useState<string | null>(null)
  const [picked, setPicked] = useState<PickedTime | null>(null)

  const day = booking.startDatetime.slice(0, 10)
  const offering = offerings.find(o => o.id === booking.offeringId) ?? null
  const waiting = booking.status === "PENDING"
  const open = booking.status === "CONFIRMED" || waiting
  const staff = resources.filter(r => r.active)

  const act = async (fn: () => Promise<unknown>, done: string) => {
    setBusy(true); setError("")
    try { await fn(); onChanged(done) } catch (e) { setError(errorText(e, "That did not work. Please try again.")) } finally { setBusy(false) }
  }

  const footerView = open && canBook ? (
    <>
      <Button variant="danger" onClick={() => setMode("cancel")}>Cancel booking</Button>
      <div className="ba-spacer" />
      <Button onClick={() => setMode("move")}>Reschedule</Button>
      {waiting && (
        <Button variant="primary" busy={busy} onClick={() => { if (window.confirm("Confirm this booking for the client? The customer will be sent the confirmation.")) void act(() => bookingAgencyApi.confirmBooking(booking.id), "Booking confirmed") }}>
          Confirm for client
        </Button>
      )}
      {!waiting && <Button onClick={() => { if (window.confirm("Mark this customer as a no-show?")) void act(() => bookingAgencyApi.markNoShow(booking.id), "Marked as no-show") }} disabled={busy}>No-show</Button>}
      {!waiting && <Button variant="primary" busy={busy} onClick={() => act(() => bookingAgencyApi.completeBooking(booking.id), "Marked as completed")}>Complete</Button>}
    </>
  ) : undefined

  const footerMove = (
    <>
      <Button onClick={() => { setMode("view"); setError("") }}>Back</Button>
      <Button variant="primary" busy={busy} disabled={!picked}
        onClick={() => picked && act(() => bookingAgencyApi.rescheduleBooking(booking.id, combine(date, picked.time), picked.resourceId), `Moved to ${friendlyDate(date, today)} ${picked.time}`)}>
        Move booking
      </Button>
    </>
  )

  const footerCancel = (
    <>
      <Button onClick={() => { setMode("view"); setError("") }}>Keep booking</Button>
      <Button variant="danger" busy={busy} onClick={() => act(() => bookingAgencyApi.cancelBooking(booking.id, reason.trim() || undefined), "Booking cancelled")}>Cancel booking</Button>
    </>
  )

  return (
    <Sheet title={mode === "move" ? "Reschedule" : mode === "cancel" ? "Cancel booking" : booking.customerName}
      subtitle={<span>{booking.bookingNumber} <StatusBadge status={booking.status} /></span>}
      onClose={onClose} footer={mode === "move" ? footerMove : mode === "cancel" ? footerCancel : footerView}>
      {error && <Alert>{error}</Alert>}

      {mode === "view" && (
        <>
          {booking.changeRequestType && (
            <Alert tone="warning">
              <b>The client asked to {booking.changeRequestType === "CANCEL" ? "cancel" : "move"} this booking.</b>
              {booking.changeRequestNote ? ` ${booking.changeRequestType === "CANCEL" ? "They said" : "They would like"}: ${booking.changeRequestNote}` : ""}
              {" "}Nothing has changed yet. {booking.changeRequestType === "CANCEL" ? "Use Cancel booking" : "Use Reschedule"} below, or leave it as it is.
              {canBook && <div style={{ marginTop: 8 }}><Button size="sm" busy={busy} onClick={() => act(() => bookingAgencyApi.dismissChangeRequest(booking.id), "Request cleared")}>Leave booking as it is</Button></div>}
            </Alert>
          )}
          {waiting && <Alert tone="info">Waiting for the client to approve. The time is held, and the customer has not been told yet.</Alert>}
          <dl className="ba-kv">
            <dt>When</dt><dd><b>{friendlyDate(day, today)}</b>, {timeOf(booking.startDatetime)} to {timeOf(booking.endDatetime)}</dd>
            <dt>Service</dt><dd>{booking.offeringName}</dd>
            <dt>With</dt><dd>{booking.resourceName}</dd>
            <dt>Customer</dt>
            <dd>
              <div className="ba-row-flex"><User size={14} />{booking.customerName}</div>
              {booking.customerPhone && <div className="ba-row-flex"><Phone size={14} /><a href={`tel:${booking.customerPhone.replace(/\s+/g, "")}`}>{booking.customerPhone}</a></div>}
              {booking.customerEmail && <div className="ba-row-flex"><Mail size={14} /><a href={`mailto:${booking.customerEmail}`}>{booking.customerEmail}</a></div>}
            </dd>
            {booking.notes && (<><dt>Notes</dt><dd>{booking.notes}</dd></>)}
          </dl>
          <div className="ba-label" style={{ marginBottom: 6 }}><Calendar size={12} style={{ verticalAlign: -1 }} /> History</div>
          <ul className="ba-timeline">
            <li>Booked{booking.createdBy ? ` by ${booking.createdBy}` : ""}</li>
            {!!booking.rescheduledCount && <li>Moved {booking.rescheduledCount} {booking.rescheduledCount === 1 ? "time" : "times"}</li>}
            {booking.status === "CANCELLED" && <li>Cancelled{booking.cancelReason ? `: ${booking.cancelReason}` : ""}</li>}
          </ul>
        </>
      )}

      {mode === "move" && (
        <>
          <p className="ba-sub" style={{ marginBottom: 12 }}>{booking.offeringName} for {booking.customerName}. Now {friendlyDate(day, today)} at {timeOf(booking.startDatetime)} with {booking.resourceName}.</p>
          <SlotPicker clientId={booking.clientId} ignoreBookingId={booking.id} offering={offering} date={date} onDate={setDate} today={today} resources={staff}
            staffId={staffId} onStaff={setStaffId} picked={picked} onPick={setPicked} />
        </>
      )}

      {mode === "cancel" && (
        <>
          <p className="ba-sub" style={{ marginBottom: 12 }}>{booking.customerName}, {friendlyDate(day, today)} at {timeOf(booking.startDatetime)}. The time becomes free again.</p>
          <Field label="Reason (optional)"><input className="ba-input" value={reason} maxLength={300} onChange={e => setReason(e.target.value)} /></Field>
          <div className="ba-chips">
            {QUICK_CANCEL_REASONS.map(r => <button key={r} type="button" className="ba-chip" aria-pressed={reason === r} onClick={() => setReason(r)}>{r}</button>)}
          </div>
        </>
      )}
    </Sheet>
  )
}
