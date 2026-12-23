// src/pages/warehousing/WhseColdTab.tsx
//
// Cold chain: optional temperature limits per location, readings typed in by staff, and excursions to acknowledge. Nothing is blocked or moved
// automatically; a reading outside its limits is only recorded and listed until someone says what was done.
import { useState } from "react"
import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query"
import { apiClient } from "../../api/client"
import { usePermissions } from "../../hooks/usePermission"
import { WHSE_COLD_MANAGE, WHSE_COLD_RECORD } from "./whsePermissions"
import { btnDanger, btnGhost, btnPrimary, card, Chip, ErrorLine, inputStyle, labelStyle, ReasonModal } from "./whseUi"
import { COLD_RESULT, fmtTemp, isExcursion, limitsProblem, limitsText, parseTemp, readAtIso, readingProblem, type ColdResult } from "./cold.logic"

interface Warehouse { id: string; code: string; name: string; active: boolean }
interface Location { id: string; code: string; zone?: string | null; active: boolean }
export interface Reading { id: string; locationId: string; locationCode: string; warehouseCode: string; readingC: number; readAt: string; note: string | null
  minC: number | null; maxC: number | null; result: ColdResult; recordedAt: string; ackAt: string | null; ackNote: string | null }
export interface Limits { locationId: string; locationCode: string; warehouseCode: string; minC: number | null; maxC: number | null; updatedAt: string }

const BASE = "/api/v1/warehousing"
const COLD = `${BASE}/temperature`
const when = (s: string) => `${s.slice(0, 10)} ${new Date(s).toLocaleTimeString("en-ZA", { hour: "2-digit", minute: "2-digit" })}`

/** A warehouse and then one of its locations. */
function LocationPicker({ idPrefix, value, onChange }: { idPrefix: string; value: string; onChange: (id: string) => void }) {
  const [wh, setWh] = useState("")
  const { data: warehouses = [] } = useQuery<Warehouse[]>({ queryKey: ["whse-warehouses"], queryFn: async () => (await apiClient.get(`${BASE}/warehouses`)).data })
  const { data: locations = [] } = useQuery<Location[]>({ queryKey: ["whse-locations", wh], enabled: !!wh, queryFn: async () => (await apiClient.get(`${BASE}/locations?warehouseId=${wh}`)).data })
  return (
    <>
      <div><label style={labelStyle} htmlFor={`${idPrefix}-wh`}>Warehouse</label>
        <select id={`${idPrefix}-wh`} style={inputStyle} value={wh} onChange={e => { setWh(e.target.value); onChange("") }}>
          <option value="">Choose…</option>{warehouses.filter(w => w.active).map(w => <option key={w.id} value={w.id}>{w.code} · {w.name}</option>)}</select></div>
      <div><label style={labelStyle} htmlFor={`${idPrefix}-loc`}>Location</label>
        <select id={`${idPrefix}-loc`} style={inputStyle} value={value} disabled={!wh} onChange={e => onChange(e.target.value)}>
          <option value="">Choose…</option>{locations.filter(l => l.active).map(l => <option key={l.id} value={l.id}>{l.code}{l.zone ? ` · ${l.zone}` : ""}</option>)}</select></div>
    </>
  )
}

function RecordForm({ onDone }: { onDone: () => void }) {
  const [loc, setLoc] = useState("")
  const [temp, setTemp] = useState("")
  const [at, setAt] = useState("")
  const [note, setNote] = useState("")
  const problem = readingProblem(loc, temp)
  const save = useMutation({
    mutationFn: async () => apiClient.post(`${COLD}/readings`, { locationId: loc, readingC: parseTemp(temp), readAt: readAtIso(at), note: note.trim() || null }),
    onSuccess: () => { setTemp(""); setAt(""); setNote(""); onDone() },
  })
  return (
    <div style={{ ...card, padding: 12, marginBottom: 14 }}>
      <p style={{ fontSize: 13, fontWeight: 700, margin: "0 0 8px" }}>Type in a reading</p>
      <div style={{ display: "flex", gap: 10, flexWrap: "wrap", alignItems: "flex-end" }}>
        <LocationPicker idPrefix="cr" value={loc} onChange={setLoc} />
        <div><label style={labelStyle} htmlFor="cr-temp">Temperature (°C)</label><input id="cr-temp" inputMode="decimal" style={{ ...inputStyle, width: 100 }} value={temp} onChange={e => setTemp(e.target.value)} /></div>
        <div><label style={labelStyle} htmlFor="cr-at">Taken at (blank = now)</label><input id="cr-at" type="datetime-local" style={inputStyle} value={at} onChange={e => setAt(e.target.value)} /></div>
        <div><label style={labelStyle} htmlFor="cr-note">Note (optional)</label><input id="cr-note" style={{ ...inputStyle, width: 200 }} maxLength={300} value={note} onChange={e => setNote(e.target.value)} /></div>
        <button style={btnPrimary} disabled={problem != null || save.isPending} title={problem ?? undefined} onClick={() => save.mutate()}>{save.isPending ? "Saving…" : "Save reading"}</button>
      </div>
      <ErrorLine error={save.error} fallback="Could not save the reading" />
    </div>
  )
}

const FILTERS = [["open", "Open excursions"], ["excursions", "All excursions"], ["all", "All readings"]] as const

function Readings() {
  const qc = useQueryClient()
  const canRecord = usePermissions(WHSE_COLD_RECORD)
  const canManage = usePermissions(WHSE_COLD_MANAGE)
  const [filter, setFilter] = useState<(typeof FILTERS)[number][0]>("open")
  const [acking, setAcking] = useState<Reading | null>(null)
  const qs = filter === "open" ? "?openOnly=true" : filter === "excursions" ? "?excursionsOnly=true" : ""
  const { data: rows = [], isLoading } = useQuery<Reading[]>({ queryKey: ["whse-cold-readings", filter], queryFn: async () => (await apiClient.get(`${COLD}/readings${qs}`)).data })
  const refresh = () => qc.invalidateQueries({ queryKey: ["whse-cold-readings"] })
  const ack = useMutation({
    mutationFn: async (note: string) => apiClient.post(`${COLD}/readings/${acking!.id}/acknowledge`, { note }),
    onSuccess: () => { setAcking(null); refresh() },
  })
  return (
    <div>
      {canRecord && <RecordForm onDone={refresh} />}
      <label style={{ fontSize: 12.5, display: "inline-flex", gap: 8, alignItems: "center", marginBottom: 10 }}>Show
        <select aria-label="Show" style={inputStyle} value={filter} onChange={e => setFilter(e.target.value as typeof filter)}>
          {FILTERS.map(([k, label]) => <option key={k} value={k}>{label}</option>)}</select></label>
      {isLoading ? <p style={{ fontSize: 13, color: "var(--hf-text-faint)" }}>Loading…</p> : rows.length === 0
        ? <p style={{ fontSize: 13, color: "var(--hf-text-faint)" }}>{filter === "open" ? "No open excursions." : "No readings yet."}</p>
        : (
          <div style={{ ...card, overflowX: "auto" }}>
            <table style={{ width: "100%", borderCollapse: "collapse", fontSize: 12.5 }}>
              <thead><tr style={{ textAlign: "left", color: "var(--hf-text-faint)" }}>{["Taken", "Location", "Reading", "Result", "Limits then", "Note", ""].map(h => <th key={h} style={{ padding: "8px 12px", fontWeight: 600 }}>{h}</th>)}</tr></thead>
              <tbody>{rows.map(r => { const c = COLD_RESULT[r.result]; return (
                <tr key={r.id} style={{ borderTop: "1px solid var(--hf-border-subtle)", verticalAlign: "top" }}>
                  <td style={{ padding: "6px 12px" }}>{when(r.readAt)}</td>
                  <td style={{ padding: "6px 12px", fontWeight: 600 }}>{r.warehouseCode} · {r.locationCode}</td>
                  <td style={{ padding: "6px 12px" }}>{fmtTemp(r.readingC)}</td>
                  <td style={{ padding: "6px 12px" }}><Chip bg={c.bg} fg={c.fg}>{c.label}</Chip></td>
                  <td style={{ padding: "6px 12px" }}>{limitsText(r.minC, r.maxC)}</td>
                  <td style={{ padding: "6px 12px" }}>{r.note ?? ""}{r.ackAt && <div style={{ color: "var(--hf-text-muted)" }}>Seen {when(r.ackAt)}: {r.ackNote}</div>}</td>
                  <td style={{ padding: "6px 12px" }}>{isExcursion(r.result) && !r.ackAt && canManage && <button style={{ ...btnGhost, padding: "4px 10px" }} onClick={() => setAcking(r)}>Acknowledge</button>}</td>
                </tr>) })}</tbody>
            </table>
          </div>)}
      {acking && (
        <ReasonModal title={`Acknowledge ${fmtTemp(acking.readingC)} at ${acking.locationCode}`} intro="Say what was done about it. The reading itself is never changed."
          confirmLabel="Acknowledge" pending={ack.isPending} error={ack.error} onConfirm={n => ack.mutate(n)} onClose={() => setAcking(null)} />)}
    </div>
  )
}

function LimitsView() {
  const qc = useQueryClient()
  const canManage = usePermissions(WHSE_COLD_MANAGE)
  const [loc, setLoc] = useState("")
  const [min, setMin] = useState("")
  const [max, setMax] = useState("")
  const { data: rows = [] } = useQuery<Limits[]>({ queryKey: ["whse-cold-limits"], queryFn: async () => (await apiClient.get(`${COLD}/limits`)).data })
  const refresh = () => qc.invalidateQueries({ queryKey: ["whse-cold-limits"] })
  const problem = limitsProblem(loc, min, max)
  const save = useMutation({
    mutationFn: async () => apiClient.put(`${COLD}/locations/${loc}/limits`, { minC: parseTemp(min), maxC: parseTemp(max) }),
    onSuccess: () => { setMin(""); setMax(""); refresh() },
  })
  const clear = useMutation({ mutationFn: async (id: string) => apiClient.delete(`${COLD}/locations/${id}/limits`), onSuccess: refresh })
  return (
    <div>
      {canManage && (
        <div style={{ ...card, padding: 12, marginBottom: 14 }}>
          <p style={{ fontSize: 13, fontWeight: 700, margin: "0 0 8px" }}>Set a location's limits</p>
          <div style={{ display: "flex", gap: 10, flexWrap: "wrap", alignItems: "flex-end" }}>
            <LocationPicker idPrefix="cl" value={loc} onChange={setLoc} />
            <div><label style={labelStyle} htmlFor="cl-min">Lowest (°C)</label><input id="cl-min" inputMode="decimal" style={{ ...inputStyle, width: 90 }} value={min} onChange={e => setMin(e.target.value)} /></div>
            <div><label style={labelStyle} htmlFor="cl-max">Highest (°C)</label><input id="cl-max" inputMode="decimal" style={{ ...inputStyle, width: 90 }} value={max} onChange={e => setMax(e.target.value)} /></div>
            <button style={btnPrimary} disabled={problem != null || save.isPending} title={problem ?? undefined} onClick={() => save.mutate()}>{save.isPending ? "Saving…" : "Save limits"}</button>
          </div>
          <p style={{ fontSize: 11.5, color: "var(--hf-text-faint)", margin: "8px 0 0" }}>Leave one blank for a one-sided limit. Saving again replaces the old limits. Earlier readings keep the limits they were checked against.</p>
          <ErrorLine error={save.error} fallback="Could not save the limits" />
        </div>)}
      {rows.length === 0
        ? <p style={{ fontSize: 13, color: "var(--hf-text-faint)" }}>No location has limits yet. A reading at a location with no limits is recorded but never flagged.</p>
        : (
          <div style={{ ...card, overflowX: "auto" }}>
            <table style={{ width: "100%", borderCollapse: "collapse", fontSize: 12.5 }}>
              <thead><tr style={{ textAlign: "left", color: "var(--hf-text-faint)" }}>{["Location", "Limits", "Changed", ""].map(h => <th key={h} style={{ padding: "8px 12px", fontWeight: 600 }}>{h}</th>)}</tr></thead>
              <tbody>{rows.map(l => (
                <tr key={l.locationId} style={{ borderTop: "1px solid var(--hf-border-subtle)" }}>
                  <td style={{ padding: "6px 12px", fontWeight: 600 }}>{l.warehouseCode} · {l.locationCode}</td>
                  <td style={{ padding: "6px 12px" }}>{limitsText(l.minC, l.maxC)}</td>
                  <td style={{ padding: "6px 12px" }}>{l.updatedAt.slice(0, 10)}</td>
                  <td style={{ padding: "6px 12px" }}>{canManage && <button style={{ ...btnDanger, padding: "4px 10px" }} aria-label={`Remove limits at ${l.locationCode}`} disabled={clear.isPending} onClick={() => clear.mutate(l.locationId)}>Remove</button>}</td>
                </tr>))}</tbody>
            </table>
          </div>)}
      <ErrorLine error={clear.error} fallback="Could not remove the limits" />
    </div>
  )
}

const VIEWS = [["readings", "Readings"], ["limits", "Limits"]] as const

export default function WhseColdTab() {
  const [view, setView] = useState<(typeof VIEWS)[number][0]>("readings")
  return (
    <div>
      <div role="tablist" style={{ display: "flex", gap: 8, marginBottom: 14 }}>
        {VIEWS.map(([k, label]) => <button key={k} role="tab" aria-selected={view === k} style={view === k ? btnPrimary : btnGhost} onClick={() => setView(k)}>{label}</button>)}
      </div>
      {view === "readings" ? <Readings /> : <LimitsView />}
    </div>
  )
}
