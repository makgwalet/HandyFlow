// src/pages/fleet/TripSuggestions.tsx
//
// Trips worked out from tracker ignition and odometer data. Nothing here is in the SARS logbook until the office confirms it as
// Business, Private or Commute. Kilometres nobody confirms stay unlogged (treated as private).
import { useState } from "react"
import { useQuery, useMutation, useQueryClient } from "@tanstack/react-query"
import { apiClient } from "../../api/client"
import { usePermission } from "../../hooks/usePermission"
import { useIdempotencyKey } from "./idempotency"
import { errorMessage, unwrapList, unwrapOne } from "./apiShape"
import { TRIP_TYPES, confirmBody, confirmProblem, durationLabel, emptyConfirm, isSettings, isSuggestion, type ConfirmForm, type SuggestionSettings, type TripSuggestion } from "./tripSuggestions.logic"

const field: React.CSSProperties = { padding: "7px 9px", border: "1px solid var(--hf-border)", borderRadius: 8, background: "var(--hf-surface)", color: "var(--hf-text)", fontSize: 13 }
const btn: React.CSSProperties = { padding: "6px 12px", borderRadius: 8, border: "none", background: "var(--hf-brand)", color: "var(--hf-on-brand, #fff)", fontWeight: 700, fontSize: 12.5, cursor: "pointer" }
const ghost: React.CSSProperties = { ...btn, background: "transparent", color: "var(--hf-text-muted)", border: "1px solid var(--hf-border)" }
const when = (iso: string) => new Date(iso).toLocaleString("en-ZA", { day: "numeric", month: "short", hour: "2-digit", minute: "2-digit" })

function Row({ s, canRecord }: { s: TripSuggestion; canRecord: boolean }) {
  const qc = useQueryClient(), key = useIdempotencyKey()
  const [open, setOpen] = useState(false), [f, setF] = useState<ConfirmForm>(emptyConfirm()), [error, setError] = useState<string | null>(null)
  const done = () => { qc.invalidateQueries({ queryKey: ["fleet", "trip-suggestions"] }); qc.invalidateQueries({ queryKey: ["fleet", "trips"] }) }
  const confirm = useMutation({
    mutationFn: () => apiClient.post(`/api/v1/fleet/trip-suggestions/${s.id}/confirm`, confirmBody(f), key.config()),
    onSuccess: () => { key.renew(); done() }, onError: e => { key.afterError(e); setError(errorMessage(e, "Could not add the trip.")) },
  })
  const dismiss = useMutation({
    mutationFn: () => apiClient.post(`/api/v1/fleet/trip-suggestions/${s.id}/dismiss`, {}),
    onSuccess: done, onError: e => setError(errorMessage(e, "Could not dismiss.")),
  })
  const prob = confirmProblem(f)
  return (
    <div style={{ padding: "8px 0", borderTop: "1px solid var(--hf-border-subtle)", fontSize: 12.5 }}>
      <div style={{ display: "flex", gap: 12, flexWrap: "wrap", alignItems: "center" }}>
        <span style={{ width: 100, fontWeight: 700 }}>{s.registration ?? "Vehicle"}</span>
        <span style={{ flex: 1, minWidth: 220 }}>{when(s.startAt)} to {when(s.endAt)} · {durationLabel(s.startAt, s.endAt)}</span>
        <span style={{ width: 70 }}>{s.distanceKm} km</span>
        <span style={{ width: 130, color: "var(--hf-text-muted)" }}>{s.driverName ?? "No driver set"}</span>
        {canRecord && !open && <><button type="button" style={btn} onClick={() => setOpen(true)}>Add to logbook</button>
          <button type="button" style={ghost} disabled={dismiss.isPending} onClick={() => dismiss.mutate()}>Dismiss</button></>}
      </div>
      {open && (
        <div style={{ display: "flex", gap: 8, flexWrap: "wrap", marginTop: 8, alignItems: "center" }}>
          <select aria-label="Trip type" style={field} value={f.tripType} onChange={e => setF({ ...f, tripType: e.target.value })}>
            <option value="">Trip type</option>{TRIP_TYPES.map(t => <option key={t.value} value={t.value}>{t.label}</option>)}
          </select>
          <input aria-label="Trip purpose" placeholder="What was the trip for?" style={{ ...field, flex: 1, minWidth: 200 }} value={f.purpose} onChange={e => setF({ ...f, purpose: e.target.value })} />
          <button type="button" style={{ ...btn, opacity: prob || confirm.isPending ? 0.5 : 1 }} disabled={!!prob || confirm.isPending} onClick={() => confirm.mutate()}>Confirm</button>
          <button type="button" style={ghost} onClick={() => setOpen(false)}>Cancel</button>
        </div>
      )}
      {error && <div role="alert" style={{ color: "var(--hf-danger-text)", marginTop: 4 }}>{error}</div>}
    </div>
  )
}

export default function TripSuggestions() {
  const qc = useQueryClient()
  const canRecord = usePermission("FLEET_MANAGE") || usePermission("FLEET_TRIP_RECORD"), canAdmin = usePermission("FLEET_ADMIN")
  const [error, setError] = useState<string | null>(null)
  const settings = useQuery<SuggestionSettings | null>({
    queryKey: ["fleet", "trip-suggestions", "settings"], retry: false,
    queryFn: async () => { const s = unwrapOne<unknown>(await apiClient.get("/api/v1/fleet/trip-suggestions/settings")); return isSettings(s) ? s : null },
  })
  const list = useQuery<TripSuggestion[]>({
    queryKey: ["fleet", "trip-suggestions", "list"], retry: false, enabled: !!settings.data,
    queryFn: async () => unwrapList<unknown>(await apiClient.get("/api/v1/fleet/trip-suggestions")).filter(isSuggestion),
  })
  const toggle = useMutation({
    mutationFn: (enabled: boolean) => apiClient.put("/api/v1/fleet/trip-suggestions/settings", { enabled }),
    onSuccess: () => { setError(null); qc.invalidateQueries({ queryKey: ["fleet", "trip-suggestions"] }) }, onError: e => setError(errorMessage(e, "Could not save.")),
  })
  const s = settings.data
  if (!s) return null
  const rows = list.data ?? []
  if (!s.enabled && !canAdmin) return null
  return (
    <section aria-label="Trips from tracker data" style={{ background: "var(--hf-surface)", border: "1px solid var(--hf-border)", borderRadius: 12, padding: 14, marginBottom: 16 }}>
      <div style={{ display: "flex", gap: 12, alignItems: "center", flexWrap: "wrap" }}>
        <strong style={{ flex: 1 }}>Trips from tracker data{rows.length > 0 ? ` (${rows.length} waiting)` : ""}</strong>
        {canAdmin && <label style={{ fontSize: 12.5, display: "flex", gap: 6, alignItems: "center" }}>
          <input type="checkbox" aria-label="Suggest trips from tracker data" checked={s.enabled} disabled={toggle.isPending} onChange={e => toggle.mutate(e.target.checked)} />
          Suggest trips each night
        </label>}
      </div>
      <p style={{ fontSize: 12.5, color: "var(--hf-text-muted)", margin: "4px 0 6px" }}>
        Each night, yesterday's drives are worked out from ignition and odometer readings. Nothing goes into the SARS logbook until you confirm it as Business, Private or Commute.
        Trips nobody confirms stay unlogged.
      </p>
      {error && <div role="alert" style={{ fontSize: 12.5, color: "var(--hf-danger-text)" }}>{error}</div>}
      {s.enabled && rows.length === 0 && <div style={{ fontSize: 12.5, color: "var(--hf-text-muted)" }}>No trips waiting.</div>}
      {rows.map(r => <Row key={r.id} s={r} canRecord={canRecord} />)}
    </section>
  )
}
