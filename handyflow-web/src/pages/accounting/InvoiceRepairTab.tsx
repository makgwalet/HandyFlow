// src/pages/accounting/InvoiceRepairTab.tsx
//
// INV-01: issued invoices that never reached the ledger. A person previews the exact list, signs it off with a reason, and
// a second accounting administrator runs it. Locked periods are never bypassed; the server decides every date.
import { useState } from "react"
import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query"
import { AlertCircle, CheckCircle } from "lucide-react"
import { apiClient } from "../../api/client"
import { usePermission } from "../../hooks/usePermission"
import { canApprove, categoryLabel, expired, previewSummary, reasonProblem, resultSummary,
  type RepairApproval, type RepairPreview, type RepairResult } from "./invoiceRepair.logic"

const fmtR = (n: number) => `R ${(n ?? 0).toLocaleString("en-ZA", { minimumFractionDigits: 2, maximumFractionDigits: 2 })}`
const errorOf = (e: unknown, fallback: string): string => (e as { response?: { data?: { message?: string } } })?.response?.data?.message ?? fallback
const unwrap = <T,>(res: { data?: { data?: unknown } }): T => (res.data?.data ?? res.data) as T

export default function InvoiceRepairTab() {
  const qc = useQueryClient()
  const canAct = usePermission("ACCOUNTING_ADMIN")
  const [reason, setReason] = useState("")
  const [approval, setApproval] = useState<RepairApproval | null>(null)
  const [result, setResult] = useState<RepairResult | null>(null)
  const [error, setError] = useState("")

  const { data: preview, isLoading } = useQuery<RepairPreview>({
    queryKey: ["invoice-ledger-repair"],
    queryFn: async () => unwrap<RepairPreview>(await apiClient.get("/api/v1/accounting/invoice-ledger-repair")),
  })
  const refresh = () => {
    qc.invalidateQueries({ queryKey: ["invoice-ledger-repair"] })
    qc.invalidateQueries({ queryKey: ["ar-reconciliation"] })
    qc.invalidateQueries({ queryKey: ["ar-reconciliation-unposted"] })
    qc.invalidateQueries({ queryKey: ["journals"] })
  }

  const approve = useMutation({
    mutationFn: async () => unwrap<RepairApproval>(await apiClient.post("/api/v1/accounting/invoice-ledger-repair/approve", { reason: reason.trim() })),
    onSuccess: a => { setError(""); setResult(null); setApproval(a) },
    onError: (e: unknown) => setError(errorOf(e, "The list could not be approved.")),
  })
  const run = useMutation({
    mutationFn: async (a: RepairApproval) => unwrap<RepairResult>(await apiClient.post(`/api/v1/accounting/invoice-ledger-repair/${a.id}/run`)),
    onSuccess: r => { setError(""); setResult(r); setApproval(null); setReason(""); refresh() },
    onError: (e: unknown) => { setError(errorOf(e, "The repair could not be run.")); refresh() },
  })

  const items = preview?.items ?? []
  const stale = approval ? expired(approval) : false

  return (
    <div>
      <h2 style={{ margin: 0, fontSize: 18, fontWeight: 700, color: "var(--hf-text)" }}>Invoice ledger repair</h2>
      <p style={{ margin: "4px 0 16px", fontSize: 13, color: "var(--hf-text-muted)", maxWidth: 680 }}>
        Issued invoices that have no journal in the ledger. One administrator signs off this exact list with a reason; a second
        administrator runs it. Nothing posts into a locked period.
      </p>

      {error && (
        <div role="alert" style={{ display: "flex", alignItems: "center", gap: 8, padding: "10px 12px", marginBottom: 16, borderRadius: 8,
          background: "var(--hf-danger-soft)", border: "1px solid var(--hf-danger-border)", fontSize: 13, color: "var(--hf-danger-text)" }}>
          <AlertCircle size={14} aria-hidden="true" />{error}
        </div>
      )}
      {result && (
        <div role="status" style={{ padding: "10px 12px", marginBottom: 16, borderRadius: 8, fontSize: 13,
          background: "var(--hf-success-soft)", border: "1px solid var(--hf-success-border-subtle)", color: "var(--hf-success-text-strong)" }}>
          <div style={{ display: "flex", alignItems: "center", gap: 8, fontWeight: 600 }}><CheckCircle size={14} aria-hidden="true" />{resultSummary(result)}</div>
          {result.notes.length > 0 && <ul style={{ margin: "6px 0 0", paddingLeft: 18 }}>{result.notes.map((n, i) => <li key={i}>{n}</li>)}</ul>}
        </div>
      )}

      {isLoading || !preview ? (
        <div style={{ padding: 40, textAlign: "center", color: "var(--hf-text-faint)" }}>Checking the invoices...</div>
      ) : (
        <>
          <div style={{ fontSize: 13, color: "var(--hf-text-secondary)", marginBottom: 12 }}>
            {previewSummary(preview)}
            {preview.count > 0 && <> Total {fmtR(preview.total)}.</>}
            {preview.booksLockedThrough && <> Books are locked through {preview.booksLockedThrough}.</>}
          </div>

          {items.length > 0 && (
            <div style={{ background: "var(--hf-surface)", border: "1px solid var(--hf-border)", borderRadius: 12, overflow: "hidden", marginBottom: 16 }}>
              <table aria-label="Invoices without a journal" style={{ width: "100%", fontSize: 12, borderCollapse: "collapse" }}>
                <thead>
                  <tr style={{ textAlign: "left", color: "var(--hf-text-muted)" }}>
                    <th style={{ padding: "8px 12px" }}>Invoice</th><th>Issued</th><th style={{ textAlign: "right" }}>Total</th><th style={{ padding: "0 12px" }}>What would happen</th>
                  </tr>
                </thead>
                <tbody>
                  {items.map(i => (
                    <tr key={i.invoiceId} style={{ borderTop: "1px solid var(--hf-border-subtle)" }}>
                      <td style={{ padding: "6px 12px" }}>{i.invoiceNumber}{i.queuedAsProblem ? " (in Posting problems)" : ""}</td>
                      <td>{i.issuedOn ?? "—"}</td>
                      <td style={{ textAlign: "right" }}>{fmtR(i.total)}</td>
                      <td style={{ padding: "0 12px" }}>{categoryLabel(i.category)}{i.willBePostedOn ? ` (${i.willBePostedOn})` : ""}</td>
                    </tr>
                  ))}
                </tbody>
              </table>
            </div>
          )}

          {preview.count > 0 && canAct && !approval && (
            <div style={{ maxWidth: 520 }}>
              <label style={{ display: "block", fontSize: 12, color: "var(--hf-text-secondary)" }}>
                Reason for the repair
                <textarea value={reason} onChange={e => setReason(e.target.value)} rows={2} aria-label="Reason for the repair"
                  style={{ display: "block", width: "100%", marginTop: 4, fontSize: 13 }} />
              </label>
              {reason.length > 0 && reasonProblem(reason) && <div style={{ fontSize: 12, color: "var(--hf-danger-text)", marginTop: 4 }}>{reasonProblem(reason)}</div>}
              <button onClick={() => approve.mutate()} disabled={!canApprove(preview, reason) || approve.isPending}
                style={{ marginTop: 8, padding: "8px 16px", borderRadius: 8, border: "none", fontSize: 13, fontWeight: 600,
                  background: "var(--hf-primary)", color: "var(--hf-text-on-solid)", cursor: "pointer", opacity: canApprove(preview, reason) ? 1 : 0.5 }}>
                {approve.isPending ? "Approving..." : "Approve this list"}
              </button>
            </div>
          )}

          {approval && (
            <div role="status" aria-label="Approved list" style={{ maxWidth: 560, padding: "12px 16px", borderRadius: 10, fontSize: 13,
              background: "var(--hf-warning-soft)", border: "1px solid var(--hf-warning-text-deep)", color: "var(--hf-warning-text-deep)" }}>
              <div style={{ fontWeight: 700 }}>Approved: {approval.count} invoice{approval.count === 1 ? "" : "s"}</div>
              <div style={{ marginTop: 4 }}>
                {stale ? "This approval has expired. Preview and approve again."
                  : `A different accounting administrator must run it. It is valid until ${new Date(approval.expiresAt).toLocaleString("en-ZA", { dateStyle: "medium", timeStyle: "short" })}.`}
              </div>
              {!stale && canAct && (
                <button onClick={() => run.mutate(approval)} disabled={run.isPending}
                  style={{ marginTop: 8, padding: "8px 16px", borderRadius: 8, border: "none", fontSize: 13, fontWeight: 600,
                    background: "var(--hf-primary)", color: "var(--hf-text-on-solid)", cursor: "pointer" }}>
                  {run.isPending ? "Posting..." : "Run the repair"}
                </button>
              )}
              {stale && <button onClick={() => setApproval(null)} style={{ marginTop: 8, fontSize: 13 }}>Start again</button>}
            </div>
          )}
          {preview.count > 0 && !canAct && <div style={{ fontSize: 12, color: "var(--hf-text-muted)" }}>Only an accounting administrator can approve or run the repair.</div>}
        </>
      )}
    </div>
  )
}
