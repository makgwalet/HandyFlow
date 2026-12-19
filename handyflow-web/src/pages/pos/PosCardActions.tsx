// Cancel or replace a card found by look-up. Each needs a reason and a second press to confirm. A replacement's code is shown once.
import { useState } from "react"
import { apiClient } from "../../api/client"
import { usePermission } from "../../hooks/usePermission"
import { cancelProblem, replaceProblem, type CardView } from "./posGiftCard"
import { money } from "./posSalesReport.logic"

type Mode = null | "cancel" | "replace"
function message(e: unknown, fallback: string): string {
  return (e as { response?: { data?: { message?: string } } } | null)?.response?.data?.message || fallback
}

export function PosCardActions({ card, onChanged }: { card: CardView; onChanged: (c: CardView) => void }) {
  const canCancel = usePermission("POS_CARD_ISSUE")
  const canReplace = usePermission("POS_CARD_ADJUST")
  const [mode, setMode] = useState<Mode>(null)
  const [reason, setReason] = useState("")
  const [busy, setBusy] = useState(false)
  const [error, setError] = useState<string | null>(null)
  const [note, setNote] = useState<string | null>(null)
  const [newCode, setNewCode] = useState<{ masked: string; code: string } | null>(null)

  function close() { setMode(null); setReason(""); setError(null) }

  async function confirm() {
    if (!mode) return
    const why = mode === "cancel" ? cancelProblem(card.status, reason) : replaceProblem(card, reason)
    if (why) { setError(why); return }
    setBusy(true); setError(null)
    try {
      if (mode === "cancel") {
        const r = await apiClient.post(`/api/v1/pos/cards/${card.id}/cancel`, { reason: reason.trim() })
        const done = (r.data?.data ?? r.data) as CardView
        setNote(`Card cancelled. ${money(Number(card.balance))} was taken off and is reported as cancelled.`)
        onChanged(done)
      } else {
        const r = await apiClient.post(`/api/v1/pos/cards/${card.id}/reissue`, { reason: reason.trim() })
        const made = (r.data?.data ?? r.data) as { card: CardView; code: string | null }
        setNote("Card replaced. The old card is cancelled.")
        if (made.code) setNewCode({ masked: made.card.maskedCode, code: made.code })
        onChanged({ ...card, status: "CANCELLED", balance: 0 })
      }
      close()
    } catch (e) { setError(message(e, "That did not go through. Nothing is changed if you see this; look the card up again to check.")) } finally { setBusy(false) }
  }

  const canCancelNow = canCancel && card.status !== "CANCELLED" && card.status !== "EXPIRED"
  const canReplaceNow = canReplace && card.status === "ACTIVE"
  return (
    <div style={{ marginTop: 8 }}>
      {!mode && !newCode && (
        <div style={{ display: "flex", gap: 8 }}>
          {canCancelNow && <button type="button" onClick={() => { setMode("cancel"); setNote(null) }}>Cancel this card…</button>}
          {canReplaceNow && <button type="button" onClick={() => { setMode("replace"); setNote(null) }}>Replace this card…</button>}
        </div>
      )}
      {mode && (
        <div>
          <label style={{ display: "block", fontSize: 12 }} htmlFor="gc-act-reason">
            {mode === "cancel" ? `Why is this card being cancelled? ${money(Number(card.balance))} will be taken off it.` : "Why is this card being replaced? Its balance moves to a new card."}
          </label>
          <input id="gc-act-reason" value={reason} maxLength={200} onChange={(e) => setReason(e.target.value)} />{" "}
          <button type="button" onClick={confirm} disabled={busy}>{busy ? "Working…" : mode === "cancel" ? "Confirm cancel" : "Confirm replace"}</button>{" "}
          <button type="button" onClick={close} disabled={busy}>Back</button>
        </div>
      )}
      {error && <p role="alert" style={{ color: "#b91c1c", fontSize: 12 }}>{error}</p>}
      {note && <p role="status" style={{ fontSize: 12 }}>{note}</p>}
      {newCode && (
        <div role="status" style={{ fontSize: 13 }}>
          New card {newCode.masked}. Give the customer this code; it is shown once and cannot be shown again: <strong style={{ fontFamily: "monospace" }}>{newCode.code}</strong>{" "}
          <button type="button" onClick={() => setNewCode(null)}>Done</button>
        </div>
      )}
    </div>
  )
}
