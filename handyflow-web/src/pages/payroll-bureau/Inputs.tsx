// Bureau side of client inputs: open a period for the client, then accept or reject what they send.
import { useEffect, useState } from "react"
import { payrollBureauApi } from "../../api/payrollBureau.api"
import type { PayClient } from "../../types/payrollBureau.types"
import type { InputPeriod, InputPeriodDetail, InputQueueRow } from "../../types/payInputs.types"
import { Table, Empty, ErrorBox, Field, StatusBadge } from "./ui"
import { fmtD, INK, MUTED, FAINT, inputStyle, btnPrimary, btnSecondary, btnLink, rowStyle, cellStyle, card } from "./uiStyles"
import { describeLine, typeLabel } from "./inputHelpers"

const message = (e: unknown, fallback: string) => (e as { response?: { data?: { message?: string } } }).response?.data?.message ?? fallback
const STATUS: Record<string, string> = { OPEN: "Open", SUBMITTED: "Submitted", CLOSED: "Closed" }

export function InputsTab({ client }: { client: PayClient }) {
  const [version, setVersion] = useState(0)
  const [loaded, setLoaded] = useState<{ key: string; periods?: InputPeriod[]; error?: string } | null>(null)
  const [openId, setOpenId] = useState<string | null>(null)
  const [start, setStart] = useState(""); const [end, setEnd] = useState(""); const [pay, setPay] = useState("")
  const [error, setError] = useState(""); const [saving, setSaving] = useState(false)
  const key = `${client.id}|${version}`
  useEffect(() => {
    payrollBureauApi.getInputPeriods(client.id).then(periods => setLoaded({ key, periods })).catch(e => setLoaded({ key, error: message(e, "Could not load the input periods") }))
  }, [client.id, key])
  const cur = loaded?.key === key ? loaded : null
  const reload = () => setVersion(v => v + 1)
  const open = async () => {
    setSaving(true); setError("")
    try { const p = await payrollBureauApi.openInputPeriod(client.id, { periodStart: start, periodEnd: end, payDate: pay }); setStart(""); setEnd(""); setPay(""); setOpenId(p.id); reload() }
    catch (e) { setError(message(e, "Could not open the period")) } finally { setSaving(false) }
  }
  return (
    <div style={{ display: "grid", gap: 16 }}>
      <div style={card}>
        <h2 style={{ margin: 0, fontSize: 16, color: INK }}>Ask {client.tradingName} for this period's changes</h2>
        <p style={{ margin: "2px 0 12px", fontSize: 12.5, color: MUTED }}>The client sees the period in their portal. The cut-off is the pay date minus the inputs days on the Service tab.</p>
        <div style={{ display: "grid", gridTemplateColumns: "repeat(auto-fit, minmax(170px, 1fr))", gap: 12 }}>
          <Field label="Period start"><input aria-label="Period start" type="date" value={start} onChange={e => setStart(e.target.value)} style={inputStyle} /></Field>
          <Field label="Period end"><input aria-label="Period end" type="date" value={end} onChange={e => setEnd(e.target.value)} style={inputStyle} /></Field>
          <Field label="Pay date"><input aria-label="Pay date" type="date" value={pay} onChange={e => setPay(e.target.value)} style={inputStyle} /></Field>
        </div>
        {error && <div style={{ marginTop: 8 }}><ErrorBox text={error} /></div>}
        <div style={{ marginTop: 12 }}><button style={btnPrimary} disabled={!start || !end || !pay || saving} onClick={open}>{saving ? "Opening…" : "Open period"}</button></div>
      </div>
      {!cur ? <Empty text="Loading…" /> : cur.error ? <ErrorBox text={cur.error} /> : (cur.periods ?? []).length === 0 ? <Empty text="No input periods yet." /> : (
        <Table headers={["Period", "Pay date", "Cut-off", "Status", "Lines", ""]}>
          {(cur.periods ?? []).map(p => (
            <tr key={p.id} style={rowStyle}>
              <td style={cellStyle}>{fmtD(p.periodStart)} to {fmtD(p.periodEnd)}</td>
              <td style={cellStyle}>{fmtD(p.payDate)}</td>
              <td style={cellStyle}>{p.cutoffDate ? fmtD(p.cutoffDate) : <span style={{ color: FAINT }}>None</span>}</td>
              <td style={cellStyle}>{STATUS[p.status]}{p.submittedAt && <div style={{ fontSize: 11.5, color: FAINT }}>sent {fmtD(p.submittedAt)}</div>}</td>
              <td style={cellStyle}>{p.lines} <span style={{ color: FAINT }}>({p.pending} waiting)</span></td>
              <td style={cellStyle}><button style={btnLink} onClick={() => setOpenId(openId === p.id ? null : p.id)}>{openId === p.id ? "Hide" : "Review"}</button></td>
            </tr>
          ))}
        </Table>
      )}
      {openId && <PeriodReview key={openId} periodId={openId} onChanged={reload} />}
    </div>
  )
}

function PeriodReview({ periodId, onChanged }: { periodId: string; onChanged: () => void }) {
  const [detail, setDetail] = useState<InputPeriodDetail | null>(null)
  const [error, setError] = useState("")
  const [busy, setBusy] = useState(false)
  const [rejecting, setRejecting] = useState<string | null>(null)
  const [reason, setReason] = useState("")
  const [cutoff, setCutoff] = useState("")
  useEffect(() => { payrollBureauApi.getInputPeriod(periodId).then(setDetail).catch(e => setError(message(e, "Could not load the period"))) }, [periodId])
  const run = async (fn: () => Promise<InputPeriodDetail>) => {
    setBusy(true); setError("")
    try { setDetail(await fn()); setRejecting(null); setReason(""); onChanged() } catch (e) { setError(message(e, "That did not work")) } finally { setBusy(false) }
  }
  if (!detail) return error ? <ErrorBox text={error} /> : <Empty text="Loading…" />
  const p = detail.period
  return (
    <div style={card}>
      <div style={{ display: "flex", justifyContent: "space-between", flexWrap: "wrap" as const, gap: 8 }}>
        <h3 style={{ margin: 0, fontSize: 15, color: INK }}>{fmtD(p.periodStart)} to {fmtD(p.periodEnd)} <StatusBadge status={p.status === "SUBMITTED" ? "PENDING" : p.status === "CLOSED" ? "FINALISED" : "DRAFT"} /></h3>
        <div style={{ display: "flex", gap: 8 }}>
          {p.status !== "OPEN" && <button style={btnSecondary} disabled={busy} onClick={() => run(() => payrollBureauApi.reopenInputPeriod(periodId))}>Reopen for the client</button>}
          {p.status !== "CLOSED" && <button style={btnSecondary} disabled={busy} onClick={() => run(() => payrollBureauApi.closeInputPeriod(periodId))}>Close</button>}
        </div>
      </div>
      {error && <div style={{ marginTop: 8 }}><ErrorBox text={error} /></div>}
      {p.notes && <p style={{ margin: "10px 0 0", fontSize: 13, color: INK }}><b>Client's note:</b> {p.notes}</p>}
      <div style={{ display: "flex", gap: 8, alignItems: "flex-end", marginTop: 10 }}>
        <Field label="Move cut-off"><input aria-label="New cut-off" type="date" value={cutoff} onChange={e => setCutoff(e.target.value)} style={{ ...inputStyle, width: 160 }} /></Field>
        <button style={btnSecondary} disabled={!cutoff || busy} onClick={() => run(() => payrollBureauApi.extendInputCutoff(periodId, cutoff))}>Save cut-off</button>
      </div>
      <div style={{ marginTop: 12 }}>
        {detail.lines.length === 0 ? <Empty text={p.status === "OPEN" ? "The client has not added anything yet." : "The client sent no changes for this period."} /> : (
          <Table headers={["Type", "What the client sent", "Status", ""]}>
            {detail.lines.map(l => (
              <tr key={l.id} style={rowStyle}>
                <td style={cellStyle}>{typeLabel(l.type)}</td>
                <td style={cellStyle}>{describeLine(l)}</td>
                <td style={cellStyle}>
                  {l.status === "PENDING" ? "Waiting" : l.status === "ACCEPTED" ? "Accepted" : "Rejected"}
                  {l.appliedNote && <div style={{ fontSize: 11.5, color: FAINT }}>{l.appliedNote}</div>}
                  {l.rejectReason && <div style={{ fontSize: 11.5, color: FAINT }}>{l.rejectReason}</div>}
                </td>
                <td style={cellStyle}>
                  {l.status === "PENDING" && rejecting !== l.id && <>
                    <button style={btnLink} disabled={busy} onClick={() => run(() => payrollBureauApi.acceptInputLine(l.id))}>Accept</button>
                    <button style={btnLink} disabled={busy} onClick={() => setRejecting(l.id)}>Reject</button>
                  </>}
                  {rejecting === l.id && (
                    <div style={{ display: "flex", gap: 6 }}>
                      <input aria-label="Reason for rejecting" value={reason} onChange={e => setReason(e.target.value)} maxLength={300} placeholder="Reason" style={{ ...inputStyle, width: 180 }} />
                      <button style={btnLink} disabled={busy || reason.trim() === ""} onClick={() => run(() => payrollBureauApi.rejectInputLine(l.id, reason))}>Send</button>
                      <button style={btnLink} onClick={() => setRejecting(null)}>Cancel</button>
                    </div>
                  )}
                </td>
              </tr>
            ))}
          </Table>
        )}
      </div>
    </div>
  )
}

/** Submitted inputs waiting for the bureau, for the Workload page. */
export function InputQueue({ onOpen }: { onOpen: (clientId: string) => void }) {
  const [loaded, setLoaded] = useState<{ rows?: InputQueueRow[]; error?: string } | null>(null)
  useEffect(() => { payrollBureauApi.getInputQueue().then(rows => setLoaded({ rows })).catch(e => setLoaded({ error: message(e, "Could not load the inputs waiting") })) }, [])
  if (!loaded) return <Empty text="Loading…" />
  if (loaded.error) return <ErrorBox text={loaded.error} />
  const rows = loaded.rows ?? []
  if (rows.length === 0) return <Empty text="No client inputs are waiting." />
  return (
    <Table headers={["Client", "Consultant", "Period", "Pay date", "Sent", "Waiting lines", ""]}>
      {rows.map(r => (
        <tr key={r.periodId} style={rowStyle}>
          <td style={{ ...cellStyle, fontWeight: 700 }}>{r.clientName}</td>
          <td style={cellStyle}>{r.consultantName ?? <span style={{ color: FAINT }}>Unassigned</span>}</td>
          <td style={cellStyle}>{fmtD(r.periodStart)} to {fmtD(r.periodEnd)}</td>
          <td style={cellStyle}>{fmtD(r.payDate)}</td>
          <td style={cellStyle}>{fmtD(r.submittedAt)}</td>
          <td style={cellStyle}>{r.pendingLines}</td>
          <td style={cellStyle}><button style={btnLink} onClick={() => onOpen(r.clientId)}>Open</button></td>
        </tr>
      ))}
    </Table>
  )
}
