// Paying a whole sale with one gift card. The code is typed here and goes to the server only inside the sale; nothing keeps it. A balance check is optional.
import { useState } from "react"
import { apiClient } from "../../api/client"
import { cardTenderProblem, statusText, type CardView } from "./posGiftCard"

function message(e: unknown, fallback: string): string {
  return (e as { response?: { data?: { message?: string } } } | null)?.response?.data?.message || fallback
}
const fmt = (n: number) => `R ${n.toFixed(2)}`

interface Props {
  total: number
  code: string
  onCode: (code: string) => void
  /** What the last balance check found, or null when none has been done for this code. */
  balance: number | null
  onBalance: (balance: number | null) => void
}

export default function PosGiftCardTender({ total, code, onCode, balance, onBalance }: Props) {
  const [info, setInfo] = useState<CardView | null>(null)
  const [error, setError] = useState<string | null>(null)
  const [busy, setBusy] = useState(false)
  const problem = code.trim() ? cardTenderProblem(code, total, balance) : null

  async function check() {
    if (!code.trim()) { setError("Enter the gift card code"); return }
    setBusy(true); setError(null); setInfo(null)
    try {
      const r = await apiClient.post("/api/v1/pos/cards/lookup", { code: code.trim() })
      const c = (r.data?.data ?? r.data) as CardView
      setInfo(c); onBalance(c.spendable ? Number(c.balance) : 0)
    } catch (e) { onBalance(null); setError(message(e, "That card could not be checked.")) } finally { setBusy(false) }
  }

  return (
    <div style={{ display: "flex", flexDirection: "column", gap: 6 }}>
      <input
        aria-label="Gift card code" value={code} autoComplete="off" placeholder="Gift card code GC-XXXX-XXXX-XXXX"
        onChange={(e) => { onCode(e.target.value); onBalance(null); setInfo(null); setError(null) }}
        style={{ padding: "7px 9px", fontSize: 12, borderRadius: 7, border: "1px solid var(--hf-border)" }}
      />
      <div>
        <button type="button" disabled={busy} onClick={check} style={{ fontSize: 11 }}>{busy ? "Checking…" : "Check balance"}</button>
      </div>
      {info && <div style={{ fontSize: 12 }}>{info.maskedCode}: {info.spendable ? <>holds <strong>{fmt(Number(info.balance))}</strong></> : statusText(info)}</div>}
      {error && <div role="alert" style={{ fontSize: 12, color: "#b91c1c" }}>{error}</div>}
      {problem && <div role="alert" style={{ fontSize: 12, color: "#b91c1c" }}>{problem}</div>}
      <div style={{ fontSize: 11, opacity: 0.7 }}>The card pays the whole sale. Its value is taken when you charge, not before.</div>
    </div>
  )
}
