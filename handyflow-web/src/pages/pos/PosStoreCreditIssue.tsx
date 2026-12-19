// Issues the store credit a STORE_CREDIT refund promised and shows its code once. The code is kept nowhere on the screen after it is closed.
import { useState } from "react"
import { apiClient } from "../../api/client"
import { usePermission } from "../../hooks/usePermission"
import { money } from "./posSalesReport.logic"
import { storeCreditNote } from "./posStoreCredit"

interface Issued { card: { id: string; maskedCode: string; balance: number }; code: string | null; alreadyIssued: boolean }

export function PosStoreCreditIssue({ refundId, refundNumber, onClose }: { refundId: string; refundNumber: string; onClose: () => void }) {
  const canIssue = usePermission("POS_CARD_ISSUE")
  const [busy, setBusy] = useState(false)
  const [error, setError] = useState<string | null>(null)
  const [done, setDone] = useState<Issued | null>(null)

  async function issue() {
    setBusy(true); setError(null)
    try {
      const r = await apiClient.post(`/api/v1/pos/cards/store-credit/${refundId}`)
      setDone((r.data?.data ?? r.data) as Issued)
    } catch (e) {
      setError((e as { response?: { data?: { message?: string } } } | null)?.response?.data?.message || "The credit could not be issued. Try again, or ask a manager.")
    } finally { setBusy(false) }
  }

  return (
    <div role="dialog" aria-label="Store credit" style={{ position: "fixed", inset: 0, background: "rgba(0,0,0,.4)", display: "flex", alignItems: "center", justifyContent: "center", zIndex: 60 }}>
      <div style={{ background: "var(--hf-surface, #fff)", borderRadius: 10, padding: 20, width: 380, maxWidth: "92vw" }}>
        <h3 style={{ marginTop: 0 }}>Store credit</h3>
        {!done && <p>{storeCreditNote(canIssue, refundNumber)}</p>}
        {done && (
          <div>
            <p>Credit of {money(done.card.balance)} on card {done.card.maskedCode}.</p>
            {done.code
              ? <p>Give the customer this code. It is shown once and cannot be shown again: <strong style={{ fontFamily: "monospace", fontSize: 18 }}>{done.code}</strong></p>
              : <p role="alert">This credit was issued before, so its code cannot be shown again.</p>}
          </div>
        )}
        {error && <p role="alert" style={{ color: "var(--hf-danger, #b00020)" }}>{error}</p>}
        <div style={{ display: "flex", gap: 8, justifyContent: "flex-end" }}>
          {!done && canIssue && <button onClick={issue} disabled={busy}>{busy ? "Issuing…" : "Issue credit now"}</button>}
          <button onClick={onClose}>{done ? "Done" : "Close"}</button>
        </div>
      </div>
    </div>
  )
}
