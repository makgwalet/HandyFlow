// Yearly sum-insured review: is each policy still insured for about what it would cost to replace?
import { useState } from "react"
import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query"
import { apiClient } from "../../api/client"
import { errorText } from "../../api/projectDocs"
import { usePermissions } from "../../hooks/usePermission"
import { toast } from "../../store/toast.store"
import { Btn, Dialog, Empty, ErrorLine, Pill, SectionTitle, card, day, muted, th, td } from "../projects/tabs/pmKit"
import { LINES, REVIEW_SOURCES, REVIEW_STATE_LABEL, coverNote, emptyReview, labelOf, reviewProblem, reviewRequest, reviewTone } from "./insurance.logic"
import type { ReviewForm } from "./insurance.logic"
import { Input, Pick, money } from "./parts"

interface DueRow { policyId: string; policyNumber: string; insurerName: string; lineOfBusiness: string; assetReference: string | null; sumInsured: number; lastReviewedOn: string | null; lastReplacementCost: number | null; dueOn: string; state: string; coverPercent: number | null; underInsured: boolean }
interface Past { id: string; reviewedOn: string; previousSum: number | null; replacementCost: number; newSum: number | null; source: string; note: string | null; reviewerName: string | null; coverPercentAfter: number | null }
const unwrap = <T,>(r: any) => ((r.data as any)?.data ?? r.data) as T

export default function ReviewsTab() {
  const canWrite = usePermissions(["INSURANCE_POLICY_MANAGE", "INSURANCE_MANAGE", "INSURANCE_ADMIN"])
  const [open, setOpen] = useState<DueRow | null>(null)
  const [all, setAll] = useState(false)
  const { data = [], isLoading, isError } = useQuery<DueRow[]>({ queryKey: ["ins-reviews"], queryFn: async () => unwrap<DueRow[]>(await apiClient.get("/api/v1/insurance/reviews/due")) ?? [] })
  const rows = all ? data : data.filter(r => r.state !== "OK" || r.underInsured)
  return (
    <div>
      <SectionTitle>Yearly sum-insured review</SectionTitle>
      <div style={{ ...muted, marginBottom: 10 }}>Once a year, check that each policy still covers what it would cost to replace. Insuring for much less than that can cut a claim payout.</div>
      <div style={{ display: "flex", gap: 8, marginBottom: 12 }}>
        <Btn small kind={!all ? "primary" : "secondary"} onClick={() => setAll(false)}>Needs a review</Btn>
        <Btn small kind={all ? "primary" : "secondary"} onClick={() => setAll(true)}>All policies in force</Btn>
      </div>
      <div style={{ ...card, padding: 0, overflowX: "auto" }}>
        {isLoading ? <Empty>Loading…</Empty> : isError ? <Empty>Could not load. Please try again.</Empty> : rows.length === 0 ? <Empty>{all ? "No policies in force with a sum insured." : "Every review is up to date."}</Empty> : (
          <table style={{ width: "100%", borderCollapse: "collapse" }}>
            <thead><tr><th style={th}>Policy</th><th style={th}>Cover</th><th style={{ ...th, textAlign: "right" }}>Sum insured</th><th style={th}>Last review</th><th style={th}>Status</th>{canWrite && <th style={th} />}</tr></thead>
            <tbody>{rows.map(r => (
              <tr key={r.policyId}>
                <td style={td}><b>{r.policyNumber}</b><div style={muted}>{r.insurerName}{r.assetReference ? ` · ${r.assetReference}` : ""}</div></td>
                <td style={td}>{labelOf(LINES, r.lineOfBusiness)}</td>
                <td style={{ ...td, textAlign: "right" }}>{money(r.sumInsured)}</td>
                <td style={td}>{r.lastReviewedOn ? day(r.lastReviewedOn) : "Never"}{r.coverPercent != null && <div style={muted}>{r.coverPercent}% of replacement cost</div>}</td>
                <td style={td}><Pill tone={reviewTone(r.state)}>{REVIEW_STATE_LABEL[r.state] ?? r.state}</Pill><div style={muted}>Due {day(r.dueOn)}</div>{r.underInsured && <div style={{ marginTop: 3 }}><Pill tone="danger">Under-insured</Pill></div>}</td>
                {canWrite && <td style={{ ...td, textAlign: "right" }}><Btn small kind="primary" onClick={() => setOpen(r)}>Review</Btn></td>}
              </tr>))}</tbody>
          </table>)}
      </div>
      {open && <ReviewDialog row={open} canWrite={canWrite} onClose={() => setOpen(null)} />}
    </div>
  )
}

function ReviewDialog({ row, canWrite, onClose }: { row: DueRow; canWrite: boolean; onClose: () => void }) {
  const qc = useQueryClient()
  const [f, setF] = useState<ReviewForm>(() => emptyReview(row.sumInsured))
  const [err, setErr] = useState("")
  const set = (k: keyof ReviewForm) => (v: string) => setF(s => ({ ...s, [k]: v }))
  const past = useQuery<Past[]>({ queryKey: ["ins-review-history", row.policyId], queryFn: async () => unwrap<Past[]>(await apiClient.get(`/api/v1/insurance/policies/${row.policyId}/reviews`)) ?? [] })
  const save = useMutation({
    mutationFn: () => apiClient.post(`/api/v1/insurance/policies/${row.policyId}/reviews`, reviewRequest(f, row.sumInsured)),
    onSuccess: () => { toast.success("Review recorded"); for (const k of ["ins-reviews", "ins-review-history", "ins-review-totals", "ins-policies", "ins-overview"]) qc.invalidateQueries({ queryKey: [k] }); onClose() },
    onError: async e => setErr(await errorText(e, "That did not work")),
  })
  const submit = () => { const p = reviewProblem(f); if (p) { setErr(p); return } setErr(""); save.mutate() }
  const note = coverNote(Number(f.newSumInsured) || row.sumInsured, Number(f.replacementCost))
  return (
    <Dialog title={`Review ${row.policyNumber}`} onClose={onClose} width={560}
      footer={canWrite ? <><Btn onClick={onClose}>Cancel</Btn><Btn kind="primary" disabled={save.isPending} onClick={submit}>{save.isPending ? "Saving…" : "Record review"}</Btn></> : <Btn onClick={onClose}>Close</Btn>}>
      <div style={{ ...muted, marginBottom: 8 }}>Sum insured now: {money(row.sumInsured)}</div>
      {canWrite && <>
        <Input label="Review date" type="date" value={f.reviewedOn} onChange={set("reviewedOn")} />
        <Input label="What it would cost to replace (R)" type="number" min="0" value={f.replacementCost} onChange={set("replacementCost")} />
        <Input label="New sum insured (R)" type="number" min="0" value={f.newSumInsured} onChange={set("newSumInsured")} hint="Leave as it is to keep the current sum. A new figure is also updated on the policy." />
        <Pick label="Where the figure comes from" value={f.source} onChange={set("source")} options={REVIEW_SOURCES} />
        <Input label="Note" value={f.note} onChange={set("note")} />
        {note && <div style={{ marginTop: 6 }}><Pill tone={note.tone}>{note.text}</Pill></div>}
        {err && <ErrorLine text={err} />}
      </>}
      <div style={{ fontSize: 13, fontWeight: 700, margin: "14px 0 4px" }}>Earlier reviews</div>
      {(past.data ?? []).length === 0 ? <div style={muted}>None yet.</div> : (past.data ?? []).map(p => (
        <div key={p.id} style={{ fontSize: 12, marginBottom: 4 }}>{day(p.reviewedOn)} · replacement {money(p.replacementCost)}{p.newSum != null ? ` · sum changed to ${money(p.newSum)}` : " · sum kept"}{p.reviewerName ? ` · ${p.reviewerName}` : ""}</div>))}
    </Dialog>
  )
}
