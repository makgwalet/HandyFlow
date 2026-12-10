// What the business's audit firms have sent it: copies of issued documents, fixed at the moment they were sent. The business can read them and acknowledge receipt once.
import { useCallback, useEffect, useState } from "react"
import { apiClient } from "../../api/client"

const BASE = "/api/v1/audit-practice/business/firm-releases"
const unwrap = (r: any) => r.data?.data ?? r.data
const btn: React.CSSProperties = { padding: "6px 12px", border: "1px solid var(--hf-border)", borderRadius: 7, background: "var(--hf-surface)", fontSize: 12, fontWeight: 600, cursor: "pointer" }
const inp: React.CSSProperties = { padding: "7px 10px", border: "1.5px solid var(--hf-border)", borderRadius: 7, fontSize: 13, background: "var(--hf-surface)", color: "var(--hf-text)" }

interface Item { id: string; firmName: string; clientName: string; kind: string; title: string; version: number; releasedAt: string; acknowledgedAt: string | null; acknowledgedNote: string | null }

export function FromAuditorsPanel() {
  const [items, setItems] = useState<Item[] | null>(null)
  const [error, setError] = useState<string | null>(null)
  const [open, setOpen] = useState<{ item: Item; body: string } | null>(null)
  const [note, setNote] = useState("")
  const msg = (e: any) => e?.response?.data?.message ?? "Something went wrong. Please try again."
  const load = useCallback(async () => {
    try { const d = unwrap(await apiClient.get(BASE)); setItems(Array.isArray(d) ? d : []); setError(null) } catch { setError("Could not load what your auditors have sent. Please try again.") }
  }, [])
  useEffect(() => { void load() }, [load])
  const read = async (it: Item) => {
    try { const d = unwrap(await apiClient.get(`${BASE}/${it.id}`)); setOpen({ item: d.item, body: d.body }); setNote(""); setError(null) } catch (e) { setError(msg(e)) }
  }
  const acknowledge = async () => {
    if (!open) return
    try {
      const d = unwrap(await apiClient.post(`${BASE}/${open.item.id}/acknowledge`, { note: note.trim() || null }))
      setItems(Array.isArray(d) ? d : []); setOpen(null); setError(null)
    } catch (e) { setError(msg(e)) }
  }
  return (
    <div>
      {error && <p role="alert" style={{ fontSize: 13, color: "var(--hf-danger-text)" }}>{error}</p>}
      {items && items.length === 0 && <p style={{ fontSize: 13, color: "var(--hf-text-muted)" }}>Your audit firm has not sent you anything yet. Documents it sends through a link appear here, and stay here if the link ends.</p>}
      {(items ?? []).map(it => (
        <div key={it.id} style={{ padding: "7px 0", borderTop: "1px solid var(--hf-border-subtle)", fontSize: 13 }}>
          <strong>{it.title}</strong> · from {it.firmName} for {it.clientName} · sent {it.releasedAt.slice(0, 10)}
          {it.acknowledgedAt ? <span style={{ color: "var(--hf-text-secondary)" }}> · you acknowledged receipt {it.acknowledgedAt.slice(0, 10)}</span> : <span style={{ color: "var(--hf-text-secondary)" }}> · not yet acknowledged</span>}
          <div style={{ marginTop: 3 }}><button style={btn} onClick={() => read(it)}>Read {it.title}</button></div>
        </div>))}
      {open && (
        <div style={{ marginTop: 10, border: "1px solid var(--hf-border)", borderRadius: 8, padding: 12 }}>
          <div style={{ fontSize: 13, fontWeight: 700, marginBottom: 6 }}>{open.item.title}</div>
          <pre style={{ whiteSpace: "pre-wrap", fontFamily: "inherit", fontSize: 13, margin: "0 0 10px" }}>{open.body}</pre>
          <p style={{ fontSize: 12, color: "var(--hf-text-muted)", margin: "0 0 6px" }}>This is a copy fixed when your auditor sent it. Acknowledging only tells the firm you received it; it is not a signature.</p>
          {!open.item.acknowledgedAt && (
            <div style={{ display: "flex", gap: 6, flexWrap: "wrap" }}>
              <input aria-label="Note with your acknowledgement" style={{ ...inp, minWidth: 280 }} placeholder="Note (optional)" value={note} onChange={e => setNote(e.target.value)} />
              <button style={btn} onClick={acknowledge}>Acknowledge receipt</button>
            </div>)}
          <div style={{ marginTop: 6 }}><button style={btn} onClick={() => setOpen(null)}>Close</button></div>
        </div>)}
    </div>
  )
}
