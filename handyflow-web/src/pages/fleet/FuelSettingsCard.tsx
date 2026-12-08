// src/pages/fleet/FuelSettingsCard.tsx
//
// What a vehicle's fuel use is measured against, and how far over before it is flagged. Shown on the vehicle's Fuel & Usage tab.
// Anyone with Fleet read access sees it; changing it needs vehicle management (the server enforces this).
import { useState } from "react"
import { useMutation, useQueryClient } from "@tanstack/react-query"
import { apiClient } from "../../api/client"
import { useFleetCan } from "./useFleetCan"
import { fuelSettingsBody, fuelSettingsFormOf, fuelSettingsProblem, fuelSettingsSummary, type FuelSettings } from "./fuelSettings.logic"

const field: React.CSSProperties = { padding: "7px 9px", border: "1px solid var(--hf-border)", borderRadius: 8, background: "var(--hf-surface)", color: "var(--hf-text)", fontSize: 13, width: 150 }
const btn: React.CSSProperties = { padding: "7px 14px", borderRadius: 8, border: "none", background: "var(--hf-brand)", color: "var(--hf-on-brand, #fff)", fontWeight: 700, fontSize: 12.5, cursor: "pointer" }
const errorOf = (e: unknown) => (e as { response?: { data?: { message?: string } } })?.response?.data?.message ?? "Something went wrong. Try again."

export default function FuelSettingsCard({ vehicleId, settings }: { vehicleId: string; settings: FuelSettings }) {
  const qc = useQueryClient()
  const canEdit = useFleetCan("vehicle")
  const [f, setF] = useState(fuelSettingsFormOf(settings))
  const [error, setError] = useState<string | null>(null), [saved, setSaved] = useState(false)
  const set = (k: "expected" | "tolerance") => (v: string) => { setF(x => ({ ...x, [k]: v })); setError(null); setSaved(false) }
  const save = useMutation({
    mutationFn: () => apiClient.put(`/api/v1/fleet/vehicles/${vehicleId}/fuel-settings`, fuelSettingsBody(f)),
    onSuccess: () => { setSaved(true); qc.invalidateQueries({ queryKey: ["fleet", "fuel-analytics"] }) }, onError: e => setError(errorOf(e)),
  })
  const problem = fuelSettingsProblem(f)
  return (
    <div aria-label="Fuel settings" style={{ background: "var(--hf-surface)", border: "1px solid var(--hf-border)", borderRadius: 12, padding: 14, marginBottom: 12 }}>
      <p style={{ fontSize: 12, fontWeight: 800, textTransform: "uppercase", letterSpacing: 0.5, color: "var(--hf-text-faint)", margin: "0 0 6px" }}>Fuel warning settings</p>
      <p style={{ fontSize: 13, margin: "0 0 8px", color: "var(--hf-text-muted)" }}>{fuelSettingsSummary(settings)}</p>
      {canEdit && (
        <div style={{ display: "flex", gap: 10, flexWrap: "wrap", alignItems: "flex-end" }}>
          <label style={{ display: "flex", flexDirection: "column", gap: 3, fontSize: 11.5, color: "var(--hf-text-muted)" }}>Expected L/100 km
            <input aria-label="Expected litres per 100 km" type="number" step="any" min="0" placeholder="Use own average" style={field} value={f.expected} onChange={e => set("expected")(e.target.value)} /></label>
          <label style={{ display: "flex", flexDirection: "column", gap: 3, fontSize: 11.5, color: "var(--hf-text-muted)" }}>Flag when over by (%)
            <input aria-label="Tolerance percent" type="number" step="1" min="5" max="100" placeholder="Default 20" style={field} value={f.tolerance} onChange={e => set("tolerance")(e.target.value)} /></label>
          <button type="button" style={{ ...btn, opacity: problem || save.isPending ? 0.5 : 1 }} disabled={!!problem || save.isPending} onClick={() => save.mutate()}>Save fuel settings</button>
        </div>
      )}
      {canEdit && problem && <div style={{ fontSize: 12, color: "var(--hf-text-muted)", marginTop: 6 }}>{problem}</div>}
      {saved && <div role="status" style={{ fontSize: 12.5, marginTop: 6 }}>Fuel settings saved.</div>}
      {error && <div role="alert" style={{ color: "var(--hf-danger-text)", fontSize: 12.5, marginTop: 6 }}>{error}</div>}
    </div>
  )
}
