// Leave for clients' employees: decide requests, enter requests, see balances, adjust balances, set leave types per client.
import { useEffect, useState } from "react"
import { payrollBureauApi } from "../../api/payrollBureau.api"
import type { ClientLeave, LeaveRequest } from "../../types/payLeave.types"
import type { PayClient } from "../../types/payrollBureau.types"
import { Table, Empty, ErrorBox, StatusBadge, Modal } from "./ui"
import { INK, MUTED, inputStyle, btnPrimary, btnSecondary, btnLink, rowStyle, cellStyle, pageTitle, fmtD } from "./uiStyles"
import { LEAVE_STATUS_LABEL, filterLeave, fmtDays, leaveFormProblem, adjustProblem, type LeaveFilter } from "./leaveHelpers"

const message = (e: unknown, fallback: string) => (e as { response?: { data?: { message?: string } } }).response?.data?.message ?? fallback
const warn = "var(--hf-warning-text)"
const badge = (s: LeaveRequest["status"]) => (s === "REQUESTED" ? "PENDING" : s === "APPROVED" ? "FINALISED" : s === "REJECTED" ? "REVERSED" : "CANCELLED")

export function BureauLeavePage() {
  const [version, setVersion] = useState(0)
  const [loaded, setLoaded] = useState<{ version: number; data?: LeaveRequest[]; error?: string } | null>(null)
  const [filter, setFilter] = useState<LeaveFilter>("waiting")
  const [clients, setClients] = useState<PayClient[] | null>(null)
  const [clientId, setClientId] = useState("")
  const [error, setError] = useState("")
  useEffect(() => {
    payrollBureauApi.getLeaveRequests()
      .then(data => setLoaded({ version, data }))
      .catch(e => setLoaded({ version, error: message(e, "Could not load the leave requests") }))
  }, [version])
  useEffect(() => { payrollBureauApi.getClients(0, 200).then(r => setClients(r.content)).catch(() => setClients([])) }, [])
  const cur = loaded?.version === version ? loaded : null
  const reload = () => setVersion(v => v + 1)
  const items = cur?.data ? filterLeave(cur.data, filter) : []
  const ask = (title: string) => window.prompt(title)?.trim() || null
  const act = async (fn: () => Promise<unknown>, fallback: string) => {
    setError("")
    try { await fn(); reload() } catch (e) { setError(message(e, fallback)) }
  }
  const approve = (r: LeaveRequest) => {
    let note: string | undefined
    if (r.overBalance) {
      const n = ask("This is more than the employee's balance. Why is it allowed?")
      if (!n) return
      note = n
    }
    act(() => payrollBureauApi.approveLeave(r.id, note), "Could not approve")
  }

  return (
    <div>
      <h1 style={pageTitle}>Leave</h1>
      <p style={{ margin: "4px 0 16px", fontSize: 13, color: MUTED }}>
        Leave is counted in working days: Monday to Friday, less public holidays. The default leave types follow a simplified reading of the Basic Conditions of Employment Act; check them and change them per client.
        Leave does not change pay.
      </p>
      {!cur ? <Empty text="Loading…" /> : cur.error || !cur.data ? <ErrorBox text={cur.error ?? "Could not load the leave requests"} /> : (
        <>
          <label style={{ fontSize: 12, color: MUTED, display: "block", marginBottom: 12 }}>Show{" "}
            <select aria-label="Show" value={filter} onChange={e => setFilter(e.target.value as LeaveFilter)} style={{ ...inputStyle, width: "auto" }}>
              <option value="waiting">Waiting for a decision</option>
              <option value="all">All requests</option>
            </select>
          </label>
          {error && <div role="alert" style={{ color: "var(--hf-danger-text)", marginBottom: 8 }}>{error}</div>}
          {items.length === 0 ? <Empty text="No leave requests to show." /> : (
            <Table headers={["Employee", "Leave", "Days", "Status", ""]}>
              {items.map(r => (
                <tr key={r.id} style={rowStyle}>
                  <td style={cellStyle}>{r.employeeName}<div style={{ fontSize: 11.5, color: MUTED }}>{r.clientName}</div></td>
                  <td style={cellStyle}>{r.leaveTypeName}<div style={{ fontSize: 11.5, color: MUTED }}>{fmtD(r.startDate)} to {fmtD(r.endDate)}</div></td>
                  <td style={cellStyle}>{fmtDays(r.days)}{r.overBalance && <div style={{ fontSize: 12, color: warn }}>More than the balance</div>}</td>
                  <td style={cellStyle}>
                    <StatusBadge status={badge(r.status)} /> <span style={{ fontSize: 12 }}>{LEAVE_STATUS_LABEL[r.status]}</span>
                    <div style={{ fontSize: 11.5, color: MUTED }}>
                      {r.source === "PORTAL" ? "Asked by the client" : r.source === "EMPLOYEE" ? "Asked by the employee" : `Entered by ${r.requestedByName ?? "the bureau"}`}
                      {r.decidedAt ? ` · ${r.decidedByName ?? ""} ${fmtD(r.decidedAt)}${r.decisionNote ? `: ${r.decisionNote}` : ""}` : ""}
                    </div>
                    {r.note && <div style={{ fontSize: 11.5, color: MUTED }}>{r.note}</div>}
                  </td>
                  <td style={cellStyle}>
                    {r.status === "REQUESTED" && <>
                      <button style={btnLink} onClick={() => approve(r)}>Approve</button>{" "}
                      <button style={btnLink} onClick={() => { const n = ask("Why is this rejected?"); if (n) act(() => payrollBureauApi.rejectLeave(r.id, n), "Could not reject") }}>Reject</button>{" "}
                    </>}
                    {(r.status === "REQUESTED" || r.status === "APPROVED") &&
                      <button style={btnLink} onClick={() => { const n = ask("Why is this cancelled?"); if (n) act(() => payrollBureauApi.cancelLeave(r.id, n), "Could not cancel") }}>Cancel</button>}
                  </td>
                </tr>
              ))}
            </Table>
          )}
          <h2 style={{ ...pageTitle, fontSize: 16, marginTop: 28 }}>Balances and leave types</h2>
          <label style={{ fontSize: 12, color: MUTED, display: "block", margin: "8px 0 12px" }}>Client{" "}
            <select aria-label="Client" value={clientId} onChange={e => setClientId(e.target.value)} style={{ ...inputStyle, width: "auto" }}>
              <option value="">{clients === null ? "Loading…" : "Choose a client…"}</option>
              {(clients ?? []).map(c => <option key={c.id} value={c.id}>{c.tradingName}</option>)}
            </select>
          </label>
          {clientId && <ClientPanel key={clientId} clientId={clientId} onChanged={reload} />}
        </>
      )}
    </div>
  )
}

function ClientPanel({ clientId, onChanged }: { clientId: string; onChanged: () => void }) {
  const [version, setVersion] = useState(0)
  const [loaded, setLoaded] = useState<{ version: number; data?: ClientLeave; error?: string } | null>(null)
  const [dialog, setDialog] = useState<"request" | "adjust" | "type" | null>(null)
  useEffect(() => {
    payrollBureauApi.getClientLeave(clientId)
      .then(data => setLoaded({ version, data }))
      .catch(e => setLoaded({ version, error: message(e, "Could not load this client's leave") }))
  }, [clientId, version])
  const cur = loaded?.version === version ? loaded : null
  const done = () => { setDialog(null); setVersion(v => v + 1); onChanged() }
  if (!cur) return <Empty text="Loading…" />
  if (cur.error || !cur.data) return <ErrorBox text={cur.error ?? "Could not load this client's leave"} />
  const d = cur.data
  return (
    <div>
      <div style={{ display: "flex", gap: 8, marginBottom: 12 }}>
        <button style={btnPrimary} onClick={() => setDialog("request")}>Enter leave</button>
        <button style={btnSecondary} onClick={() => setDialog("adjust")}>Adjust a balance</button>
        <button style={btnSecondary} onClick={() => setDialog("type")}>Add or change a leave type</button>
      </div>
      {d.balances.length === 0 ? <Empty text="This client has no active employees." /> : (
        <Table headers={["Employee", "Leave", "Earned", "Adjusted", "Taken", "Waiting", "Balance"]}>
          {d.balances.map(b => (
            <tr key={b.employeeId + b.leaveTypeId} style={rowStyle}>
              <td style={cellStyle}>{b.employeeName}</td>
              <td style={cellStyle}>{b.leaveTypeName}</td>
              <td style={cellStyle}>{b.accrued}</td>
              <td style={cellStyle}>{b.adjustments}</td>
              <td style={cellStyle}>{b.taken}</td>
              <td style={cellStyle}>{b.pending}</td>
              <td style={{ ...cellStyle, fontWeight: 700, color: b.balance < 0 ? warn : INK }}>{b.balance}</td>
            </tr>
          ))}
        </Table>
      )}
      <div style={{ fontSize: 12, color: MUTED, marginTop: 8 }}>
        Types: {d.types.map(t => `${t.name} ${t.daysPerYear} a year${t.paid ? "" : " (unpaid)"}`).join(" · ")}
      </div>
      {dialog === "request" && <RequestDialog clientId={clientId} data={d} onClose={() => setDialog(null)} onDone={done} />}
      {dialog === "adjust" && <AdjustDialog clientId={clientId} data={d} onClose={() => setDialog(null)} onDone={done} />}
      {dialog === "type" && <TypeDialog clientId={clientId} data={d} onClose={() => setDialog(null)} onDone={done} />}
    </div>
  )
}

function RequestDialog({ clientId, data, onClose, onDone }: { clientId: string; data: ClientLeave; onClose: () => void; onDone: () => void }) {
  const [employeeId, setEmployeeId] = useState("")
  const [leaveTypeId, setLeaveTypeId] = useState("")
  const [startDate, setStartDate] = useState("")
  const [endDate, setEndDate] = useState("")
  const [note, setNote] = useState("")
  const [busy, setBusy] = useState(false)
  const [error, setError] = useState("")
  const problem = leaveFormProblem({ employeeId, leaveTypeId, startDate, endDate })
  const save = async () => {
    setBusy(true); setError("")
    try { await payrollBureauApi.createLeaveRequest(clientId, { employeeId, leaveTypeId, startDate, endDate, note: note.trim() || undefined }); onDone() }
    catch (e) { setError(message(e, "Could not enter the leave")) }
    finally { setBusy(false) }
  }
  return (
    <Modal title="Enter leave" onClose={onClose}>
      <div style={{ display: "grid", gap: 10, fontSize: 13, color: INK }}>
        <label>Employee
          <select aria-label="Employee" style={inputStyle} value={employeeId} onChange={e => setEmployeeId(e.target.value)}>
            <option value="">Choose the employee…</option>
            {data.employees.map(e => <option key={e.id} value={e.id}>{e.name}</option>)}
          </select>
        </label>
        <label>Kind of leave
          <select aria-label="Kind of leave" style={inputStyle} value={leaveTypeId} onChange={e => setLeaveTypeId(e.target.value)}>
            <option value="">Choose…</option>
            {data.types.map(t => <option key={t.id} value={t.id}>{t.name}</option>)}
          </select>
        </label>
        <label>First day<input aria-label="First day" type="date" style={inputStyle} value={startDate} onChange={e => setStartDate(e.target.value)} /></label>
        <label>Last day<input aria-label="Last day" type="date" style={inputStyle} value={endDate} onChange={e => setEndDate(e.target.value)} /></label>
        <label>Note (optional)<input aria-label="Note" style={inputStyle} maxLength={500} value={note} onChange={e => setNote(e.target.value)} /></label>
        {error && <div role="alert" style={{ color: "var(--hf-danger-text)" }}>{error}</div>}
        <div style={{ display: "flex", gap: 8 }}>
          <button style={btnPrimary} disabled={busy || !!problem} onClick={save}>Enter leave</button>
          <button style={btnSecondary} onClick={onClose}>Cancel</button>
        </div>
        {problem && <div style={{ color: MUTED, fontSize: 12 }}>{problem}</div>}
      </div>
    </Modal>
  )
}

function AdjustDialog({ clientId, data, onClose, onDone }: { clientId: string; data: ClientLeave; onClose: () => void; onDone: () => void }) {
  const [employeeId, setEmployeeId] = useState("")
  const [leaveTypeId, setLeaveTypeId] = useState("")
  const [days, setDays] = useState("")
  const [reason, setReason] = useState("")
  const [busy, setBusy] = useState(false)
  const [error, setError] = useState("")
  const problem = adjustProblem({ employeeId, leaveTypeId, days, reason })
  const save = async () => {
    setBusy(true); setError("")
    try { await payrollBureauApi.adjustLeave(clientId, { employeeId, leaveTypeId, days: Number(days), reason: reason.trim() }); onDone() }
    catch (e) { setError(message(e, "Could not adjust the balance")) }
    finally { setBusy(false) }
  }
  return (
    <Modal title="Adjust a balance" onClose={onClose}>
      <div style={{ display: "grid", gap: 10, fontSize: 13, color: INK }}>
        <div style={{ color: MUTED, fontSize: 12 }}>Use this for opening balances from the old system, and for corrections. Every adjustment is kept with its reason.</div>
        <label>Employee
          <select aria-label="Employee" style={inputStyle} value={employeeId} onChange={e => setEmployeeId(e.target.value)}>
            <option value="">Choose the employee…</option>
            {data.employees.map(e => <option key={e.id} value={e.id}>{e.name}</option>)}
          </select>
        </label>
        <label>Kind of leave
          <select aria-label="Kind of leave" style={inputStyle} value={leaveTypeId} onChange={e => setLeaveTypeId(e.target.value)}>
            <option value="">Choose…</option>
            {data.types.map(t => <option key={t.id} value={t.id}>{t.name}</option>)}
          </select>
        </label>
        <label>Days to add (a minus number takes days off)<input aria-label="Days" style={inputStyle} inputMode="decimal" value={days} onChange={e => setDays(e.target.value)} /></label>
        <label>Reason<input aria-label="Reason" style={inputStyle} maxLength={500} value={reason} onChange={e => setReason(e.target.value)} /></label>
        {error && <div role="alert" style={{ color: "var(--hf-danger-text)" }}>{error}</div>}
        <div style={{ display: "flex", gap: 8 }}>
          <button style={btnPrimary} disabled={busy || !!problem} onClick={save}>Save adjustment</button>
          <button style={btnSecondary} onClick={onClose}>Cancel</button>
        </div>
        {problem && <div style={{ color: MUTED, fontSize: 12 }}>{problem}</div>}
      </div>
    </Modal>
  )
}

function TypeDialog({ clientId, data, onClose, onDone }: { clientId: string; data: ClientLeave; onClose: () => void; onDone: () => void }) {
  const [code, setCode] = useState("")
  const [name, setName] = useState("")
  const [daysPerYear, setDaysPerYear] = useState("")
  const [paid, setPaid] = useState(true)
  const [busy, setBusy] = useState(false)
  const [error, setError] = useState("")
  const pick = (id: string) => {
    const t = data.types.find(x => x.id === id)
    if (t) { setCode(t.code); setName(t.name); setDaysPerYear(String(t.daysPerYear)); setPaid(t.paid) }
  }
  const n = Number(daysPerYear)
  const problem = !/^[A-Za-z0-9_]{2,20}$/.test(code.trim()) ? "The code is 2 to 20 letters, numbers or underscores."
    : name.trim().length < 2 ? "Give it a name."
    : !daysPerYear.trim() || Number.isNaN(n) || n < 0 || n > 60 ? "Days a year must be between 0 and 60." : null
  const save = async () => {
    setBusy(true); setError("")
    try { await payrollBureauApi.saveLeaveType(clientId, { code: code.trim().toUpperCase(), name: name.trim(), daysPerYear: n, paid }); onDone() }
    catch (e) { setError(message(e, "Could not save the leave type")) }
    finally { setBusy(false) }
  }
  return (
    <Modal title="Leave type" onClose={onClose}>
      <div style={{ display: "grid", gap: 10, fontSize: 13, color: INK }}>
        <label>Change an existing type
          <select aria-label="Existing type" style={inputStyle} defaultValue="" onChange={e => pick(e.target.value)}>
            <option value="">Or add a new one below…</option>
            {data.types.map(t => <option key={t.id} value={t.id}>{t.name}</option>)}
          </select>
        </label>
        <label>Code<input aria-label="Code" style={inputStyle} value={code} onChange={e => setCode(e.target.value)} /></label>
        <label>Name<input aria-label="Name" style={inputStyle} value={name} onChange={e => setName(e.target.value)} /></label>
        <label>Days earned a year<input aria-label="Days a year" style={inputStyle} inputMode="decimal" value={daysPerYear} onChange={e => setDaysPerYear(e.target.value)} /></label>
        <label style={{ display: "flex", gap: 8 }}><input aria-label="Paid" type="checkbox" checked={paid} onChange={e => setPaid(e.target.checked)} />Paid leave (recorded only; it does not change pay)</label>
        {error && <div role="alert" style={{ color: "var(--hf-danger-text)" }}>{error}</div>}
        <div style={{ display: "flex", gap: 8 }}>
          <button style={btnPrimary} disabled={busy || !!problem} onClick={save}>Save leave type</button>
          <button style={btnSecondary} onClick={onClose}>Cancel</button>
        </div>
        {problem && <div style={{ color: MUTED, fontSize: 12 }}>{problem}</div>}
      </div>
    </Modal>
  )
}
