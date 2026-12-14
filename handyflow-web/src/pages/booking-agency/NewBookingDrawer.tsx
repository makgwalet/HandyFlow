import { useEffect, useMemo, useState } from "react"
import { bookingAgencyApi } from "../../api/bookingAgency.api"
import { Alert, Button, Field, Sheet, errorText } from "./agencyUi"
import { SlotPicker, type PickedTime } from "./SlotPicker"
import { friendlyDate, durationLabel, pastCustomers, rand } from "./grid.logic"
import { combine } from "./diary.logic"
import { localDate } from "./bookingAgency.logic"
import type { BookAgencyBooking, BookAgencyClient, BookAgencyOffering, BookAgencyResource } from "../../types/bookingAgency.types"

export interface NewBookingPrefill { date?: string; resourceId?: string; time?: string }

interface Props {
  client: BookAgencyClient
  offerings: BookAgencyOffering[]
  resources: BookAgencyResource[]
  prefill?: NewBookingPrefill
  onClose: () => void
  onCreated: (b: BookAgencyBooking) => void
}

/** Takes a booking in three steps on one screen: service, time, customer. A click on the diary arrives with day, person and time already filled in. */
export function NewBookingDrawer({ client, offerings, resources, prefill, onClose, onCreated }: Props) {
  const today = localDate(new Date())
  const services = offerings.filter(o => o.active)
  const staff = resources.filter(r => r.active)

  const [offeringId, setOfferingId] = useState(services.length === 1 ? services[0].id : "")
  const [date, setDate] = useState(prefill?.date ?? today)
  const [staffId, setStaffId] = useState<string | null>(prefill?.resourceId ?? null)
  const [picked, setPicked] = useState<PickedTime | null>(null)
  const [name, setName] = useState("")
  const [phone, setPhone] = useState("")
  const [email, setEmail] = useState("")
  const [notes, setNotes] = useState("")
  const [known, setKnown] = useState<BookAgencyBooking[]>([])
  const [showSuggest, setShowSuggest] = useState(true)
  const [saving, setSaving] = useState(false)
  const [error, setError] = useState("")

  useEffect(() => { bookingAgencyApi.getBookings(client.id).then(p => setKnown(p.content)).catch(() => setKnown([])) }, [client.id])

  const offering = services.find(o => o.id === offeringId) ?? null
  const suggestions = useMemo(() => (showSuggest ? pastCustomers(known, name.length >= 2 ? name : phone) : []), [known, name, phone, showSuggest])
  const personName = picked ? staff.find(r => r.id === picked.resourceId)?.name ?? "" : ""
  const emailBad = email.trim() !== "" && !/^[^\s@]+@[^\s@]+\.[^\s@]+$/.test(email.trim())
  const ready = !!offering && !!picked && name.trim() !== "" && !emailBad

  const submit = async () => {
    if (!offering || !picked) return
    if (!name.trim()) { setError("Enter the customer's name"); return }
    if (emailBad) { setError("That email address does not look right"); return }
    setSaving(true); setError("")
    try {
      const b = await bookingAgencyApi.createBooking(client.id, {
        resourceId: picked.resourceId, offeringId: offering.id, customerName: name.trim(),
        customerPhone: phone.trim() || null, customerEmail: email.trim() || null, notes: notes.trim() || null,
        startDatetime: combine(date, picked.time),
      })
      onCreated(b)
    } catch (e) {
      setError(errorText(e, "Could not create the booking"))
    } finally { setSaving(false) }
  }

  const footer = (
    <>
      <div style={{ flex: 1, minWidth: 0, fontSize: 12.5 }}>
        {ready && offering && picked
          ? <span><b>{name.trim()}</b>, {offering.name}, {friendlyDate(date, today)} {picked.time}{personName ? ` with ${personName}` : ""}</span>
          : <span className="ba-muted">Choose a service, a time and enter the customer's name.</span>}
      </div>
      <Button onClick={onClose}>Cancel</Button>
      <Button variant="primary" onClick={submit} busy={saving} disabled={!ready}>Confirm booking</Button>
    </>
  )

  return (
    <Sheet title="New booking" subtitle={client.tradingName} onClose={onClose} footer={footer}>
      <form onSubmit={e => { e.preventDefault(); if (ready) void submit() }}>
        <section className="ba-step" data-done={!!offering}>
          <div className="ba-step-title"><span className="ba-step-n">1</span>Service</div>
          {services.length === 0 ? <Alert tone="warning">This client has no active services yet. Add one under Services first.</Alert> : (
            <div className="ba-choices" role="radiogroup" aria-label="Service">
              {services.map(o => (
                <button key={o.id} type="button" role="radio" aria-checked={o.id === offeringId} className="ba-choice" onClick={() => setOfferingId(o.id)}>
                  <b>{o.name}</b>
                  <small>{durationLabel(o.durationMinutes)}{o.price != null ? `, ${rand(o.price)}` : ""}</small>
                </button>
              ))}
            </div>
          )}
        </section>

        <section className="ba-step" data-done={!!picked}>
          <div className="ba-step-title"><span className="ba-step-n">2</span>When</div>
          <SlotPicker clientId={client.id} offering={offering} date={date} onDate={setDate} today={today} resources={staff}
            staffId={staffId} onStaff={setStaffId} picked={picked} onPick={setPicked} prefill={prefill?.time && prefill.resourceId ? { time: prefill.time, resourceId: prefill.resourceId } : null} />
        </section>

        <section className="ba-step" data-done={name.trim() !== ""}>
          <div className="ba-step-title"><span className="ba-step-n">3</span>Customer</div>
          <Field label="Name">
            <input className="ba-input" value={name} autoComplete="off" onChange={e => { setName(e.target.value); setShowSuggest(true) }} />
          </Field>
          {suggestions.length > 0 && (
            <div className="ba-suggest" role="listbox" aria-label="Returning customers" style={{ marginBottom: 12, marginTop: -8 }}>
              {suggestions.map(c => (
                <button key={c.name + c.phone} type="button" role="option" aria-selected={false}
                  onClick={() => { setName(c.name); setPhone(c.phone); setEmail(c.email); setShowSuggest(false) }}>
                  <span><b>{c.name}</b> <span className="ba-muted">{c.phone}</span></span>
                  <span className="ba-faint">{c.visits} {c.visits === 1 ? "visit" : "visits"}</span>
                </button>
              ))}
            </div>
          )}
          <div className="ba-fields">
            <Field label="Phone"><input className="ba-input" type="tel" inputMode="tel" value={phone} onChange={e => { setPhone(e.target.value); setShowSuggest(true) }} /></Field>
            <Field label="Email" hint={emailBad ? undefined : "For the confirmation, when emails are switched on."}>
              <input className="ba-input" type="email" value={email} aria-invalid={emailBad} onChange={e => setEmail(e.target.value)} />
            </Field>
          </div>
          <Field label="Notes (optional)"><textarea className="ba-textarea" value={notes} onChange={e => setNotes(e.target.value)} style={{ minHeight: 56 }} /></Field>
        </section>

        {error && <Alert>{error}</Alert>}
        <button type="submit" hidden aria-hidden="true" tabIndex={-1} />
      </form>
    </Sheet>
  )
}
