import { useEffect, useState } from "react"
import { bookingAgencyApi } from "../../api/bookingAgency.api"
import { ErrorBox, Field, Modal, ModalActions, inputStyle } from "./agencyUi"
import { combine } from "./diary.logic"
import { localDate } from "./bookingAgency.logic"
import { SlotPicker, type PickedSlot } from "./SlotPicker"
import type { Availability, BookAgencyClient, BookAgencyOffering } from "../../types/bookingAgency.types"

/** New booking: choose the service and the day, then pick a free time (the server only shows times that fit hours, breaks, closures and other bookings). */
export function NewBookingModal({ client, initialDate, onClose, onCreated }: { client: BookAgencyClient; initialDate?: string; onClose: () => void; onCreated: () => void }) {
  const [offerings, setOfferings] = useState<BookAgencyOffering[]>([])
  const [offeringId, setOfferingId] = useState("")
  const [date, setDate] = useState(initialDate ?? localDate(new Date()))
  const [availability, setAvailability] = useState<Availability | null>(null)
  const [loadingSlots, setLoadingSlots] = useState(false)
  const [picked, setPicked] = useState<PickedSlot | null>(null)
  const [customerName, setCustomerName] = useState("")
  const [customerPhone, setCustomerPhone] = useState("")
  const [customerEmail, setCustomerEmail] = useState("")
  const [notes, setNotes] = useState("")
  const [saving, setSaving] = useState(false)
  const [error, setError] = useState("")

  useEffect(() => { bookingAgencyApi.getOfferings(client.id).then(setOfferings) }, [client.id])

  useEffect(() => {
    setPicked(null); setAvailability(null)
    if (!offeringId || !date) return
    let live = true
    setLoadingSlots(true)
    bookingAgencyApi.getAvailability(client.id, offeringId, date)
      .then(a => { if (live) setAvailability(a) })
      .catch((e: any) => { if (live) setError(e.response?.data?.message ?? "Could not load free times") })
      .finally(() => { if (live) setLoadingSlots(false) })
    return () => { live = false }
  }, [client.id, offeringId, date])

  const submit = async () => {
    if (!offeringId) { setError("Choose a service"); return }
    if (!picked) { setError("Pick a free time"); return }
    if (!customerName.trim()) { setError("Enter the customer's name"); return }
    setSaving(true); setError("")
    try {
      await bookingAgencyApi.createBooking(client.id, {
        resourceId: picked.resourceId, offeringId, customerName: customerName.trim(), customerPhone: customerPhone.trim() || null,
        customerEmail: customerEmail.trim() || null, notes: notes.trim() || null, startDatetime: combine(date, picked.time),
      } as any)
      onCreated()
    } catch (e: any) {
      setError(e.response?.data?.message ?? "Failed to create booking")
    } finally { setSaving(false) }
  }

  return (
    <Modal title="New Booking" onClose={onClose} width={520}>
      <div style={{ display: "flex", gap: 10 }}>
        <Field label="Service">
          <select value={offeringId} onChange={e => setOfferingId(e.target.value)} style={inputStyle}>
            <option value="">Select…</option>
            {offerings.map(o => <option key={o.id} value={o.id}>{o.name} ({o.durationMinutes} min)</option>)}
          </select>
        </Field>
        <Field label="Day"><input type="date" value={date} onChange={e => setDate(e.target.value)} style={inputStyle} /></Field>
      </div>
      <SlotPicker availability={availability} loading={loadingSlots} picked={picked} onPick={setPicked} />
      {picked && <div style={{ fontSize: 12.5, marginBottom: 10 }}>Booking <b>{picked.resourceName}</b> on <b>{date}</b> at <b>{picked.time}</b></div>}
      <Field label="Customer name"><input value={customerName} onChange={e => setCustomerName(e.target.value)} style={inputStyle} /></Field>
      <div style={{ display: "flex", gap: 10 }}>
        <Field label="Phone (optional)"><input value={customerPhone} onChange={e => setCustomerPhone(e.target.value)} style={inputStyle} /></Field>
        <Field label="Email (optional)"><input value={customerEmail} onChange={e => setCustomerEmail(e.target.value)} style={inputStyle} /></Field>
      </div>
      <Field label="Notes (optional)"><input value={notes} onChange={e => setNotes(e.target.value)} style={inputStyle} /></Field>
      {error && <ErrorBox text={error} />}
      <ModalActions onClose={onClose} onSubmit={submit} saving={saving} submitLabel="Create Booking" />
    </Modal>
  )
}
