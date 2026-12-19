// Record a cash drop, paid-out or paid-in on the open session (phase 2B), and see what has been recorded so far.
// The server refuses this unless the business has switched it on, and keeps every entry; nothing here edits or deletes.
import { useCallback, useEffect, useState } from "react"
import { apiClient } from "../../api/client"
import { money } from "./posSalesReport.logic"
import { MOVEMENT_LABEL, movementProblem, newClientKey, type MovementType } from "./posCashMovement"

interface Entry { id: string; type: MovementType; amount: number; reason?: string | null; createdByName?: string | null; createdAt?: string }

function message(e: unknown): string {
  return (e as { response?: { data?: { message?: string } } } | null)?.response?.data?.message || "That did not work."
}

export default function PosCashMovementDialog({ sessionId, onClose, onRecorded }: { sessionId: string; onClose: () => void; onRecorded: () => void }) {
  const [entries, setEntries] = useState<Entry[]>([])
  const [type, setType] = useState<MovementType>("DROP")
  const [amount, setAmount] = useState("")
  const [reason, setReason] = useState("")
  const [key, setKey] = useState(newClientKey())
  const [busy, setBusy] = useState(false)
  const [error, setError] = useState<string | null>(null)

  const load = useCallback(() =>
    apiClient.get(`/api/v1/pos/cash-sessions/${sessionId}/movements`)
      .then((r) => setEntries(r.data?.data ?? r.data ?? []))
      .catch((e) => setError(message(e))), [sessionId])
  useEffect(() => { load() }, [load])

  const problem = movementProblem(type, amount, reason)

  async function save() {
    if (problem) { setError(problem); return }
    setBusy(true); setError(null)
    try {
      await apiClient.post(`/api/v1/pos/cash-sessions/${sessionId}/movements`, { type, amount: Number(amount), reason: reason.trim() || null, clientKey: key })
      setAmount(""); setReason(""); setKey(newClientKey())
      await load(); onRecorded()
    } catch (e) { setError(message(e)) } finally { setBusy(false) }
  }

  return (
    <div role="dialog" aria-label="Cash in and out" style={{ padding: 4 }}>
      <h3 style={{ margin: "0 0 8px", fontSize: 16 }}>Cash in / out</h3>
      <p style={{ fontSize: 12, opacity: 0.7, margin: "0 0 10px" }}>
        Drops and paid-outs come off the cash expected at cash-up; paid-ins go on. Entries cannot be edited. If you make a mistake, record the opposite entry.
      </p>
      <div style={{ display: "flex", gap: 8, flexWrap: "wrap", alignItems: "end" }}>
        <label style={{ fontSize: 12 }}>Kind<br />
          <select value={type} onChange={(e) => setType(e.target.value as MovementType)}>
            {(Object.keys(MOVEMENT_LABEL) as MovementType[]).map((t) => <option key={t} value={t}>{MOVEMENT_LABEL[t]}</option>)}
          </select>
        </label>
        <label style={{ fontSize: 12 }}>Amount (R)<br /><input inputMode="decimal" style={{ width: 100 }} value={amount} onChange={(e) => setAmount(e.target.value)} /></label>
        <label style={{ fontSize: 12, flex: 1, minWidth: 140 }}>{type === "PAID_OUT" ? "Paid out for" : "Note (optional)"}<br />
          <input style={{ width: "100%" }} maxLength={200} value={reason} onChange={(e) => setReason(e.target.value)} />
        </label>
        <button type="button" disabled={busy || !!problem} onClick={save}>{busy ? "Saving…" : "Save"}</button>
      </div>
      {error && <p role="alert" style={{ color: "#b91c1c", fontSize: 12, margin: "6px 0 0" }}>{error}</p>}

      <h4 style={{ margin: "14px 0 4px", fontSize: 13 }}>This session</h4>
      {entries.length === 0 && <p style={{ fontSize: 12 }}>Nothing recorded yet.</p>}
      <ul style={{ listStyle: "none", padding: 0, margin: 0 }}>
        {entries.map((m) => (
          <li key={m.id} style={{ display: "flex", justifyContent: "space-between", fontSize: 13, padding: "3px 0" }}>
            <span>{MOVEMENT_LABEL[m.type] ?? m.type}{m.reason ? ` — ${m.reason}` : ""}{m.createdByName ? ` (${m.createdByName})` : ""}</span>
            <span style={{ fontVariantNumeric: "tabular-nums" }}>{m.type === "PAID_IN" ? "+" : "−"}{money(m.amount)}</span>
          </li>
        ))}
      </ul>
      <div style={{ textAlign: "right", marginTop: 10 }}><button type="button" onClick={onClose}>Close</button></div>
    </div>
  )
}
