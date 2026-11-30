// src/pages/invoicing/ActivityTimeline.tsx
//
// Everything that has happened to an invoice, newest first. While it loads, or if it cannot be read, the simple
// created / issued / paid steps passed in as `fallback` are shown instead.
import { useQuery } from "@tanstack/react-query"
import { useState, type ReactNode } from "react"
import { apiClient } from "../../api/client"
import { cleanActivity, toneColour, visibleActivity, whenLabel, type ActivityEvent } from "./activity.logic"
import { fmtR } from "./billing.logic"
import { panel, sectionTitle } from "./ui"

export default function ActivityTimeline({ invoiceId, fallback }: { invoiceId: string; fallback: ReactNode }) {
  const [expanded, setExpanded] = useState(false)
  const { data } = useQuery<ActivityEvent[]>({
    queryKey: ["invoice-activity", invoiceId],
    queryFn: async () => { const r = await apiClient.get(`/api/v1/invoicing/invoices/${invoiceId}/activity`); return cleanActivity(r.data?.data ?? r.data) },
  })
  if (!data || data.length === 0) return <>{fallback}</>
  const shown = visibleActivity(data, expanded)
  return (
    <section style={{ ...panel, padding: 18 }} aria-label="Timeline">
      <p style={sectionTitle}>Activity</p>
      <ol style={{ listStyle: "none", margin: 0, padding: 0, display: "grid", gap: 12 }}>
        {shown.map((e, i) => (
          <li key={`${e.kind}-${e.at}-${i}`} style={{ display: "flex", gap: 10, alignItems: "flex-start" }}>
            <span aria-hidden="true" style={{ width: 12, height: 12, marginTop: 3, borderRadius: "50%", flexShrink: 0, background: toneColour(e.tone) }} />
            <div style={{ minWidth: 0 }}>
              <div style={{ fontSize: 13, fontWeight: 600, color: "var(--hf-text-primary)", overflowWrap: "anywhere" }}>
                {e.title}{e.amount != null ? ` · ${fmtR(e.amount)}` : ""}
              </div>
              <div style={{ fontSize: 12, color: "var(--hf-text-muted)", overflowWrap: "anywhere" }}>
                {whenLabel(e.at)}{e.detail ? ` · ${e.detail}` : ""}
              </div>
            </div>
          </li>))}
      </ol>
      {data.length > shown.length && (
        <button type="button" onClick={() => setExpanded(true)} style={{ marginTop: 10, background: "none", border: "none", padding: 0, color: "var(--hf-accent, inherit)", fontSize: 12.5, cursor: "pointer" }}>
          Show all {data.length}
        </button>)}
    </section>
  )
}
