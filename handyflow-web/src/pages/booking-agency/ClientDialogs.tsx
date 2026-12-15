import { useEffect, useState } from "react"
import { bookingAgencyApi } from "../../api/bookingAgency.api"
import { Alert, Button, Field, Sheet, Skeleton, errorText } from "./agencyUi"
import { clientFormError, clientPayload } from "./bookingAgency.logic"
import type { BookAgencyClient } from "../../types/bookingAgency.types"

interface Form { selfService: boolean; tradingName: string; businessType: string; contactName: string; contactEmail: string; contactPhone: string; notes: string; retainer: string; included: string; extraFee: string; answeringNumber: string; includedContacts: string; contactFee: string; minuteFee: string; reminders: boolean; approval: boolean }

/** Creates or edits a booking client. The same form for both. */
export function ClientDialog({ client, onClose, onSaved }: { client: BookAgencyClient | null; onClose: () => void; onSaved: (c: BookAgencyClient) => void }) {
  const [f, setF] = useState<Form>({
    tradingName: client?.tradingName ?? "", businessType: client?.businessType ?? "", contactName: client?.contactName ?? "",
    contactEmail: client?.contactEmail ?? "", contactPhone: client?.contactPhone ?? "", notes: client?.notes ?? "",
    retainer: client?.monthlyRetainerAmount != null ? String(client.monthlyRetainerAmount) : "",
    included: client?.includedBookings != null ? String(client.includedBookings) : "",
    extraFee: client?.extraBookingFee != null ? String(client.extraBookingFee) : "",
    answeringNumber: client?.answeringNumber ?? "",
    includedContacts: client?.includedInteractions != null ? String(client.includedInteractions) : "",
    contactFee: client?.interactionFee != null ? String(client.interactionFee) : "",
    minuteFee: client?.minuteFee != null ? String(client.minuteFee) : "",
    reminders: client?.customerReminders ?? true,
    selfService: client?.customerSelfService ?? true,
    approval: client?.requiresApproval ?? false,
  })
  const set = (k: keyof Form) => (e: React.ChangeEvent<HTMLInputElement | HTMLTextAreaElement>) => setF(p => ({ ...p, [k]: e.target.value }))
  const [saving, setSaving] = useState(false)
  const [error, setError] = useState("")

  const save = async () => {
    const problem = clientFormError(f)
    if (problem) { setError(problem); return }
    setSaving(true); setError("")
    try {
      const saved = client
        ? await bookingAgencyApi.updateClient(client.id, { ...clientPayload(f), timezone: client.timezone, clearBlankBilling: true })
        : await bookingAgencyApi.createClient(clientPayload(f))
      onSaved(saved)
    } catch (e) { setError(errorText(e, "Could not save the client")) } finally { setSaving(false) }
  }

  return (
    <Sheet title={client ? "Edit client" : "New booking client"} subtitle={client ? undefined : "A business whose diary you manage."} onClose={onClose}
      footer={<><Button onClick={onClose}>Cancel</Button><Button variant="primary" busy={saving} onClick={save}>{client ? "Save changes" : "Create client"}</Button></>}>
      {error && <Alert>{error}</Alert>}
      <Field label="Trading name"><input className="ba-input" value={f.tradingName} onChange={set("tradingName")} /></Field>
      <Field label="Type of business (optional)"><input className="ba-input" value={f.businessType} placeholder="e.g. Hair salon, plumber" onChange={set("businessType")} /></Field>
      <div className="ba-fields">
        <Field label="Contact person"><input className="ba-input" value={f.contactName} onChange={set("contactName")} /></Field>
        <Field label="Contact phone"><input className="ba-input" type="tel" value={f.contactPhone} onChange={set("contactPhone")} /></Field>
      </div>
      <Field label="Number we answer for this client" hint="The line their customers dial. Agents find the client by it on the Agent console."><input className="ba-input" type="tel" value={f.answeringNumber} placeholder="e.g. 011 555 0100" maxLength={50} onChange={set("answeringNumber")} /></Field>
      <Field label="Contact email"><input className="ba-input" type="email" value={f.contactEmail} onChange={set("contactEmail")} /></Field>
      <Field label="Monthly retainer in rand, excluding VAT" hint="What you invoice this client each month. Leave empty if there is no retainer."><input className="ba-input" inputMode="decimal" value={f.retainer} placeholder="e.g. 2500" onChange={set("retainer")} /></Field>
      <div className="ba-fields">
        <Field label="Bookings included each month" hint="How many bookings the retainer covers."><input className="ba-input" inputMode="numeric" value={f.included} placeholder="e.g. 100" onChange={set("included")} /></Field>
        <Field label="Fee per extra booking, in rand" hint="Charged for each booking above that. Leave empty or 0 for none."><input className="ba-input" inputMode="decimal" value={f.extraFee} placeholder="e.g. 12.50" onChange={set("extraFee")} /></Field>
      </div>
      <div className="ba-fields">
        <Field label="Contacts included each month" hint="Calls, chats and emails (not spam) the retainer covers."><input className="ba-input" inputMode="numeric" value={f.includedContacts} placeholder="e.g. 200" onChange={set("includedContacts")} /></Field>
        <Field label="Fee per extra contact, in rand" hint="Charged for each contact above that, from the interaction log."><input className="ba-input" inputMode="decimal" value={f.contactFee} placeholder="e.g. 8.50" onChange={set("contactFee")} /></Field>
        <Field label="Fee per minute handled, in rand" hint="Optional. Added on top, for every minute logged."><input className="ba-input" inputMode="decimal" value={f.minuteFee} placeholder="e.g. 2.00" onChange={set("minuteFee")} /></Field>
      </div>
      <label className="ba-row-flex" style={{ marginBottom: 10 }}>
        <input type="checkbox" checked={f.reminders} onChange={e => setF(p => ({ ...p, reminders: e.target.checked }))} />
        Send this client's customers a reminder the day before their booking
      </label>
      <label className="ba-row-flex" style={{ marginBottom: 2 }}>
        <input type="checkbox" checked={f.selfService} onChange={e => setF(p => ({ ...p, selfService: e.target.checked }))} />
        Customers can move or cancel their own booking from a link in their email
      </label>
      <p className="ba-hint" style={{ marginTop: 0, marginBottom: 10 }}>Up to a day before it starts. The client's contact is emailed when a customer does. Untick to keep all changes with your staff: the emails then say to call, and links already sent stop working.</p>
      <label className="ba-row-flex" style={{ marginBottom: 2 }}>
        <input type="checkbox" checked={f.approval} onChange={e => setF(p => ({ ...p, approval: e.target.checked }))} />
        Bookings need the client's approval
      </label>
      <p className="ba-hint" style={{ marginTop: 0, marginBottom: 10 }}>New bookings hold the time slot but wait. The client gets an email and approves or declines in their portal. The customer hears nothing until then.</p>
      <Field label="Notes (optional)"><textarea className="ba-textarea" value={f.notes} onChange={set("notes")} /></Field>
    </Sheet>
  )
}

/** Your agency's own details, used on documents. Not per client. */
export function AgencyProfileDialog({ onClose, onSaved }: { onClose: () => void; onSaved: () => void }) {
  const [f, setF] = useState({ agencyName: "", registrationNumber: "", email: "", phone: "", physicalAddress: "", logoUrl: "", vatNumber: "", bankName: "", bankAccountHolder: "", bankAccountNumber: "", bankBranchCode: "", invoiceTerms: "" })
  const set = (k: keyof typeof f) => (e: React.ChangeEvent<HTMLInputElement | HTMLTextAreaElement>) => setF(p => ({ ...p, [k]: e.target.value }))
  const [loading, setLoading] = useState(true)
  const [saving, setSaving] = useState(false)
  const [error, setError] = useState("")

  useEffect(() => {
    bookingAgencyApi.getProfile()
      .then((p: Record<string, string | null>) => setF({
        agencyName: p.agencyName ?? "", registrationNumber: p.registrationNumber ?? "", email: p.email ?? "",
        phone: p.phone ?? "", physicalAddress: p.physicalAddress ?? "", logoUrl: p.logoUrl ?? "",
        vatNumber: p.vatNumber ?? "", bankName: p.bankName ?? "", bankAccountHolder: p.bankAccountHolder ?? "",
        bankAccountNumber: p.bankAccountNumber ?? "", bankBranchCode: p.bankBranchCode ?? "", invoiceTerms: p.invoiceTerms ?? "",
      }))
      .catch(() => { /* no profile yet: start blank, the first save creates it */ })
      .finally(() => setLoading(false))
  }, [])

  const save = async () => {
    if (!f.agencyName.trim()) { setError("Enter your agency name."); return }
    setSaving(true); setError("")
    try {
      await bookingAgencyApi.upsertProfile({
        agencyName: f.agencyName.trim(), registrationNumber: f.registrationNumber.trim() || undefined, email: f.email.trim() || undefined,
        phone: f.phone.trim() || undefined, physicalAddress: f.physicalAddress.trim() || undefined, logoUrl: f.logoUrl.trim() || undefined,
        vatNumber: f.vatNumber.trim(), bankName: f.bankName.trim(), bankAccountHolder: f.bankAccountHolder.trim(),
        bankAccountNumber: f.bankAccountNumber.trim(), bankBranchCode: f.bankBranchCode.trim(), invoiceTerms: f.invoiceTerms.trim(),
      })
      onSaved()
    } catch (e) { setError(errorText(e, "Could not save the profile")) } finally { setSaving(false) }
  }

  return (
    <Sheet title="Agency profile" subtitle="Your own business details." onClose={onClose}
      footer={<><Button onClick={onClose}>Cancel</Button><Button variant="primary" busy={saving} disabled={loading} onClick={save}>Save profile</Button></>}>
      {error && <Alert>{error}</Alert>}
      {loading ? <Skeleton rows={4} height={40} /> : (
        <>
          <Field label="Agency name"><input className="ba-input" value={f.agencyName} onChange={set("agencyName")} /></Field>
          <Field label="Registration number (optional)"><input className="ba-input" value={f.registrationNumber} onChange={set("registrationNumber")} /></Field>
          <div className="ba-fields">
            <Field label="Email"><input className="ba-input" type="email" value={f.email} onChange={set("email")} /></Field>
            <Field label="Phone"><input className="ba-input" type="tel" value={f.phone} onChange={set("phone")} /></Field>
          </div>
          <Field label="Address (optional)"><textarea className="ba-textarea" value={f.physicalAddress} onChange={set("physicalAddress")} /></Field>
          <Field label="Logo link (optional)" hint="Paste a link to an image."><input className="ba-input" value={f.logoUrl} placeholder="https://" onChange={set("logoUrl")} /></Field>
          <div className="ba-h3" style={{ marginTop: 14 }}>On your invoices</div>
          <Field label="VAT number (optional)" hint="Shown on invoices if you are VAT registered."><input className="ba-input" value={f.vatNumber} onChange={set("vatNumber")} /></Field>
          <div className="ba-fields">
            <Field label="Bank"><input className="ba-input" value={f.bankName} onChange={set("bankName")} /></Field>
            <Field label="Account holder"><input className="ba-input" value={f.bankAccountHolder} onChange={set("bankAccountHolder")} /></Field>
          </div>
          <div className="ba-fields">
            <Field label="Account number"><input className="ba-input" value={f.bankAccountNumber} onChange={set("bankAccountNumber")} /></Field>
            <Field label="Branch code"><input className="ba-input" value={f.bankBranchCode} onChange={set("bankBranchCode")} /></Field>
          </div>
          <Field label="Payment terms (optional)" hint="For example: Payment due within 7 days. Late payments may be charged interest."><textarea className="ba-textarea" value={f.invoiceTerms} onChange={set("invoiceTerms")} /></Field>
        </>
      )}
    </Sheet>
  )
}
