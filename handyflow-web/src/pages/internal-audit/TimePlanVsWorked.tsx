// Inside the capacity panel: planned days against days worked for each plan entry of the year.

import { useQuery } from "@tanstack/react-query"
import { apiClient } from "../../api/client"
import { type YearView, loadLabel, orderYear, planText } from "./time.logic"

const unwrap = <T,>(r: { data: { data?: T } & T }) => (r.data?.data ?? r.data) as T

export function TimePlanVsWorked({ year }: { year: number }) {
  const q = useQuery<YearView>({ queryKey: ["ia-time-year", year], queryFn: async () => unwrap<YearView>(await apiClient.get(`/api/v1/internal-audit/time/${year}`)) })
  // Extras stay out of the way when they cannot be loaded.
  if (q.isLoading || q.isError || !q.data || q.data.entries.length === 0) return null
  const v = q.data
  return (
    <div style={{ borderTop: "1px solid var(--hf-border-subtle)", paddingTop: 10 }}>
      <div style={{ fontSize: 13, fontWeight: 600, marginBottom: 4 }}>Planned days against days worked</div>
      {orderYear(v.entries).map(r => (
        <div key={r.engagementId} style={{ fontSize: 12, padding: "3px 0" }}>
          <strong>{r.engagementName}</strong> <span style={{ color: "var(--hf-text-faint)" }}>({r.area})</span>: {planText(r)} <span style={{ fontWeight: 600, color: r.load === "OVER" ? "var(--hf-warning-text-strong)" : "var(--hf-text-muted)" }}>{loadLabel(r.load)}</span>
          {r.people.length > 0 && <div style={{ color: "var(--hf-text-muted)" }}>{r.people.map(p => `${p.name} ${planText(p)}`).join(" · ")}</div>}
        </div>
      ))}
      <p style={{ margin: "6px 0 0", fontSize: 11, color: "var(--hf-text-faint)" }}>{v.notice}</p>
    </div>
  )
}
