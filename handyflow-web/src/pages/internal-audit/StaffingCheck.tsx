// Read-only check inside the capacity panel: who the plan allocated days to, against who is assigned to the engagement raised from each entry.

import { useQuery } from "@tanstack/react-query"
import { apiClient } from "../../api/client"
import { type StaffingView, gapText, orderRows, summaryText } from "./staffing.logic"

const unwrap = <T,>(r: { data: { data?: T } & T }) => (r.data?.data ?? r.data) as T

export function StaffingCheck({ year }: { year: number }) {
  const q = useQuery<StaffingView>({ queryKey: ["ia-staffing", year], queryFn: async () => unwrap<StaffingView>(await apiClient.get(`/api/v1/internal-audit/capacity/${year}/staffing`)) })
  // Extras stay out of the way when they cannot be loaded.
  if (q.isLoading || q.isError || !q.data) return null
  const v = q.data
  return (
    <div style={{ borderTop: "1px solid var(--hf-border-subtle)", paddingTop: 10 }}>
      <div style={{ fontSize: 13, fontWeight: 600, marginBottom: 4 }}>Plan against assignments</div>
      <p role="status" style={{ margin: "0 0 6px", fontSize: 12, color: v.differing > 0 ? "var(--hf-warning-text-strong)" : "var(--hf-text-muted)" }}>{summaryText(v)}</p>
      {orderRows(v.rows).filter(r => !r.matches).map(r => (
        <div key={r.engagementId} style={{ fontSize: 12, padding: "3px 0" }}>
          <strong>{r.engagementName}</strong> <span style={{ color: "var(--hf-text-faint)" }}>({r.area}, {r.engagementStatus.replace(/_/g, " ").toLowerCase()})</span>
          <div style={{ color: "var(--hf-text-muted)" }}>{gapText(r)}</div>
        </div>
      ))}
      <p style={{ margin: "6px 0 0", fontSize: 11, color: "var(--hf-text-faint)" }}>This only compares names. It does not change either side, and it does not look at time spent.</p>
    </div>
  )
}
