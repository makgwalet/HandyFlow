// SC-6: move stock between locations, or add, remove or write off stock with a reason.
import { useState } from "react"
import { apiClient } from "../../api/client"
import { Modal, ModalFooter, Field, ErrBox, inp } from "./scm.shared"
import { MODE_LABEL, stockProblem, stockRequest, stockUrl, type StockForm, type StockMode } from "./scmStock"

const msg = (e: unknown, f: string) => (e as { response?: { data?: { message?: string } } } | null)?.response?.data?.message || f

export interface StockRow { catalogueItemId: string; locationId: string; qtyOnHand: number; qtyReserved: number }

export default function StockMoveDialog({ items, locations, rows, onClose, onSaved }: {
  items: { id: string; name: string }[]; locations: { id: string; name: string }[]; rows: StockRow[]
  onClose: () => void; onSaved: (message: string) => void
}) {
  const [f, setF] = useState<StockForm>({ mode: "TRANSFER", itemId: "", fromId: "", toId: "", qty: "", reason: "" })
  const [err, setErr] = useState(""); const [busy, setBusy] = useState(false)
  const set = <K extends keyof StockForm>(k: K, v: StockForm[K]) => setF((p) => ({ ...p, [k]: v }))
  const row = rows.find((r) => r.catalogueItemId === f.itemId && r.locationId === f.fromId)
  const onHand = row?.qtyOnHand ?? 0, reserved = row?.qtyReserved ?? 0
  const save = async () => {
    const bad = stockProblem(f, onHand, reserved)
    if (bad) { setErr(bad); return }
    setBusy(true); setErr("")
    try { const r = await apiClient.post(stockUrl(f.mode), stockRequest(f)); onSaved(r.data?.data?.number ? `Saved as ${r.data.data.number}` : "Saved") }
    catch (e) { setErr(msg(e, "That could not be saved.")) } finally { setBusy(false) }
  }
  return (
    <Modal title="Move or adjust stock" onClose={onClose}>
      <Field label="What are you doing?">
        <select aria-label="What are you doing" value={f.mode} onChange={(e) => set("mode", e.target.value as StockMode)} style={inp}>
          {(Object.keys(MODE_LABEL) as StockMode[]).map((m) => <option key={m} value={m}>{MODE_LABEL[m]}</option>)}
        </select>
      </Field>
      <Field label="Item *">
        <select aria-label="Item" value={f.itemId} onChange={(e) => set("itemId", e.target.value)} style={inp}>
          <option value="">Choose…</option>{items.map((i) => <option key={i.id} value={i.id}>{i.name}</option>)}
        </select>
      </Field>
      <Field label={f.mode === "TRANSFER" ? "From *" : "Location *"}>
        <select aria-label="From location" value={f.fromId} onChange={(e) => set("fromId", e.target.value)} style={inp}>
          <option value="">Choose…</option>{locations.map((l) => <option key={l.id} value={l.id}>{l.name}</option>)}
        </select>
      </Field>
      {f.mode === "TRANSFER" && (
        <Field label="To *">
          <select aria-label="To location" value={f.toId} onChange={(e) => set("toId", e.target.value)} style={inp}>
            <option value="">Choose…</option>{locations.filter((l) => l.id !== f.fromId).map((l) => <option key={l.id} value={l.id}>{l.name}</option>)}
          </select>
        </Field>
      )}
      {f.itemId && f.fromId && <div style={{ fontSize: 12, color: "var(--hf-text-muted)", marginBottom: 8 }}>On hand there: {onHand}{reserved > 0 ? ` (${reserved} reserved)` : ""}</div>}
      <Field label="Quantity *"><input aria-label="Quantity" inputMode="decimal" value={f.qty} onChange={(e) => set("qty", e.target.value)} style={inp} /></Field>
      <Field label="Reason *"><input aria-label="Reason" value={f.reason} onChange={(e) => set("reason", e.target.value)} placeholder="Why is this being done?" style={inp} maxLength={300} /></Field>
      {err && <ErrBox msg={err} />}
      <ModalFooter onCancel={onClose} onConfirm={() => void save()} label={busy ? "Saving…" : "Save"} loading={busy} />
    </Modal>
  )
}
