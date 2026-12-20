// Void a sale from the web till (POS-3a, audit B6). Only people with POS_VOID or POS_ADMIN see the button; the server checks again.

import { useState } from "react"
import { apiClient } from "../../api/client"
import { usePermissions } from "../../hooks/usePermission"

export default function PosVoidButton({ saleId, saleNumber, onDone }: { saleId: string; saleNumber: string; onDone: () => void }) {
  const allowed = usePermissions(["POS_VOID", "POS_ADMIN"])
  const [open, setOpen] = useState(false)
  const [reason, setReason] = useState("")
  const [busy, setBusy] = useState(false)
  const [error, setError] = useState<string | null>(null)
  if (!allowed) return null

  const submit = async () => {
    setBusy(true); setError(null)
    try {
      await apiClient.request({ url: `/api/v1/pos/transactions/${saleId}/void`, method: "POST", data: { reason: reason.trim() } })
      setOpen(false); setReason(""); onDone()
    } catch (e) {
      setError((e as { response?: { data?: { message?: string } } } | null)?.response?.data?.message || "The sale could not be voided.")
    } finally { setBusy(false) }
  }

  return (
    <>
      <button type="button" onClick={() => { setOpen(true); setError(null) }}
        style={{ fontSize: 12, color: "var(--hf-danger-text, #b00020)", borderColor: "var(--hf-danger, #b00020)" }}>Void</button>
      {open && (
        <div role="dialog" aria-label={`Void ${saleNumber}`} style={{ position: "fixed", inset: 0, background: "rgba(0,0,0,.4)", display: "flex", alignItems: "center", justifyContent: "center", zIndex: 1000 }}>
          <div style={{ background: "var(--hf-surface, #fff)", padding: 18, borderRadius: 10, width: 380 }}>
            <div style={{ fontWeight: 700, marginBottom: 6 }}>Void {saleNumber}?</div>
            <div style={{ fontSize: 12, marginBottom: 8 }}>The sale is cancelled and its stock goes back. Use a refund instead if the customer has already left with the goods.</div>
            <label style={{ fontSize: 12 }}>Reason *
              <input value={reason} onChange={(e) => setReason(e.target.value)} style={{ width: "100%", marginTop: 4 }} autoFocus />
            </label>
            {error && <div role="alert" style={{ color: "#b00020", fontSize: 12, marginTop: 6 }}>{error}</div>}
            <div style={{ display: "flex", gap: 8, justifyContent: "flex-end", marginTop: 12 }}>
              <button type="button" onClick={() => setOpen(false)}>Cancel</button>
              <button type="button" disabled={busy || reason.trim().length < 3} onClick={submit}>{busy ? "Voiding…" : "Void sale"}</button>
            </div>
          </div>
        </div>
      )}
    </>
  )
}
