// Month-end reconciliation for one bank account: the statement's own balances, what the lines add up to, sign-off, history.
import { useState } from "react"
import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query"
import { apiClient } from "../../api/client"
import { usePermissions } from "../../hooks/usePermission"
import { dateText, errorOf, money, rowsOf, unwrap } from "./bookkeeping.logic"
import { amountOf, isClean, lastMonth, monthName, reviewBody, reviewState, reviewedMessage, signProblem, type ReconFigures, type ReconRecord } from "./reconciliation.logic"
import { btn, card, danger, field, muted, primary, td, th, right } from "./ui"

export default function ReconciliationPanel({ clientId, bankAccountId }: { clientId: string; bankAccountId: string }) {
  const qc = useQueryClient()
  const canSign = usePermissions(["BOOKKEEPING_MANAGE", "BOOKKEEPING_ADMIN"])
  const base = `/api/v1/bookkeeping/clients/${clientId}/bank-accounts/${bankAccountId}/reconciliations`
  const [open, setOpen] = useState(false)
  const start = lastMonth()
  const [year, setYear] = useState(start.year), [month, setMonth] = useState(start.month)
  const [opening, setOpening] = useState(""), [closing, setClosing] = useState(""), [note, setNote] = useState("")
  const [error, setError] = useState<string | null>(null)
  const [reviewing, setReviewing] = useState<string | null>(null), [reviewWhy, setReviewWhy] = useState(""), [reviewedNote, setReviewedNote] = useState<string | null>(null)
  const o = amountOf(opening), c = amountOf(closing)
  const { data: figures } = useQuery<ReconFigures>({
    queryKey: ["bk-recon-figures", bankAccountId, year, month, o, c], enabled: open,
    queryFn: async () => unwrap(await apiClient.get(`${base}/figures?year=${year}&month=${month}${o != null ? `&opening=${o}` : ""}${c != null ? `&closing=${c}` : ""}`)) as ReconFigures,
  })
  const { data: history = [] } = useQuery<ReconRecord[]>({ queryKey: ["bk-recon", bankAccountId], enabled: open, queryFn: async () => rowsOf<ReconRecord>(await apiClient.get(base)) })
  const sign = useMutation({
    mutationFn: () => apiClient.post(base, { year, month, statementOpening: o, statementClosing: c, note: note.trim() || null }),
    onSuccess: () => { setError(null); setNote(""); qc.invalidateQueries({ queryKey: ["bk-recon"] }) }, onError: e => setError(errorOf(e)),
  })
  const review = useMutation({
    mutationFn: (id: string) => apiClient.post(`${base}/${id}/review`, reviewBody(reviewWhy)),
    onSuccess: () => { setError(null); setReviewing(null); setReviewWhy(""); setReviewedNote(reviewedMessage); qc.invalidateQueries({ queryKey: ["bk-recon"] }) },
    onError: e => { setReviewedNote(null); setError(errorOf(e)) },
  })
  if (!open) return <div style={{ marginBottom: 10 }}><button style={btn} onClick={() => setOpen(true)}>Month-end reconciliation</button></div>
  const f = o != null && c != null ? figures : undefined
  const problem = signProblem(f, note)
  const suggested = figures?.suggestedOpening
  const row = (label: string, value: string, bold = false) => <tr><td style={td}>{label}</td><td style={{ ...td, ...right, fontWeight: bold ? 700 : 400 }}>{value}</td></tr>
  return (
    <div style={card}>
      <div style={{ display: "flex", justifyContent: "space-between" }}><h3 style={{ marginTop: 0 }}>Month-end reconciliation</h3><button style={btn} onClick={() => setOpen(false)}>Close</button></div>
      <div style={{ display: "flex", gap: 8, flexWrap: "wrap", marginBottom: 8, alignItems: "center" }}>
        <select aria-label="Reconciliation month" value={month} onChange={e => setMonth(Number(e.target.value))} style={field}>
          {Array.from({ length: 12 }, (_, i) => <option key={i + 1} value={i + 1}>{monthName(2000, i + 1).split(" ")[0]}</option>)}</select>
        <input aria-label="Reconciliation year" type="number" value={year} onChange={e => setYear(Number(e.target.value))} style={{ ...field, width: 90 }} />
        <input aria-label="Statement opening balance" placeholder="Statement opening" value={opening} onChange={e => setOpening(e.target.value)} style={{ ...field, width: 150, textAlign: "right" }} />
        <input aria-label="Statement closing balance" placeholder="Statement closing" value={closing} onChange={e => setClosing(e.target.value)} style={{ ...field, width: 150, textAlign: "right" }} />
        {suggested != null && !opening && <button style={btn} onClick={() => setOpening(String(suggested))}>Use last month's closing ({money(suggested)})</button>}
      </div>
      {f && (
        <table style={{ borderCollapse: "collapse", fontSize: 13, marginBottom: 8 }}><tbody>
          {row("Money in on imported lines", money(f.linesIn))}
          {row("Money out on imported lines", money(f.linesOut))}
          {row("Statement check (opening + in − out − closing)", money(f.statementDifference), f.statementDifference !== 0)}
          {row("Books on the bank's ledger account", f.bookBalance == null ? "Not linked" : money(f.bookBalance))}
          {row("Books less statement closing", f.bookDifference == null ? "—" : money(f.bookDifference), !!f.bookDifference)}
          {row("Lines not yet reconciled", String(f.unreconciled), f.unreconciled > 0)}
        </tbody></table>
      )}
      {f && f.statementDifference !== 0 && <p style={muted}>The imported lines do not add up to the statement. A line may be missing from the import.</p>}
      {f && isClean(f) && <p style={muted}>Everything agrees.</p>}
      {canSign && (
        <div style={{ display: "flex", gap: 8, flexWrap: "wrap", alignItems: "center" }}>
          <input aria-label="Reason for signing off with differences" placeholder="Reason, if anything is open" value={note} onChange={e => setNote(e.target.value)} style={{ ...field, width: 320 }} />
          <button style={primary} disabled={!!problem || sign.isPending} title={problem ?? ""} onClick={() => sign.mutate()}>Sign off</button>
        </div>
      )}
      {error && <div role="alert" style={{ ...danger, marginTop: 8 }}>{error}</div>}
      {history.length > 0 && (
        <table style={{ width: "100%", borderCollapse: "collapse", fontSize: 12, marginTop: 12 }}>
          <thead><tr><th style={th}>Month</th><th style={{ ...th, ...right }}>Closing</th><th style={{ ...th, ...right }}>Difference</th><th style={th}>Open lines</th><th style={th}>Signed</th><th style={th}>Reason</th><th style={th}>Review</th></tr></thead>
          <tbody>{history.map(h => (
            <tr key={h.id} style={{ borderTop: "1px solid var(--hf-border)", opacity: h.current ? 1 : 0.55 }}>
              <td style={td}>{monthName(h.year, h.month)}{h.current ? "" : " (replaced)"}</td><td style={{ ...td, ...right }}>{money(h.statementClosing)}</td>
              <td style={{ ...td, ...right }}>{money(h.statementDifference)}</td><td style={td}>{h.unreconciled}</td><td style={td}>{dateText(h.signedAt)}</td><td style={td}>{h.note || "—"}</td>
              <td style={td}>{reviewState(h) === "REVIEWED" ? <>Reviewed {dateText(h.reviewedAt as string)}{h.reviewNote && <div style={muted}>{h.reviewNote}</div>}</>
                : reviewState(h) === "AWAITING" ? <>Awaiting review{canSign && <>{" "}<button style={btn} onClick={() => { setReviewing(reviewing === h.id ? null : h.id); setError(null) }}>Review</button></>}</>
                : "—"}</td>
            </tr>))}</tbody>
        </table>
      )}
      {reviewedNote && <div role="status" style={{ ...muted, marginTop: 8 }}>{reviewedNote}</div>}
      {reviewing && (
        <div style={{ marginTop: 10, display: "flex", gap: 8, flexWrap: "wrap", alignItems: "center" }}>
          <input aria-label="Why you are reviewing it" placeholder="Only needed if you signed it yourself" value={reviewWhy} onChange={e => setReviewWhy(e.target.value)} style={{ ...field, width: 300 }} />
          <button style={primary} disabled={review.isPending} onClick={() => review.mutate(reviewing)}>Confirm review</button>
          <button style={btn} onClick={() => { setReviewing(null); setReviewWhy("") }}>Cancel</button>
        </div>
      )}
    </div>
  )
}
