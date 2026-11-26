// Payments: where each finalised run's bank file stands (made, sent to the bank, paid) and payments the bank returned.
import { useEffect, useState } from "react"
import { payrollBureauApi } from "../../api/payrollBureau.api"
import type { PaymentOverview, PaymentRow, RunPayments } from "../../types/payPayments.types"
import type { BureauView } from "./BureauDashboard"
import { Table, Empty, ErrorBox, StatusBadge, Modal } from "./ui"
import { INK, MUTED, inputStyle, btnPrimary, btnSecondary, btnLink, rowStyle, cellStyle, card, pageTitle, fmtD, fmtR } from "./uiStyles"
import { STATE_LABEL, filterPayments, groupByPayDate, referenceProblem, type PaymentFilter } from "./paymentHelpers"

const message = (e: unknown, fallback: string) => (e as { response?: { data?: { message?: string } } }).response?.data?.message ?? fallback
const today = () => new Date().toISOString().slice(0, 10)

export function BureauPaymentsPage({ go }: { go: (v: BureauView, client?: string, tab?: string) => void }) {
  const [version, setVersion] = useState(0)
  const [loaded, setLoaded] = useState<{ version: number; data?: PaymentOverview; error?: string } | null>(null)
  const [filter, setFilter] = useState<PaymentFilter>("attention")
  const [paying, setPaying] = useState<PaymentRow | null>(null)
  const [returns, setReturns] = useState<PaymentRow | null>(null)
  const [error, setError] = useState("")
  useEffect(() => {
    payrollBureauApi.getPayments()
      .then(data => setLoaded({ version, data }))
      .catch(e => setLoaded({ version, error: message(e, "Could not load the payments") }))
  }, [version])
  const cur = loaded?.version === version ? loaded : null
  const reload = () => setVersion(v => v + 1)
  const data = cur?.data

  const simple = async (fn: () => Promise<unknown>, fallback: string) => {
    setError("")
    try { await fn(); reload() } catch (e) { setError(message(e, fallback)) }
  }
  const unsend = (r: PaymentRow) => {
    const reason = window.prompt("Why is the file being taken back? Do this only if it was not sent to the bank after all.")
    if (reason && reason.trim() && r.fileId) simple(() => payrollBureauApi.unsendFile(r.fileId as string, reason.trim()), "Could not take the file back")
  }

  return (
    <div>
      <div style={{ marginBottom: 16 }}>
        <h1 style={pageTitle}>Payments</h1>
        <p style={{ margin: "4px 0 0", fontSize: 13, color: MUTED }}>
          Follow each finalised run's bank file to the bank. Someone other than the person who made the file marks it sent and confirms it paid, with the bank's reference. Record payments the bank returns until they are paid again.
        </p>
      </div>
      {!cur ? <Empty text="Loading…" /> : cur.error || !data ? <ErrorBox text={cur.error ?? "Could not load the payments"} /> : (
        <>
          <div style={{ display: "flex", gap: 12, flexWrap: "wrap" as const, marginBottom: 14 }}>
            <Count label="Overdue" value={data.overdue} />
            <Count label="No file yet" value={data.noFile} />
            <Count label="Not yet sent" value={data.made} />
            <Count label="With the bank" value={data.sent} />
            <Count label="Returned payments" value={data.openReturns} />
          </div>
          <label style={{ fontSize: 12, color: MUTED, display: "block", marginBottom: 12 }}>Show{" "}
            <select aria-label="Show" value={filter} onChange={e => setFilter(e.target.value as PaymentFilter)} style={{ ...inputStyle, width: "auto" }}>
              <option value="attention">Not yet paid, or with returns</option>
              <option value="all">All recent runs</option>
            </select>
          </label>
          {error && <div role="alert" style={{ color: "var(--hf-danger-text)", fontSize: 13, marginBottom: 10 }}>{error}</div>}
          {filterPayments(data.rows, filter).length === 0 ? <Empty text="Nothing to follow up. Every run is paid." /> : (
            <div style={{ display: "grid", gap: 16 }}>
              {groupByPayDate(filterPayments(data.rows, filter)).map(g => (
                <div key={g.payDate}>
                  <div style={{ fontSize: 13, fontWeight: 700, color: INK, marginBottom: 6 }}>Pay day {fmtD(g.payDate)} · {g.rows.length} run{g.rows.length === 1 ? "" : "s"} · {fmtR(g.total)}</div>
                  <Table headers={["Client", "Run", "Amount", "Status", ""]}>
                    {g.rows.map(r => (
                      <tr key={r.runId} style={rowStyle}>
                        <td style={cellStyle}>{r.clientName ?? "—"}<div style={{ fontSize: 11.5, color: MUTED }}>{r.consultantName ?? ""}</div></td>
                        <td style={cellStyle}>{r.runNumber}</td>
                        <td style={cellStyle}>{fmtR(r.fileTotal ?? r.totalNet)}{r.paymentCount != null && <div style={{ fontSize: 11.5, color: MUTED }}>{r.paymentCount} payments</div>}</td>
                        <td style={cellStyle}>
                          <StatusBadge status={r.state === "NO_FILE" ? "PENDING" : r.state === "PAID" ? "PAID" : r.state === "SENT" ? "SENT" : "DRAFT"} />{" "}
                          <span style={{ fontSize: 12 }}>{STATE_LABEL[r.state]}</span>
                          {r.overdue && <div style={{ fontSize: 12, color: "var(--hf-danger-text)" }}>Overdue</div>}
                          {r.state === "PAID" && <div style={{ fontSize: 11.5, color: MUTED }}>{fmtD(r.paidOn)} · {r.bankReference}</div>}
                          {r.openReturns > 0 && <div style={{ fontSize: 12, color: "var(--hf-warning-text)" }}>{r.openReturns} returned · {fmtR(r.openReturnedAmount)}</div>}
                        </td>
                        <td style={{ ...cellStyle, whiteSpace: "nowrap" as const }}>
                          {r.state === "NO_FILE" && <button style={btnLink} onClick={() => go("clients", r.clientId, "payruns")}>Make file</button>}
                          {r.state === "MADE" && r.fileId && <button style={btnLink} onClick={() => simple(() => payrollBureauApi.markFileSent(r.fileId as string), "Could not mark the file as sent")}>Mark sent</button>}
                          {r.state === "SENT" && <><button style={btnLink} onClick={() => setPaying(r)}>Confirm paid</button><button style={btnLink} onClick={() => unsend(r)}>Take back</button></>}
                          {(r.state === "SENT" || r.state === "PAID") && <button style={btnLink} onClick={() => setReturns(r)}>Returned payments</button>}
                        </td>
                      </tr>
                    ))}
                  </Table>
                </div>
              ))}
            </div>
          )}
        </>
      )}
      {paying && <PaidDialog row={paying} onClose={() => setPaying(null)} onDone={() => { setPaying(null); reload() }} />}
      {returns && <ReturnsDialog row={returns} onClose={() => { setReturns(null); reload() }} />}
    </div>
  )
}

function Count({ label, value }: { label: string; value: number }) {
  return <div style={{ ...card, padding: "10px 16px", minWidth: 110 }}><div style={{ fontSize: 22, fontWeight: 800, color: INK }}>{value}</div><div style={{ fontSize: 12, color: MUTED }}>{label}</div></div>
}

function PaidDialog({ row, onClose, onDone }: { row: PaymentRow; onClose: () => void; onDone: () => void }) {
  const [paidOn, setPaidOn] = useState(today())
  const [reference, setReference] = useState("")
  const [busy, setBusy] = useState(false)
  const [error, setError] = useState("")
  const save = async () => {
    setBusy(true); setError("")
    try { await payrollBureauApi.markFilePaid(row.fileId as string, paidOn, reference.trim()); onDone() }
    catch (e) { setError(message(e, "Could not confirm the payment")) }
    finally { setBusy(false) }
  }
  return (
    <Modal title={`Confirm ${row.runNumber} was paid`} onClose={onClose}>
      <div style={{ display: "grid", gap: 10, fontSize: 13, color: INK }}>
        <div>{fmtR(row.fileTotal)} to {row.paymentCount} people.</div>
        <label>Day the bank paid<input aria-label="Paid on" type="date" style={inputStyle} value={paidOn} max={today()} onChange={e => setPaidOn(e.target.value)} /></label>
        <label>Bank reference<input aria-label="Bank reference" style={inputStyle} maxLength={60} value={reference} onChange={e => setReference(e.target.value)} /></label>
        {error && <div role="alert" style={{ color: "var(--hf-danger-text)" }}>{error}</div>}
        <div style={{ display: "flex", gap: 8 }}>
          <button style={btnPrimary} disabled={busy || !!referenceProblem(reference) || !paidOn} onClick={save}>Confirm paid</button>
          <button style={btnSecondary} onClick={onClose}>Cancel</button>
        </div>
      </div>
    </Modal>
  )
}

function ReturnsDialog({ row, onClose }: { row: PaymentRow; onClose: () => void }) {
  const [version, setVersion] = useState(0)
  const [loaded, setLoaded] = useState<{ version: number; data?: RunPayments; error?: string } | null>(null)
  const [employeeId, setEmployeeId] = useState("")
  const [reason, setReason] = useState("")
  const [repayRef, setRepayRef] = useState<Record<string, string>>({})
  const [error, setError] = useState("")
  useEffect(() => {
    payrollBureauApi.getRunPayments(row.runId)
      .then(data => setLoaded({ version, data }))
      .catch(e => setLoaded({ version, error: message(e, "Could not load the returned payments") }))
  }, [row.runId, version])
  const cur = loaded?.version === version ? loaded : null
  const act = async (fn: () => Promise<unknown>, fallback: string) => {
    setError("")
    try { await fn(); setReason(""); setEmployeeId(""); setVersion(v => v + 1) } catch (e) { setError(message(e, fallback)) }
  }
  const data = cur?.data
  const open = data?.returns.filter(r => r.status === "RETURNED") ?? []
  return (
    <Modal title={`Returned payments · ${row.runNumber}`} onClose={onClose}>
      {!cur ? <Empty text="Loading…" /> : cur.error || !data ? <ErrorBox text={cur.error ?? "Could not load"} /> : (
        <div style={{ display: "grid", gap: 12, fontSize: 13, color: INK }}>
          {data.returns.length === 0 ? <div style={{ color: MUTED }}>No payments have been returned.</div> : (
            <ul style={{ margin: 0, paddingLeft: 18, display: "grid", gap: 8 }}>
              {data.returns.map(r => (
                <li key={r.id}>
                  <strong>{r.employeeName}</strong> · {fmtR(r.amount)} · {r.reason}
                  {r.status === "REPAID" ? <div style={{ color: MUTED }}>Paid again {fmtD(r.repaidOn)} · {r.repaidReference}</div> : (
                    <div style={{ display: "flex", gap: 6, marginTop: 4 }}>
                      <input aria-label={`Reference for ${r.employeeName}`} style={{ ...inputStyle, width: 160 }} placeholder="Bank reference" value={repayRef[r.id] ?? ""} onChange={e => setRepayRef({ ...repayRef, [r.id]: e.target.value })} />
                      <button style={btnPrimary} disabled={!!referenceProblem(repayRef[r.id] ?? "")} onClick={() => act(() => payrollBureauApi.repayReturn(r.id, today(), (repayRef[r.id] ?? "").trim()), "Could not mark as paid again")}>Paid again today</button>
                    </div>
                  )}
                </li>
              ))}
            </ul>
          )}
          <div style={{ borderTop: "1px solid var(--hf-border)", paddingTop: 10, display: "grid", gap: 8 }}>
            <strong>Record a returned payment</strong>
            <select aria-label="Employee" style={inputStyle} value={employeeId} onChange={e => setEmployeeId(e.target.value)}>
              <option value="">Choose the employee…</option>
              {data.employees.filter(e => !open.some(o => o.employeeId === e.employeeId)).map(e => <option key={e.employeeId} value={e.employeeId}>{e.employeeName} ({fmtR(e.amount)})</option>)}
            </select>
            <input aria-label="Why it was returned" style={inputStyle} maxLength={500} placeholder="Why the bank returned it" value={reason} onChange={e => setReason(e.target.value)} />
            {error && <div role="alert" style={{ color: "var(--hf-danger-text)" }}>{error}</div>}
            <div><button style={btnPrimary} disabled={!employeeId || reason.trim().length < 5} onClick={() => act(() => payrollBureauApi.recordPaymentReturn(row.runId, employeeId, reason.trim()), "Could not record the return")}>Record return</button></div>
          </div>
        </div>
      )}
    </Modal>
  )
}
