// Filing evidence: for each EMP201 and EMP501 deadline, the eFiling reference, SARS's acknowledgement, the payment made and SARS's outcome.
import { useEffect, useRef, useState } from "react"
import { payrollBureauApi } from "../../api/payrollBureau.api"
import type { FilingOverview, FilingRow, EvidenceKind, EvidenceOutcome } from "../../types/payFilingEvidence.types"
import { Table, Empty, ErrorBox, Modal } from "./ui"
import { INK, MUTED, inputStyle, btnPrimary, btnSecondary, btnLink, rowStyle, cellStyle, card, pageTitle, fmtD, fmtR } from "./uiStyles"
import { KIND_LABEL, OUTCOME_LABEL, filterFilings, fileProblem, referenceProblem, type EvidenceFilter } from "./evidenceHelpers"

const message = (e: unknown, fallback: string) => (e as { response?: { data?: { message?: string } } }).response?.data?.message ?? fallback
const today = () => new Date().toISOString().slice(0, 10)
const bad = "var(--hf-danger-text)"
const warn = "var(--hf-warning-text)"

type Dialog = { kind: "filing" | "payment" | "outcome" | "upload"; row: FilingRow }

export function BureauFilingEvidencePage() {
  const [version, setVersion] = useState(0)
  const [loaded, setLoaded] = useState<{ version: number; data?: FilingOverview; error?: string } | null>(null)
  const [filter, setFilter] = useState<EvidenceFilter>("attention")
  const [dialog, setDialog] = useState<Dialog | null>(null)
  const [note, setNote] = useState("")
  useEffect(() => {
    payrollBureauApi.getFilingEvidence()
      .then(data => setLoaded({ version, data }))
      .catch(e => setLoaded({ version, error: message(e, "Could not load the filings") }))
  }, [version])
  const cur = loaded?.version === version ? loaded : null
  const reload = () => setVersion(v => v + 1)
  const data = cur?.data

  const generate = async () => {
    setNote("")
    try {
      const r = await payrollBureauApi.generateFilingDeadlines(new Date().getFullYear())
      setNote(`Deadlines for ${new Date().getFullYear()} are in place for ${r.clients} client${r.clients === 1 ? "" : "s"}.`)
      reload()
    } catch (e) { setNote(message(e, "Could not make the deadlines")) }
  }
  const download = async (id: string, name: string) => {
    try {
      const blob = await payrollBureauApi.downloadEvidence(id)
      const url = window.URL.createObjectURL(blob)
      const a = document.createElement("a")
      a.href = url; a.download = name
      document.body.appendChild(a); a.click(); a.remove()
      window.URL.revokeObjectURL(url)
    } catch (e) { setNote(message(e, "Could not download the file")) }
  }

  return (
    <div>
      <div style={{ display: "flex", justifyContent: "space-between", alignItems: "flex-start", gap: 12, marginBottom: 16 }}>
        <div>
          <h1 style={pageTitle}>Filing evidence</h1>
          <p style={{ margin: "4px 0 0", fontSize: 13, color: MUTED }}>
            For each EMP201 and EMP501: when it was filed and the eFiling reference, SARS's acknowledgement, what was paid, and SARS's outcome. Uploaded files are kept and cannot be removed.
          </p>
        </div>
        <button style={btnSecondary} onClick={generate}>Make this year's deadlines</button>
      </div>
      {note && <div role="status" style={{ fontSize: 13, color: INK, marginBottom: 10 }}>{note}</div>}
      {!cur ? <Empty text="Loading…" /> : cur.error || !data ? <ErrorBox text={cur.error ?? "Could not load the filings"} /> : (
        <>
          <div style={{ display: "flex", gap: 12, flexWrap: "wrap" as const, marginBottom: 14 }}>
            <Count label="Overdue" value={data.overdue} />
            <Count label="No acknowledgement" value={data.missingAcknowledgement} />
            <Count label="Queried or penalised" value={data.queried} />
          </div>
          <label style={{ fontSize: 12, color: MUTED, display: "block", marginBottom: 12 }}>Show{" "}
            <select aria-label="Show" value={filter} onChange={e => setFilter(e.target.value as EvidenceFilter)} style={{ ...inputStyle, width: "auto" }}>
              <option value="attention">Needs attention</option>
              <option value="all">All filings</option>
            </select>
          </label>
          {filterFilings(data.rows, filter).length === 0 ? (
            <Empty text={data.rows.length === 0 ? "No filing deadlines yet. Use “Make this year's deadlines”." : "Nothing needs attention."} />
          ) : (
            <Table headers={["Client", "Filing", "Filed", "Payment to SARS", "Proof", ""]}>
              {filterFilings(data.rows, filter).map(r => (
                <tr key={r.deadlineId} style={rowStyle}>
                  <td style={cellStyle}>{r.clientName ?? "—"}<div style={{ fontSize: 11.5, color: MUTED }}>{r.consultantName ?? ""}</div></td>
                  <td style={cellStyle}>{r.label}<div style={{ fontSize: 11.5, color: MUTED }}>Due {fmtD(r.dueDate)}</div></td>
                  <td style={cellStyle}>
                    {r.state === "FILED" ? <>{r.filedOn ? fmtD(r.filedOn) : "Filed"}{r.late && <span style={{ color: warn }}> (late)</span>}<div style={{ fontSize: 11.5, color: MUTED }}>{r.filingReference ?? "No reference"}</div></>
                      : r.state === "OVERDUE" ? <span style={{ color: bad }}>Overdue</span> : <span style={{ color: MUTED }}>Not due yet</span>}
                  </td>
                  <td style={cellStyle}>
                    {r.paymentAmount != null ? <>{fmtR(r.paymentAmount)}<div style={{ fontSize: 11.5, color: MUTED }}>{fmtD(r.paidOn)} · {r.paymentReference}</div></> : <span style={{ color: MUTED }}>Not recorded</span>}
                    {r.dueAmount != null && <div style={{ fontSize: 11.5, color: MUTED }}>Return shows {fmtR(r.dueAmount)}</div>}
                  </td>
                  <td style={cellStyle}>
                    {r.files.map(f => <div key={f.id}><button style={btnLink} onClick={() => download(f.id, f.fileName)}>{f.fileName}</button><span style={{ fontSize: 11.5, color: MUTED }}> {KIND_LABEL[f.kind]}</span></div>)}
                    {r.missingAcknowledgement && <div style={{ fontSize: 12, color: warn }}>No acknowledgement</div>}
                    {r.outcome !== "NONE" && <div style={{ fontSize: 12, color: r.outcome === "ACCEPTED" ? INK : bad }}>{OUTCOME_LABEL[r.outcome]}{r.outcomeNote ? `: ${r.outcomeNote}` : ""}</div>}
                  </td>
                  <td style={{ ...cellStyle, whiteSpace: "nowrap" as const }}>
                    <button style={btnLink} onClick={() => setDialog({ kind: "filing", row: r })}>{r.state === "FILED" ? "Edit filing" : "Record filing"}</button>
                    <button style={btnLink} onClick={() => setDialog({ kind: "payment", row: r })}>Payment</button>
                    <button style={btnLink} onClick={() => setDialog({ kind: "outcome", row: r })}>Outcome</button>
                    <button style={btnLink} onClick={() => setDialog({ kind: "upload", row: r })}>Upload</button>
                  </td>
                </tr>
              ))}
            </Table>
          )}
        </>
      )}
      {dialog && <EvidenceDialog dialog={dialog} onClose={() => setDialog(null)} onDone={() => { setDialog(null); reload() }} />}
    </div>
  )
}

function Count({ label, value }: { label: string; value: number }) {
  return <div style={{ ...card, padding: "10px 16px", minWidth: 110 }}><div style={{ fontSize: 22, fontWeight: 800, color: INK }}>{value}</div><div style={{ fontSize: 12, color: MUTED }}>{label}</div></div>
}

function EvidenceDialog({ dialog, onClose, onDone }: { dialog: Dialog; onClose: () => void; onDone: () => void }) {
  const r = dialog.row
  const [reference, setReference] = useState(dialog.kind === "filing" ? r.filingReference ?? "" : dialog.kind === "payment" ? r.paymentReference ?? "" : "")
  const [day, setDay] = useState(dialog.kind === "filing" ? r.filedOn ?? today() : dialog.kind === "payment" ? r.paidOn ?? today() : today())
  const [amount, setAmount] = useState(r.paymentAmount != null ? String(r.paymentAmount) : r.dueAmount != null ? String(r.dueAmount) : "")
  const [outcome, setOutcome] = useState<EvidenceOutcome>(r.outcome)
  const [text, setText] = useState(r.outcomeNote ?? "")
  const [kind, setKind] = useState<EvidenceKind>(r.state === "FILED" && r.missingAcknowledgement ? "ACKNOWLEDGEMENT" : "PROOF_OF_PAYMENT")
  const [file, setFile] = useState<File | null>(null)
  const input = useRef<HTMLInputElement>(null)
  const [busy, setBusy] = useState(false)
  const [error, setError] = useState("")

  const problem = dialog.kind === "filing" ? referenceProblem(reference) ?? (day ? null : "Say which day it was filed.")
    : dialog.kind === "payment" ? (!(Number(amount) > 0) ? "Enter the amount paid." : referenceProblem(reference) ?? (day ? null : "Say which day it was paid."))
    : dialog.kind === "outcome" ? ((outcome === "QUERIED" || outcome === "PENALTY") && text.trim().length < 5 ? "Say what SARS queried or charged." : null)
    : !file ? "Choose a file." : fileProblem(file)

  const save = async () => {
    setBusy(true); setError("")
    try {
      if (dialog.kind === "filing") await payrollBureauApi.recordFiling(r.deadlineId, reference.trim(), day)
      else if (dialog.kind === "payment") await payrollBureauApi.recordSarsPayment(r.deadlineId, Number(amount), day, reference.trim())
      else if (dialog.kind === "outcome") await payrollBureauApi.recordSarsOutcome(r.deadlineId, outcome, text.trim())
      else if (file) await payrollBureauApi.uploadEvidence(r.deadlineId, kind, file)
      onDone()
    } catch (e) { setError(message(e, "Could not save")) }
    finally { setBusy(false) }
  }

  const title = { filing: "Record the filing", payment: "Payment to SARS", outcome: "SARS outcome", upload: "Upload a file" }[dialog.kind]
  return (
    <Modal title={`${title} · ${r.label}`} onClose={onClose}>
      <div style={{ display: "grid", gap: 10, fontSize: 13, color: INK }}>
        <div style={{ color: MUTED }}>{r.clientName}</div>
        {(dialog.kind === "filing" || dialog.kind === "payment") && <>
          {dialog.kind === "payment" && <label>Amount paid (R)<input aria-label="Amount" style={inputStyle} inputMode="decimal" value={amount} onChange={e => setAmount(e.target.value)} /></label>}
          <label>{dialog.kind === "filing" ? "Day it was filed" : "Day it was paid"}<input aria-label="Day" type="date" style={inputStyle} max={today()} value={day} onChange={e => setDay(e.target.value)} /></label>
          <label>{dialog.kind === "filing" ? "eFiling reference" : "Payment reference"}<input aria-label="Reference" style={inputStyle} maxLength={60} value={reference} onChange={e => setReference(e.target.value)} /></label>
        </>}
        {dialog.kind === "outcome" && <>
          <label>Outcome
            <select aria-label="Outcome" style={inputStyle} value={outcome} onChange={e => setOutcome(e.target.value as EvidenceOutcome)}>
              {(Object.keys(OUTCOME_LABEL) as EvidenceOutcome[]).map(o => <option key={o} value={o}>{OUTCOME_LABEL[o]}</option>)}
            </select>
          </label>
          <label>Note<input aria-label="Note" style={inputStyle} maxLength={500} value={text} onChange={e => setText(e.target.value)} /></label>
        </>}
        {dialog.kind === "upload" && <>
          <label>What is it
            <select aria-label="Kind" style={inputStyle} value={kind} onChange={e => setKind(e.target.value as EvidenceKind)}>
              {(Object.keys(KIND_LABEL) as EvidenceKind[]).map(k => <option key={k} value={k}>{KIND_LABEL[k]}</option>)}
            </select>
          </label>
          <label>File (PDF, PNG or JPEG, up to 1 MB)
            <input ref={input} aria-label="File" type="file" accept="application/pdf,image/png,image/jpeg" onChange={e => setFile(e.target.files?.[0] ?? null)} />
          </label>
        </>}
        {error && <div role="alert" style={{ color: bad }}>{error}</div>}
        {problem && file !== null || problem && dialog.kind !== "upload" ? <div style={{ color: MUTED, fontSize: 12 }}>{problem}</div> : null}
        <div style={{ display: "flex", gap: 8 }}>
          <button style={btnPrimary} disabled={busy || !!problem} onClick={save}>Save</button>
          <button style={btnSecondary} onClick={onClose}>Cancel</button>
        </div>
      </div>
    </Modal>
  )
}
