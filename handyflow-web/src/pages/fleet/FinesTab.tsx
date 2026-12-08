// src/pages/fleet/FinesTab.tsx
//
// Traffic fines and AARTO infringement notices: capture the notice, see who was driving (found from the trip log), and act before the
// last day: pay at the discount, name the driver, lodge a representation, record a courtesy letter. Whether the driver repays is recorded
// here; the payroll deduction itself is made in HR.
import { Fragment, useState } from "react"
import { useQuery, useMutation, useQueryClient } from "@tanstack/react-query"
import { apiClient } from "../../api/client"
import { useIdempotencyKey } from "./idempotency"
import { useFleetCan } from "./useFleetCan"
import VehicleLink from "./VehicleLink"
import { fetchAllPages } from "./apiShape"
import { Pager, SearchBox } from "./ListControls"
import { useListView } from "./listKit"
import { FINE_STATUSES, SOURCE_LABEL, STAGE_LABEL, STATUS_LABEL, actionsFor, deadlineText, emptyFine, fineBody, fineProblem, nextStages, rand, urgencyTone } from "./fines.logic"

interface Fine {
  id: string; vehicleId: string; registration: string; driverId: string | null; driverName: string | null; driverSource: string; noticeNumber: string; authority: string | null
  aarto: boolean; offence: string; offenceAt: string; location: string | null; penaltyAmount: number; discountedAmount: number | null; additionalFees: number; servedOn: string
  stage: string; status: string; dueBy: string | null; daysLeft: number | null; urgency: string; amountDueToday: number | null
  nominatedName: string | null; nominationReference: string | null; paidOn: string | null; paidAmount: number | null; cancelledReason: string | null
  recoverFromDriver: boolean; recoveredAmount: number | null; nextStatuses: string[]; notes: string | null
}
interface Option { id: string; registration?: string; firstName?: string; lastName?: string }

const errorOf = (e: unknown) => (e as { response?: { data?: { message?: string } } })?.response?.data?.message ?? "Something went wrong. Try again."
const th: React.CSSProperties = { padding: "8px 10px", fontSize: 11, fontWeight: 700, textTransform: "uppercase", letterSpacing: 0.4, color: "var(--hf-text-faint)", textAlign: "left" }
const td: React.CSSProperties = { padding: "9px 10px", fontSize: 12.5, verticalAlign: "top" }
const card: React.CSSProperties = { background: "var(--hf-surface)", border: "1px solid var(--hf-border)", borderRadius: 12, padding: 14, marginBottom: 12 }
const field: React.CSSProperties = { padding: "7px 9px", border: "1px solid var(--hf-border)", borderRadius: 8, background: "var(--hf-surface)", color: "var(--hf-text)", fontSize: 13 }
const btn: React.CSSProperties = { padding: "7px 14px", borderRadius: 8, border: "none", background: "var(--hf-brand)", color: "var(--hf-on-brand, #fff)", fontWeight: 700, fontSize: 12.5, cursor: "pointer" }
const ghost: React.CSSProperties = { ...btn, background: "var(--hf-surface-2, #eef2f6)", color: "var(--hf-text)" }
const row: React.CSSProperties = { display: "flex", gap: 10, flexWrap: "wrap", marginBottom: 10, alignItems: "flex-end" }
const L = ({ label, children }: { label: string; children: React.ReactNode }) => <div style={{ display: "flex", flexDirection: "column", gap: 3, fontSize: 11.5, color: "var(--hf-text-muted)" }}><span>{label}</span>{children}</div>
const chip = (tone: string): React.CSSProperties => ({ display: "inline-block", padding: "2px 8px", borderRadius: 999, fontSize: 11, fontWeight: 700,
  background: tone === "bad" ? "var(--hf-danger-bg, #fde8e8)" : tone === "warn" ? "var(--hf-warning-bg, #fff4d6)" : "var(--hf-surface-2, #eef2f6)",
  color: tone === "bad" ? "var(--hf-danger-text)" : tone === "warn" ? "var(--hf-warning-text, #8a5a00)" : "var(--hf-text-muted)" })
const nameOf = (d: Option) => `${d.firstName ?? ""} ${d.lastName ?? ""}`.trim()

function CaptureForm({ vehicles, drivers, onDone }: { vehicles: Option[]; drivers: Option[]; onDone: () => void }) {
  const [f, setF] = useState(emptyFine())
  const [error, setError] = useState<string | null>(null)
  const key = useIdempotencyKey()
  const set = (k: keyof ReturnType<typeof emptyFine>, v: string | boolean) => { setF(p => ({ ...p, [k]: v })); setError(null) }
  const save = useMutation({
    mutationFn: () => apiClient.post("/api/v1/fleet/fines", fineBody(f), key.config()),
    onSuccess: () => { key.renew(); onDone() }, onError: e => { key.afterError(e); setError(errorOf(e)) },
  })
  const problem = fineProblem(f)
  const inp = (label: string, k: "noticeNumber" | "authority" | "offence" | "location" | "penalty" | "discounted" | "notes", w = 170, type = "text") =>
    <L label={label}><input aria-label={label} type={type} step="any" style={{ ...field, width: w }} value={f[k]} onChange={e => set(k, e.target.value)} /></L>
  return (
    <div style={card}>
      <h3 style={{ marginTop: 0 }}>Capture a fine</h3>
      <div style={row}>
        <L label="Vehicle *"><select aria-label="Vehicle" style={field} value={f.vehicleId} onChange={e => set("vehicleId", e.target.value)}><option value="">Vehicle…</option>{vehicles.map(v => <option key={v.id} value={v.id}>{v.registration}</option>)}</select></L>
        {inp("Notice number *", "noticeNumber")}{inp("Issued by", "authority", 200)}
        <label style={{ fontSize: 13, paddingBottom: 8 }}><input type="checkbox" aria-label="AARTO notice" checked={f.aarto} onChange={e => set("aarto", e.target.checked)} /> AARTO notice</label>
      </div>
      <div style={row}>
        {inp("What was the offence? *", "offence", 280)}
        <L label="When *"><input aria-label="When it happened" type="datetime-local" style={field} value={f.offenceAt} onChange={e => set("offenceAt", e.target.value)} /></L>
        {inp("Where", "location", 220)}
      </div>
      <div style={row}>
        {inp("Fine (R) *", "penalty", 120, "number")}{inp("Discounted amount (R)", "discounted", 150, "number")}
        <L label="Notice served on *"><input aria-label="Notice served on" type="date" style={field} value={f.servedOn} onChange={e => set("servedOn", e.target.value)} /></L>
        <L label="Driver"><select aria-label="Driver" style={field} value={f.driverId} onChange={e => set("driverId", e.target.value)}><option value="">Find from the trip log</option>{drivers.filter(d => d.firstName).map(d => <option key={d.id} value={d.id}>{nameOf(d)}</option>)}</select></L>
      </div>
      {error && <div role="alert" style={{ color: "var(--hf-danger-text)", fontSize: 12.5 }}>{error}</div>}
      <button type="button" style={{ ...btn, opacity: problem || save.isPending ? 0.5 : 1 }} disabled={!!problem || save.isPending} onClick={() => save.mutate()}>Save fine</button>
      {problem && <span style={{ marginLeft: 10, fontSize: 12, color: "var(--hf-text-muted)" }}>{problem}</span>}
    </div>
  )
}

type Mode = null | "nominate" | "pay" | "cancel" | "stage" | "driver" | "recover"

function FineActions({ fine, drivers, onChanged }: { fine: Fine; drivers: Option[]; onChanged: () => void }) {
  const a = actionsFor(fine)
  const [mode, setMode] = useState<Mode>(null)
  const [error, setError] = useState<string | null>(null)
  const [driverId, setDriverId] = useState(""), [reference, setReference] = useState(""), [amount, setAmount] = useState(""), [reason, setReason] = useState("")
  const [stage, setStage] = useState(nextStages(fine.stage)[0] ?? ""), [fees, setFees] = useState(""), [recovered, setRecovered] = useState("")
  const base = `/api/v1/fleet/fines/${fine.id}`
  const run = useMutation({
    mutationFn: (req: () => Promise<unknown>) => req(),
    onSuccess: () => { setMode(null); setError(null); setAmount(""); setReason(""); setReference(""); onChanged() }, onError: e => setError(errorOf(e)),
  })
  const go = (req: () => Promise<unknown>) => { setError(null); run.mutate(req) }
  const num = (v: string) => (v.trim() === "" ? null : Number(v))
  const bad = (v: string) => v.trim() !== "" && !(Number(v) > 0)
  return (
    <div style={{ ...card, background: "var(--hf-surface-2, #f6f8fa)", marginTop: 6 }} aria-label={`Actions for ${fine.noticeNumber}`}>
      <div style={{ display: "flex", gap: 6, flexWrap: "wrap", marginBottom: 8 }}>
        {a.nominate && <button type="button" style={ghost} onClick={() => setMode("nominate")}>Nominate driver</button>}
        {a.pay && <button type="button" style={ghost} onClick={() => setMode("pay")}>Record payment</button>}
        {a.representation && <button type="button" style={ghost} onClick={() => go(() => apiClient.post(`${base}/representation`))}>Representation lodged</button>}
        {a.reopen && <button type="button" style={ghost} onClick={() => go(() => apiClient.post(`${base}/reopen`))}>Refused, reopen</button>}
        {a.stage && nextStages(fine.stage).length > 0 && <button type="button" style={ghost} onClick={() => setMode("stage")}>Courtesy letter or order received</button>}
        {a.setDriver && <button type="button" style={ghost} onClick={() => setMode("driver")}>Change driver</button>}
        {a.recovery && <button type="button" style={ghost} onClick={() => setMode("recover")}>Recover from driver</button>}
        {a.cancel && <button type="button" style={ghost} onClick={() => setMode("cancel")}>Cancel fine</button>}
      </div>
      {mode === "nominate" && (
        <div style={row}>
          <L label="Driver *"><select aria-label="Nominate driver" style={field} value={driverId} onChange={e => setDriverId(e.target.value)}><option value="">Choose…</option>{drivers.filter(d => d.firstName).map(d => <option key={d.id} value={d.id}>{nameOf(d)}</option>)}</select></L>
          <L label="Reference from the authority"><input aria-label="Nomination reference" style={field} value={reference} onChange={e => setReference(e.target.value)} /></L>
          <button type="button" style={{ ...btn, opacity: driverId ? 1 : 0.5 }} disabled={!driverId || run.isPending} onClick={() => go(() => apiClient.post(`${base}/nominate`, { driverId, reference: reference.trim() || null }))}>Nominate</button>
          {fine.daysLeft !== null && fine.daysLeft < 0 && <span role="status" style={{ fontSize: 12, color: "var(--hf-danger-text)" }}>The 32 days have passed. The authority may refuse the nomination.</span>}
        </div>)}
      {mode === "pay" && (
        <div style={row}>
          <L label={`Amount paid (R). Leave blank for ${rand(fine.amountDueToday)}`}><input aria-label="Amount paid" type="number" min="0" step="any" style={field} value={amount} onChange={e => setAmount(e.target.value)} /></L>
          <button type="button" style={{ ...btn, opacity: bad(amount) ? 0.5 : 1 }} disabled={bad(amount) || run.isPending} onClick={() => go(() => apiClient.post(`${base}/pay`, { amount: num(amount) }))}>Mark as paid</button>
        </div>)}
      {mode === "stage" && (
        <div style={row}>
          <L label="Received"><select aria-label="New stage" style={field} value={stage} onChange={e => setStage(e.target.value)}>{nextStages(fine.stage).map(s => <option key={s} value={s}>{STAGE_LABEL[s]}</option>)}</select></L>
          <L label="Extra fee on it (R)"><input aria-label="Extra fee" type="number" min="0" step="any" style={{ ...field, width: 120 }} value={fees} onChange={e => setFees(e.target.value)} /></L>
          <button type="button" style={btn} disabled={run.isPending || !stage} onClick={() => go(() => apiClient.post(`${base}/stage`, { stage, fees: num(fees) ?? 0 }))}>Save</button>
        </div>)}
      {mode === "driver" && (
        <div style={row}>
          <L label="Driver"><select aria-label="Set driver" style={field} value={driverId} onChange={e => setDriverId(e.target.value)}><option value="">Choose…</option>{drivers.filter(d => d.firstName).map(d => <option key={d.id} value={d.id}>{nameOf(d)}</option>)}</select></L>
          <button type="button" style={{ ...btn, opacity: driverId ? 1 : 0.5 }} disabled={!driverId || run.isPending} onClick={() => go(() => apiClient.put(`${base}/driver`, { driverId }))}>Set driver</button>
        </div>)}
      {mode === "cancel" && (
        <div style={row}>
          <L label="Why is it cancelled? *"><input aria-label="Cancel reason" style={{ ...field, width: 320 }} value={reason} onChange={e => setReason(e.target.value)} /></L>
          <button type="button" style={{ ...btn, opacity: reason.trim().length >= 3 ? 1 : 0.5 }} disabled={reason.trim().length < 3 || run.isPending} onClick={() => go(() => apiClient.post(`${base}/cancel`, { reason: reason.trim() }))}>Cancel fine</button>
        </div>)}
      {mode === "recover" && (
        <div style={row}>
          <label style={{ fontSize: 13, paddingBottom: 8 }}><input type="checkbox" aria-label="Recover from driver" checked={fine.recoverFromDriver} readOnly /> The driver repays this fine</label>
          {!fine.recoverFromDriver && <button type="button" style={btn} disabled={run.isPending} onClick={() => go(() => apiClient.put(`${base}/recovery`, { recover: true }))}>Mark as recoverable</button>}
          {fine.recoverFromDriver && <button type="button" style={ghost} disabled={run.isPending} onClick={() => go(() => apiClient.put(`${base}/recovery`, { recover: false }))}>Stop recovering</button>}
          {fine.recoverFromDriver && fine.status === "PAID" && <>
            <L label="Amount recovered so far (R)"><input aria-label="Amount recovered" type="number" min="0" step="any" style={{ ...field, width: 150 }} value={recovered} onChange={e => setRecovered(e.target.value)} /></L>
            <button type="button" style={{ ...btn, opacity: recovered && !bad(recovered) ? 1 : 0.5 }} disabled={!recovered || bad(recovered) || run.isPending} onClick={() => go(() => apiClient.put(`${base}/recovery`, { recover: true, recoveredAmount: num(recovered) }))}>Save recovered</button></>}
          <span style={{ fontSize: 12, color: "var(--hf-text-muted)" }}>The payroll deduction itself is made in HR.</span>
        </div>)}
      {error && <div role="alert" style={{ color: "var(--hf-danger-text)", fontSize: 12.5 }}>{error}</div>}
    </div>
  )
}

export default function FinesTab() {
  const qc = useQueryClient()
  const canManage = useFleetCan("incident")
  const [status, setStatus] = useState("")
  const [showForm, setShowForm] = useState(false)
  const [openId, setOpenId] = useState<string | null>(null)
  const { data: fines = [], isLoading, isError, refetch } = useQuery<Fine[]>({
    queryKey: ["fleet", "fines", status],
    queryFn: async () => (await fetchAllPages<Fine>(u => apiClient.get(u), `/api/v1/fleet/fines${status ? `?status=${status}` : ""}`)).items,
  })
  const view = useListView(fines, f => [f.noticeNumber, f.registration, f.driverName, f.offence, f.location, f.authority].filter(Boolean).join(" "))
  const { data: vehicles = [] } = useQuery<Option[]>({ queryKey: ["fleet", "vehicle-options"], enabled: canManage, queryFn: async () => (await fetchAllPages<Option>(u => apiClient.get(u), "/api/v1/fleet/vehicles")).items })
  const { data: drivers = [] } = useQuery<Option[]>({ queryKey: ["fleet-drivers"], enabled: canManage, queryFn: async () => (await fetchAllPages<Option>(u => apiClient.get(u), "/api/v1/fleet/drivers")).items })
  const refresh = () => qc.invalidateQueries({ queryKey: ["fleet", "fines"] })
  const urgent = fines.filter(f => (f.status === "OPEN" || f.status === "REPRESENTATION") && (f.urgency === "SOON" || f.urgency === "LAST_DAY"))
  const owing = fines.filter(f => f.status === "OPEN" || f.status === "REPRESENTATION").reduce((s, f) => s + (f.amountDueToday ?? 0), 0)

  return (
    <div>
      <div style={{ display: "flex", gap: 10, alignItems: "center", marginBottom: 12, flexWrap: "wrap" }}>
        <SearchBox label="Search fines" placeholder="Search notice, vehicle, driver or offence" value={view.search} onChange={view.setSearch} />
        <select aria-label="Filter by status" style={field} value={status} onChange={e => { setStatus(e.target.value); view.setPage(0) }}>
          <option value="">All fines</option>{FINE_STATUSES.map(s => <option key={s} value={s}>{STATUS_LABEL[s]}</option>)}
        </select>
        {canManage && <button type="button" style={btn} onClick={() => setShowForm(s => !s)}>{showForm ? "Cancel" : "Capture a fine"}</button>}
      </div>
      {showForm && <CaptureForm vehicles={vehicles} drivers={drivers} onDone={() => { setShowForm(false); refresh() }} />}
      {urgent.length > 0 && (
        <div role="status" style={{ ...card, borderColor: "var(--hf-danger-text)", fontSize: 13 }}>
          <strong>{urgent.length} {urgent.length === 1 ? "fine has" : "fines have"} 7 days or less left</strong> to pay at the discount or name the driver: {urgent.map(f => f.noticeNumber).join(", ")}.
        </div>)}
      {fines.length > 0 && <p style={{ fontSize: 13, color: "var(--hf-text-muted)", margin: "0 0 10px" }}>Owing today on open fines: <strong aria-label="Owing today">{rand(owing)}</strong></p>}
      {isLoading && <p>Loading…</p>}
      {isError && <div role="alert">Couldn't load fines. <button type="button" onClick={() => refetch()}>Try again</button></div>}
      {!isLoading && !isError && fines.length === 0 && <p style={{ color: "var(--hf-text-muted)" }}>No fines on record.</p>}
      {fines.length > 0 && view.shown.length === 0 && <p style={{ color: "var(--hf-text-muted)" }}>No fines match.</p>}
      {view.shown.length > 0 && (
        <table style={{ width: "100%", borderCollapse: "collapse" }}>
          <thead><tr><th style={th}>Notice</th><th style={th}>Vehicle and driver</th><th style={th}>Offence</th><th style={th}>Status</th><th style={th}>Owing today</th><th style={th}>Time left</th><th style={th} /></tr></thead>
          <tbody>{view.paged.rows.map(f => (<Fragment key={f.id}>
            <tr aria-label={f.noticeNumber} style={{ borderTop: "1px solid var(--hf-border-subtle)" }}>
              <td style={td}><strong>{f.noticeNumber}</strong><div style={{ fontSize: 11, color: "var(--hf-text-faint)" }}>{f.aarto ? STAGE_LABEL[f.stage] : "Not AARTO"}{f.authority ? ` · ${f.authority}` : ""}</div></td>
              <td style={td}><VehicleLink vehicleId={f.vehicleId} registration={f.registration} /><div style={{ fontSize: 11, color: "var(--hf-text-faint)" }}>{f.driverName ? `${f.driverName} (${SOURCE_LABEL[f.driverSource] ?? f.driverSource})` : "Driver not known"}</div></td>
              <td style={td}>{f.offence}<div style={{ fontSize: 11, color: "var(--hf-text-faint)" }}>{new Date(f.offenceAt).toLocaleDateString("en-ZA")}{f.location ? ` · ${f.location}` : ""}</div></td>
              <td style={td}><span style={chip("none")}>{STATUS_LABEL[f.status] ?? f.status}</span>{f.status === "NOMINATED" && f.nominatedName && <div style={{ fontSize: 11, color: "var(--hf-text-faint)" }}>{f.nominatedName}</div>}{f.recoverFromDriver && <div style={{ fontSize: 11, color: "var(--hf-text-faint)" }}>Driver repays</div>}</td>
              <td style={td}>{f.status === "PAID" ? <>Paid {rand(f.paidAmount)}</> : rand(f.amountDueToday)}{f.status === "OPEN" && f.discountedAmount !== null && f.amountDueToday === f.discountedAmount && <div style={{ fontSize: 11, color: "var(--hf-text-faint)" }}>Discount applies</div>}</td>
              <td style={td}>{(f.status === "OPEN" || f.status === "REPRESENTATION") && deadlineText(f) ? <span style={chip(urgencyTone(f.urgency))}>{deadlineText(f)}</span> : "—"}</td>
              <td style={td}>{canManage && f.nextStatuses.length + (f.status === "PAID" ? 1 : 0) > 0 && <button type="button" style={ghost} aria-label={`Open ${f.noticeNumber}`} onClick={() => setOpenId(openId === f.id ? null : f.id)}>{openId === f.id ? "Hide" : "Actions"}</button>}</td>
            </tr>
            {openId === f.id && canManage && <tr><td colSpan={7}><FineActions fine={f} drivers={drivers} onChanged={refresh} /></td></tr>}
          </Fragment>))}</tbody>
        </table>
      )}
      <Pager paged={view.paged} onPage={view.setPage} />
    </div>
  )
}
