// SC-4b: change a supplier's name, contact, B-BBEE, payment terms and notes. Status is not here: it moves with a reason (see Standing).
import { useState } from "react"
import { apiClient } from "../../api/client"
import { Modal, ModalFooter, Field, ErrBox, inp } from "./scm.shared"
import { supplierEditProblem, supplierEditBody, type SupplierEditForm } from "./scmEdit"

const msg = (e: unknown, f: string) => (e as { response?: { data?: { message?: string } } } | null)?.response?.data?.message || f

export default function SupplierEditDialog({ supplier, onClose, onSaved }: {
  supplier: { id: string; name: string; contactName?: string | null; contactEmail?: string | null; contactPhone?: string | null; bbbeeLevel?: number | null; paymentTermsDays?: number | null }
  onClose: () => void; onSaved: () => void
}) {
  const [f, setF] = useState<SupplierEditForm>({
    name: supplier.name, contactName: supplier.contactName ?? "", contactEmail: supplier.contactEmail ?? "", contactPhone: supplier.contactPhone ?? "",
    bbbeeLevel: supplier.bbbeeLevel == null ? "" : String(supplier.bbbeeLevel), bbbeeExpiry: "", paymentTermsDays: supplier.paymentTermsDays == null ? "" : String(supplier.paymentTermsDays), notes: "",
  })
  const [err, setErr] = useState("")
  const [busy, setBusy] = useState(false)
  const set = (k: keyof SupplierEditForm, v: string) => setF((p) => ({ ...p, [k]: v }))
  const save = async () => {
    const bad = supplierEditProblem(f)
    if (bad) { setErr(bad); return }
    setBusy(true); setErr("")
    try { await apiClient.put(`/api/v1/supply-chain/suppliers/${supplier.id}`, supplierEditBody(f)); onSaved() }
    catch (e) { setErr(msg(e, "The supplier could not be saved.")) } finally { setBusy(false) }
  }
  return (
    <Modal title="Edit supplier" onClose={onClose}>
      <div style={{ display: "grid", gridTemplateColumns: "1fr 1fr", gap: 12 }}>
        <Field label="Name *" span={2}><input aria-label="Supplier name" value={f.name} onChange={(e) => set("name", e.target.value)} style={inp} /></Field>
        <Field label="Contact name"><input aria-label="Contact name" value={f.contactName} onChange={(e) => set("contactName", e.target.value)} style={inp} /></Field>
        <Field label="Phone"><input aria-label="Phone" value={f.contactPhone} onChange={(e) => set("contactPhone", e.target.value)} style={inp} /></Field>
        <Field label="Email" span={2}><input aria-label="Email" value={f.contactEmail} onChange={(e) => set("contactEmail", e.target.value)} style={inp} /></Field>
        <Field label="B-BBEE level (1–8)"><input aria-label="B-BBEE level" type="number" value={f.bbbeeLevel} onChange={(e) => set("bbbeeLevel", e.target.value)} style={inp} /></Field>
        <Field label="B-BBEE certificate expires"><input aria-label="B-BBEE expiry" type="date" value={f.bbbeeExpiry} onChange={(e) => set("bbbeeExpiry", e.target.value)} style={inp} /></Field>
        <Field label="Payment terms (days)"><input aria-label="Payment terms" type="number" value={f.paymentTermsDays} onChange={(e) => set("paymentTermsDays", e.target.value)} style={inp} /></Field>
        <Field label="Notes" span={2}><input aria-label="Notes" value={f.notes} onChange={(e) => set("notes", e.target.value)} style={inp} /></Field>
      </div>
      <p style={{ fontSize: 11, opacity: 0.7 }}>A changed email address is recorded in the supplier's history because bank-change alerts go to it. Bank details are changed separately.</p>
      {err && <ErrBox msg={err} />}
      <ModalFooter onCancel={onClose} onConfirm={() => void save()} label={busy ? "Saving…" : "Save"} loading={busy} />
    </Modal>
  )
}
