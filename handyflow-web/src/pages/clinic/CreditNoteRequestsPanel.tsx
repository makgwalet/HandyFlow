// Credit note requests (patch 1022): every credit note waits for a second person. Shown on a patient's account (that patient only)
// and, for people who can approve, on Billing (every patient). Nothing here changes an account: approving issues the credit note on the server.
import { useState } from "react"
import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query"
import { apiClient } from "../../api/client"
import { useAuthStore } from "../../store/auth.store"
import { usePermission } from "../../hooks/usePermission"
import { fmtDay } from "./briefing"
import ModalShell from "./ModalShell"
import { BORDER, GRAY, RED_TEXT, fmtR, lbl, sinp } from "./patientFile.shared"
import { primaryBtn, smallBtn } from "./OverviewCard"
import { REQUEST_NOTE, REQUEST_NOTE_MAX, canDecide, canWithdraw, pendingCount, requestStatusLabel, turnDownProblem, type CreditNoteRequest } from "./accountView"

const unwrap = (r: any) => r?.data?.data ?? r?.data

export default function CreditNoteRequestsPanel({ patientId }: { patientId?: string }) {
  const qc = useQueryClient()
  const mayAsk = usePermission("CLINIC_CREDIT_NOTE_ISSUE")
  const mayApprove = usePermission("CLINIC_CREDIT_NOTE_APPROVE")
  const me = useAuthStore(s => s.user?.userId)
  const enabled = mayAsk || mayApprove
  const key = ["pf-credit-note-requests", patientId ?? "all"]
  const url = `/api/v1/clinic/billing/credit-note-requests?${patientId ? `patientId=${patientId}&` : "status=PENDING"}`
  const { data } = useQuery<CreditNoteRequest[]>({ queryKey: key, retry: false, enabled,
    queryFn: async () => unwrap(await apiClient.get(url)) ?? [] })
  const rows: CreditNoteRequest[] = Array.isArray(data) ? data : []
  const [turning, setTurning] = useState<CreditNoteRequest | null>(null)
  const [note, setNote] = useState("")
  const done = () => { qc.invalidateQueries({ queryKey: ["pf-credit-note-requests"] }); qc.invalidateQueries({ queryKey: ["pf-credit-notes"] }); qc.invalidateQueries({ queryKey: ["pf-account"] }) }
  const approve = useMutation({ mutationFn: (id: string) => apiClient.post(`/api/v1/clinic/billing/credit-note-requests/${id}/approve`, {}), onSuccess: done })
  const withdraw = useMutation({ mutationFn: (id: string) => apiClient.post(`/api/v1/clinic/billing/credit-note-requests/${id}/withdraw`, {}), onSuccess: done })
  const reject = useMutation({ mutationFn: () => apiClient.post(`/api/v1/clinic/billing/credit-note-requests/${turning!.id}/reject`, { note: note.trim() }),
    onSuccess: () => { setTurning(null); setNote(""); done() } })
  const err = (m: any, fallback: string) => m.isError ? ((m.error as any)?.response?.data?.message ?? fallback) : null
  const problem = turnDownProblem(note)
  if (!enabled || rows.length === 0) return null
  const waiting = pendingCount(rows)
  const error = err(approve, "The credit note could not be approved.") ?? err(withdraw, "The request could not be taken back.")
  return (
    <div style={{ marginTop: 16 }}>
      <div style={{ fontSize: 13, fontWeight: 700, color: "var(--hf-text)", marginBottom: 4 }}>Credit note requests{waiting > 0 ? ` (${waiting} waiting)` : ""}</div>
      <div style={{ fontSize: 12, color: GRAY, marginBottom: 8 }}>{REQUEST_NOTE}</div>
      {error && <div role="alert" style={{ color: RED_TEXT, fontSize: 13, marginBottom: 8 }}>{error}</div>}
      <div style={{ display: "flex", flexDirection: "column", gap: 6 }}>
        {rows.map(r => (
          <div key={r.id} style={{ display: "flex", justifyContent: "space-between", gap: 12, padding: "8px 12px", border: `1px solid ${BORDER}`, borderRadius: 8, fontSize: 13 }}>
            <span>
              {!patientId && r.patientName ? `${r.patientName} · ` : ""}{r.requestedAt ? fmtDay(r.requestedAt) : "—"} · {requestStatusLabel(r)}
              {r.reason ? ` · ${r.reason}` : ""}{r.status === "REJECTED" && r.decisionNote ? ` · Turned down: ${r.decisionNote}` : ""}
            </span>
            <span style={{ display: "flex", gap: 8, alignItems: "center" }}>
              <strong>{fmtR(r.amount)}</strong>
              {canDecide(r, me, mayApprove) && <>
                <button type="button" style={primaryBtn} disabled={approve.isPending} aria-label={`Approve the credit note request of ${fmtR(r.amount)}`} onClick={() => approve.mutate(r.id)}>Approve</button>
                <button type="button" style={smallBtn} aria-label={`Turn down the credit note request of ${fmtR(r.amount)}`} onClick={() => { reject.reset(); setNote(""); setTurning(r) }}>Turn down</button>
              </>}
              {canWithdraw(r, me, mayAsk) && <button type="button" style={smallBtn} disabled={withdraw.isPending} aria-label={`Take back the credit note request of ${fmtR(r.amount)}`} onClick={() => withdraw.mutate(r.id)}>Take back</button>}
            </span>
          </div>))}
      </div>
      {turning && (
        <ModalShell title="Turn down a credit note" onClose={() => setTurning(null)} width={440}
          footer={<><button type="button" style={smallBtn} onClick={() => setTurning(null)}>Cancel</button>
            <button type="button" style={{ ...primaryBtn, opacity: problem || reject.isPending ? 0.6 : 1 }} disabled={problem != null || reject.isPending} title={problem ?? undefined} onClick={() => reject.mutate()}>{reject.isPending ? "Saving…" : "Turn down"}</button></>}>
          <p style={{ fontSize: 12.5, color: GRAY, margin: "0 0 10px" }}>Nothing on the account changes. The person who asked will see why.</p>
          <label style={lbl} htmlFor="cnr-note">Why (not printed)</label>
          <textarea id="cnr-note" style={{ ...sinp, minHeight: 60 }} maxLength={REQUEST_NOTE_MAX} value={note} onChange={e => setNote(e.target.value)} />
          {err(reject, "It could not be turned down.") && <div role="alert" style={{ color: RED_TEXT, fontSize: 13, marginTop: 8 }}>{err(reject, "It could not be turned down.")}</div>}
        </ModalShell>)}
    </div>
  )
}
