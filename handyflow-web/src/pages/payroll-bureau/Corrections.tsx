// Corrections: arrears to pay and overpayments to recover, approved by the client's reviewer and put on draft runs as pay items.
import { useEffect, useState } from "react"
import { payrollBureauApi } from "../../api/payrollBureau.api"
import type { Correction, CandidateRun, CorrectionKind } from "../../types/payCorrections.types"
import type { PayClient, PayEmployee } from "../../types/payrollBureau.types"
import { Table, Empty, ErrorBox, StatusBadge, Modal } from "./ui"
import { INK, MUTED, inputStyle, btnPrimary, btnSecondary, btnLink, rowStyle, cellStyle, pageTitle, fmtD, fmtR } from "./uiStyles"
import { STATUS_LABEL, filterCorrections, planInstalments, raiseProblem, type CorrectionFilter } from "./correctionHelpers"

const message = (e: unknown, fallback: string) => (e as { response?: { data?: { message?: string } } }).response?.data?.message ?? fallback
const warn = "var(--hf-warning-text)"

export function BureauCorrectionsPage() {
  const [version, setVersion] = useState(0)
  const [loaded, setLoaded] = useState<{ version: number; data?: Correction[]; error?: string } | null>(null)
  const [filter, setFilter] = useState<CorrectionFilter>("open")
  const [raising, setRaising] = useState(false)
  const [open, setOpen] = useState<string | null>(null)
  useEffect(() => {
    payrollBureauApi.getCorrections()
      .then(data => setLoaded({ version, data }))
      .catch(e => setLoaded({ version, error: message(e, "Could not load the corrections") }))
  }, [version])
  const cur = loaded?.version === version ? loaded : null
  const reload = () => setVersion(v => v + 1)
  const items = cur?.data ? filterCorrections(cur.data, filter) : []

  return (
    <div>
      <div style={{ display: "flex", justifyContent: "space-between", alignItems: "flex-start", gap: 12, marginBottom: 16 }}>
        <div>
          <h1 style={pageTitle}>Corrections</h1>
          <p style={{ margin: "4px 0 0", fontSize: 13, color: MUTED }}>
            Pay arrears, or recover an overpayment over one or more runs. The client's reviewer approves each correction, then each instalment is put on a draft pay run as a pay item.
          </p>
        </div>
        <button style={btnPrimary} onClick={() => setRaising(true)}>New correction</button>
      </div>
      {!cur ? <Empty text="Loading…" /> : cur.error || !cur.data ? <ErrorBox text={cur.error ?? "Could not load the corrections"} /> : (
        <>
          <label style={{ fontSize: 12, color: MUTED, display: "block", marginBottom: 12 }}>Show{" "}
            <select aria-label="Show" value={filter} onChange={e => setFilter(e.target.value as CorrectionFilter)} style={{ ...inputStyle, width: "auto" }}>
              <option value="open">Still open</option>
              <option value="all">All</option>
            </select>
          </label>
          {items.length === 0 ? <Empty text="No corrections to show." /> : (
            <Table headers={["Correction", "Employee", "Amount", "Status", ""]}>
              {items.map(c => (
                <FragmentRows key={c.id} c={c} expanded={open === c.id} onToggle={() => setOpen(open === c.id ? null : c.id)} onChanged={reload} />
              ))}
            </Table>
          )}
        </>
      )}
      {raising && <RaiseDialog onClose={() => setRaising(false)} onDone={() => { setRaising(false); reload() }} />}
    </div>
  )
}

function FragmentRows({ c, expanded, onToggle, onChanged }: { c: Correction; expanded: boolean; onToggle: () => void; onChanged: () => void }) {
  return (
    <>
      <tr style={rowStyle}>
        <td style={cellStyle}>{c.number}<div style={{ fontSize: 11.5, color: MUTED }}>{c.kind === "ARREARS" ? "Arrears to pay" : "Overpayment to recover"}</div></td>
        <td style={cellStyle}>{c.employeeName}<div style={{ fontSize: 11.5, color: MUTED }}>{c.clientName}</div></td>
        <td style={cellStyle}>{fmtR(c.totalAmount)}<div style={{ fontSize: 11.5, color: MUTED }}>{c.instalmentCount} run{c.instalmentCount === 1 ? "" : "s"}</div></td>
        <td style={cellStyle}>
          <StatusBadge status={c.status === "RAISED" ? "PENDING" : c.status === "APPROVED" ? "APPROVED" : c.status === "COMPLETED" ? "FINALISED" : c.status === "REJECTED" ? "REVERSED" : "CANCELLED"} />{" "}
          <span style={{ fontSize: 12 }}>{STATUS_LABEL[c.status]}</span>
          {c.warnings.length > 0 && <div style={{ fontSize: 12, color: warn }}>{c.warnings.length} warning{c.warnings.length === 1 ? "" : "s"}</div>}
        </td>
        <td style={cellStyle}><button style={btnLink} onClick={onToggle}>{expanded ? "Hide" : "Open"}</button></td>
      </tr>
      {expanded && <tr style={rowStyle}><td colSpan={5} style={{ ...cellStyle, background: "var(--hf-surface-muted)" }}><Detail c={c} onChanged={onChanged} /></td></tr>}
    </>
  )
}

function Detail({ c, onChanged }: { c: Correction; onChanged: () => void }) {
  const [error, setError] = useState("")
  const [runs, setRuns] = useState<CandidateRun[] | null>(null)
  const [runFor, setRunFor] = useState<Record<string, string>>({})
  const act = async (fn: () => Promise<unknown>, fallback: string) => {
    setError("")
    try { await fn(); onChanged() } catch (e) { setError(message(e, fallback)) }
  }
  useEffect(() => {
    if (c.status !== "APPROVED") return
    let alive = true
    payrollBureauApi.getCorrectionRuns(c.id).then(r => { if (alive) setRuns(r) }).catch(() => { if (alive) setRuns([]) })
    return () => { alive = false }
  }, [c.id, c.status, c.instalments])
  const ask = (title: string) => window.prompt(title)?.trim() || null
  const nextPlanned = c.instalments.find(i => i.status === "PLANNED")

  return (
    <div style={{ display: "grid", gap: 10, fontSize: 13, color: INK }}>
      <div>{c.reason}</div>
      <div style={{ color: MUTED, fontSize: 12 }}>
        Raised {fmtD(c.raisedAt)}{c.raisedByName ? ` by ${c.raisedByName}` : ""}
        {c.decidedAt && <> · {c.status === "REJECTED" ? "Rejected" : c.status === "CANCELLED" ? "Cancelled" : "Approved"} {fmtD(c.decidedAt)}{c.decidedByName ? ` by ${c.decidedByName}` : ""}{c.decisionNote ? `: ${c.decisionNote}` : ""}</>}
      </div>
      {c.warnings.map((w, i) => <div key={i} style={{ color: warn }}>{w}</div>)}
      <ul style={{ margin: 0, paddingLeft: 18, display: "grid", gap: 6 }}>
        {c.instalments.map(i => (
          <li key={i.id}>
            {i.sequence}. {fmtR(i.amount)} {i.status === "APPLIED" ? <>on {i.runNumber ?? "a run"} {i.runStatus && <span style={{ color: MUTED }}>({i.runStatus.toLowerCase()})</span>}</> : <span style={{ color: MUTED }}>not on a run yet</span>}
            {i.status === "APPLIED" && (i.runStatus === "DRAFT" || i.runStatus === "REVERSED") && (
              <button style={btnLink} onClick={() => act(() => payrollBureauApi.unapplyInstalment(i.id), "Could not take it off the run")}>Take off run</button>
            )}
            {c.status === "APPROVED" && nextPlanned?.id === i.id && (
              <span style={{ marginLeft: 8, display: "inline-flex", gap: 6 }}>
                <select aria-label={`Run for instalment ${i.sequence}`} style={{ ...inputStyle, width: "auto" }} value={runFor[i.id] ?? ""} onChange={e => setRunFor({ ...runFor, [i.id]: e.target.value })}>
                  <option value="">{runs === null ? "Loading runs…" : runs.length === 0 ? "No draft run" : "Choose a draft run…"}</option>
                  {(runs ?? []).map(r => <option key={r.runId} value={r.runId}>{r.runNumber} · pays {fmtD(r.payDate)}</option>)}
                </select>
                <button style={btnPrimary} disabled={!runFor[i.id]} onClick={() => act(() => payrollBureauApi.applyInstalment(i.id, runFor[i.id]), "Could not put it on the run")}>Put on run</button>
              </span>
            )}
          </li>
        ))}
      </ul>
      {error && <div role="alert" style={{ color: "var(--hf-danger-text)" }}>{error}</div>}
      <div style={{ display: "flex", gap: 8 }}>
        {c.status === "RAISED" && <>
          <button style={btnPrimary} onClick={() => act(() => payrollBureauApi.approveCorrection(c.id), "Could not approve")}>Approve</button>
          <button style={btnSecondary} onClick={() => { const n = ask("Why is this rejected?"); if (n) act(() => payrollBureauApi.rejectCorrection(c.id, n), "Could not reject") }}>Reject</button>
        </>}
        {(c.status === "RAISED" || c.status === "APPROVED") && (
          <button style={btnSecondary} onClick={() => { const n = ask("Why is this cancelled? Instalments already on runs stay there until taken off."); if (n) act(() => payrollBureauApi.cancelCorrection(c.id, n), "Could not cancel") }}>Cancel correction</button>
        )}
      </div>
    </div>
  )
}

function RaiseDialog({ onClose, onDone }: { onClose: () => void; onDone: () => void }) {
  const [clients, setClients] = useState<PayClient[] | null>(null)
  const [clientId, setClientId] = useState("")
  const [loadedFor, setLoadedFor] = useState<{ clientId: string; employees: PayEmployee[] } | null>(null)
  const [kind, setKind] = useState<CorrectionKind>("RECOVERY")
  const [employeeId, setEmployeeId] = useState("")
  const [amount, setAmount] = useState("")
  const [instalments, setInstalments] = useState(1)
  const [reason, setReason] = useState("")
  const [agreement, setAgreement] = useState(false)
  const [busy, setBusy] = useState(false)
  const [error, setError] = useState("")
  useEffect(() => { payrollBureauApi.getClients(0, 200).then(r => setClients(r.content)).catch(() => setClients([])) }, [])
  useEffect(() => {
    if (!clientId) return
    let alive = true
    payrollBureauApi.getEmployees(clientId).then(e => { if (alive) setLoadedFor({ clientId, employees: e }) }).catch(() => { if (alive) setLoadedFor({ clientId, employees: [] }) })
    return () => { alive = false }
  }, [clientId])
  const employees = loadedFor?.clientId === clientId ? loadedFor.employees : null
  const problem = !clientId ? "Choose the client." : raiseProblem({ employeeId, amount, instalments, reason })
  const plan = planInstalments(Number(amount), instalments)
  const save = async () => {
    setBusy(true); setError("")
    try { await payrollBureauApi.raiseCorrection(clientId, { employeeId, kind, amount: Number(amount), instalments, reason: reason.trim(), agreementOnFile: agreement }); onDone() }
    catch (e) { setError(message(e, "Could not raise the correction")) }
    finally { setBusy(false) }
  }
  return (
    <Modal title="New correction" onClose={onClose}>
      <div style={{ display: "grid", gap: 10, fontSize: 13, color: INK }}>
        <label>What happened
          <select aria-label="Kind" style={inputStyle} value={kind} onChange={e => setKind(e.target.value as CorrectionKind)}>
            <option value="RECOVERY">The employee was paid too much (recover it)</option>
            <option value="ARREARS">The employee was paid too little (pay arrears)</option>
          </select>
        </label>
        <label>Client
          <select aria-label="Client" style={inputStyle} value={clientId} onChange={e => { setClientId(e.target.value); setEmployeeId("") }}>
            <option value="">{clients === null ? "Loading…" : "Choose the client…"}</option>
            {(clients ?? []).map(c => <option key={c.id} value={c.id}>{c.tradingName}</option>)}
          </select>
        </label>
        <label>Employee
          <select aria-label="Employee" style={inputStyle} value={employeeId} disabled={!clientId} onChange={e => setEmployeeId(e.target.value)}>
            <option value="">{clientId && employees === null ? "Loading…" : "Choose the employee…"}</option>
            {(employees ?? []).map(e => <option key={e.id} value={e.id}>{e.fullName}</option>)}
          </select>
        </label>
        <label>Total amount (R)<input aria-label="Amount" style={inputStyle} inputMode="decimal" value={amount} onChange={e => setAmount(e.target.value)} /></label>
        <label>Spread over how many pay runs
          <input aria-label="Runs" type="number" min={1} max={12} style={inputStyle} value={instalments} onChange={e => setInstalments(Math.max(1, Math.min(12, Number(e.target.value) || 1)))} />
        </label>
        {plan.length > 1 && <div style={{ color: MUTED, fontSize: 12 }}>{plan.map(fmtR).join(" · ")}</div>}
        <label>What went wrong, and how the amount was worked out
          <textarea aria-label="Reason" style={{ ...inputStyle, minHeight: 60 }} maxLength={500} value={reason} onChange={e => setReason(e.target.value)} />
        </label>
        {kind === "RECOVERY" && (
          <label style={{ display: "flex", gap: 8, alignItems: "flex-start" }}>
            <input aria-label="Agreed in writing" type="checkbox" checked={agreement} onChange={e => setAgreement(e.target.checked)} />
            <span>The employee has agreed in writing to this deduction. Without it the reviewer is warned to check that the deduction is allowed.</span>
          </label>
        )}
        {error && <div role="alert" style={{ color: "var(--hf-danger-text)" }}>{error}</div>}
        <div style={{ display: "flex", gap: 8 }}>
          <button style={btnPrimary} disabled={busy || !!problem} onClick={save}>Raise correction</button>
          <button style={btnSecondary} onClick={onClose}>Cancel</button>
        </div>
        {problem && <div style={{ color: MUTED, fontSize: 12 }}>{problem}</div>}
      </div>
    </Modal>
  )
}
