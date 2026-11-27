// An employee's own view: payslips, tax certificate copies, leave, and bank details.
import { useEffect, useState } from "react"
import { payrollBureauPortalApi } from "../../api/payrollBureauPortal.api"
import type { MyAccess, MyBank, MyCertificate, MyPayslip } from "../../types/payEmployeeAccess.types"
import type { ClientLeave } from "../../types/payLeave.types"
import { LEAVE_STATUS_LABEL, fmtDays } from "../payroll-bureau/leaveHelpers"
import { bankFormProblem, releasePeriodLabel } from "../payroll-bureau/selfServiceHelpers"
import { color, radius, space } from "../accountant-portal/portal-theme"

const fmtD = (d: unknown) => (d ? new Date(d as string).toLocaleDateString("en-ZA", { day: "numeric", month: "short", year: "numeric" }) : "—")
const fmtR = (n: unknown) => `R ${Number(n ?? 0).toLocaleString("en-ZA", { minimumFractionDigits: 2 })}`
const message = (e: unknown, fallback: string) => (e as { response?: { data?: { message?: string } } }).response?.data?.message ?? fallback
const input: React.CSSProperties = { width: "100%", padding: "8px 10px", border: `1.5px solid ${color.border}`, borderRadius: 6, fontSize: 13, boxSizing: "border-box", background: color.surface, color: color.ink }
const button: React.CSSProperties = { padding: "8px 14px", background: color.navy, color: "var(--hf-text-on-solid)", border: "none", borderRadius: 6, fontSize: 13, fontWeight: 700, cursor: "pointer" }
const ghost: React.CSSProperties = { padding: "6px 12px", background: color.surface, color: color.navyText, border: `1px solid ${color.navy}`, borderRadius: 6, fontSize: 12.5, fontWeight: 700, cursor: "pointer" }
const th: React.CSSProperties = { textAlign: "left", padding: "8px 10px", fontSize: 12, color: color.muted, fontWeight: 600, borderBottom: `1px solid ${color.border}` }
const td: React.CSSProperties = { padding: "8px 10px", fontSize: 13, color: color.ink, borderBottom: `1px solid ${color.border}` }
const alertBox: React.CSSProperties = { color: color.redText, fontSize: 13, marginBottom: 8 }

function save(blob: Blob, name: string) {
  const url = window.URL.createObjectURL(blob)
  const a = document.createElement("a")
  a.href = url; a.download = name; a.click()
  window.URL.revokeObjectURL(url)
}

type TabKey = "payslips" | "certificates" | "leave" | "bank"
const TABS: [TabKey, string][] = [["payslips", "Payslips"], ["certificates", "Tax certificates"], ["leave", "Leave"], ["bank", "Bank details"]]

export function EmployeePortal() {
  const [accesses, setAccesses] = useState<MyAccess[] | null>(null)
  const [accessId, setAccessId] = useState("")
  const [tab, setTab] = useState<TabKey>("payslips")
  useEffect(() => {
    payrollBureauPortalApi.getMyAccesses().then(a => { setAccesses(a); if (a.length > 0) setAccessId(a[0].accessId) }).catch(() => setAccesses([]))
  }, [])

  if (accesses === null) return <div style={{ color: color.muted, fontSize: 13 }}>Loading…</div>
  if (accesses.length === 0) return <div style={{ color: color.muted, fontSize: 14 }}>You don't have employee access yet. Ask your employer to send you an invite.</div>
  const current = accesses.find(a => a.accessId === accessId) ?? accesses[0]

  return (
    <div>
      <h1 style={{ fontSize: 22, fontWeight: 800, color: color.ink, margin: 0 }}>{current.employeeName}</h1>
      {accesses.length > 1
        ? <label style={{ fontSize: 12.5, color: color.muted }}>Employer{" "}
            <select aria-label="Employer" style={{ ...input, width: "auto" }} value={current.accessId} onChange={e => setAccessId(e.target.value)}>
              {accesses.map(a => <option key={a.accessId} value={a.accessId}>{a.employerName}</option>)}
            </select>
          </label>
        : <div style={{ fontSize: 13.5, color: color.muted }}>{current.employerName}</div>}
      <div style={{ display: "flex", gap: 6, margin: `${space(5)} 0 ${space(4)}`, flexWrap: "wrap" }}>
        {TABS.map(([k, label]) => (
          <button key={k} onClick={() => setTab(k)} aria-pressed={tab === k}
            style={{ ...ghost, background: tab === k ? color.navy : color.surface, color: tab === k ? "var(--hf-text-on-solid)" : color.navyText }}>{label}</button>
        ))}
      </div>
      {tab === "payslips" && <Payslips key={current.accessId} accessId={current.accessId} />}
      {tab === "certificates" && <Certificates key={current.accessId} accessId={current.accessId} />}
      {tab === "leave" && <Leave key={current.accessId} accessId={current.accessId} />}
      {tab === "bank" && <Bank key={current.accessId} accessId={current.accessId} />}
    </div>
  )
}

function Payslips({ accessId }: { accessId: string }) {
  const [loaded, setLoaded] = useState<{ rows?: MyPayslip[]; error?: string } | null>(null)
  const [error, setError] = useState("")
  useEffect(() => {
    payrollBureauPortalApi.getMyPayslips(accessId).then(rows => setLoaded({ rows })).catch(e => setLoaded({ error: message(e, "Could not load your payslips") }))
  }, [accessId])
  if (!loaded) return <div style={{ color: color.muted, fontSize: 13 }}>Loading…</div>
  if (loaded.error || !loaded.rows) return <div style={alertBox}>{loaded.error}</div>
  if (loaded.rows.length === 0) return <div style={{ color: color.muted, fontSize: 13.5 }}>No payslips yet. They appear here once a pay run is final.</div>
  return (
    <div>
      {error && <div role="alert" style={alertBox}>{error}</div>}
      <table style={{ width: "100%", borderCollapse: "collapse" }}>
        <thead><tr><th style={th}>Period</th><th style={th}>Paid</th><th style={th}>Net pay</th><th style={th}></th></tr></thead>
        <tbody>
          {loaded.rows.map(p => (
            <tr key={p.payslipId}>
              <td style={td}>{fmtD(p.periodStart)} to {fmtD(p.periodEnd)}</td>
              <td style={td}>{fmtD(p.payDate)}</td>
              <td style={td}>{fmtR(p.net)}</td>
              <td style={td}><button style={ghost} onClick={async () => {
                setError("")
                try { save(await payrollBureauPortalApi.downloadMyPayslip(accessId, p.payslipId), `payslip-${p.runNumber}.pdf`) } catch (e) { setError(message(e, "Could not download the payslip")) }
              }}>Download</button></td>
            </tr>
          ))}
        </tbody>
      </table>
    </div>
  )
}

function Certificates({ accessId }: { accessId: string }) {
  const [loaded, setLoaded] = useState<{ rows?: MyCertificate[]; error?: string } | null>(null)
  const [error, setError] = useState("")
  useEffect(() => {
    payrollBureauPortalApi.getMyCertificates(accessId).then(rows => setLoaded({ rows })).catch(e => setLoaded({ error: message(e, "Could not load your certificates") }))
  }, [accessId])
  if (!loaded) return <div style={{ color: color.muted, fontSize: 13 }}>Loading…</div>
  if (loaded.error || !loaded.rows) return <div style={alertBox}>{loaded.error}</div>
  if (loaded.rows.length === 0) return <div style={{ color: color.muted, fontSize: 13.5 }}>Your employer has not made any tax certificates available yet.</div>
  return (
    <div>
      <p style={{ fontSize: 12.5, color: color.muted, marginTop: 0 }}>These are copies for your records. Your employer files the certificates with SARS.</p>
      {error && <div role="alert" style={alertBox}>{error}</div>}
      <table style={{ width: "100%", borderCollapse: "collapse" }}>
        <thead><tr><th style={th}>Certificate</th><th style={th}>Type</th><th style={th}></th></tr></thead>
        <tbody>
          {loaded.rows.map(c => (
            <tr key={`${c.period}-${c.taxYear}`}>
              <td style={td}>{releasePeriodLabel(c.period, c.taxYear)}</td>
              <td style={td}>{c.type}</td>
              <td style={td}><button style={ghost} onClick={async () => {
                setError("")
                try { save(await payrollBureauPortalApi.downloadMyCertificate(accessId, c.period, c.taxYear), `${c.type}-${c.taxYear}.pdf`) } catch (e) { setError(message(e, "Could not download the certificate")) }
              }}>Download</button></td>
            </tr>
          ))}
        </tbody>
      </table>
    </div>
  )
}

function Leave({ accessId }: { accessId: string }) {
  const [version, setVersion] = useState(0)
  const [loaded, setLoaded] = useState<{ version: number; data?: ClientLeave; error?: string } | null>(null)
  const [error, setError] = useState("")
  const [form, setForm] = useState({ leaveTypeId: "", startDate: "", endDate: "", note: "" })
  const [busy, setBusy] = useState(false)
  useEffect(() => {
    payrollBureauPortalApi.getMyOwnLeave(accessId).then(data => setLoaded({ version, data })).catch(e => setLoaded({ version, error: message(e, "Could not load your leave") }))
  }, [accessId, version])
  const cur = loaded?.version === version ? loaded : null
  if (!cur) return <div style={{ color: color.muted, fontSize: 13 }}>Loading…</div>
  if (cur.error || !cur.data) return <div style={alertBox}>{cur.error}</div>
  const d = cur.data
  const problem = !form.leaveTypeId ? "Choose the kind of leave." : !form.startDate || !form.endDate ? "Say the first and last day of the leave." : form.endDate < form.startDate ? "The last day cannot be before the first day." : null
  const send = async () => {
    setBusy(true); setError("")
    try {
      await payrollBureauPortalApi.askMyLeave(accessId, { leaveTypeId: form.leaveTypeId, startDate: form.startDate, endDate: form.endDate, note: form.note.trim() || undefined })
      setForm({ leaveTypeId: "", startDate: "", endDate: "", note: "" }); setVersion(v => v + 1)
    } catch (e) { setError(message(e, "Could not send the request")) } finally { setBusy(false) }
  }
  return (
    <div>
      <h3 style={{ fontSize: 14, margin: "0 0 6px" }}>Balances</h3>
      <table style={{ width: "100%", borderCollapse: "collapse", marginBottom: space(5) }}>
        <thead><tr><th style={th}>Leave</th><th style={th}>Taken</th><th style={th}>Waiting</th><th style={th}>Balance</th></tr></thead>
        <tbody>
          {d.balances.map(b => <tr key={b.leaveTypeId}><td style={td}>{b.leaveTypeName}</td><td style={td}>{b.taken}</td><td style={td}>{b.pending}</td><td style={td}>{b.balance}</td></tr>)}
        </tbody>
      </table>

      <h3 style={{ fontSize: 14, margin: "0 0 6px" }}>Ask for leave</h3>
      <div style={{ display: "grid", gridTemplateColumns: "repeat(auto-fit, minmax(150px, 1fr))", gap: 8, marginBottom: 8 }}>
        <select aria-label="Kind of leave" style={input} value={form.leaveTypeId} onChange={e => setForm({ ...form, leaveTypeId: e.target.value })}>
          <option value="">Kind of leave…</option>
          {d.types.map(t => <option key={t.id} value={t.id}>{t.name}</option>)}
        </select>
        <input aria-label="First day" type="date" style={input} value={form.startDate} onChange={e => setForm({ ...form, startDate: e.target.value })} />
        <input aria-label="Last day" type="date" style={input} value={form.endDate} onChange={e => setForm({ ...form, endDate: e.target.value })} />
      </div>
      <input aria-label="Note" placeholder="Note (optional)" style={{ ...input, marginBottom: 8 }} value={form.note} onChange={e => setForm({ ...form, note: e.target.value })} />
      {error && <div role="alert" style={alertBox}>{error}</div>}
      <button style={{ ...button, opacity: problem || busy ? 0.6 : 1 }} disabled={busy} onClick={() => { if (problem) setError(problem); else send() }}>Send request</button>

      <h3 style={{ fontSize: 14, margin: `${space(6)} 0 6px` }}>My requests</h3>
      {d.requests.length === 0 ? <div style={{ color: color.muted, fontSize: 13 }}>You haven't asked for any leave.</div> : (
        <table style={{ width: "100%", borderCollapse: "collapse" }}>
          <tbody>
            {d.requests.map(r => (
              <tr key={r.id}>
                <td style={td}>{r.leaveTypeName}<div style={{ fontSize: 11.5, color: color.muted }}>{fmtD(r.startDate)} to {fmtD(r.endDate)}</div></td>
                <td style={td}>{fmtDays(r.days)}</td>
                <td style={td}>{LEAVE_STATUS_LABEL[r.status]}{r.decisionNote ? <div style={{ fontSize: 11.5, color: color.muted }}>{r.decisionNote}</div> : null}</td>
                <td style={td}>{r.status === "REQUESTED" && <button style={ghost} onClick={async () => {
                  setError("")
                  try { await payrollBureauPortalApi.withdrawMyLeave(accessId, r.id); setVersion(v => v + 1) } catch (e) { setError(message(e, "Could not withdraw the request")) }
                }}>Withdraw</button>}</td>
              </tr>
            ))}
          </tbody>
        </table>
      )}
    </div>
  )
}

function Bank({ accessId }: { accessId: string }) {
  const [version, setVersion] = useState(0)
  const [loaded, setLoaded] = useState<{ version: number; data?: MyBank; error?: string } | null>(null)
  const [form, setForm] = useState({ bankName: "", accountNumber: "", branchCode: "" })
  const [error, setError] = useState("")
  const [busy, setBusy] = useState(false)
  useEffect(() => {
    payrollBureauPortalApi.getMyBank(accessId).then(data => setLoaded({ version, data })).catch(e => setLoaded({ version, error: message(e, "Could not load your bank details") }))
  }, [accessId, version])
  const cur = loaded?.version === version ? loaded : null
  if (!cur) return <div style={{ color: color.muted, fontSize: 13 }}>Loading…</div>
  if (cur.error || !cur.data) return <div style={alertBox}>{cur.error}</div>
  const b = cur.data
  const send = async () => {
    const problem = bankFormProblem(form)
    if (problem) { setError(problem); return }
    setBusy(true); setError("")
    try {
      await payrollBureauPortalApi.askMyBankChange(accessId, { bankName: form.bankName.trim(), accountNumber: form.accountNumber.trim(), branchCode: form.branchCode.trim() })
      setForm({ bankName: "", accountNumber: "", branchCode: "" }); setVersion(v => v + 1)
    } catch (e) { setError(message(e, "Could not send the change")) } finally { setBusy(false) }
  }
  return (
    <div style={{ maxWidth: 420 }}>
      <div style={{ fontSize: 13.5, color: color.ink, marginBottom: space(4) }}>
        {b.bankName ? <>Paid into {b.bankName}, account {b.accountMasked}, branch {b.branchCode}.</> : "No bank details are on file."}
      </div>
      {b.changePending ? (
        <div style={{ fontSize: 13.5, color: color.muted, padding: space(3), border: `1px solid ${color.border}`, borderRadius: radius.sm }}>
          Your change is waiting to be checked{b.changeRequestedAt ? ` (asked ${fmtD(b.changeRequestedAt)})` : ""}. Your pay keeps going to the account above until it is approved.
        </div>
      ) : (
        <>
          <h3 style={{ fontSize: 14, margin: "0 0 6px" }}>Change my bank details</h3>
          <p style={{ fontSize: 12.5, color: color.muted, margin: "0 0 8px" }}>A person at the bureau checks the change before it takes effect.</p>
          <input aria-label="Bank name" placeholder="Bank name" style={{ ...input, marginBottom: 8 }} value={form.bankName} onChange={e => setForm({ ...form, bankName: e.target.value })} />
          <input aria-label="Account number" placeholder="Account number" inputMode="numeric" autoComplete="off" style={{ ...input, marginBottom: 8 }} value={form.accountNumber} onChange={e => setForm({ ...form, accountNumber: e.target.value })} />
          <input aria-label="Branch code" placeholder="Branch code" inputMode="numeric" style={{ ...input, marginBottom: 8 }} value={form.branchCode} onChange={e => setForm({ ...form, branchCode: e.target.value })} />
          {error && <div role="alert" style={alertBox}>{error}</div>}
          <button style={{ ...button, opacity: busy ? 0.6 : 1 }} disabled={busy} onClick={send}>Send for checking</button>
        </>
      )}
    </div>
  )
}
