// src/pages/fleet/DefectsTab.tsx
//
// Defects register: everything a failed inspection (or a person) has flagged, safety defects first.
// An open safety defect keeps the vehicle off trips until it is resolved or dismissed with a note (the server enforces this).
import { useState } from "react"
import { useQuery, useMutation, useQueryClient } from "@tanstack/react-query"
import { apiClient } from "../../api/client"
import { useFleetCan } from "./useFleetCan"
import VehicleLink from "./VehicleLink"
import { fetchAllPages } from "./apiShape"
import { Pager, SearchBox } from "./ListControls"
import { useListView } from "./listKit"
import { DEFECT_STATUSES, NEXT_STATUSES, SEVERITY_LABEL, STATUS_LABEL, blocksVehicle, newDefectBody, newDefectProblem, noteProblem, needsNote, sortDefects, workOrderFromDefect, type Defect } from "./defects.logic"

const errorOf = (e: unknown) => (e as { response?: { data?: { message?: string } } })?.response?.data?.message ?? "Something went wrong. Try again."
const th: React.CSSProperties = { padding: "8px 10px", fontSize: 11, fontWeight: 700, textTransform: "uppercase", letterSpacing: 0.4, color: "var(--hf-text-faint)", textAlign: "left" }
const td: React.CSSProperties = { padding: "9px 10px", fontSize: 12.5, verticalAlign: "top" }
const card: React.CSSProperties = { background: "var(--hf-surface)", border: "1px solid var(--hf-border)", borderRadius: 12, padding: 14, marginBottom: 12 }
const field: React.CSSProperties = { padding: "7px 9px", border: "1px solid var(--hf-border)", borderRadius: 8, background: "var(--hf-surface)", color: "var(--hf-text)", fontSize: 13 }
const btn: React.CSSProperties = { padding: "7px 14px", borderRadius: 8, border: "none", background: "var(--hf-brand)", color: "var(--hf-on-brand, #fff)", fontWeight: 700, fontSize: 12.5, cursor: "pointer" }
const chip = (bad: boolean): React.CSSProperties => ({ display: "inline-block", padding: "2px 8px", borderRadius: 999, fontSize: 11, fontWeight: 700, background: bad ? "var(--hf-danger-bg, #fde8e8)" : "var(--hf-surface-2, #eef2f6)", color: bad ? "var(--hf-danger-text)" : "var(--hf-text-muted)" })
interface VehicleOption { id: string; registration: string }

function NewDefect({ vehicles, onDone }: { vehicles: VehicleOption[]; onDone: () => void }) {
  const [f, setF] = useState({ vehicleId: "", title: "", description: "", severity: "MEDIUM" })
  const [error, setError] = useState<string | null>(null)
  const set = (k: keyof typeof f, v: string) => { setF(p => ({ ...p, [k]: v })); setError(null) }
  const save = useMutation({ mutationFn: () => apiClient.post("/api/v1/fleet/issues", newDefectBody(f)), onSuccess: onDone, onError: e => setError(errorOf(e)) })
  const problem = newDefectProblem(f)
  return (
    <div style={card}>
      <h3 style={{ marginTop: 0 }}>Report a defect</h3>
      <div style={{ display: "flex", gap: 10, flexWrap: "wrap", marginBottom: 8 }}>
        <select aria-label="Vehicle" style={field} value={f.vehicleId} onChange={e => set("vehicleId", e.target.value)}><option value="">Vehicle…</option>{vehicles.map(v => <option key={v.id} value={v.id}>{v.registration}</option>)}</select>
        <input aria-label="What is wrong" placeholder="What is wrong" style={{ ...field, minWidth: 260 }} value={f.title} onChange={e => set("title", e.target.value)} />
        <select aria-label="Severity" style={field} value={f.severity} onChange={e => set("severity", e.target.value)}>{Object.entries(SEVERITY_LABEL).map(([k, l]) => <option key={k} value={k}>{k === "CRITICAL" ? "Safety (keeps vehicle off the road)" : l}</option>)}</select>
      </div>
      <textarea aria-label="Details" placeholder="Details" rows={2} style={{ ...field, width: "100%" }} value={f.description} onChange={e => set("description", e.target.value)} />
      {error && <div role="alert" style={{ color: "var(--hf-danger-text)", fontSize: 12.5, marginTop: 6 }}>{error}</div>}
      <button type="button" style={{ ...btn, marginTop: 8, opacity: problem || save.isPending ? 0.5 : 1 }} disabled={!!problem || save.isPending} onClick={() => save.mutate()}>Report defect</button>
    </div>
  )
}

function Actions({ d, canManage }: { d: Defect; canManage: boolean }) {
  const qc = useQueryClient()
  const [target, setTarget] = useState("")
  const [note, setNote] = useState("")
  const [error, setError] = useState<string | null>(null)
  const refresh = () => { setError(null); setTarget(""); setNote(""); qc.invalidateQueries({ queryKey: ["fleet", "defects"] }); qc.invalidateQueries({ queryKey: ["fleet", "work-orders"] }) }
  const move = useMutation({ mutationFn: () => apiClient.patch(`/api/v1/fleet/issues/${d.id}/status`, { status: target, note: note.trim() || null }), onSuccess: refresh, onError: e => setError(errorOf(e)) })
  const makeOrder = useMutation({ mutationFn: () => apiClient.post("/api/v1/fleet/work-orders", workOrderFromDefect(d)), onSuccess: refresh, onError: e => setError(errorOf(e)) })
  if (!canManage) return null
  const next = NEXT_STATUSES[d.status] ?? []
  const problem = target ? noteProblem(target, note) : null
  const active = d.status === "OPEN" || d.status === "IN_PROGRESS"
  return (
    <div>
      {active && <button type="button" style={{ ...btn, padding: "4px 10px", marginBottom: 6 }} disabled={makeOrder.isPending} onClick={() => makeOrder.mutate()}>Create work order</button>}
      <select aria-label={`Move ${d.title} to`} style={field} value={target} onChange={e => { setTarget(e.target.value); setError(null) }}>
        <option value="">Move to…</option>{next.map(s => <option key={s} value={s}>{STATUS_LABEL[s]}</option>)}
      </select>
      {target && needsNote(target) && <textarea aria-label="Note" placeholder={target === "DISMISSED" ? "Who confirmed it does not affect safe operation?" : "What was done?"} rows={2} style={{ ...field, display: "block", marginTop: 6, width: 220 }} value={note} onChange={e => setNote(e.target.value)} />}
      {target && <button type="button" style={{ ...btn, marginTop: 6, opacity: problem || move.isPending ? 0.5 : 1 }} disabled={!!problem || move.isPending} onClick={() => move.mutate()}>Save</button>}
      {problem && <div style={{ fontSize: 11.5, color: "var(--hf-text-muted)", maxWidth: 220 }}>{problem}</div>}
      {error && <div role="alert" style={{ color: "var(--hf-danger-text)", fontSize: 11.5, marginTop: 4, maxWidth: 220 }}>{error}</div>}
    </div>
  )
}

export default function DefectsTab() {
  const qc = useQueryClient()
  const canManage = useFleetCan("defect")
  const [status, setStatus] = useState("OPEN")
  const [showForm, setShowForm] = useState(false)
  const { data: all = [], isLoading, isError, refetch } = useQuery<Defect[]>({
    queryKey: ["fleet", "defects", status],
    queryFn: async () => (await fetchAllPages<Defect>(u => apiClient.get(u), `/api/v1/fleet/issues${status ? `?status=${status}` : ""}`)).items,
  })
  const defects = sortDefects(all)
  const view = useListView(defects, d => [d.title, d.registration, d.description].filter(Boolean).join(" "))
  const { data: vehicles = [] } = useQuery<VehicleOption[]>({ queryKey: ["fleet", "vehicle-options"], enabled: canManage, queryFn: async () => (await fetchAllPages<VehicleOption>(u => apiClient.get(u), "/api/v1/fleet/vehicles")).items })
  const offRoad = Array.from(new Set(defects.filter(blocksVehicle).map(d => d.registration ?? "Unknown vehicle")))

  return (
    <div>
      <div style={{ display: "flex", gap: 10, alignItems: "center", marginBottom: 12, flexWrap: "wrap" }}>
        <SearchBox label="Search defects" placeholder="Search defect, vehicle or details" value={view.search} onChange={view.setSearch} />
        <select aria-label="Filter by status" style={field} value={status} onChange={e => { setStatus(e.target.value); view.setPage(0) }}>
          <option value="">All defects</option>{DEFECT_STATUSES.map(s => <option key={s} value={s}>{STATUS_LABEL[s]}</option>)}
        </select>
        {canManage && <button type="button" style={btn} onClick={() => setShowForm(s => !s)}>{showForm ? "Cancel" : "Report a defect"}</button>}
      </div>
      {showForm && <NewDefect vehicles={vehicles} onDone={() => { setShowForm(false); qc.invalidateQueries({ queryKey: ["fleet", "defects"] }) }} />}
      {offRoad.length > 0 && (
        <div role="status" style={{ ...card, borderColor: "var(--hf-danger-text)", fontSize: 13 }}>
          <strong>{offRoad.length === 1 ? "1 vehicle is" : `${offRoad.length} vehicles are`} held off the road by a safety defect:</strong> {offRoad.join(", ")}. {offRoad.length === 1 ? "It cannot" : "They cannot"} start trips until the defect is resolved or dismissed with a note.
        </div>
      )}
      {isLoading && <p>Loading…</p>}
      {isError && <div role="alert">Couldn't load defects. <button type="button" onClick={() => refetch()}>Try again</button></div>}
      {!isLoading && !isError && defects.length === 0 && <p style={{ color: "var(--hf-text-muted)" }}>No defects{status ? ` that are ${STATUS_LABEL[status].toLowerCase()}` : ""}.</p>}
      {defects.length > 0 && view.shown.length === 0 && <p style={{ color: "var(--hf-text-muted)" }}>No defects match.</p>}
      {view.shown.length > 0 && (
        <table style={{ width: "100%", borderCollapse: "collapse" }}>
          <thead><tr><th style={th}>Vehicle</th><th style={th}>Defect</th><th style={th}>Severity</th><th style={th}>Status</th><th style={th}>Raised</th>{canManage && <th style={th} />}</tr></thead>
          <tbody>{view.paged.rows.map(d => (
            <tr key={d.id} aria-label={d.title} style={{ borderTop: "1px solid var(--hf-border-subtle)" }}>
              <td style={td}><strong><VehicleLink vehicleId={d.vehicleId} registration={d.registration} /></strong></td>
              <td style={td}>{d.title}{d.description && <div style={{ fontSize: 11, color: "var(--hf-text-faint)" }}>{d.description}</div>}{d.resolutionNote && <div style={{ fontSize: 11, color: "var(--hf-text-faint)" }}>Note: {d.resolutionNote}</div>}</td>
              <td style={td}><span style={chip(d.severity === "CRITICAL")}>{SEVERITY_LABEL[d.severity] ?? d.severity}</span>{blocksVehicle(d) && <div style={{ fontSize: 11, color: "var(--hf-danger-text)" }}>Vehicle held off road</div>}</td>
              <td style={td}><span style={chip(false)}>{STATUS_LABEL[d.status] ?? d.status}</span></td>
              <td style={td}>{new Date(d.createdAt).toLocaleDateString("en-ZA")}<div style={{ fontSize: 11, color: "var(--hf-text-faint)" }}>{d.source === "INSPECTION" ? "From an inspection" : "Reported by hand"}</div></td>
              {canManage && <td style={td}><Actions d={d} canManage={canManage} /></td>}
            </tr>))}</tbody>
        </table>
      )}
      <Pager paged={view.paged} onPage={view.setPage} />
    </div>
  )
}
