// SC-2: receive goods against a purchase order. Creates the receipt and posts it in one go, so stock moves and the PO moves on.
import { useMemo, useState } from "react"
import { apiClient } from "../../api/client"
import { Modal, ModalFooter, Field, ErrBox, inp } from "./scm.shared"
import { rowsFor, problem, postBody, type ReceivableLine, type ReceiveRow } from "./scmReceiving"

interface Loc { id: string; name: string; locationType?: string }
const today = () => new Date().toLocaleDateString("en-CA", { timeZone: "Africa/Johannesburg" })
const msg = (e: unknown, f: string) => (e as { response?: { data?: { message?: string } } } | null)?.response?.data?.message || f

export default function ReceiveGoodsDialog({ poId, orderNumber, lines, locations, onClose, onDone }: {
  poId: string; orderNumber: string; lines: ReceivableLine[]; locations: Loc[]; onClose: () => void; onDone: () => void
}) {
  const [rows, setRows] = useState<ReceiveRow[]>(() => rowsFor(lines))
  const [location, setLocation] = useState(locations[0]?.id ?? "")
  const [note, setNote] = useState("")
  const [date, setDate] = useState(today())
  const [err, setErr] = useState("")
  const [busy, setBusy] = useState(false)
  const set = (i: number, k: keyof ReceiveRow, v: string) => setRows((rs) => rs.map((r, n) => (n === i ? { ...r, [k]: v } : r)))
  const bad = useMemo(() => problem(rows), [rows])

  const submit = async () => {
    setErr("")
    if (!location) { setErr("Choose where the goods are going"); return }
    if (bad) { setErr(bad); return }
    setBusy(true)
    let grId: string | null = null
    try {
      const made = await apiClient.post("/api/v1/supply-chain/goods-receipts", { purchaseOrderId: poId, receivedToLocation: location, deliveryNoteRef: note.trim() || null, receivedDate: date, notes: null })
      grId = (made.data?.data ?? made.data)?.id
      await apiClient.post(`/api/v1/supply-chain/goods-receipts/${grId}/post`, postBody(rows))
      onDone()
    } catch (e) {
      setErr(msg(e, "The goods could not be received.") + (grId ? " A draft receipt was created; open the order to see it." : ""))
    } finally { setBusy(false) }
  }

  return (
    <Modal title={`Receive goods — ${orderNumber}`} onClose={onClose} wide>
      {rows.length === 0 ? <p style={{ fontSize: 13 }}>Everything on this order has been received.</p> : (
        <>
          <div style={{ display: "grid", gridTemplateColumns: "1fr 1fr 1fr", gap: 12, marginBottom: 12 }}>
            <Field label="Receive into *">
              <select aria-label="Receive into" value={location} onChange={(e) => setLocation(e.target.value)} style={inp}>
                {locations.map((l) => <option key={l.id} value={l.id}>{l.name}</option>)}
              </select>
            </Field>
            <Field label="Delivery note no."><input aria-label="Delivery note" value={note} onChange={(e) => setNote(e.target.value)} style={inp} maxLength={100} /></Field>
            <Field label="Date received"><input aria-label="Date received" type="date" value={date} onChange={(e) => setDate(e.target.value)} style={inp} /></Field>
          </div>
          <table style={{ width: "100%", borderCollapse: "collapse", fontSize: 12 }}>
            <thead><tr style={{ textAlign: "left" }}><th>Item</th><th>Ordered</th><th>Already in</th><th>Receiving now</th><th>Rejected</th><th>Why rejected</th></tr></thead>
            <tbody>
              {rows.map((r, i) => (
                <tr key={r.poLineId}>
                  <td style={{ padding: "4px 6px" }}>{r.itemName}</td><td>{r.ordered}</td><td>{r.received}</td>
                  <td><input aria-label={`Receiving ${r.itemName}`} type="number" min="0" value={r.receiving} onChange={(e) => set(i, "receiving", e.target.value)} style={{ ...inp, width: 90 }} /></td>
                  <td><input aria-label={`Rejected ${r.itemName}`} type="number" min="0" value={r.rejected} onChange={(e) => set(i, "rejected", e.target.value)} style={{ ...inp, width: 80 }} /></td>
                  <td><input aria-label={`Reason ${r.itemName}`} value={r.reason} onChange={(e) => set(i, "reason", e.target.value)} style={inp} maxLength={200} /></td>
                </tr>
              ))}
            </tbody>
          </table>
          <p style={{ fontSize: 11, opacity: 0.7 }}>Rejected goods do not count as received and do not go into stock. Items with no catalogue link are receipted but no stock moves.</p>
          {err && <ErrBox msg={err} />}
          <ModalFooter onCancel={onClose} onConfirm={() => void submit()} label={busy ? "Receiving…" : "Receive goods"} loading={busy} />
        </>
      )}
    </Modal>
  )
}
