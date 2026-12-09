// Disputes on one debtor account: raise, resolve, and the history.
import { useState } from "react"
import { useQuery, useMutation, useQueryClient } from "@tanstack/react-query"
import { apiClient } from "../../api/client"
import { OUTCOME_LABEL, TERMINAL, VIA_LABEL, daysOpen, openOne, raiseProblem, resolveProblem, type Dispute } from "./disputes.logic"

const inputStyle: React.CSSProperties = { width: "100%", padding: "8px 11px", border: "1px solid var(--hf-border)", borderRadius: 8, fontSize: 13, boxSizing: "border-box", fontFamily: "inherit" }
const labelStyle: React.CSSProperties = { fontSize: 11.5, fontWeight: 600, color: "var(--hf-text-secondary)", marginBottom: 4, display: "block" }
const btn: React.CSSProperties = { padding: "7px 14px", borderRadius: 8, border: "1px solid var(--hf-border)", background: "var(--hf-surface)", fontSize: 12.5, fontWeight: 600, cursor: "pointer" }
const unwrap = (r: any) => r.data?.data ?? r.data

export default function DisputesPanel({ accountId, status, canManage }: { accountId: string; status: string; canManage: boolean }) {
  const qc = useQueryClient()
  const [via, setVia] = useState("DEBTOR")
  const [reason, setReason] = useState("")
  const [outcome, setOutcome] = useState("")
  const [note, setNote] = useState("")
  const [error, setError] = useState<string | null>(null)

  const list = useQuery<Dispute[]>({ queryKey: ["ca-disputes", accountId], queryFn: async () => unwrap(await apiClient.get(`/api/v1/collections-agency/debtor-accounts/${accountId}/disputes`)) ?? [] })
  const done = () => { setError(null); setReason(""); setNote(""); setOutcome(""); qc.invalidateQueries({ queryKey: ["ca-disputes", accountId] }); qc.invalidateQueries({ queryKey: ["ca-debtor-account", accountId] }); qc.invalidateQueries({ queryKey: ["ca-open-disputes"] }) }
  const fail = (e: any) => setError(e?.response?.data?.message ?? "Something went wrong. Please try again.")
  const raise = useMutation({ mutationFn: () => apiClient.post(`/api/v1/collections-agency/debtor-accounts/${accountId}/disputes`, { raisedVia: via, reason: reason.trim() }), onSuccess: done, onError: fail })
  const resolve = useMutation({ mutationFn: (id: string) => apiClient.post(`/api/v1/collections-agency/disputes/${id}/resolve`, { outcome, note: note.trim() }), onSuccess: done, onError: fail })

  const rows = list.data ?? []
  const open = openOne(rows)
  const finished = TERMINAL.includes(status)
  if (rows.length === 0 && (finished || !canManage)) return null

  return (
    <div style={{ marginBottom: 24 }}>
      <p style={{ fontSize: 13, fontWeight: 700, margin: "0 0 10px" }}>Disputes ({rows.length})</p>
      {open && (
        <div style={{ border: "1px solid var(--hf-warning-border, var(--hf-border))", background: "var(--hf-warning-soft-strong)", borderRadius: 12, padding: 14, marginBottom: 12 }}>
          <p style={{ fontSize: 13, fontWeight: 700, color: "var(--hf-warning-text-deep)", margin: "0 0 4px" }}>Under dispute for {daysOpen(open.raisedDate)} days</p>
          <p style={{ fontSize: 12.5, margin: "0 0 4px" }}>{VIA_LABEL[open.raisedVia] ?? open.raisedVia} raised it on {open.raisedDate}: {open.reason}</p>
          <p style={{ fontSize: 12, color: "var(--hf-text-muted)", margin: "0 0 10px" }}>Do not pursue the debtor for payment until this is resolved.</p>
          {canManage && (
            <div>
              <label style={labelStyle} htmlFor="dp-outcome">How did it end?</label>
              <select id="dp-outcome" style={{ ...inputStyle, marginBottom: 8 }} value={outcome} onChange={e => setOutcome(e.target.value)}>
                <option value="">Choose…</option>
                {Object.entries(OUTCOME_LABEL).map(([k, v]) => <option key={k} value={k}>{v}</option>)}
              </select>
              <label style={labelStyle} htmlFor="dp-note">Why did it end this way?</label>
              <textarea id="dp-note" rows={2} style={{ ...inputStyle, marginBottom: 8 }} value={note} onChange={e => setNote(e.target.value)} />
              {resolveProblem(outcome, note) && <p style={{ fontSize: 12, color: "var(--hf-text-faint)", margin: "0 0 6px" }}>{resolveProblem(outcome, note)}</p>}
              <button style={btn} disabled={!!resolveProblem(outcome, note) || resolve.isPending} onClick={() => resolve.mutate(open.id)}>{resolve.isPending ? "Saving…" : "Resolve dispute"}</button>
            </div>
          )}
        </div>
      )}
      {!open && canManage && !finished && (
        <div style={{ border: "1px solid var(--hf-border)", borderRadius: 12, padding: 14, marginBottom: 12 }}>
          <label style={labelStyle} htmlFor="dp-via">Who raised it?</label>
          <select id="dp-via" style={{ ...inputStyle, marginBottom: 8 }} value={via} onChange={e => setVia(e.target.value)}>
            {Object.entries(VIA_LABEL).map(([k, v]) => <option key={k} value={k}>{v}</option>)}
          </select>
          <label style={labelStyle} htmlFor="dp-reason">What is disputed?</label>
          <textarea id="dp-reason" rows={2} style={{ ...inputStyle, marginBottom: 8 }} value={reason} onChange={e => setReason(e.target.value)} />
          <button style={btn} disabled={!!raiseProblem(via, reason) || raise.isPending} onClick={() => raise.mutate()}>{raise.isPending ? "Saving…" : "Record dispute"}</button>
        </div>
      )}
      {error && <p style={{ fontSize: 12, color: "var(--hf-danger-text)" }}>{error}</p>}
      {rows.filter(r => r.status === "RESOLVED").map(r => (
        <div key={r.id} style={{ fontSize: 12.5, padding: "8px 0", borderTop: "1px solid var(--hf-border-subtle)" }}>
          <strong>{r.raisedDate}</strong> · {VIA_LABEL[r.raisedVia] ?? r.raisedVia}: {r.reason}
          <div style={{ color: "var(--hf-text-muted)" }}>{r.outcome ? OUTCOME_LABEL[r.outcome] : ""}. {r.resolutionNote}</div>
        </div>
      ))}
    </div>
  )
}
