// The business's side of linking to an audit firm. The firm gives a one-time code; the business sees who is asking, accepts for a stated period, and can end the link at any time.
// A link shares nothing by itself.
import { useCallback, useEffect, useState } from "react"
import { apiClient } from "../../api/client"

const BASE = "/api/v1/audit-practice/business/firm-links"
const unwrap = (r: any) => r.data?.data ?? r.data
const inp: React.CSSProperties = { padding: "7px 10px", border: "1.5px solid var(--hf-border)", borderRadius: 7, fontSize: 13, background: "var(--hf-surface)", color: "var(--hf-text)" }
const btn: React.CSSProperties = { padding: "6px 12px", border: "1px solid var(--hf-border)", borderRadius: 7, background: "var(--hf-surface)", fontSize: 12, fontWeight: 600, cursor: "pointer" }
const day = (iso?: string | null) => (iso ? iso.slice(0, 10) : "")
const STATE: Record<string, string> = { ACTIVE: "Active", EXPIRED: "Expired", ENDED: "Ended", PENDING: "Waiting" }

interface Row { id: string; firmName: string; clientName: string; status: string; consentedAt: string | null; expiresAt: string | null; scopeNote: string | null; endedAt: string | null; endedBySide: string | null; endedReason: string | null; views?: number; lastViewedAt?: string | null }

export function FirmLinksPanel() {
  const [rows, setRows] = useState<Row[] | null>(null)
  const [error, setError] = useState<string | null>(null)
  const [code, setCode] = useState("")
  const [found, setFound] = useState<{ firmName: string; clientName: string } | null>(null)
  const [days, setDays] = useState("90")
  const [note, setNote] = useState("")
  const [ending, setEnding] = useState<{ id: string; reason: string } | null>(null)
  const msg = (e: any) => e?.response?.data?.message ?? "Something went wrong. Please try again."
  const load = useCallback(async () => {
    try { setRows(unwrap(await apiClient.get(BASE)) ?? []); setError(null) } catch (e) { setError("Could not load the linked firms. Please try again.") }
  }, [])
  useEffect(() => { void load() }, [load])
  const lookup = async () => { try { setFound(unwrap(await apiClient.post(`${BASE}/lookup`, { code: code.trim() }))); setError(null) } catch (e) { setFound(null); setError(msg(e)) } }
  const accept = async () => {
    try { setRows(unwrap(await apiClient.post(`${BASE}/accept`, { code: code.trim(), accessDays: Number(days), scopeNote: note.trim() || null }))); setFound(null); setCode(""); setNote(""); setError(null) } catch (e) { setError(msg(e)) }
  }
  const end = async () => {
    if (!ending) return
    try { setRows(unwrap(await apiClient.post(`${BASE}/${ending.id}/end`, { reason: ending.reason.trim() }))); setEnding(null); setError(null) } catch (e) { setError(msg(e)) }
  }
  const daysOk = Number.isInteger(Number(days)) && Number(days) >= 1 && Number(days) <= 366
  return (
    <div>
      {error && <p role="alert" style={{ fontSize: 13, color: "var(--hf-danger-text)" }}>{error}</p>}
      {rows && rows.length === 0 && <p style={{ fontSize: 13, color: "var(--hf-text-muted)" }}>No audit firm is linked to your business.</p>}
      {(rows ?? []).map(r => (
        <div key={r.id} style={{ padding: "7px 0", borderTop: "1px solid var(--hf-border-subtle)", fontSize: 13 }}>
          <strong>{r.firmName}</strong> · {STATE[r.status] ?? r.status} · for {r.clientName}
          {r.status === "ACTIVE" || r.status === "EXPIRED" ? <> · linked {day(r.consentedAt)} until {day(r.expiresAt)}</> : null}
          {(r.views ?? 0) > 0 && <div style={{ color: "var(--hf-text-secondary)" }}>The firm has looked at what you share {r.views} {r.views === 1 ? "time" : "times"}, most recently {day(r.lastViewedAt)}.</div>}
          {r.scopeNote && <div style={{ color: "var(--hf-text-secondary)" }}>Scope: {r.scopeNote}</div>}
          {r.status === "ENDED" && <div style={{ color: "var(--hf-text-secondary)" }}>Ended {day(r.endedAt)} by {r.endedBySide === "BUSINESS" ? "you" : "the firm"}: {r.endedReason}</div>}
          {r.status === "ACTIVE" && ending?.id !== r.id && <div style={{ marginTop: 3 }}><button style={btn} onClick={() => setEnding({ id: r.id, reason: "" })}>End link with {r.firmName}</button></div>}
          {ending?.id === r.id && (
            <div style={{ display: "flex", gap: 6, marginTop: 4, flexWrap: "wrap" }}>
              <input aria-label="Reason for ending the link" style={{ ...inp, minWidth: 280 }} placeholder="Why the link is being ended" value={ending.reason} onChange={e => setEnding({ ...ending, reason: e.target.value })} />
              <button style={btn} disabled={!ending.reason.trim()} onClick={end}>Confirm end</button>
              <button style={btn} onClick={() => setEnding(null)}>Keep the link</button>
            </div>)}
        </div>))}
      <div style={{ marginTop: 10, display: "flex", gap: 6, flexWrap: "wrap", alignItems: "center" }}>
        <input aria-label="Code from the firm" style={{ ...inp, width: 200 }} placeholder="Code from the firm" value={code} onChange={e => { setCode(e.target.value); setFound(null) }} />
        <button style={btn} disabled={!code.trim()} onClick={lookup}>Check the code</button>
      </div>
      {found && (
        <div style={{ marginTop: 8, fontSize: 13 }}>
          <p style={{ margin: "0 0 6px" }}><strong>{found.firmName}</strong> asks to link your business to its client <strong>{found.clientName}</strong>. Linking does not share anything by itself, and you can end it at any time.</p>
          <div style={{ display: "flex", gap: 6, flexWrap: "wrap", alignItems: "center" }}>
            <input aria-label="Days of access" style={{ ...inp, width: 90 }} inputMode="numeric" value={days} onChange={e => setDays(e.target.value)} />
            <span style={{ fontSize: 12, color: "var(--hf-text-muted)" }}>days (1 to 366)</span>
            <input aria-label="What the firm is auditing" style={{ ...inp, minWidth: 260 }} placeholder="What the firm is auditing (optional)" value={note} onChange={e => setNote(e.target.value)} />
            <button style={btn} disabled={!daysOk} onClick={accept}>Accept the link</button>
          </div>
        </div>)}
    </div>
  )
}
