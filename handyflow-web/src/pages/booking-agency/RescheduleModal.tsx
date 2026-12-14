import { useEffect, useState } from "react"
import { bookingAgencyApi } from "../../api/bookingAgency.api"
import { ErrorBox, Field, Modal, ModalActions, inputStyle } from "./agencyUi"
import { combine } from "./diary.logic"
import { SlotPicker, type PickedSlot } from "./SlotPicker"
import type { Availability, BookAgencyBooking } from "../../types/bookingAgency.types"

/** Moves a booking to another free time (or another resource). The booking number stays the same. */
export function RescheduleModal({ booking, onClose, onDone }: { booking: BookAgencyBooking; onClose: () => void; onDone: () => void }) {
  const [date, setDate] = useState(booking.startDatetime.slice(0, 10))
  const [availability, setAvailability] = useState<Availability | null>(null)
  const [loading, setLoading] = useState(false)
  const [picked, setPicked] = useState<PickedSlot | null>(null)
  const [saving, setSaving] = useState(false)
  const [error, setError] = useState("")

  useEffect(() => {
    setPicked(null); setAvailability(null)
    let live = true
    setLoading(true)
    bookingAgencyApi.getAvailability(booking.clientId, booking.offeringId, date)
      .then(a => { if (live) setAvailability(a) })
      .catch((e: any) => { if (live) setError(e.response?.data?.message ?? "Could not load free times") })
      .finally(() => { if (live) setLoading(false) })
    return () => { live = false }
  }, [booking.clientId, booking.offeringId, date])

  const submit = async () => {
    if (!picked) { setError("Pick a free time"); return }
    setSaving(true); setError("")
    try {
      await bookingAgencyApi.rescheduleBooking(booking.id, combine(date, picked.time), picked.resourceId)
      onDone()
    } catch (e: any) {
      setError(e.response?.data?.message ?? "Could not move the booking")
    } finally { setSaving(false) }
  }

  return (
    <Modal title={`Reschedule ${booking.bookingNumber}`} onClose={onClose} width={520}>
      <p style={{ fontSize: 12.5, margin: "0 0 10px" }}>{booking.customerName}, {booking.offeringName}. Now: {booking.resourceName}, {booking.startDatetime.slice(0, 10)} {booking.startDatetime.slice(11, 16)}.</p>
      <Field label="Move to day"><input type="date" value={date} onChange={e => setDate(e.target.value)} style={inputStyle} /></Field>
      <SlotPicker availability={availability} loading={loading} picked={picked} onPick={setPicked} />
      {error && <ErrorBox text={error} />}
      <ModalActions onClose={onClose} onSubmit={submit} saving={saving} submitLabel="Move booking" />
    </Modal>
  )
}
