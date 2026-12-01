// src/pages/compliancetender/TenderSubmissionCard.tsx
//
// How the tender was actually handed in and the proof it arrived (audit D8). Shown once the tender is marked Submitted. Marking a tender Submitted only
// says it was; this card keeps the method, the destination, the package that went and the issuer's receipt.
import { useState } from "react"
import { Send, Download, AlertCircle } from "lucide-react"
import { usePermissions } from "../../hooks/usePermission"
import { downloadReceipt, useConfirmReceipt, useFailSubmission, useRecordSubmission, useSubmissions, type TenderSubmission } from "./submission.api"
import { METHODS, methodLabel, receiptProblem, receiptWarning, recordBody, recordProblem, statusLabel, type RecordDraft } from "./submission.logic"
import { fmtWhen } from "./package.logic"

const apiMessage = (e: unknown): string => {
  const r = (e as { response?: { data?: { message?: string } } })?.response?.data?.message
  return r ?? (e instanceof Error ? e.message : "Something went wrong.")
}
const input: React.CSSProperties = { padding: "7px 9px", borderRadius: 8, border: "1px solid var(--hf-border)", fontSize: 13, background: "var(--hf-surface)", color: "var(--hf-text)", fontFamily: "inherit" }
const btn: React.CSSProperties = { padding: "6px 12px", borderRadius: 8, border: "1px solid var(--hf-border)", background: "var(--hf-surface)", fontSize: 12.5, fontWeight: 600, cursor: "pointer", color: "var(--hf-text)" }
const EMPTY: RecordDraft = { method: "PORTAL", destination: "", when: "", confirmationNumber: "" }

export default function TenderSubmissionCard({ tenderId }: { tenderId: string }) {
  const canManage = usePermissions(["COMPLIANCE_MANAGE", "COMPLIANCE_ADMIN"])
  const { data = [], isError } = useSubmissions(tenderId)
  const record = useRecordSubmission(tenderId)
  const confirm = useConfirmReceipt(tenderId)
  const fail = useFailSubmission(tenderId)
  const [draft, setDraft] = useState<RecordDraft>(EMPTY)
  const [adding, setAdding] = useState(false)
  const [error, setError] = useState("")
  const [receiptFor, setReceiptFor] = useState<string | null>(null)
  const [receiptFile, setReceiptFile] = useState<File | null>(null)
  const [receiptNumber, setReceiptNumber] = useState("")
  const [failFor, setFailFor] = useState<string | null>(null)
  const [failReason, setFailReason] = useState("")

  const warning = receiptWarning(data, new Date())
  const problem = recordProblem(draft)

  async function run(fn: () => Promise<unknown>, done: () => void) {
    setError("")
    try { await fn(); done() } catch (e) { setError(apiMessage(e)) }
  }

  const waiting = (s: TenderSubmission) => s.status === "SUBMITTED"

  return (
    <section aria-label="Submission record" style={{ background: "var(--hf-surface)", border: "1px solid var(--hf-border)", borderRadius: 12, padding: 20, marginBottom: 16 }}>
      <div style={{ display: "flex", justifyContent: "space-between", alignItems: "center", gap: 12, flexWrap: "wrap", marginBottom: 10 }}>
        <h3 style={{ fontSize: 14, fontWeight: 800, color: "var(--hf-text)", margin: 0, display: "flex", alignItems: "center", gap: 8 }}><Send size={15} aria-hidden="true" /> Submission record</h3>
        {canManage && !adding && !data.some(s => s.status === "RECEIPT_CONFIRMED") && (
          <button type="button" onClick={() => { setDraft(EMPTY); setAdding(true) }} style={btn}>Record submission</button>
        )}
      </div>
      {isError && <p role="alert" style={{ fontSize: 13, color: "var(--hf-danger-text)", margin: "0 0 8px" }}>We couldn't load the submission records.</p>}
      {warning && <p role="status" style={{ fontSize: 13, color: "var(--hf-warning-text)", background: "var(--hf-warning-soft)", borderRadius: 8, padding: "8px 10px", margin: "0 0 10px", display: "flex", gap: 8, alignItems: "center" }}><AlertCircle size={14} aria-hidden="true" />{warning}</p>}
      {error && <p role="alert" style={{ fontSize: 13, color: "var(--hf-danger-text)", margin: "0 0 10px" }}>{error}</p>}

      {adding && (
        <div style={{ display: "flex", gap: 8, flexWrap: "wrap", alignItems: "flex-end", marginBottom: 12 }}>
          <label style={{ fontSize: 12 }}>How<br />
            <select aria-label="Submission method" value={draft.method} onChange={e => setDraft({ ...draft, method: e.target.value })} style={input}>
              {METHODS.map(m => <option key={m.value} value={m.value}>{m.label}</option>)}
            </select></label>
          <label style={{ fontSize: 12, flex: "1 1 220px" }}>Where (portal, email or address)<br />
            <input aria-label="Submission destination" value={draft.destination} onChange={e => setDraft({ ...draft, destination: e.target.value })} style={{ ...input, width: "100%", boxSizing: "border-box" }} /></label>
          <label style={{ fontSize: 12 }}>When (blank = now)<br />
            <input aria-label="Submission time" type="datetime-local" value={draft.when} onChange={e => setDraft({ ...draft, when: e.target.value })} style={input} /></label>
          <label style={{ fontSize: 12 }}>Confirmation number<br />
            <input aria-label="Confirmation number" value={draft.confirmationNumber} onChange={e => setDraft({ ...draft, confirmationNumber: e.target.value })} style={input} /></label>
          <button type="button" disabled={!!problem || record.isPending} title={problem ?? undefined} style={{ ...btn, opacity: problem ? 0.55 : 1 }}
            onClick={() => run(() => record.mutateAsync(recordBody(draft)), () => setAdding(false))}>Save</button>
          <button type="button" onClick={() => setAdding(false)} style={{ ...btn, border: "none", background: "none" }}>Cancel</button>
        </div>
      )}

      {data.length === 0 && !isError && <p style={{ fontSize: 13, color: "var(--hf-text-faint)", margin: 0 }}>Nothing recorded yet.</p>}
      {data.map(s => (
        <div key={s.id} style={{ borderTop: "1px solid var(--hf-border)", padding: "10px 0", fontSize: 13, color: "var(--hf-text-secondary)" }}>
          <div>
            <strong style={{ color: "var(--hf-text)" }}>{methodLabel(s.method)}</strong> to {s.destination} · {fmtWhen(s.submittedAt)}{s.submittedByName ? ` · ${s.submittedByName}` : ""}
          </div>
          <div style={{ fontSize: 12.5 }}>
            {statusLabel(s.status)}
            {s.confirmationNumber ? ` · confirmation ${s.confirmationNumber}` : ""}
            {s.packageVersionNo != null ? ` · package version ${s.packageVersionNo}` : " · no package linked"}
            {s.packageHash ? ` · ${s.packageHash.slice(0, 12)}…` : ""}
            {s.failureReason ? ` · ${s.failureReason}` : ""}
          </div>
          <div style={{ display: "flex", gap: 8, marginTop: 6, flexWrap: "wrap" }}>
            {s.hasReceipt && <button type="button" onClick={() => run(() => downloadReceipt(s.id, `receipt-${s.id.slice(0, 8)}`), () => {})} style={btn}><Download size={12} aria-hidden="true" /> Receipt</button>}
            {canManage && waiting(s) && receiptFor !== s.id && <button type="button" onClick={() => { setReceiptFor(s.id); setReceiptFile(null); setReceiptNumber("") }} style={btn}>Attach receipt</button>}
            {canManage && waiting(s) && failFor !== s.id && <button type="button" onClick={() => { setFailFor(s.id); setFailReason("") }} style={btn}>It did not go through</button>}
          </div>
          {receiptFor === s.id && (
            <div style={{ display: "flex", gap: 8, flexWrap: "wrap", alignItems: "flex-end", marginTop: 8 }}>
              <input aria-label="Receipt file" type="file" accept="application/pdf,image/png,image/jpeg" onChange={e => setReceiptFile(e.target.files?.[0] ?? null)} />
              <input aria-label="Number on the receipt" placeholder="Number on the receipt (optional)" value={receiptNumber} onChange={e => setReceiptNumber(e.target.value)} style={input} />
              <button type="button" disabled={!!receiptProblem(receiptFile) || confirm.isPending} title={receiptProblem(receiptFile) ?? undefined} style={{ ...btn, opacity: receiptProblem(receiptFile) ? 0.55 : 1 }}
                onClick={() => receiptFile && run(() => confirm.mutateAsync({ id: s.id, file: receiptFile, confirmationNumber: receiptNumber }), () => setReceiptFor(null))}>Confirm receipt</button>
              <button type="button" onClick={() => setReceiptFor(null)} style={{ ...btn, border: "none", background: "none" }}>Cancel</button>
            </div>
          )}
          {failFor === s.id && (
            <div style={{ display: "flex", gap: 8, flexWrap: "wrap", alignItems: "flex-end", marginTop: 8 }}>
              <input aria-label="What went wrong" placeholder="What went wrong?" value={failReason} onChange={e => setFailReason(e.target.value)} style={{ ...input, flex: "1 1 240px" }} />
              <button type="button" disabled={failReason.trim().length < 5 || fail.isPending} style={{ ...btn, opacity: failReason.trim().length < 5 ? 0.55 : 1 }}
                onClick={() => run(() => fail.mutateAsync({ id: s.id, reason: failReason }), () => setFailFor(null))}>Mark as failed</button>
              <button type="button" onClick={() => setFailFor(null)} style={{ ...btn, border: "none", background: "none" }}>Cancel</button>
            </div>
          )}
        </div>
      ))}
    </section>
  )
}
