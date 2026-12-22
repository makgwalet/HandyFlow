// "Post to Accounting" for one finalised pay run: shows the journal it would make, or the one already made, or why it cannot be made.
import { useState } from "react"
import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query"
import { apiClient } from "../../api/client"
import { canPostJournal, type JournalPreview } from "./payrollJournal.logic"

const unwrap = (r: any): JournalPreview => r.data?.data ?? r.data
const money = (n: number) => n.toLocaleString("en-ZA", { minimumFractionDigits: 2, maximumFractionDigits: 2 })

export default function PayRunJournalPanel({ runId, permissions }: { runId: string; permissions: string[] }) {
  const qc = useQueryClient()
  const key = ["hr-run-journal", runId]
  const [error, setError] = useState("")
  const q = useQuery<JournalPreview | undefined>({ queryKey: key, retry: false, queryFn: async () => unwrap(await apiClient.get(`/api/v1/hr/accounting/pay-runs/${runId}`)) })
  const post = useMutation({
    mutationFn: async () => apiClient.post(`/api/v1/hr/accounting/pay-runs/${runId}/post`),
    onSuccess: res => { qc.setQueryData(key, unwrap(res)); setError("") },
    onError: (e: any) => setError(e?.response?.data?.message ?? "The pay run could not be posted."),
  })
  const p = q.data
  if (q.isError || !p || !p.enabled) return null // not switched on, or no right to see it: show nothing
  const mayPost = canPostJournal(permissions)
  return (
    <div aria-label="Post to Accounting" style={{ border: "1px solid var(--hf-border)", borderRadius: 8, padding: 12, marginBottom: 12, background: "var(--hf-surface)" }}>
      <div style={{ fontWeight: 700, fontSize: 13 }}>Accounting</div>
      {p.posted ? (
        <div style={{ fontSize: 12, color: "var(--hf-success-text-strong)", marginTop: 4 }}>Posted to Accounting as {p.entryNumber}.</div>
      ) : p.problem ? (
        <div style={{ fontSize: 12, color: "var(--hf-text-muted)", marginTop: 4 }}>{p.problem}</div>
      ) : (
        <>
          <table style={{ width: "100%", fontSize: 12, marginTop: 6, borderCollapse: "collapse" }}>
            <thead><tr style={{ textAlign: "left", color: "var(--hf-text-muted)" }}><th>Line</th><th>Account</th><th style={{ textAlign: "right" }}>Debit</th><th style={{ textAlign: "right" }}>Credit</th></tr></thead>
            <tbody>{p.lines.map(l => <tr key={l.label} style={{ borderTop: "1px solid var(--hf-border-subtle)" }}>
              <td>{l.label}</td><td>{l.accountCode}</td><td style={{ textAlign: "right" }}>{l.debit ? money(l.debit) : ""}</td><td style={{ textAlign: "right" }}>{l.credit ? money(l.credit) : ""}</td></tr>)}</tbody>
          </table>
          {mayPost
            ? <button type="button" aria-label="Post to Accounting" disabled={post.isPending} onClick={() => post.mutate()}
                style={{ marginTop: 8, padding: "7px 14px", border: "none", borderRadius: 8, fontSize: 13, fontWeight: 600, background: "var(--hf-primary)", color: "var(--hf-text-on-solid)", cursor: "pointer" }}>Post to Accounting</button>
            : <div style={{ fontSize: 12, color: "var(--hf-text-muted)", marginTop: 6 }}>Only someone who may finalise pay runs can post this.</div>}
        </>
      )}
      {error && <div role="alert" style={{ marginTop: 6, fontSize: 12, color: "var(--hf-danger-text)" }}>{error}</div>}
    </div>
  )
}
