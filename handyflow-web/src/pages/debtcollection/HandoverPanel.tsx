// src/pages/debtcollection/HandoverPanel.tsx
// Controlled legal handover for a case: draft, record the prescription review, check readiness, submit, approve
// (a different person), transfer to Legal Practice, return or cancel. All rules are enforced by the server;
// this screen shows what it says.
import { useState } from "react"
import { useQuery, useMutation, useQueryClient } from "@tanstack/react-query"
import { apiClient } from "../../api/client"
import HandoverEvidence from "./HandoverEvidence"
import {
  STATUS_LABEL, AGREEMENT_LABEL, isOpenHandover, availableActions, reasonProblem, noteProblem, draftProblem, summariseFindings,
  type HandoverAction,
} from "./handover.logic"

const unwrap = (r: any) => r.data?.data ?? r.data ?? []
const fmtD = (d: any) => d ? new Date(d).toLocaleDateString("en-ZA", { day: "numeric", month: "short", year: "numeric" }) : "—"
const inp: React.CSSProperties = { width: "100%", padding: "7px 10px", border: "1.5px solid var(--hf-border)", borderRadius: 7, fontSize: 12, boxSizing: "border-box", background: "var(--hf-surface)" }
const btn: React.CSSProperties = { padding: "6px 12px", border: "1px solid var(--hf-border)", borderRadius: 7, background: "var(--hf-surface)", fontSize: 12, fontWeight: 600, cursor: "pointer" }
const BASE = "/api/v1/debtcollection"
const LABEL: Record<HandoverAction, string> = {
  prescription: "Record prescription review", readiness: "Check readiness", submit: "Submit for review",
  approve: "Approve", return: "Return to draft", transfer: "Transfer to Legal", cancel: "Cancel handover",
}

export default function HandoverPanel({ caseId, canManage, canAdmin, onChanged }: { caseId: string; canManage: boolean; canAdmin: boolean; onChanged?: () => void }) {
  const qc = useQueryClient()
  const [starting, setStarting] = useState(false)
  const [draft, setDraft] = useState({ agreementType: "", creditorAuthorityNote: "", notes: "" })
  const [acting, setActing] = useState<{ id: string; kind: "prescription" | "return" | "cancel" } | null>(null)
  const [text, setText] = useState("")
  const [findings, setFindings] = useState<{ id: string; list: any[]; note?: string } | null>(null)
  const [error, setError] = useState<string | null>(null)

  const key = ["dc-handovers", caseId]
  const { data: handovers = [] } = useQuery<any[]>({ queryKey: key, queryFn: async () => unwrap(await apiClient.get(`${BASE}/cases/${caseId}/legal-handovers`)) })
  const hasOpen = handovers.some(h => isOpenHandover(h.status))

  const done = () => { setError(null); qc.invalidateQueries({ queryKey: key }); onChanged?.() }
  const fail = (e: any) => setError(e?.response?.data?.message ?? "Something went wrong. Please try again.")
  const closeAct = () => { setActing(null); setText("") }

  const create = useMutation({
    mutationFn: () => apiClient.post(`${BASE}/cases/${caseId}/legal-handovers`, {
      agreementType: draft.agreementType, creditorAuthorityNote: draft.creditorAuthorityNote.trim() || null,
      notes: draft.notes.trim() || null, evidenceIds: [],
    }),
    onSuccess: () => { done(); setStarting(false); setDraft({ agreementType: "", creditorAuthorityNote: "", notes: "" }) }, onError: fail,
  })
  const post = useMutation({
    mutationFn: ({ id, path, body }: { id: string; path: string; body?: any }) => apiClient.post(`${BASE}/legal-handovers/${id}/${path}`, body),
    onSuccess: (r: any, v) => {
      const data = r.data?.data ?? r.data
      if (data && data.done === false) { setFindings({ id: v.id, list: data.findings ?? [], note: "Not done yet. Fix the blocking items and try again." }) }
      else setFindings(null)
      done(); closeAct()
    },
    onError: fail,
  })
  const checkReadiness = useMutation({
    mutationFn: async (id: string) => unwrap(await apiClient.get(`${BASE}/legal-handovers/${id}/readiness`)),
    onSuccess: (list: any[], id: string) => { setError(null); setFindings({ id, list }) }, onError: fail,
  })

  function run(h: any, a: HandoverAction) {
    if (a === "readiness") return checkReadiness.mutate(h.id)
    if (a === "submit" || a === "approve" || a === "transfer") return post.mutate({ id: h.id, path: a })
    closeAct(); setActing({ id: h.id, kind: a })
  }
  function confirm(h: any) {
    if (!acting) return
    if (acting.kind === "prescription") post.mutate({ id: h.id, path: "prescription-review", body: { note: text.trim() } })
    else if (acting.kind === "return") post.mutate({ id: h.id, path: "return", body: { reason: text.trim() } })
    else post.mutate({ id: h.id, path: "cancel", body: { reason: text.trim() } })
  }
  const textProblem = acting ? (acting.kind === "prescription" ? noteProblem(text) : reasonProblem(text)) : null
  const startProblem = draftProblem(draft.agreementType)

  return (
    <div style={{ marginBottom: 18, paddingTop: 14, borderTop: "1px solid var(--hf-border)" }}>
      <div style={{ display: "flex", justifyContent: "space-between", alignItems: "center", marginBottom: 10 }}>
        <div style={{ fontSize: 10, color: "var(--hf-text-faint)", fontWeight: 700, textTransform: "uppercase", letterSpacing: "0.06em" }}>Legal handover</div>
        {canManage && !hasOpen && <button onClick={() => setStarting(s => !s)} style={{ fontSize: 11, color: "var(--hf-orange-text-strong)", background: "none", border: "none", cursor: "pointer", fontWeight: 600 }}>{starting ? "Cancel" : "+ Start handover"}</button>}
      </div>

      {error && <div role="alert" style={{ padding: "7px 10px", marginBottom: 8, borderRadius: 7, fontSize: 12, color: "var(--hf-danger-text)", background: "var(--hf-danger-soft)" }}>{error}</div>}

      {starting && (
        <div style={{ background: "var(--hf-surface)", border: "1px solid var(--hf-border)", borderRadius: 8, padding: 12, marginBottom: 10 }}>
          <select aria-label="Agreement type" value={draft.agreementType} onChange={e => setDraft(d => ({ ...d, agreementType: e.target.value }))} style={{ ...inp, marginBottom: 8 }}>
            <option value="">Type of agreement…</option>
            {Object.entries(AGREEMENT_LABEL).map(([k, v]) => <option key={k} value={k}>{v}</option>)}
          </select>
          <textarea aria-label="Creditor authority" rows={2} placeholder="Where the creditor's authority to hand over is recorded" value={draft.creditorAuthorityNote} onChange={e => setDraft(d => ({ ...d, creditorAuthorityNote: e.target.value }))} style={{ ...inp, resize: "vertical", marginBottom: 8 }} />
          <textarea aria-label="Handover notes" rows={2} placeholder="Notes for the reviewer (optional)" value={draft.notes} onChange={e => setDraft(d => ({ ...d, notes: e.target.value }))} style={{ ...inp, resize: "vertical", marginBottom: 8 }} />
          {startProblem && <div style={{ fontSize: 11, color: "var(--hf-text-muted)", marginBottom: 6 }}>{startProblem}</div>}
          <button style={btn} disabled={!!startProblem || create.isPending} onClick={() => create.mutate()}>Save draft</button>
        </div>
      )}

      {handovers.length === 0 ? (
        <div style={{ fontSize: 12, color: "var(--hf-text-faint)" }}>No handover to Legal Practice has been started for this case.</div>
      ) : (
        <div style={{ display: "flex", flexDirection: "column", gap: 6 }}>
          {handovers.map(h => {
            const actions = availableActions(h.status, canManage, canAdmin)
            const fs = findings && findings.id === h.id ? findings : null
            const sum = fs ? summariseFindings(fs.list) : null
            return (
              <div key={h.id} style={{ background: "var(--hf-surface)", border: "1px solid var(--hf-border)", borderRadius: 8, padding: "9px 12px", fontSize: 12 }}>
                <div style={{ display: "flex", justifyContent: "space-between" }}>
                  <strong>{AGREEMENT_LABEL[h.agreementType] ?? "Agreement type not set"}</strong>
                  <span style={{ fontWeight: 700 }}>{STATUS_LABEL[h.status] ?? h.status}</span>
                </div>
                <div style={{ color: "var(--hf-text-muted)", margin: "4px 0" }}>
                  Prepared by {h.preparedByName ?? "—"} · started {fmtD(h.createdAt)}
                  {h.packageVersion > 0 && <> · package version {h.packageVersion}</>}
                  {h.approvedByName && <> · approved by {h.approvedByName}</>}
                  {h.prescriptionReviewed ? " · prescription reviewed" : " · prescription not yet reviewed"}
                </div>
                {h.legalMatterNumber && <div>Legal matter {h.legalMatterNumber}{h.legalStatus ? ` · ${h.legalStatus}` : ""}</div>}
                {h.lastReturnReason && h.status === "DRAFT" && <div style={{ color: "var(--hf-text-secondary)" }}>Returned: {h.lastReturnReason}</div>}
                {h.cancelReason && <div style={{ color: "var(--hf-text-secondary)" }}>Cancelled: {h.cancelReason}</div>}
                <HandoverEvidence caseId={caseId} handover={h} canManage={canManage} onChanged={onChanged} />

                {fs && (
                  <div style={{ marginTop: 8 }}>
                    {fs.note && <div style={{ marginBottom: 4 }}>{fs.note}</div>}
                    {fs.list.length === 0 ? <div>All checks passed.</div> : (
                      <>
                        <div style={{ fontWeight: 700, marginBottom: 4 }}>{sum!.blocking} blocking, {sum!.warnings} warning{sum!.warnings === 1 ? "" : "s"}</div>
                        {fs.list.map((f, i) => (
                          <div key={f.code ?? i} style={{ color: f.severity === "BLOCKING" ? "var(--hf-danger-text)" : "var(--hf-text-secondary)" }}>
                            {f.severity === "BLOCKING" ? "Must fix: " : "Check: "}{f.message}
                          </div>
                        ))}
                      </>
                    )}
                  </div>
                )}

                {actions.length > 0 && (
                  <div style={{ display: "flex", gap: 8, marginTop: 8, flexWrap: "wrap" }}>
                    {actions.map(a => <button key={a} style={btn} disabled={post.isPending || checkReadiness.isPending} onClick={() => run(h, a)}>{LABEL[a]}</button>)}
                  </div>
                )}

                {acting && acting.id === h.id && (
                  <div style={{ marginTop: 8 }}>
                    <textarea aria-label={acting.kind === "prescription" ? "Prescription review note" : "Reason"} rows={2}
                      placeholder={acting.kind === "prescription" ? "Period considered, any interruption, and your conclusion" : "Reason"}
                      value={text} onChange={e => setText(e.target.value)} style={{ ...inp, resize: "vertical", marginBottom: 6 }} />
                    {textProblem && <div style={{ fontSize: 11, color: "var(--hf-text-muted)", marginBottom: 6 }}>{textProblem}</div>}
                    <div style={{ display: "flex", gap: 8 }}>
                      <button style={btn} disabled={!!textProblem || post.isPending} onClick={() => confirm(h)}>Confirm</button>
                      <button style={btn} onClick={closeAct}>Back</button>
                    </div>
                  </div>
                )}
              </div>
            )
          })}
        </div>
      )}
    </div>
  )
}
