// Dashboard panel: what the findings' root causes are, and how many repeat an earlier finding. Company-wide, not limited by engagement scoping.

import { useEffect, useState } from "react"
import { apiClient } from "../../api/client"
import { Meter, Panel } from "./auditUi"
import { type InsightSummary, categoryLabel, causeRows, hasAnyInsight, repeatSummaryText } from "./findingInsight.logic"

const MUTED = "var(--hf-text-muted)"

export function RootCausePanel() {
  const [s, setS] = useState<InsightSummary | null>(null)
  useEffect(() => {
    // An extra: if it cannot be loaded the dashboard is unaffected.
    Promise.resolve().then(() => apiClient.get("/api/v1/internal-audit/finding-insights/summary")).then(r => setS(((r?.data?.data ?? r?.data) as InsightSummary) ?? null)).catch(() => setS(null))
  }, [])
  if (!s || !Array.isArray(s.rootCauses)) return null
  return (
    <Panel title="Root causes">
      {!hasAnyInsight(s) ? <span style={{ fontSize: 13, color: MUTED }}>No findings have a root-cause category yet. Set one when raising a finding.</span> : (
        <div style={{ display: "grid", gap: 8 }}>
          {causeRows(s).map(r => <Meter key={r.category} pct={r.pct} label={`${categoryLabel(r.category)}: ${r.findings}`} />)}
          {s.uncategorised > 0 && <div style={{ fontSize: 12, color: MUTED }}>{s.uncategorised} finding{s.uncategorised === 1 ? " has" : "s have"} no category.</div>}
          <div style={{ fontSize: 12, color: MUTED }}>{repeatSummaryText(s)}</div>
        </div>
      )}
    </Panel>
  )
}
