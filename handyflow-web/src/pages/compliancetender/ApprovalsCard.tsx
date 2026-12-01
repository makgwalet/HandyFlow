// src/pages/compliancetender/ApprovalsCard.tsx
//
// Pricing approval, technical review and final package approval. Each step shows who gave it and when; an approval ends on its own when the work under it
// changes, and the card says so. The server decides who may approve what and enforces that the person who prepared the work cannot approve it.
import { useState } from "react"
import { ShieldCheck } from "lucide-react"
import { useAuthStore } from "../../store/auth.store"
import { useApprovals, useDecideApproval, type ApprovalStep } from "./approval.api"
import { canApprove, canDecide, doneCount, rejectProblem, stateLabel } from "./approval.logic"

const apiMessage = (e: unknown): string => {
  const r = (e as { response?: { data?: { message?: string } } })?.response?.data?.message
  return r ?? (e instanceof Error ? e.message : "Something went wrong.")
}
const btn: React.CSSProperties = { padding: "5px 11px", borderRadius: 8, border: "1px solid var(--hf-border)", background: "var(--hf-surface)", fontSize: 12.5, fontWeight: 600, cursor: "pointer", color: "var(--hf-text)" }
const when = (iso: string | null) => (iso ? new Date(iso).toLocaleString() : "")

export default function ApprovalsCard({ tenderId, preparing }: { tenderId: string; preparing: boolean }) {
  const { data, isLoading } = useApprovals(tenderId)
  const decide = useDecideApproval(tenderId)
  const authorities = useAuthStore(s => s.user?.permissions ?? [])
  const [open, setOpen] = useState<{ stage: string; action: "approve" | "reject" } | null>(null)
  const [note, setNote] = useState("")
  const [error, setError] = useState("")

  if (isLoading || !data) return null
  if (!data.required) {
    return (
      <section aria-label="Approvals" style={{ background: "var(--hf-surface)", border: "1px solid var(--hf-border)", borderRadius: 12, padding: 20, marginBottom: 16 }}>
        <h3 style={{ fontSize: 14, fontWeight: 800, margin: 0, display: "flex", alignItems: "center", gap: 8 }}><ShieldCheck size={15} aria-hidden="true" /> Approvals</h3>
        <p style={{ fontSize: 12.5, color: "var(--hf-text-faint)", margin: "6px 0 0" }}>Approvals are not required for this tender. An administrator can switch them on.</p>
      </section>
    )
  }

  async function submit(step: ApprovalStep) {
    if (!open) return
    setError("")
    if (open.action === "reject") { const p = rejectProblem(note); if (p) { setError(p); return } }
    try { await decide.mutateAsync({ stage: step.stage, action: open.action, note }); setOpen(null); setNote("") } catch (e) { setError(apiMessage(e)) }
  }

  return (
    <section aria-label="Approvals" style={{ background: "var(--hf-surface)", border: "1px solid var(--hf-border)", borderRadius: 12, padding: 20, marginBottom: 16 }}>
      <h3 style={{ fontSize: 14, fontWeight: 800, color: "var(--hf-text)", margin: "0 0 4px", display: "flex", alignItems: "center", gap: 8 }}>
        <ShieldCheck size={15} aria-hidden="true" /> Approvals <span style={{ fontSize: 12, fontWeight: 600, color: "var(--hf-text-faint)" }}>{doneCount(data.steps)}</span>
      </h3>
      <p style={{ fontSize: 12.5, color: "var(--hf-text-faint)", margin: "0 0 12px" }}>
        The tender cannot be submitted until each step is approved, and this cannot be overridden. Whoever prepared the work cannot approve it. If the work changes after
        an approval, the approval ends and the step must be approved again.
      </p>
      {data.steps.filter(s => s.applicable).map(step => (
        <div key={step.stage} style={{ borderTop: "1px solid var(--hf-border)", padding: "10px 0" }}>
          <div style={{ display: "flex", justifyContent: "space-between", gap: 12, flexWrap: "wrap", alignItems: "center" }}>
            <div>
              <strong style={{ fontSize: 13, color: "var(--hf-text)" }}>{step.label}</strong>{" "}
              <span style={{ fontSize: 12, color: "var(--hf-text-faint)" }}>by the {step.role}</span>
              <div role="status" style={{ fontSize: 12.5, color: step.state === "APPROVED" ? "var(--hf-success-text)" : "var(--hf-text-secondary)" }}>
                {stateLabel(step.state)}{step.state === "APPROVED" && step.decidedAt ? ` · ${when(step.decidedAt)}` : ""}
              </div>
              {step.state === "INVALIDATED" && step.invalidatedReason && <div style={{ fontSize: 12, color: "var(--hf-text-faint)" }}>{step.invalidatedReason}</div>}
              {step.note && <div style={{ fontSize: 12, color: "var(--hf-text-faint)" }}>Note: {step.note}</div>}
            </div>
            {canDecide(step, authorities, preparing) && (
              <div style={{ display: "flex", gap: 6 }}>
                {canApprove(step, authorities, preparing) && <button type="button" style={btn} onClick={() => { setOpen({ stage: step.stage, action: "approve" }); setNote(""); setError("") }}>Approve</button>}
                <button type="button" style={btn} onClick={() => { setOpen({ stage: step.stage, action: "reject" }); setNote(""); setError("") }}>Reject</button>
              </div>
            )}
          </div>
          {open?.stage === step.stage && (
            <div style={{ marginTop: 8 }}>
              <label style={{ fontSize: 12 }}>{open.action === "reject" ? "Why is it rejected? (required)" : "Note (optional)"}<br />
                <textarea aria-label={open.action === "reject" ? "Rejection reason" : "Approval note"} value={note} onChange={e => setNote(e.target.value)} rows={2}
                  style={{ width: "100%", padding: "7px 9px", borderRadius: 8, border: "1px solid var(--hf-border)", fontSize: 13, fontFamily: "inherit", background: "var(--hf-surface)", color: "var(--hf-text)" }} /></label>
              <div style={{ display: "flex", gap: 6, marginTop: 6 }}>
                <button type="button" style={btn} disabled={decide.isPending} onClick={() => submit(step)}>{open.action === "reject" ? "Confirm rejection" : "Confirm approval"}</button>
                <button type="button" style={btn} onClick={() => { setOpen(null); setError("") }}>Cancel</button>
              </div>
              {error && <p role="alert" style={{ fontSize: 13, color: "var(--hf-danger-text)", margin: "6px 0 0" }}>{error}</p>}
            </div>
          )}
        </div>
      ))}
    </section>
  )
}
