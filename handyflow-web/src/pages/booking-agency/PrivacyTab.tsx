import { useCallback, useEffect, useState } from "react"
import { Download, ShieldCheck } from "lucide-react"
import { bookingAgencyApi } from "../../api/bookingAgency.api"
import { Alert, Button, Field, Sheet, Skeleton, errorText, fmtDT } from "./agencyUi"
import { localDate } from "./bookingAgency.logic"
import type { AccessLogEntry, AgencyPrivacy, BookAgencyClient } from "../../types/bookingAgency.types"

const ACTION_TEXT: Record<string, string> = {
  DIARY_VIEW: "Opened the diary", LIST_VIEW: "Opened the bookings list", BOOKING_CREATED: "Made a booking", BOOKING_MOVED: "Moved a booking",
  BOOKING_CANCELLED: "Cancelled a booking", BOOKING_COMPLETED: "Completed a booking", BOOKING_NO_SHOW: "Marked a no-show",
  PORTAL_DIARY_VIEW: "Client opened their diary in the portal", PORTAL_LIST_VIEW: "Client opened their bookings in the portal", PORTAL_REPORT_VIEW: "Client opened the monthly report", PORTAL_CHANGE_REQUESTED: "Client asked to change a booking", CHANGE_REQUEST_DISMISSED: "Change request cleared by the agency", CREDIT_NOTE_EMAILED: "Credit note emailed to the client", CREDIT_APPLIED: "Credit on account used against an invoice", INTERACTION_LOGGED: "Contact logged", INTERACTIONS_VIEW: "Interaction log opened", PORTAL_INTERACTIONS_VIEW: "Client viewed what the agency handled", MESSAGE_TAKEN: "Message taken for the client", MESSAGE_CLOSED: "Message closed", MESSAGES_VIEW: "Messages opened", PORTAL_MESSAGE_READ: "Client read a message in the portal", PORTAL_MESSAGES_VIEW: "Client opened their messages in the portal", PORTAL_CREDIT_NOTE_PDF: "Client downloaded a credit note", PORTAL_BOOKING_APPROVED: "Client approved a booking in the portal", PORTAL_BOOKING_DECLINED: "Client declined a booking in the portal", BOOKING_CONFIRMED_FOR_CLIENT: "Booking confirmed by the agency for the client", CUSTOMER_CANCELLED: "Customer cancelled their booking from the email link", CUSTOMER_MOVED: "Customer moved their booking from the email link",
  EXPORT: "Exported the customer data", CUSTOMER_DATA_REMOVED: "Removed the customer data",
}

/** What the agency owes this client under POPIA: the signed agreement, who looked at customer details, a copy of the data, and removal when the client leaves. */
export function PrivacyTab({ client, onNotice }: { client: BookAgencyClient; onNotice: (m: string) => void }) {
  const [info, setInfo] = useState<AgencyPrivacy | null>(null)
  const [log, setLog] = useState<AccessLogEntry[]>([])
  const [error, setError] = useState("")
  const [signedOn, setSignedOn] = useState("")
  const [reference, setReference] = useState("")
  const [saving, setSaving] = useState(false)
  const [removing, setRemoving] = useState(false)
  const inactive = client.status === "INACTIVE"

  const load = useCallback(() => {
    setError("")
    Promise.all([bookingAgencyApi.getPrivacy(client.id), bookingAgencyApi.getAccessLog(client.id)])
      .then(([p, l]) => { setInfo(p); setLog(l); setSignedOn(p.operatorAgreementOn ?? ""); setReference(p.operatorAgreementRef ?? "") })
      .catch(e => setError(errorText(e, "Could not load the privacy details")))
  }, [client.id])
  useEffect(() => { setInfo(null); load() }, [load])

  const saveAgreement = async () => {
    setSaving(true); setError("")
    try { setInfo(await bookingAgencyApi.saveAgreement(client.id, signedOn || null, reference.trim() || undefined)); onNotice("Agreement saved") }
    catch (e) { setError(errorText(e, "Could not save the agreement")) } finally { setSaving(false) }
  }

  const download = async () => {
    setError("")
    try { await bookingAgencyApi.downloadCustomerData(client.id, client.tradingName); onNotice("Customer data downloaded"); load() }
    catch (e) { setError(errorText(e, "Could not make the export")) }
  }

  return (
    <div style={{ maxWidth: 800 }}>
      <div className="ba-h2">Privacy (POPIA)</div>
      <p className="ba-sub" style={{ marginBottom: 14 }}>You hold the personal details of {client.tradingName}'s customers on its behalf. Keep the agreement on record, know who looked, and hand the data back or remove it when the client leaves.</p>
      {error && <Alert>{error}</Alert>}
      {!info ? <Skeleton rows={3} /> : (
        <>
          {!info.operatorAgreementOn && <Alert tone="warning">There is no signed operator agreement on record for this client. Record the date below once it is signed.</Alert>}
          <div className="ba-card" style={{ padding: 16, marginBottom: 16 }}>
            <div className="ba-h3">Operator agreement</div>
            <div className="ba-fields">
              <Field label="Signed on"><input className="ba-input" type="date" value={signedOn} max={localDate(new Date())} onChange={e => setSignedOn(e.target.value)} /></Field>
              <Field label="Where it is kept (optional)"><input className="ba-input" value={reference} maxLength={200} placeholder="e.g. Contracts folder, ref 2026-014" onChange={e => setReference(e.target.value)} /></Field>
            </div>
            <Button variant="primary" busy={saving} onClick={saveAgreement}><ShieldCheck size={15} />Save agreement</Button>
          </div>

          <div className="ba-card" style={{ padding: 16, marginBottom: 16 }}>
            <div className="ba-h3">Customer data</div>
            <p className="ba-sub">{info.bookings} {info.bookings === 1 ? "booking" : "bookings"}, about {info.customers} {info.customers === 1 ? "customer" : "customers"}.
              {info.lastExportAt ? ` Last exported ${fmtDT(info.lastExportAt)}.` : ""}{info.customerDataRemovedAt ? ` Customer details removed ${fmtDT(info.customerDataRemovedAt)}.` : ""}</p>
            <div className="ba-row-flex">
              <Button onClick={download}><Download size={14} />Download customer data</Button>
              <Button variant="danger" disabled={!inactive} title={inactive ? undefined : "Deactivate the client first"} onClick={() => setRemoving(true)}>Remove customer details</Button>
            </div>
            {!inactive && <p className="ba-hint" style={{ marginTop: 8 }}>Customer details can only be removed once the client is deactivated. Invoices and payments are always kept.</p>}
          </div>

          <div className="ba-h3">Who looked, and who changed things</div>
          {log.length === 0 ? <p className="ba-sub">Nothing recorded yet.</p> : (
            <div className="ba-list">
              {log.map(e => (
                <div key={e.id} className="ba-li" style={{ gridTemplateColumns: "minmax(0, 1fr) auto" }}>
                  <div><div className="ba-li-title">{ACTION_TEXT[e.action] ?? e.action}</div><div className="ba-li-sub">{e.userName ?? "Unknown"}{e.detail ? `, ${e.detail}` : ""}</div></div>
                  <div className="ba-li-sub">{fmtDT(e.at)}</div>
                </div>
              ))}
            </div>
          )}
        </>
      )}
      {removing && <RemoveDialog client={client} onClose={() => setRemoving(false)} onDone={n => { setRemoving(false); onNotice(`Customer details removed from ${n} bookings`); load() }} />}
    </div>
  )
}

function RemoveDialog({ client, onClose, onDone }: { client: BookAgencyClient; onClose: () => void; onDone: (n: number) => void }) {
  const [typed, setTyped] = useState("")
  const [saving, setSaving] = useState(false)
  const [error, setError] = useState("")
  const save = async () => {
    setSaving(true); setError("")
    try { onDone((await bookingAgencyApi.removeCustomerData(client.id, typed)).bookingsCleared) }
    catch (e) { setError(errorText(e, "Could not remove the details")) } finally { setSaving(false) }
  }
  return (
    <Sheet variant="dialog" title="Remove customer details" subtitle={client.tradingName} onClose={onClose}
      footer={<><Button onClick={onClose}>Keep them</Button><Button variant="danger" busy={saving} disabled={!typed.trim()} onClick={save}>Remove for good</Button></>}>
      {error && <Alert>{error}</Alert>}
      <p className="ba-hint">Every customer name, phone number, email address and booking note for this client is wiped. The bookings stay as numbers and times, and invoices are not touched. Download the customer data first if the client wants a copy. This cannot be undone.</p>
      <Field label="Type the client's name to confirm"><input className="ba-input" value={typed} placeholder={client.tradingName} onChange={e => setTyped(e.target.value)} /></Field>
    </Sheet>
  )
}
