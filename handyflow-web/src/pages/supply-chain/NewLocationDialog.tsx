// SC-4b: add a stock location (warehouse, site, vehicle...).
import { useState } from "react"
import { apiClient } from "../../api/client"
import { Modal, ModalFooter, Field, ErrBox, inp } from "./scm.shared"
import { LOCATION_TYPES, locationProblem } from "./scmEdit"

const msg = (e: unknown, f: string) => (e as { response?: { data?: { message?: string } } } | null)?.response?.data?.message || f
const LABEL: Record<string, string> = { WAREHOUSE: "Warehouse", SITE: "Site", VEHICLE: "Vehicle", STORE: "Store", VIRTUAL: "Virtual (no physical stock)" }

export default function NewLocationDialog({ onClose, onSaved }: { onClose: () => void; onSaved: () => void }) {
  const [name, setName] = useState(""); const [type, setType] = useState("WAREHOUSE"); const [address, setAddress] = useState("")
  const [err, setErr] = useState(""); const [busy, setBusy] = useState(false)
  const save = async () => {
    const bad = locationProblem(name, type)
    if (bad) { setErr(bad); return }
    setBusy(true); setErr("")
    try { await apiClient.post("/api/v1/supply-chain/locations", { name: name.trim(), locationType: type, address: address.trim() || null, isDefault: false }); onSaved() }
    catch (e) { setErr(msg(e, "The location could not be saved.")) } finally { setBusy(false) }
  }
  return (
    <Modal title="Add stock location" onClose={onClose}>
      <Field label="Name *"><input aria-label="Location name" value={name} onChange={(e) => setName(e.target.value)} placeholder="e.g. Site A store, Truck 3" style={inp} maxLength={100} /></Field>
      <Field label="Type">
        <select aria-label="Location type" value={type} onChange={(e) => setType(e.target.value)} style={inp}>
          {LOCATION_TYPES.map((t) => <option key={t} value={t}>{LABEL[t]}</option>)}
        </select>
      </Field>
      <Field label="Address"><input aria-label="Address" value={address} onChange={(e) => setAddress(e.target.value)} style={inp} maxLength={500} /></Field>
      {err && <ErrBox msg={err} />}
      <ModalFooter onCancel={onClose} onConfirm={() => void save()} label={busy ? "Saving…" : "Add location"} loading={busy} />
    </Modal>
  )
}
