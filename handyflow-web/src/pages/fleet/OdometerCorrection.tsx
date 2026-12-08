// src/pages/fleet/OdometerCorrection.tsx
//
// Administrators only. A wrong odometer reading (a typo, a replaced instrument cluster) can be corrected here, with a reason.
// Every correction is kept and listed, so a reading can be traced.
import { useState } from "react"
import { useQuery, useMutation, useQueryClient } from "@tanstack/react-query"
import { apiClient } from "../../api/client"
import { usePermission } from "../../hooks/usePermission"
import { unwrapList } from "./apiShape"
import { correctionBody, correctionProblem, type OdometerCorrection } from "./odometerCorrection.logic"

const errorOf = (e: unknown) => (e as { response?: { data?: { message?: string } } })?.response?.data?.message ?? "Something went wrong. Try again."
const field: React.CSSProperties = { padding: "7px 9px", border: "1px solid var(--hf-border)", borderRadius: 8, background: "var(--hf-surface)", color: "var(--hf-text)", fontSize: 13 }
const btn: React.CSSProperties = { padding: "7px 14px", borderRadius: 8, border: "none", background: "var(--hf-brand)", color: "var(--hf-on-brand, #fff)", fontWeight: 700, fontSize: 12.5, cursor: "pointer" }

export default function OdometerCorrectionPanel({ vehicleId, current }: { vehicleId: string; current: number }) {
  const canAdmin = usePermission("FLEET_ADMIN")
  const qc = useQueryClient()
  const [open, setOpen] = useState(false)
  const [value, setValue] = useState("")
  const [reason, setReason] = useState("")
  const [error, setError] = useState<string | null>(null)
  const { data: history = [] } = useQuery<OdometerCorrection[]>({
    queryKey: ["fleet", "odometer-corrections", vehicleId],
    queryFn: async () => unwrapList<OdometerCorrection>(await apiClient.get(`/api/v1/fleet/vehicles/${vehicleId}/odometer-corrections`)),
  })
  const save = useMutation({
    mutationFn: () => apiClient.post(`/api/v1/fleet/vehicles/${vehicleId}/odometer-correction`, correctionBody(value, reason)),
    onSuccess: () => { setOpen(false); setValue(""); setReason(""); setError(null)
      qc.invalidateQueries({ queryKey: ["fleet"] }) },
    onError: e => setError(errorOf(e)),
  })
  const problem = open ? correctionProblem(current, value, reason) : null
  if (!canAdmin && history.length === 0) return null
  return (
    <div style={{ marginTop: 12, fontSize: 12.5 }}>
      {canAdmin && !open && <button type="button" style={{ ...btn, background: "var(--hf-surface-2, #eef2f6)", color: "var(--hf-text)" }} onClick={() => setOpen(true)}>Correct odometer</button>}
      {open && (
        <div style={{ border: "1px solid var(--hf-border)", borderRadius: 10, padding: 12, background: "var(--hf-surface)" }}>
          <div style={{ marginBottom: 8 }}>Recorded reading: <strong>{current.toLocaleString("en-ZA")} km</strong></div>
          <div style={{ display: "flex", gap: 10, flexWrap: "wrap" }}>
            <input aria-label="Correct odometer reading" type="number" min="0" placeholder="Correct reading (km)" style={{ ...field, width: 180 }} value={value} onChange={e => { setValue(e.target.value); setError(null) }} />
            <input aria-label="Reason for correction" placeholder="Why is it being corrected?" style={{ ...field, minWidth: 300 }} value={reason} onChange={e => { setReason(e.target.value); setError(null) }} />
          </div>
          {problem && <div style={{ color: "var(--hf-text-muted)", marginTop: 6 }}>{problem}</div>}
          {error && <div role="alert" style={{ color: "var(--hf-danger-text)", marginTop: 6 }}>{error}</div>}
          <div style={{ marginTop: 8, display: "flex", gap: 8 }}>
            <button type="button" style={{ ...btn, opacity: problem || save.isPending ? 0.5 : 1 }} disabled={!!problem || save.isPending} onClick={() => save.mutate()}>Save correction</button>
            <button type="button" style={{ ...btn, background: "none", color: "var(--hf-text)", border: "1px solid var(--hf-border)" }} onClick={() => { setOpen(false); setError(null) }}>Cancel</button>
          </div>
        </div>
      )}
      {history.length > 0 && (
        <ul aria-label="Odometer corrections" style={{ margin: "8px 0 0", paddingLeft: 18, color: "var(--hf-text-muted)" }}>
          {history.map(c => <li key={c.id}>{new Date(c.correctedAt).toLocaleDateString("en-ZA")}: {c.previousOdometer.toLocaleString("en-ZA")} → {c.correctedOdometer.toLocaleString("en-ZA")} km. {c.reason}</li>)}
        </ul>
      )}
    </div>
  )
}
