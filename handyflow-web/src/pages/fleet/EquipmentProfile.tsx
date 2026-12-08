// src/pages/fleet/EquipmentProfile.tsx
//
// One machine or trailer in full: its class and service interval, the hour meters, the last month's use, and which truck hauls a trailer.
// Reading is for anyone with Fleet read access; changing needs vehicle management (the server enforces both).
import { useState } from "react"
import { useQuery, useMutation, useQueryClient } from "@tanstack/react-query"
import { apiClient } from "../../api/client"
import { ASSET_CLASSES, emptyMeters, isHoursBased, meterBody, meterProblem, profileBody, profileFormOf, profileProblem, serviceLine, type MeterForm, type ProfileForm, type ProfileSource } from "./equipmentProfile.logic"

interface Profile extends ProfileSource {
  vehicleId: string; registration: string; engineHours: number | null; ptoHours: number | null; hydraulicHours: number | null; costPerEngineHour: number | null
  hoursUntilService: number | null; dueByHours: boolean; dueForService: boolean; coupledToVehicleId: string | null; coupledToRegistration: string | null
  trailers: { vehicleId: string; registration: string }[]; attachments: { id: string; name: string; category: string }[]
}
interface Reading { recordedAt: string; engineHours: number | null; ptoHours: number | null; hydraulicHours: number | null }
interface Utilisation { dataQuality: string; engineHoursWorked: number | null; workingDays: number; availableHours: number | null; utilisationPercent: number | null; chargeOutValue: number | null; litresPerHour: number | null }
export interface HostOption { id: string; registration: string }

const errorOf = (e: unknown) => (e as { response?: { data?: { message?: string } } })?.response?.data?.message ?? "Something went wrong. Try again."
const card: React.CSSProperties = { background: "var(--hf-surface)", border: "1px solid var(--hf-border)", borderRadius: 12, padding: 14, marginBottom: 12 }
const field: React.CSSProperties = { padding: "7px 9px", border: "1px solid var(--hf-border)", borderRadius: 8, background: "var(--hf-surface)", color: "var(--hf-text)", fontSize: 13 }
const btn: React.CSSProperties = { padding: "7px 14px", borderRadius: 8, border: "none", background: "var(--hf-brand)", color: "var(--hf-on-brand, #fff)", fontWeight: 700, fontSize: 12.5, cursor: "pointer" }
const ghost: React.CSSProperties = { ...btn, background: "var(--hf-surface-2, #eef2f6)", color: "var(--hf-text)" }
const row: React.CSSProperties = { display: "flex", gap: 10, flexWrap: "wrap", marginBottom: 10 }
const H = ({ children }: { children: React.ReactNode }) => <p style={{ fontSize: 12, fontWeight: 800, textTransform: "uppercase", letterSpacing: 0.5, color: "var(--hf-text-faint)", margin: "14px 0 6px" }}>{children}</p>
const L = ({ label, children }: { label: string; children: React.ReactNode }) => <div style={{ display: "flex", flexDirection: "column", gap: 3, fontSize: 11.5, color: "var(--hf-text-muted)" }}><span>{label}</span>{children}</div>
const Err = ({ text }: { text: string | null }) => (text ? <div role="alert" style={{ color: "var(--hf-danger-text)", fontSize: 12.5, marginTop: 6 }}>{text}</div> : null)
const show = (v: number | null | undefined, unit = "") => (v === null || v === undefined ? "—" : `${v}${unit}`)

function ProfileForm_({ p, canEdit, onSaved }: { p: Profile; canEdit: boolean; onSaved: () => void }) {
  const [f, setF] = useState<ProfileForm>(profileFormOf(p))
  const [error, setError] = useState<string | null>(null), [saved, setSaved] = useState(false)
  const set = (k: keyof ProfileForm) => (v: string) => { setF(x => ({ ...x, [k]: v })); setError(null); setSaved(false) }
  const save = useMutation({
    mutationFn: () => apiClient.put(`/api/v1/fleet/vehicles/${p.vehicleId}/equipment`, profileBody(f)),
    onSuccess: () => { setSaved(true); onSaved() }, onError: e => setError(errorOf(e)),
  })
  const problem = profileProblem(f)
  const inp = (label: string, k: keyof ProfileForm, type = "text", w = 150) => <L label={label}><input aria-label={label} type={type} step="any" disabled={!canEdit} style={{ ...field, width: w }} value={f[k]} onChange={e => set(k)(e.target.value)} /></L>
  return (
    <div>
      <H>Profile</H>
      <div style={row}>
        <L label="Class"><select aria-label="Asset class" disabled={!canEdit} style={field} value={f.assetClass} onChange={e => set("assetClass")(e.target.value)}>{ASSET_CLASSES.map(([k, l]) => <option key={k} value={k}>{l}</option>)}</select></L>
        {inp("Site", "siteName", "text", 180)}{inp("Axle configuration", "axleConfiguration")}{inp("Operator competency", "operatorCompetency", "text", 200)}
      </div>
      {isHoursBased(f.assetClass) && (
        <div style={row}>{inp("Service every (hours)", "serviceIntervalHours", "number", 140)}{inp("Hours at last service", "lastServiceHours", "number", 150)}{inp("Target hours per day", "targetHoursPerDay", "number", 140)}{inp("Operating rate (R per hour)", "operatingRatePerHour", "number", 170)}</div>
      )}
      <L label="Notes"><textarea aria-label="Notes" rows={2} disabled={!canEdit} style={{ ...field, width: "100%" }} value={f.notes} onChange={e => set("notes")(e.target.value)} /></L>
      {canEdit && <button type="button" style={{ ...btn, marginTop: 8, opacity: problem || save.isPending ? 0.5 : 1 }} disabled={!!problem || save.isPending} onClick={() => save.mutate()}>Save profile</button>}
      {canEdit && problem && <span style={{ marginLeft: 10, fontSize: 12, color: "var(--hf-text-muted)" }}>{problem}</span>}
      {saved && <span role="status" style={{ marginLeft: 10, fontSize: 12.5 }}>Profile saved.</span>}
      <Err text={error} />
    </div>
  )
}

function Meters({ p, canEdit, onSaved }: { p: Profile; canEdit: boolean; onSaved: () => void }) {
  const qc = useQueryClient()
  const [f, setF] = useState<MeterForm>(emptyMeters())
  const [error, setError] = useState<string | null>(null)
  const { data } = useQuery<Reading[]>({
    queryKey: ["fleet", "equipment-meters", p.vehicleId],
    queryFn: async () => { const d = (await apiClient.get(`/api/v1/fleet/vehicles/${p.vehicleId}/equipment/meters`)).data?.data; const list = Array.isArray(d) ? d : d?.content; return Array.isArray(list) ? list : [] },
  })
  const refresh = () => { qc.invalidateQueries({ queryKey: ["fleet", "equipment-meters", p.vehicleId] }); onSaved() }
  const record = useMutation({
    mutationFn: () => apiClient.post(`/api/v1/fleet/vehicles/${p.vehicleId}/equipment/meters`, meterBody(f)),
    onSuccess: () => { setF(emptyMeters()); setError(null); refresh() }, onError: e => setError(errorOf(e)),
  })
  const serviced = useMutation({
    mutationFn: () => apiClient.post(`/api/v1/fleet/vehicles/${p.vehicleId}/equipment/service-done`, {}),
    onSuccess: () => { setError(null); refresh() }, onError: e => setError(errorOf(e)),
  })
  const problem = meterProblem(f, p.engineHours)
  const set = (k: keyof MeterForm) => (v: string) => { setF(x => ({ ...x, [k]: v })); setError(null) }
  const inp = (label: string, k: keyof MeterForm) => <L label={label}><input aria-label={label} type="number" min="0" step="any" style={{ ...field, width: 130 }} value={f[k]} onChange={e => set(k)(e.target.value)} /></L>
  return (
    <div>
      <H>Hour meters</H>
      <p style={{ fontSize: 13, margin: "0 0 8px" }}>Engine {show(p.engineHours, " h")} · PTO {show(p.ptoHours, " h")} · Hydraulic {show(p.hydraulicHours, " h")} · Cost per engine hour {show(p.costPerEngineHour)}</p>
      <p role="status" style={{ fontSize: 13, margin: "0 0 8px", color: p.dueForService ? "var(--hf-danger-text)" : "var(--hf-text-muted)" }}>{serviceLine(p)}</p>
      {canEdit && <>
        <div style={{ ...row, alignItems: "flex-end" }}>
          {inp("Engine hours", "engineHours")}{inp("PTO hours", "ptoHours")}{inp("Hydraulic hours", "hydraulicHours")}
          <button type="button" style={{ ...btn, opacity: problem || record.isPending ? 0.5 : 1 }} disabled={!!problem || record.isPending} onClick={() => record.mutate()}>Record readings</button>
          {p.serviceIntervalHours !== null && <button type="button" style={ghost} disabled={serviced.isPending} onClick={() => serviced.mutate()}>Service done</button>}
        </div>
        {problem && !(f.engineHours === "" && f.ptoHours === "" && f.hydraulicHours === "") && <div style={{ fontSize: 12, color: "var(--hf-text-muted)" }}>{problem}</div>}
      </>}
      <Err text={error} />
      {(data ?? []).length > 0 && (
        <table style={{ borderCollapse: "collapse", fontSize: 12.5, marginTop: 8 }}>
          <thead><tr>{["When", "Engine", "PTO", "Hydraulic"].map(h => <th key={h} style={{ textAlign: "left", padding: "4px 12px 4px 0", fontSize: 11, color: "var(--hf-text-faint)" }}>{h}</th>)}</tr></thead>
          <tbody>{(data ?? []).slice(0, 10).map((r, i) => <tr key={i}><td style={{ padding: "3px 12px 3px 0" }}>{new Date(r.recordedAt).toLocaleDateString("en-ZA")}</td><td>{show(r.engineHours)}</td><td>{show(r.ptoHours)}</td><td>{show(r.hydraulicHours)}</td></tr>)}</tbody>
        </table>
      )}
    </div>
  )
}

function Use({ p }: { p: Profile }) {
  const { data, isError } = useQuery<Utilisation>({
    queryKey: ["fleet", "equipment-utilisation", p.vehicleId],
    queryFn: async () => (await apiClient.get(`/api/v1/fleet/vehicles/${p.vehicleId}/equipment/utilisation`)).data?.data,
  })
  if (isError) return null
  return (
    <div>
      <H>Use this month</H>
      {!data && <p style={{ fontSize: 13 }}>Loading…</p>}
      {data && data.dataQuality !== "OK" && <p role="status" style={{ fontSize: 13, color: "var(--hf-text-muted)" }}>Not enough readings yet. Record at least two hour readings to see use.</p>}
      {data && data.dataQuality === "OK" && (
        <p style={{ fontSize: 13, margin: 0 }}>
          {show(data.engineHoursWorked, " h")} worked of {show(data.availableHours, " h")} available over {data.workingDays} working days
          {data.utilisationPercent !== null && <> · <strong>{Math.round(data.utilisationPercent)}% used</strong></>}
          {data.chargeOutValue !== null && <> · charge-out R{data.chargeOutValue}</>}{data.litresPerHour !== null && <> · about {data.litresPerHour} litres per hour</>}
        </p>
      )}
    </div>
  )
}

function Coupling({ p, hosts, canEdit, onSaved }: { p: Profile; hosts: HostOption[]; canEdit: boolean; onSaved: () => void }) {
  const [host, setHost] = useState(""), [error, setError] = useState<string | null>(null)
  const base = `/api/v1/fleet/vehicles/${p.vehicleId}/equipment`
  const couple = useMutation({ mutationFn: () => apiClient.post(`${base}/couple`, { hostVehicleId: host }), onSuccess: () => { setHost(""); setError(null); onSaved() }, onError: e => setError(errorOf(e)) })
  const uncouple = useMutation({ mutationFn: () => apiClient.post(`${base}/uncouple`), onSuccess: () => { setError(null); onSaved() }, onError: e => setError(errorOf(e)) })
  return (
    <div>
      <H>Hauled by</H>
      {p.coupledToVehicleId ? (
        <p style={{ fontSize: 13, margin: 0 }}>Coupled to <strong>{p.coupledToRegistration}</strong> {canEdit && <button type="button" style={{ ...ghost, marginLeft: 8 }} disabled={uncouple.isPending} onClick={() => uncouple.mutate()}>Uncouple</button>}</p>
      ) : (
        <div style={{ ...row, alignItems: "flex-end" }}>
          <span style={{ fontSize: 13 }}>Not coupled to a truck.</span>
          {canEdit && <><select aria-label="Truck to couple to" style={field} value={host} onChange={e => setHost(e.target.value)}><option value="">Choose a truck…</option>{hosts.filter(h => h.id !== p.vehicleId).map(h => <option key={h.id} value={h.id}>{h.registration}</option>)}</select>
          <button type="button" style={{ ...btn, opacity: host ? 1 : 0.5 }} disabled={!host || couple.isPending} onClick={() => couple.mutate()}>Couple</button></>}
        </div>
      )}
      <Err text={error} />
    </div>
  )
}

export default function EquipmentProfile({ vehicleId, registration, hosts, canEdit, onClose, onChanged }: { vehicleId: string; registration: string; hosts: HostOption[]; canEdit: boolean; onClose: () => void; onChanged: () => void }) {
  const qc = useQueryClient()
  const { data: p, isLoading, isError, refetch } = useQuery<Profile>({
    queryKey: ["fleet", "equipment-profile", vehicleId],
    queryFn: async () => (await apiClient.get(`/api/v1/fleet/vehicles/${vehicleId}/equipment`)).data?.data,
  })
  const changed = () => { qc.invalidateQueries({ queryKey: ["fleet", "equipment-profile", vehicleId] }); qc.invalidateQueries({ queryKey: ["fleet", "equipment-utilisation", vehicleId] }); onChanged() }
  return (
    <section aria-label={`Equipment ${registration}`} style={card}>
      <div style={{ display: "flex", justifyContent: "space-between", alignItems: "center" }}><h3 style={{ margin: 0 }}>{registration}</h3><button type="button" style={ghost} onClick={onClose}>Close</button></div>
      {isLoading && <p style={{ fontSize: 13 }}>Loading…</p>}
      {isError && <p role="alert" style={{ fontSize: 13, color: "var(--hf-danger-text)" }}>We couldn't load this machine. <button type="button" style={ghost} onClick={() => refetch()}>Try again</button></p>}
      {p && <>
        {!p.configured && <p role="status" style={{ fontSize: 12.5, color: "var(--hf-text-muted)" }}>This is a plain road vehicle. Save a profile to set it up as a machine or trailer.</p>}
        <ProfileForm_ key={`${p.vehicleId}-${p.assetClass}-${p.serviceIntervalHours}-${p.lastServiceHours}`} p={p} canEdit={canEdit} onSaved={changed} />
        {p.configured && <Meters p={p} canEdit={canEdit} onSaved={changed} />}
        {p.configured && isHoursBased(p.assetClass ?? "") && <Use p={p} />}
        {p.assetClass === "TRAILER" && <Coupling p={p} hosts={hosts} canEdit={canEdit} onSaved={changed} />}
        {(p.trailers.length > 0 || p.attachments.length > 0) && <div><H>Linked</H><p style={{ fontSize: 13, margin: 0 }}>{p.trailers.length > 0 && <>Hauling {p.trailers.map(t => t.registration).join(", ")}. </>}{p.attachments.length > 0 && <>Implements: {p.attachments.map(a => a.name).join(", ")}.</>}</p></div>}
      </>}
    </section>
  )
}
