// POS-6: the optional ledger accounts for card and EFT takings, paid-outs and cash drops. Blank = not used (everything stays on the cash account).

import { useEffect, useState } from "react"
import { apiClient } from "../../api/client"
import { usePermission } from "../../hooks/usePermission"

type Codes = { card: string; eft: string; paidOut: string; drop: string }
const EMPTY: Codes = { card: "", eft: "", paidOut: "", drop: "" }
const FIELDS: { key: keyof Codes; label: string; help: string }[] = [
  { key: "card", label: "Card takings account", help: "Card sales are debited here instead of cash" },
  { key: "eft", label: "EFT takings account", help: "EFT sales are debited here instead of cash" },
  { key: "paidOut", label: "Paid-outs expense account", help: "Money paid from the drawer is an expense here" },
  { key: "drop", label: "Cash drops account", help: "Cash moved to the safe or bank goes here" },
]

export default function PosLedgerCodesCard() {
  const canEdit = usePermission("POS_ADMIN")
  const [codes, setCodes] = useState<Codes>(EMPTY)
  const [loaded, setLoaded] = useState(false)
  const [msg, setMsg] = useState<string | null>(null)
  const [error, setError] = useState<string | null>(null)

  useEffect(() => {
    let live = true
    apiClient.get("/api/v1/pos/settings/ledger-codes")
      .then((r) => {
        if (!live) return
        const d = r.data?.data ?? r.data ?? {}
        setCodes({ card: d.card ?? "", eft: d.eft ?? "", paidOut: d.paidOut ?? "", drop: d.drop ?? "" })
        setLoaded(true)
      })
      .catch(() => { if (live) setLoaded(false) })
    return () => { live = false }
  }, [])

  const save = async () => {
    setError(null); setMsg(null)
    const body = { card: codes.card.trim() || null, eft: codes.eft.trim() || null, paidOut: codes.paidOut.trim() || null, drop: codes.drop.trim() || null }
    try {
      await apiClient.put("/api/v1/pos/settings/ledger-codes", body)
      setMsg("Saved")
    } catch (e) {
      setError((e as { response?: { data?: { message?: string } } } | null)?.response?.data?.message || "Could not save.")
    }
  }

  if (!loaded) return null
  return (
    <div style={{ marginTop: 16, padding: 10, border: "1px solid var(--hf-border, #ccc)", borderRadius: 6, fontSize: 12 }}>
      <div style={{ fontSize: 11, fontWeight: 700, marginBottom: 4 }}>More ledger accounts (optional)</div>
      <div style={{ marginBottom: 6, opacity: 0.8 }}>Leave a box empty to keep the old way: all takings go to the cash account and paid-outs and drops are not posted.</div>
      {FIELDS.map((f) => (
        <label key={f.key} style={{ display: "block", marginBottom: 6 }}>
          {f.label}
          <input aria-label={f.label} value={codes[f.key]} maxLength={20} disabled={!canEdit} placeholder="Account code, e.g. 1020"
            onChange={(e) => setCodes({ ...codes, [f.key]: e.target.value })} style={{ width: "100%" }} />
          <span style={{ opacity: 0.7 }}>{f.help}</span>
        </label>
      ))}
      {canEdit && <button type="button" onClick={save}>Save</button>}
      {msg && <div role="status" style={{ marginTop: 4, color: "#2e7d32" }}>{msg}</div>}
      {error && <div role="alert" style={{ marginTop: 4, color: "#b00020" }}>{error}</div>}
    </div>
  )
}
