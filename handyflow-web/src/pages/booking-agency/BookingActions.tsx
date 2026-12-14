import { useState } from "react"
import { bookingAgencyApi } from "../../api/bookingAgency.api"
import { ErrorBox, Field, Modal, ModalActions, btnSecondary, inputStyle } from "./agencyUi"
import { QUICK_CANCEL_REASONS } from "./diary.logic"
import { RescheduleModal } from "./RescheduleModal"
import type { BookAgencyBooking } from "../../types/bookingAgency.types"

/** The buttons on a confirmed booking: complete, no-show, move, cancel (with a reason). Shows the server's message when something is refused. */
export function BookingActions({ booking, onChanged, onError }: { booking: BookAgencyBooking; onChanged: () => void; onError: (message: string) => void }) {
  const [moving, setMoving] = useState(false)
  const [cancelling, setCancelling] = useState(false)
  if (booking.status !== "CONFIRMED") return null

  const run = async (fn: () => Promise<unknown>) => {
    onError("")
    try { await fn(); onChanged() } catch (e: any) { onError(e.response?.data?.message ?? "That did not work. Please try again.") }
  }

  return (
    <div style={{ display: "flex", gap: 6, flexWrap: "wrap" }}>
      <button onClick={() => run(() => bookingAgencyApi.completeBooking(booking.id))} style={btnSecondary}>Complete</button>
      <button onClick={() => { if (window.confirm("Mark this customer as a no-show?")) run(() => bookingAgencyApi.markNoShow(booking.id)) }} style={btnSecondary}>No-show</button>
      <button onClick={() => setMoving(true)} style={btnSecondary}>Reschedule</button>
      <button onClick={() => setCancelling(true)} style={{ ...btnSecondary, color: "var(--hf-danger-text)", borderColor: "var(--hf-danger)" }}>Cancel</button>
      {moving && <RescheduleModal booking={booking} onClose={() => setMoving(false)} onDone={() => { setMoving(false); onChanged() }} />}
      {cancelling && <CancelModal booking={booking} onClose={() => setCancelling(false)} onDone={() => { setCancelling(false); onChanged() }} />}
    </div>
  )
}

function CancelModal({ booking, onClose, onDone }: { booking: BookAgencyBooking; onClose: () => void; onDone: () => void }) {
  const [reason, setReason] = useState("")
  const [saving, setSaving] = useState(false)
  const [error, setError] = useState("")
  const submit = async () => {
    setSaving(true); setError("")
    try { await bookingAgencyApi.cancelBooking(booking.id, reason.trim() || undefined); onDone() }
    catch (e: any) { setError(e.response?.data?.message ?? "Could not cancel the booking") }
    finally { setSaving(false) }
  }
  return (
    <Modal title={`Cancel ${booking.bookingNumber}`} onClose={onClose}>
      <p style={{ fontSize: 12.5, margin: "0 0 10px" }}>{booking.customerName}, {booking.startDatetime.slice(0, 10)} {booking.startDatetime.slice(11, 16)}.</p>
      <Field label="Reason (optional)"><input value={reason} onChange={e => setReason(e.target.value)} style={inputStyle} maxLength={300} /></Field>
      <div style={{ display: "flex", gap: 6, flexWrap: "wrap", marginBottom: 12 }}>
        {QUICK_CANCEL_REASONS.map(r => <button key={r} onClick={() => setReason(r)} style={{ ...btnSecondary, fontSize: 11 }}>{r}</button>)}
      </div>
      {error && <ErrorBox text={error} />}
      <ModalActions onClose={onClose} onSubmit={submit} saving={saving} submitLabel="Cancel booking" closeLabel="Keep booking" />
    </Modal>
  )
}
