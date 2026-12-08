// src/pages/fleet/OdometerSyncCard.tsx
//
// Tracking set-up: let a tracker's odometer update the vehicle's. Off by default. A reading is used only when it is higher than the
// vehicle's and within the jump limit; a vehicle whose tracker is far off is listed so the office can look at it.
import { useState } from "react"
import { useQuery, useMutation, useQueryClient } from "@tanstack/react-query"
import { apiClient } from "../../api/client"
import { usePermission } from "../../hooks/usePermission"
import { errorMessage, unwrapOne } from "./apiShape"
import { MAX_JUMP, MIN_JUMP, OUTCOME_LABEL, body, changed, isOdometerSync, problem, toForm, type OdometerSync, type OdometerSyncForm } from "./odometerSync.logic"

const field: React.CSSProperties = { padding: "7px 9px", border: "1px solid var(--hf-border)", borderRadius: 8, background: "var(--hf-surface)", color: "var(--hf-text)", fontSize: 13 }
const btn: React.CSSProperties = { padding: "7px 14px", borderRadius: 8, border: "none", background: "var(--hf-brand)", color: "var(--hf-on-brand, #fff)", fontWeight: 700, fontSize: 12.5, cursor: "pointer" }

export default function OdometerSyncCard() {
  const qc = useQueryClient()
  const canAdmin = usePermission("FLEET_ADMIN")
  const [form, setForm] = useState<OdometerSyncForm | null>(null), [error, setError] = useState<string | null>(null), [saved, setSaved] = useState(false)
  const { data } = useQuery<OdometerSync | null>({
    queryKey: ["fleet", "odometer-sync"], retry: false,
    queryFn: async () => { const s = unwrapOne<unknown>(await apiClient.get("/api/v1/fleet/telematics/odometer-sync")); return isOdometerSync(s) ? { ...s, mismatches: s.mismatches ?? [] } : null },
  })
  const save = useMutation({
    mutationFn: () => apiClient.put("/api/v1/fleet/telematics/odometer-sync", body(form as OdometerSyncForm)),
    onSuccess: () => { setError(null); setSaved(true); setForm(null); qc.invalidateQueries({ queryKey: ["fleet", "odometer-sync"] }) },
    onError: e => setError(errorMessage(e, "Could not save. Try again.")),
  })
  if (!data) return null
  const f = form ?? toForm(data), prob = problem(f), dirty = changed(f, data)
  const set = (patch: Partial<OdometerSyncForm>) => { setForm({ ...f, ...patch }); setSaved(false) }
  return (
    <section aria-label="Odometer sync" style={{ background: "var(--hf-surface)", border: "1px solid var(--hf-border)", borderRadius: 12, padding: 14, marginBottom: 12 }}>
      <strong>Odometer from tracker</strong>
      <p style={{ fontSize: 12.5, color: "var(--hf-text-muted)", margin: "4px 0 10px" }}>
        When on, a vehicle's odometer is raised to what its tracker reports, so service reminders, fuel figures and the logbook stay current without typing.
        It is never lowered. A reading that jumps by more than the limit is ignored and listed below.
      </p>
      <div style={{ display: "flex", gap: 16, alignItems: "center", flexWrap: "wrap" }}>
        <label style={{ fontSize: 13, display: "flex", gap: 6, alignItems: "center" }}>
          <input type="checkbox" aria-label="Update odometers from tracker readings" checked={f.enabled} disabled={!canAdmin} onChange={e => set({ enabled: e.target.checked })} />
          Update odometers from tracker readings
        </label>
        <label style={{ fontSize: 12.5 }}>Largest jump accepted (km)
          <input aria-label="Largest jump accepted" type="number" min={MIN_JUMP} max={MAX_JUMP} disabled={!canAdmin} style={{ ...field, width: 100, marginLeft: 8 }}
            value={f.maxJumpKm} onChange={e => set({ maxJumpKm: e.target.value })} />
        </label>
        {canAdmin && <button type="button" style={{ ...btn, opacity: prob || !dirty || save.isPending ? 0.5 : 1 }} disabled={!!prob || !dirty || save.isPending} onClick={() => save.mutate()}>Save</button>}
        {saved && <span role="status" style={{ fontSize: 12, color: "var(--hf-success-text-strong)" }}>Saved</span>}
      </div>
      {prob && <div style={{ fontSize: 12, color: "var(--hf-text-muted)", marginTop: 6 }}>{prob}</div>}
      {!canAdmin && <p style={{ fontSize: 12, color: "var(--hf-text-muted)", margin: "8px 0 0" }}>Only a fleet administrator can change this.</p>}
      {error && <div role="alert" style={{ fontSize: 12.5, color: "var(--hf-danger-text)", marginTop: 6 }}>{error}</div>}
      {data.mismatches.length > 0 && (
        <div style={{ marginTop: 12 }}>
          <div style={{ fontSize: 12.5, fontWeight: 700, marginBottom: 4 }}>Tracker readings not being used ({data.mismatches.length})</div>
          {data.mismatches.map(m => (
            <div key={m.vehicleId} style={{ display: "flex", gap: 10, padding: "6px 0", borderTop: "1px solid var(--hf-border-subtle)", fontSize: 12.5, flexWrap: "wrap" }}>
              <span style={{ width: 110, fontWeight: 600 }}>{m.registration}</span>
              <span style={{ width: 150, color: "var(--hf-warning-text)" }}>{OUTCOME_LABEL[m.outcome] ?? m.outcome}</span>
              <span style={{ flex: 1, minWidth: 220, color: "var(--hf-text-muted)" }}>{m.message}</span>
            </div>
          ))}
        </div>
      )}
    </section>
  )
}
