// src/pages/debtcollection/HistoryPanel.tsx
// Read-only history of every change made to a case: who did what and when. Loaded only when opened.
import { useState } from "react"
import { useQuery } from "@tanstack/react-query"
import { apiClient } from "../../api/client"
import { actorLabel, eventLabel, filterEvents, newestFirst, type AuditEvent } from "./audit.logic"

const fmtDT = (d: string) => new Date(d).toLocaleString("en-ZA", { day: "numeric", month: "short", year: "numeric", hour: "2-digit", minute: "2-digit" })

export default function HistoryPanel({ caseId }: { caseId: string }) {
  const [open, setOpen] = useState(false)
  const [text, setText] = useState("")
  const { data, isLoading, isError } = useQuery<AuditEvent[]>({
    queryKey: ["dc-history", caseId],
    queryFn: async () => { const r = await apiClient.get(`/api/v1/debtcollection/cases/${caseId}/history`); return r.data?.data ?? r.data ?? [] },
    enabled: open,
  })
  const rows = filterEvents(newestFirst(data ?? []), text)
  return (
    <div style={{ marginBottom: 18, paddingTop: 14, borderTop: "1px solid var(--hf-border)" }}>
      <button onClick={() => setOpen(o => !o)} aria-expanded={open} style={{ background: "none", border: "none", padding: 0, fontSize: 13, fontWeight: 700, cursor: "pointer", color: "var(--hf-text)" }}>
        {open ? "Hide history" : "Show history"}
      </button>
      {open && (
        <div style={{ marginTop: 10 }}>
          {isLoading && <p style={{ fontSize: 12.5 }}>Loading…</p>}
          {isError && <p role="alert" style={{ fontSize: 12.5, color: "var(--hf-danger-text)" }}>Could not load the history. Please try again.</p>}
          {data && data.length > 0 && <input aria-label="Search history" placeholder="Search history" value={text} onChange={e => setText(e.target.value)}
            style={{ width: "100%", maxWidth: 320, padding: "7px 10px", border: "1.5px solid var(--hf-border)", borderRadius: 7, fontSize: 12, boxSizing: "border-box", marginBottom: 8 }} />}
          {data && data.length === 0 && <p style={{ fontSize: 12.5, color: "var(--hf-text-faint)" }}>Nothing has been recorded for this case yet.</p>}
          {data && data.length > 0 && rows.length === 0 && <p style={{ fontSize: 12.5, color: "var(--hf-text-faint)" }}>Nothing matches that search.</p>}
          {rows.map(e => (
            <div key={e.id} style={{ padding: "7px 0", borderTop: "1px solid var(--hf-border-subtle)", fontSize: 12.5 }}>
              <div style={{ display: "flex", justifyContent: "space-between", gap: 12 }}>
                <strong>{eventLabel(e.eventType, e.source)}</strong>
                <span style={{ color: "var(--hf-text-muted)" }}>{actorLabel(e)} · {fmtDT(e.createdAt)}</span>
              </div>
              {e.detail && <div style={{ color: "var(--hf-text-secondary)", marginTop: 2 }}>{e.detail}</div>}
            </div>
          ))}
        </div>
      )}
    </div>
  )
}
