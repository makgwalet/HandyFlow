// src/pages/fleet/EquipmentTab.tsx
//
// The numbers Agriculture needs to cost a machine's use (ADR-001, W4): the engine-hours meter and the operating rate per hour. The rate is what
// an hour of use costs to keep the machine running: service and repairs ONLY, never fuel (allocated from fuel dispatches) and never depreciation.
// Anyone with FLEET_READ can see it; changing it needs FLEET_MANAGE.
import { useState } from "react"
import { useQuery, useMutation, useQueryClient } from "@tanstack/react-query"
import { apiClient } from "../../api/client"
import { useFleetCan } from "./useFleetCan"
import { SearchBox, Pager } from "./ListControls"
import { useListView } from "./listKit"
import { STATUS_CFG } from "./vehicleStatus"
import EquipmentProfile from "./EquipmentProfile"
import { equipmentChanged, equipmentProblem, isMachine, parseNonNegative } from "./equipment.logic"

interface Equipment { id: string; registration: string; make: string | null; model: string | null; vehicleType: string; status: string; engineHours: number | null; operatingRatePerHour: number | null }

/** The list from either response shape: { data: [...] } or { data: { content: [...] } } (the API envelope, with or without paging). */
const unwrap = (r: { data: unknown }): Equipment[] => {
  const outer = r.data as { data?: unknown } | null
  const p = (outer && typeof outer === "object" && !Array.isArray(outer) && "data" in outer ? outer.data : r.data) as Equipment[] | { content?: Equipment[] } | null
  return (Array.isArray(p) ? p : p?.content) ?? []
}
const th: React.CSSProperties = { padding: "8px 10px", fontSize: 11, fontWeight: 700, textTransform: "uppercase", letterSpacing: 0.4, color: "var(--hf-text-faint)", textAlign: "left" }
const td: React.CSSProperties = { padding: "9px 10px", fontSize: 12.5, verticalAlign: "top" }
const input: React.CSSProperties = { width: 130, padding: "7px 9px", border: "1px solid var(--hf-border)", borderRadius: 8, background: "var(--hf-surface)", color: "var(--hf-text)", fontSize: 13 }
const input2: React.CSSProperties = { padding: "7px 9px", border: "1px solid var(--hf-border)", borderRadius: 8, background: "var(--hf-surface)", color: "var(--hf-text)", fontSize: 13 }
const chip: React.CSSProperties = { padding: "6px 12px", borderRadius: 8, border: "1px solid var(--hf-border)", background: "var(--hf-surface)", color: "var(--hf-text)", fontSize: 12.5, cursor: "pointer" }
const btn: React.CSSProperties = { padding: "7px 14px", borderRadius: 8, border: "none", background: "var(--hf-brand)", color: "var(--hf-on-brand, #fff)", fontWeight: 700, fontSize: 12.5, cursor: "pointer" }

function Row({ v, canEdit, onOpen }: { v: Equipment; canEdit: boolean; onOpen: () => void }) {
  const qc = useQueryClient()
  const [hours, setHours] = useState(v.engineHours == null ? "" : String(v.engineHours))
  const [rate, setRate] = useState(v.operatingRatePerHour == null ? "" : String(v.operatingRatePerHour))
  const [message, setMessage] = useState("")
  const save = useMutation({
    mutationFn: (body: { engineHours: number | null; operatingRatePerHour: number | null }) => apiClient.patch(`/api/v1/fleet/vehicles/${v.id}/equipment`, body),
    onSuccess: () => { setMessage("Saved"); qc.invalidateQueries({ queryKey: ["fleet", "equipment"] }) },
    onError: () => setMessage("Couldn't save. Try again."),
  })
  const problem = equipmentProblem(hours, rate)
  const changed = equipmentChanged(hours, rate, v)
  const submit = () => {
    const h = parseNonNegative(hours, "Engine hours"), r = parseNonNegative(rate, "The operating rate")
    if (h.ok && r.ok) { setMessage(""); save.mutate({ engineHours: h.value, operatingRatePerHour: r.value }) }
  }
  return (
    <tr aria-label={v.registration} style={{ borderTop: "1px solid var(--hf-border-subtle)" }}>
      <td style={td}><strong>{v.registration}</strong><div style={{ fontSize: 11, color: "var(--hf-text-faint)" }}>{[v.make, v.model].filter(Boolean).join(" ") || v.vehicleType}{!isMachine(v) && <span> · not set up as a machine</span>}</div></td>
      <td style={td}>{(v.vehicleType ?? "").replace(/_/g, " ").toLowerCase().replace(/^./, c => c.toUpperCase()) || "—"}</td>
      <td style={td}><span style={{ color: STATUS_CFG[v.status]?.color, fontWeight: 700 }}>{STATUS_CFG[v.status]?.label ?? v.status}</span></td>
      <td style={td}><input aria-label={`Engine hours for ${v.registration}`} type="number" min="0" step="any" style={input} value={hours} disabled={!canEdit} onChange={e => { setHours(e.target.value); setMessage("") }} /></td>
      <td style={td}><input aria-label={`Operating rate per hour for ${v.registration}`} type="number" min="0" step="any" style={input} value={rate} disabled={!canEdit} placeholder="Not set" onChange={e => { setRate(e.target.value); setMessage("") }} />
        {problem && <div role="alert" style={{ fontSize: 11, color: "var(--hf-danger-text)", marginTop: 4, maxWidth: 220 }}>{problem}</div>}</td>
      <td style={td}><button type="button" style={{ ...chip, marginRight: 6 }} aria-label={`Open ${v.registration}`} onClick={onOpen}>Details</button>{canEdit && <button type="button" style={{ ...btn, opacity: !problem && changed && !save.isPending ? 1 : 0.5 }} disabled={!!problem || !changed || save.isPending} aria-label={`Save ${v.registration}`} onClick={submit}>Save</button>}
        {message && <span role="status" style={{ marginLeft: 8, fontSize: 12, color: message === "Saved" ? "var(--hf-success-text-strong)" : "var(--hf-danger-text)" }}>{message}</span>}</td>
    </tr>
  )
}

export default function EquipmentTab() {
  const canEdit = useFleetCan("vehicle")
  const [showAll, setShowAll] = useState(false)
  const { data, isLoading, isError, refetch } = useQuery<Equipment[]>({ queryKey: ["fleet", "equipment"], queryFn: async () => unwrap(await apiClient.get("/api/v1/fleet/equipment")) })
  const [status, setStatus] = useState("")
  const [openId, setOpenId] = useState<string | null>(null)
  const qc = useQueryClient()
  const pool = (data ?? []).filter(v => (showAll || isMachine(v)) && (!status || v.status === status))
  const view = useListView(pool, v => [v.registration, v.make, v.model, v.vehicleType].filter(Boolean).join(" "))

  return (
    <div>
      <div style={{ marginBottom: 14, fontSize: 12.5, color: "var(--hf-text-muted)", maxWidth: 720 }}>
        For machines run by the hour, such as tractors and harvesters. The <strong>operating rate</strong> is what one hour of use costs to keep the machine running: <strong>service and repairs only</strong>.
        Don't include fuel (Agriculture allocates fuel from your fuel dispatches) or depreciation, or the same cost would be counted twice. Agriculture reads the rate when it costs a day's use, and keeps the rate it used.
      </div>
      {openId && data && (() => { const o = data.find(v => v.id === openId); return o ? <EquipmentProfile key={o.id} vehicleId={o.id} registration={o.registration} hosts={data.map(v => ({ id: v.id, registration: v.registration }))} canEdit={canEdit} onClose={() => setOpenId(null)} onChanged={() => qc.invalidateQueries({ queryKey: ["fleet", "equipment"] })} /> : null })()}
      {isLoading && <p style={{ fontSize: 13 }}>Loading…</p>}
      {isError && <p role="alert" style={{ fontSize: 13, color: "var(--hf-danger-text)" }}>We couldn't load the equipment. <button type="button" onClick={() => refetch()} style={{ background: "none", border: "none", textDecoration: "underline", cursor: "pointer", color: "inherit", fontWeight: 700 }}>Try again</button></p>}
      {data && (data.length === 0 ? <p style={{ fontSize: 13, color: "var(--hf-text-muted)" }}>No vehicles yet. Add a vehicle first.</p> : (() => {
        const machines = data.filter(isMachine), rows = pool
        return (
        <div style={{ overflowX: "auto" }}>
          <div role="group" aria-label="Show" style={{ display: "flex", gap: 6, marginBottom: 10 }}>
            <button type="button" aria-pressed={!showAll} style={{ ...chip, fontWeight: !showAll ? 800 : 500 }} onClick={() => setShowAll(false)}>Machines ({machines.length})</button>
            <button type="button" aria-pressed={showAll} style={{ ...chip, fontWeight: showAll ? 800 : 500 }} onClick={() => setShowAll(true)}>All vehicles ({data.length})</button>
          </div>
          {(data ?? []).length > 0 && <div style={{ display: "flex", gap: 8, flexWrap: "wrap", marginBottom: 10 }}><select aria-label="Status" style={input2} value={status} onChange={e => { setStatus(e.target.value); view.setPage(0) }}><option value="">All statuses</option>{Object.entries(STATUS_CFG).map(([k, c]) => <option key={k} value={k}>{c.label}</option>)}</select></div>}
          {rows.length > 0 && <div style={{ marginBottom: 10 }}><SearchBox value={view.search} onChange={view.setSearch} label="Search equipment" placeholder="Search registration, make or model" /></div>}
          {rows.length === 0 ? (
            <div role="status" style={{ border: "1px dashed var(--hf-border)", borderRadius: 12, padding: 16, fontSize: 13 }}>
              <strong>No machines set up yet.</strong>
              <div style={{ color: "var(--hf-text-muted)", margin: "4px 0 8px" }}>A vehicle counts as a machine once it has engine hours or an operating rate. Road vehicles stay out of this list until then.</div>
              <button type="button" style={chip} onClick={() => setShowAll(true)}>Show all vehicles to set one up</button>
            </div>
          ) : (
          <table style={{ width: "100%", borderCollapse: "collapse" }}>
            <thead><tr><th style={th}>Vehicle</th><th style={th}>Type</th><th style={th}>Status</th><th style={th}>Engine hours</th><th style={th}>Operating rate (R per hour)</th><th style={th} /></tr></thead>
            <tbody>{view.paged.rows.map(v => <Row key={v.id} v={v} canEdit={canEdit} onOpen={() => setOpenId(v.id)} />)}</tbody>
          </table>)}
          {rows.length > 0 && view.shown.length === 0 && <p role="status" style={{ fontSize: 13, color: "var(--hf-text-muted)" }}>No equipment matches.</p>}
          {rows.length > 0 && <Pager paged={view.paged} onPage={view.setPage} />}
          {!canEdit && <p style={{ fontSize: 11.5, color: "var(--hf-text-faint)", marginTop: 8 }}>You can see these but not change them. Changing a rate needs Fleet manage access.</p>}
        </div>) })())}
    </div>
  )
}
