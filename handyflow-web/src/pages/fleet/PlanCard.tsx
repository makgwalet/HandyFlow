// src/pages/fleet/PlanCard.tsx
//
// Where the company stands on its Fleet plan: active vehicles against the cap, trailers and implements counted apart. Shown at the top of
// the dashboard. It never blocks anything; a full plan only stops a new vehicle being added, and the message says so.
import { useQuery } from "@tanstack/react-query"
import { apiClient } from "../../api/client"
import { unwrapOne } from "./apiShape"
import { TONE, isFleetPlan, nonPoweredLine, usedPercent, vehicleLine, worthShowing, type FleetPlan } from "./fleetPlan.logic"

const COLOURS = {
  ok: { fg: "var(--hf-success-text-strong)", bg: "var(--hf-success-soft-strong)" }, info: { fg: "var(--hf-info-text)", bg: "var(--hf-info-soft)" },
  warn: { fg: "var(--hf-warning-text)", bg: "var(--hf-warning-soft)" }, bad: { fg: "var(--hf-danger-text)", bg: "var(--hf-danger-soft)" },
}

export default function PlanCard() {
  const { data } = useQuery<FleetPlan | null>({
    queryKey: ["fleet", "plan"], staleTime: 60_000, retry: false,
    queryFn: async () => { const p = unwrapOne<unknown>(await apiClient.get("/api/v1/fleet/plan")); return isFleetPlan(p) ? p : null },
  })
  if (!data || !worthShowing(data)) return null
  const pct = usedPercent(data), tone = COLOURS[TONE[data.level]], extra = nonPoweredLine(data)
  return (
    <section aria-label="Fleet plan" style={{ background: "var(--hf-surface)", border: "1px solid var(--hf-border)", borderRadius: 12, padding: "12px 14px", marginBottom: 14 }}>
      <div style={{ display: "flex", justifyContent: "space-between", alignItems: "baseline", gap: 10, flexWrap: "wrap" }}>
        <strong style={{ fontSize: 13 }}>Fleet plan: {data.tier}</strong>
        <span style={{ fontSize: 12.5, color: "var(--hf-text-muted)" }}>{vehicleLine(data)}{extra ? ` · ${extra}` : ""}</span>
      </div>
      {pct != null && (
        <div role="progressbar" aria-label="Vehicles used" aria-valuenow={pct} aria-valuemin={0} aria-valuemax={100}
          style={{ height: 8, background: "var(--hf-surface-muted)", borderRadius: 4, margin: "8px 0 4px", overflow: "hidden" }}>
          <div style={{ width: `${pct}%`, height: "100%", background: tone.fg }} />
        </div>
      )}
      {data.message && <div role="note" style={{ fontSize: 12.5, color: tone.fg, background: tone.bg, borderRadius: 8, padding: "6px 10px", marginTop: 6 }}>{data.message}</div>}
      {data.message && data.level === "AT_LIMIT" && data.mode === "enforce" && (
        <p style={{ fontSize: 12, color: "var(--hf-text-muted)", margin: "6px 0 0" }}>Trips, inspections, fuel, accidents and reports keep working. Only adding a new vehicle is held back.</p>
      )}
    </section>
  )
}
