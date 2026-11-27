// The client's leave: balances for each employee, requests and their decisions, and asking for leave.
import { useEffect, useState } from "react"
import { payrollBureauPortalApi } from "../../api/payrollBureauPortal.api"
import type { ClientLeave } from "../../types/payLeave.types"
import { LEAVE_STATUS_LABEL, fmtDays, leaveFormProblem } from "../payroll-bureau/leaveHelpers"
import { color, radius, space } from "../accountant-portal/portal-theme"

const fmtD = (d: unknown) => (d ? new Date(d as string).toLocaleDateString("en-ZA", { day: "numeric", month: "short", year: "numeric" }) : "—")
const message = (e: unknown, fallback: string) => (e as { response?: { data?: { message?: string } } }).response?.data?.message ?? fallback
const input: React.CSSProperties = { width: "100%", padding: "8px 10px", border: `1.5px solid ${color.border}`, borderRadius: 6, fontSize: 13, boxSizing: "border-box", background: color.surface, color: color.ink }
const button: React.CSSProperties = { padding: "8px 14px", background: color.navy, color: "var(--hf-text-on-solid)", border: "none", borderRadius: 6, fontSize: 13, fontWeight: 700, cursor: "pointer" }
const ghost: React.CSSProperties = { padding: "7px 12px", background: color.surface, color: color.navyText, border: `1px solid ${color.navy}`, borderRadius: 6, fontSize: 12.5, fontWeight: 700, cursor: "pointer" }
const th: React.CSSProperties = { textAlign: "left", padding: "8px 10px", fontSize: 12, color: color.muted, fontWeight: 600, borderBottom: `1px solid ${color.border}` }
const td: React.CSSProperties = { padding: "8px 10px", fontSize: 13, color: color.ink, borderBottom: `1px solid ${color.border}` }

export function PortalLeave({ clientId }: { clientId: string }) {
  const [version, setVersion] = useState(0)
  const [loaded, setLoaded] = useState<{ version: number; data?: ClientLeave; error?: string } | null>(null)
  const [error, setError] = useState("")
  const [form, setForm] = useState({ employeeId: "", leaveTypeId: "", startDate: "", endDate: "", note: "" })
  const [busy, setBusy] = useState(false)
  useEffect(() => {
    payrollBureauPortalApi.getMyLeave(clientId)
      .then(data => setLoaded({ version, data }))
      .catch(e => setLoaded({ version, error: message(e, "Could not load your leave") }))
  }, [clientId, version])
  const cur = loaded?.version === version ? loaded : null
  const reload = () => setVersion(v => v + 1)

  if (!cur) return <div style={{ color: color.muted, fontSize: 13 }}>Loading…</div>
  if (cur.error || !cur.data) return <div style={{ color: color.redText, fontSize: 13 }}>{cur.error ?? "Could not load your leave"}</div>
  const d = cur.data
  const problem = leaveFormProblem(form)
  const send = async () => {
    setBusy(true); setError("")
    try {
      await payrollBureauPortalApi.requestLeave(clientId, { ...form, note: form.note.trim() || undefined })
      setForm({ employeeId: "", leaveTypeId: "", startDate: "", endDate: "", note: "" })
      reload()
    } catch (e) { setError(message(e, "Could not send the request")) }
    finally { setBusy(false) }
  }
  const withdraw = async (id: string) => {
    setError("")
    try { await payrollBureauPortalApi.withdrawLeave(clientId, id); reload() } catch (e) { setError(message(e, "Could not withdraw the request")) }
  }
  const card: React.CSSProperties = { background: color.surface, border: `1px solid ${color.border}`, borderRadius: radius.md, padding: space(4) }

  return (
    <div style={{ display: "flex", flexDirection: "column", gap: space(4) }}>
      <div style={card}>
        <div style={{ fontWeight: 700, fontSize: 14.5, color: color.ink, marginBottom: space(2) }}>Ask for leave</div>
        <div style={{ display: "grid", gap: 10, maxWidth: 420 }}>
          <label style={{ fontSize: 13 }}>Employee
            <select aria-label="Employee" style={input} value={form.employeeId} onChange={e => setForm({ ...form, employeeId: e.target.value })}>
              <option value="">Choose the employee…</option>
              {d.employees.map(e => <option key={e.id} value={e.id}>{e.name}</option>)}
            </select>
          </label>
          <label style={{ fontSize: 13 }}>Kind of leave
            <select aria-label="Kind of leave" style={input} value={form.leaveTypeId} onChange={e => setForm({ ...form, leaveTypeId: e.target.value })}>
              <option value="">Choose…</option>
              {d.types.map(t => <option key={t.id} value={t.id}>{t.name}</option>)}
            </select>
          </label>
          <label style={{ fontSize: 13 }}>First day<input aria-label="First day" type="date" style={input} value={form.startDate} onChange={e => setForm({ ...form, startDate: e.target.value })} /></label>
          <label style={{ fontSize: 13 }}>Last day<input aria-label="Last day" type="date" style={input} value={form.endDate} onChange={e => setForm({ ...form, endDate: e.target.value })} /></label>
          <label style={{ fontSize: 13 }}>Note (optional)<input aria-label="Note" style={input} maxLength={500} value={form.note} onChange={e => setForm({ ...form, note: e.target.value })} /></label>
          <div><button style={button} disabled={busy || !!problem} onClick={send}>Send request</button></div>
          {problem && <div style={{ color: color.muted, fontSize: 12 }}>{problem}</div>}
          {error && <div role="alert" style={{ color: color.redText, fontSize: 13 }}>{error}</div>}
        </div>
      </div>

      <div style={card}>
        <div style={{ fontWeight: 700, fontSize: 14.5, color: color.ink, marginBottom: space(2) }}>Leave balances</div>
        {d.balances.length === 0 ? <div style={{ color: color.muted, fontSize: 13 }}>No employees yet.</div> : (
          <table style={{ width: "100%", borderCollapse: "collapse" }}>
            <thead><tr><th style={th}>Employee</th><th style={th}>Leave</th><th style={th}>Taken</th><th style={th}>Waiting</th><th style={th}>Balance</th></tr></thead>
            <tbody>
              {d.balances.map(b => (
                <tr key={b.employeeId + b.leaveTypeId}>
                  <td style={td}>{b.employeeName}</td><td style={td}>{b.leaveTypeName}</td><td style={td}>{b.taken}</td><td style={td}>{b.pending}</td>
                  <td style={{ ...td, fontWeight: 700 }}>{b.balance}</td>
                </tr>
              ))}
            </tbody>
          </table>
        )}
        <div style={{ fontSize: 12, color: color.faint, marginTop: space(2) }}>Leave is earned a month at a time. Days are working days: Monday to Friday, not public holidays.</div>
      </div>

      <div style={card}>
        <div style={{ fontWeight: 700, fontSize: 14.5, color: color.ink, marginBottom: space(2) }}>Requests</div>
        {d.requests.length === 0 ? <div style={{ color: color.muted, fontSize: 13 }}>No leave requests yet.</div> : (
          <div style={{ display: "grid", gap: space(2.5) }}>
            {d.requests.map(r => (
              <div key={r.id} style={{ display: "flex", justifyContent: "space-between", gap: 12, fontSize: 13, color: color.ink }}>
                <span>
                  <strong>{r.employeeName}</strong>: {r.leaveTypeName}, {fmtD(r.startDate)} to {fmtD(r.endDate)} ({fmtDays(r.days)})
                  {r.decisionNote && <span style={{ display: "block", color: color.muted, fontSize: 12 }}>{r.decisionNote}</span>}
                </span>
                <span style={{ textAlign: "right" }}>
                  <span style={{ fontWeight: 700 }}>{LEAVE_STATUS_LABEL[r.status]}</span>
                  {r.status === "REQUESTED" && r.source === "PORTAL" && <div><button style={ghost} onClick={() => withdraw(r.id)}>Withdraw</button></div>}
                </span>
              </div>
            ))}
          </div>
        )}
      </div>
    </div>
  )
}
