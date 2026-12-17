// Customer box for the till. Typing a name works as it always did; with two or more characters it also offers CRM customers.
// Choosing one links the sale to them. Any edit afterwards drops the link and leaves a plain typed name.
import { useEffect, useState } from "react"
import { apiClient } from "../../api/client"
import PosCustomerHistory from "./PosCustomerHistory"
import { searchable, pickDetail, blockedNotice, afterTyping, type CustomerPick } from "./posCustomer"

interface Props {
  text: string
  picked: CustomerPick | null
  onText: (text: string) => void
  onPick: (c: CustomerPick | null) => void
  style?: React.CSSProperties
  delayMs?: number
}

export default function PosCustomerPicker({ text, picked, onText, onPick, style, delayMs = 250 }: Props) {
  const [found, setFound] = useState<CustomerPick[]>([])
  const [showHistory, setShowHistory] = useState(false)
  const q = picked ? null : searchable(text)

  useEffect(() => {
    if (!q) { setFound([]); return }
    let live = true
    const timer = setTimeout(async () => {
      try {
        const r = await apiClient.get("/api/v1/pos/customers/search", { params: { q } })
        const rows = r.data?.data ?? r.data
        if (live) setFound(Array.isArray(rows) ? rows : [])
      } catch { if (live) setFound([]) }
    }, delayMs)
    return () => { live = false; clearTimeout(timer) }
  }, [q, delayMs])

  return (
    <div style={{ position: "relative" }}>
      <input
        aria-label="Customer"
        value={text}
        onChange={(e) => { onText(e.target.value); const next = afterTyping(picked, e.target.value); if (!next) setShowHistory(false); onPick(next) }}
        placeholder="Customer name (optional)"
        style={style}
      />
      {picked && (
        <div style={{ fontSize: 11, marginTop: 3 }}>
          Linked to CRM customer {picked.name}{" "}
          <button type="button" onClick={() => setShowHistory(!showHistory)} aria-label="Purchase history">History</button>{" "}
          <button type="button" onClick={() => { setShowHistory(false); onPick(null) }} aria-label="Unlink customer">Unlink</button>
        </div>
      )}
      {picked && showHistory && <PosCustomerHistory customerId={picked.id} name={picked.name} onClose={() => setShowHistory(false)} />}
      {blockedNotice(picked) && <div role="alert" style={{ fontSize: 11, color: "#92400e" }}>{blockedNotice(picked)}</div>}
      {!picked && found.length > 0 && (
        <ul role="listbox" style={{ position: "absolute", zIndex: 5, left: 0, right: 0, margin: 0, padding: 0, listStyle: "none",
          background: "var(--hf-surface)", border: "1px solid var(--hf-border)", borderRadius: 8, maxHeight: 200, overflowY: "auto" }}>
          {found.map((c) => (
            <li key={c.id} role="option" aria-selected={false}>
              <button type="button" style={{ width: "100%", textAlign: "left", background: "none", border: "none", padding: "6px 10px", cursor: "pointer" }}
                onClick={() => { onText(c.name); onPick(c); setFound([]) }}>
                <div style={{ fontWeight: 600, fontSize: 12 }}>{c.name}{c.blocked ? " (blocked)" : ""}</div>
                {pickDetail(c) && <div style={{ fontSize: 11, opacity: 0.7 }}>{pickDetail(c)}</div>}
              </button>
            </li>
          ))}
        </ul>
      )}
    </div>
  )
}
