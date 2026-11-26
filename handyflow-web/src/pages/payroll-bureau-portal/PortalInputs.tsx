// The client's monthly inputs: overtime and other pay items, new starters, leavers, and salary or bank changes.
import { useEffect, useState } from "react"
import { payrollBureauPortalApi } from "../../api/payrollBureauPortal.api"
import type { InputPeriod, InputPeriodDetail, InputOptions, InputLineType, AddInputLine } from "../../types/payInputs.types"
import { LINE_TYPES, describeLine, typeLabel, num } from "../payroll-bureau/inputHelpers"
import { color, radius, space } from "../accountant-portal/portal-theme"

const fmtD = (d: unknown) => (d ? new Date(d as string).toLocaleDateString("en-ZA", { day: "numeric", month: "short", year: "numeric" }) : "—")
const message = (e: unknown, fallback: string) => (e as { response?: { data?: { message?: string } } }).response?.data?.message ?? fallback
const input: React.CSSProperties = { width: "100%", padding: "8px 10px", border: `1.5px solid ${color.border}`, borderRadius: 6, fontSize: 13, boxSizing: "border-box", background: color.surface, color: color.ink }
const button: React.CSSProperties = { padding: "8px 14px", background: color.navy, color: "var(--hf-text-on-solid)", border: "none", borderRadius: 6, fontSize: 13, fontWeight: 700, cursor: "pointer" }
const ghost: React.CSSProperties = { padding: "7px 12px", background: color.surface, color: color.navyText, border: `1px solid ${color.navy}`, borderRadius: 6, fontSize: 12.5, fontWeight: 700, cursor: "pointer" }

const STATUS_TEXT: Record<string, string> = { OPEN: "Open for your input", SUBMITTED: "Sent to your bureau", CLOSED: "Closed" }

export function PortalInputs({ clientId }: { clientId: string }) {
  const [loaded, setLoaded] = useState<{ periods?: InputPeriod[]; error?: string } | null>(null)
  const [version, setVersion] = useState(0)
  const [openId, setOpenId] = useState<string | null>(null)
  useEffect(() => {
    payrollBureauPortalApi.getInputPeriods(clientId).then(periods => setLoaded({ periods })).catch(e => setLoaded({ error: message(e, "Could not load your pay periods") }))
  }, [clientId, version])
  const reload = () => setVersion(v => v + 1)

  if (!loaded) return <div style={{ color: color.muted, fontSize: 13 }}>Loading…</div>
  if (loaded.error) return <div style={{ color: color.redText, fontSize: 13 }}>{loaded.error}</div>
  const periods = loaded.periods ?? []
  if (periods.length === 0) return <div style={{ color: color.muted, fontSize: 13 }}>Nothing to send yet. Your bureau opens a pay period here when it is time to send your payroll changes.</div>
  return (
    <div style={{ display: "flex", flexDirection: "column", gap: space(2.5) }}>
      {periods.map(p => (
        <div key={p.id} style={{ background: color.surface, border: `1px solid ${color.border}`, borderRadius: radius.md }}>
          <button onClick={() => setOpenId(openId === p.id ? null : p.id)} aria-expanded={openId === p.id}
            style={{ width: "100%", textAlign: "left" as const, padding: `${space(4)} ${space(5)}`, background: "none", border: "none", cursor: "pointer", display: "flex", justifyContent: "space-between", gap: 12 }}>
            <span>
              <span style={{ fontWeight: 700, fontSize: 14.5, color: color.ink }}>{fmtD(p.periodStart)} to {fmtD(p.periodEnd)}</span>
              <span style={{ display: "block", fontSize: 12.5, color: color.faint }}>
                Pay date {fmtD(p.payDate)}{p.cutoffDate ? ` · send by ${fmtD(p.cutoffDate)}` : ""}
              </span>
            </span>
            <span style={{ textAlign: "right" as const, fontSize: 12.5 }}>
              <span style={{ display: "block", fontWeight: 700, color: p.status === "OPEN" ? color.navyText : color.muted }}>{STATUS_TEXT[p.status]}</span>
              <span style={{ color: color.faint }}>{p.lines} line{p.lines === 1 ? "" : "s"}</span>
            </span>
          </button>
          {openId === p.id && <PeriodEditor key={p.id} clientId={clientId} periodId={p.id} onChanged={reload} />}
        </div>
      ))}
    </div>
  )
}

function PeriodEditor({ clientId, periodId, onChanged }: { clientId: string; periodId: string; onChanged: () => void }) {
  const [detail, setDetail] = useState<InputPeriodDetail | null>(null)
  const [options, setOptions] = useState<InputOptions | null>(null)
  const [error, setError] = useState("")
  const [busy, setBusy] = useState(false)
  const [notes, setNotes] = useState<string | null>(null)

  useEffect(() => {
    Promise.all([payrollBureauPortalApi.getInputPeriod(clientId, periodId), payrollBureauPortalApi.getInputOptions(clientId)])
      .then(([d, o]) => { setDetail(d); setOptions(o) }).catch(e => setError(message(e, "Could not load this period")))
  }, [clientId, periodId])

  const run = async (fn: () => Promise<InputPeriodDetail>) => {
    setBusy(true); setError("")
    try { const d = await fn(); setDetail(d); setNotes(null); onChanged() } catch (e) { setError(message(e, "That did not work")) } finally { setBusy(false) }
  }

  if (error && !detail) return <div style={{ padding: space(5), color: color.redText, fontSize: 13 }}>{error}</div>
  if (!detail || !options) return <div style={{ padding: space(5), color: color.muted, fontSize: 13 }}>Loading…</div>
  const p = detail.period
  return (
    <div style={{ borderTop: `1px solid ${color.borderLight}`, padding: space(5), display: "grid", gap: space(4) }}>
      {error && <div style={{ color: color.redText, fontSize: 13 }}>{error}</div>}
      {detail.lines.length === 0 ? <div style={{ color: color.muted, fontSize: 13 }}>No lines yet.</div> : (
        <ul style={{ listStyle: "none", margin: 0, padding: 0, display: "grid", gap: 8 }}>
          {detail.lines.map(l => (
            <li key={l.id} style={{ display: "flex", justifyContent: "space-between", gap: 12, fontSize: 13, color: color.ink }}>
              <span>
                <b>{typeLabel(l.type)}.</b> {describeLine(l)}
                {l.status === "ACCEPTED" && <span style={{ color: color.greenText }}> · Accepted</span>}
                {l.status === "REJECTED" && <span style={{ color: color.redText }}> · Rejected: {l.rejectReason}</span>}
              </span>
              {p.editable && l.status === "PENDING" && <button style={ghost} disabled={busy} onClick={() => run(() => payrollBureauPortalApi.removeInputLine(clientId, periodId, l.id))}>Remove</button>}
            </li>
          ))}
        </ul>
      )}
      {p.editable && <AddLine options={options} busy={busy} onAdd={body => run(() => payrollBureauPortalApi.addInputLine(clientId, periodId, body))} />}
      <div>
        <label style={{ fontSize: 12.5, fontWeight: 700, color: color.slate }}>Notes for your consultant</label>
        <textarea aria-label="Notes for your consultant" rows={3} maxLength={1000} disabled={!p.editable} value={notes ?? p.notes ?? ""}
          onChange={e => setNotes(e.target.value)} style={{ ...input, marginTop: 4, resize: "vertical" as const }} />
        {p.editable && notes !== null && <button style={{ ...ghost, marginTop: 6 }} disabled={busy} onClick={() => run(() => payrollBureauPortalApi.setInputNotes(clientId, periodId, notes))}>Save notes</button>}
      </div>
      <div style={{ display: "flex", gap: 10, alignItems: "center", flexWrap: "wrap" as const }}>
        {p.status === "OPEN" && p.editable && (
          <button style={button} disabled={busy} onClick={() => run(() => payrollBureauPortalApi.submitInputs(clientId, periodId))}>
            {detail.lines.length === 0 ? "Send: nothing to change this period" : "Send to my bureau"}
          </button>
        )}
        {p.status === "OPEN" && !p.editable && <span style={{ fontSize: 13, color: color.amberText }}>The cut-off has passed. Ask your consultant to extend it.</span>}
        {p.status === "SUBMITTED" && (
          <>
            <span style={{ fontSize: 13, color: color.muted }}>Sent {fmtD(p.submittedAt)}. {p.pending} waiting, {p.accepted} accepted, {p.rejected} rejected.</span>
            <button style={ghost} disabled={busy} onClick={() => run(() => payrollBureauPortalApi.reopenInputs(clientId, periodId))}>Take back to edit</button>
          </>
        )}
      </div>
    </div>
  )
}

function AddLine({ options, busy, onAdd }: { options: InputOptions; busy: boolean; onAdd: (body: AddInputLine) => void }) {
  const [type, setType] = useState<InputLineType>("VARIABLE_PAY")
  const [f, setF] = useState<Record<string, string>>({})
  const set = (k: string) => (e: React.ChangeEvent<HTMLInputElement | HTMLSelectElement>) => setF(prev => ({ ...prev, [k]: e.target.value }))
  const text = (k: string, label: string, props: React.InputHTMLAttributes<HTMLInputElement> = {}) => (
    <label style={{ fontSize: 12.5, color: color.slate, display: "grid", gap: 3 }}>{label}<input aria-label={label} value={f[k] ?? ""} onChange={set(k)} style={input} {...props} /></label>
  )
  const employee = (
    <label style={{ fontSize: 12.5, color: color.slate, display: "grid", gap: 3 }}>Employee
      <select aria-label="Employee" value={f.employeeId ?? ""} onChange={set("employeeId")} style={input}>
        <option value="">Choose…</option>{options.employees.map(o => <option key={o.id} value={o.id}>{o.name}{o.code ? ` (${o.code})` : ""}</option>)}
      </select>
    </label>
  )
  const submit = () => {
    const body: AddInputLine = { type, employeeId: f.employeeId || null, note: f.note || null }
    if (type === "VARIABLE_PAY") { body.componentId = f.componentId || null; body.amount = num(f.amount ?? "") }
    if (type === "STARTER") Object.assign(body, { firstName: f.firstName, lastName: f.lastName, idNumber: f.idNumber || null, taxNumber: f.taxNumber || null, startDate: f.startDate || null, grossSalary: num(f.grossSalary ?? ""), bankName: f.bankName || null, bankAccountNumber: f.bankAccountNumber || null, bankBranchCode: f.bankBranchCode || null })
    if (type === "LEAVER") body.endDate = f.endDate || null
    if (type === "CHANGE") Object.assign(body, { grossSalary: num(f.grossSalary ?? ""), bankName: f.bankName || null, bankAccountNumber: f.bankAccountNumber || null, bankBranchCode: f.bankBranchCode || null })
    onAdd(body); setF({})
  }
  return (
    <div style={{ background: color.canvas, borderRadius: radius.sm, padding: space(4), display: "grid", gap: space(3) }}>
      <label style={{ fontSize: 12.5, color: color.slate, display: "grid", gap: 3 }}>Add to this period
        <select aria-label="What are you sending" value={type} onChange={e => { setType(e.target.value as InputLineType); setF({}) }} style={input}>
          {LINE_TYPES.map(t => <option key={t.id} value={t.id}>{t.label}</option>)}
        </select>
      </label>
      <div style={{ display: "grid", gridTemplateColumns: "repeat(auto-fit, minmax(190px, 1fr))", gap: space(3) }}>
        {type === "VARIABLE_PAY" && <>
          {employee}
          <label style={{ fontSize: 12.5, color: color.slate, display: "grid", gap: 3 }}>Pay item
            <select aria-label="Pay item" value={f.componentId ?? ""} onChange={set("componentId")} style={input}>
              <option value="">Choose…</option>{options.components.map(o => <option key={o.id} value={o.id}>{o.name}</option>)}
            </select>
          </label>
          {text("amount", "Amount (rand)", { inputMode: "decimal" })}
          {text("note", "Note", { maxLength: 200 })}
        </>}
        {type === "STARTER" && <>
          {text("firstName", "First name")}{text("lastName", "Surname")}{text("idNumber", "ID number")}{text("taxNumber", "Tax number")}
          {text("startDate", "Start date", { type: "date" })}{text("grossSalary", "Monthly gross salary (rand)", { inputMode: "decimal" })}
          {text("bankName", "Bank")}{text("bankAccountNumber", "Account number")}{text("bankBranchCode", "Branch code")}
        </>}
        {type === "LEAVER" && <>{employee}{text("endDate", "Last day of work", { type: "date" })}{text("note", "Reason", { maxLength: 200 })}</>}
        {type === "CHANGE" && <>
          {employee}{text("grossSalary", "New monthly gross salary (rand)", { inputMode: "decimal" })}
          {text("bankName", "New bank")}{text("bankAccountNumber", "New account number")}{text("bankBranchCode", "New branch code")}
        </>}
      </div>
      <div><button style={button} disabled={busy} onClick={submit}>Add line</button></div>
    </div>
  )
}
