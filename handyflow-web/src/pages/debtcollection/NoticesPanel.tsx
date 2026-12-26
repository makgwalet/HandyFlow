// src/pages/debtcollection/NoticesPanel.tsx
// Legal notices on a case (Section 129, letters of demand): record what was sent and where, record delivery facts,
// and have a different person review the evidence. Dates shown for Section 129 are advisory only.
import { useState } from "react"
import { useQuery, useMutation, useQueryClient } from "@tanstack/react-query"
import { apiClient } from "../../api/client"
import { TYPE_LABEL, METHOD_LABEL, DELIVERY_LABEL, REVIEW_LABEL, ADDRESS_SOURCES, noticeProblem, deliveryProblem, reviewProblem, canReview } from "./notices.logic"

const unwrap = (r: any) => r.data?.data ?? r.data ?? []
const fmtD = (d: any) => d ? new Date(d).toLocaleDateString("en-ZA", { day: "numeric", month: "short", year: "numeric" }) : "—"
const inp: React.CSSProperties = { width: "100%", padding: "7px 10px", border: "1.5px solid var(--hf-border)", borderRadius: 7, fontSize: 12, boxSizing: "border-box", background: "var(--hf-surface)" }
const btn: React.CSSProperties = { padding: "6px 12px", border: "1px solid var(--hf-border)", borderRadius: 7, background: "var(--hf-surface)", fontSize: 12, fontWeight: 600, cursor: "pointer" }
const BASE = "/api/v1/debtcollection"
const EMPTY = { noticeType: "", noticeVersion: "", addressUsed: "", addressSource: "", dispatchMethod: "", dispatchedDate: "", trackingReference: "", defaultDate: "" }

export default function NoticesPanel({ caseId, canManage, canAdmin, onChanged }: { caseId: string; canManage: boolean; canAdmin: boolean; onChanged?: () => void }) {
  const qc = useQueryClient()
  const [adding, setAdding] = useState(false)
  const [form, setForm] = useState({ ...EMPTY })
  const [acting, setActing] = useState<{ id: string; kind: "delivery" | "review" } | null>(null)
  const [dStatus, setDStatus] = useState("")
  const [dDate, setDDate] = useState("")
  const [dDetail, setDDetail] = useState("")
  const [outcome, setOutcome] = useState("")
  const [note, setNote] = useState("")
  const [error, setError] = useState<string | null>(null)

  const key = ["dc-notices", caseId]
  const { data: notices = [] } = useQuery<any[]>({ queryKey: key, queryFn: async () => unwrap(await apiClient.get(`${BASE}/cases/${caseId}/legal-notices`)) })
  const done = () => { setError(null); qc.invalidateQueries({ queryKey: key }); onChanged?.() }
  const fail = (e: any) => setError(e?.response?.data?.message ?? "Something went wrong. Please try again.")
  const closeAct = () => { setActing(null); setDStatus(""); setDDate(""); setDDetail(""); setOutcome(""); setNote("") }

  const record = useMutation({
    mutationFn: () => apiClient.post(`${BASE}/cases/${caseId}/legal-notices`, {
      noticeType: form.noticeType, noticeVersion: form.noticeVersion.trim(), addressUsed: form.addressUsed.trim(),
      addressSource: form.addressSource || null, dispatchMethod: form.dispatchMethod || null,
      dispatchedDate: form.dispatchedDate || null, trackingReference: form.trackingReference.trim() || null,
      defaultDate: form.defaultDate || null,
    }),
    onSuccess: () => { done(); setAdding(false); setForm({ ...EMPTY }) }, onError: fail,
  })
  const delivery = useMutation({
    mutationFn: (id: string) => apiClient.post(`${BASE}/legal-notices/${id}/delivery`, { status: dStatus, deliveredDate: dDate || null, detail: dDetail.trim() || null }),
    onSuccess: () => { done(); closeAct() }, onError: fail,
  })
  const review = useMutation({
    mutationFn: (id: string) => apiClient.post(`${BASE}/legal-notices/${id}/review`, { outcome, note: note.trim() }),
    onSuccess: () => { done(); closeAct() }, onError: fail,
  })

  const formProblem = noticeProblem(form)

  return (
    <div style={{ marginBottom: 18, paddingTop: 14, borderTop: "1px solid var(--hf-border)" }}>
      <div style={{ display: "flex", justifyContent: "space-between", alignItems: "center", marginBottom: 10 }}>
        <div style={{ fontSize: 10, color: "var(--hf-text-faint)", fontWeight: 700, textTransform: "uppercase", letterSpacing: "0.06em" }}>Legal notices</div>
        {canManage && <button onClick={() => setAdding(a => !a)} style={{ fontSize: 11, color: "var(--hf-orange-text-strong)", background: "none", border: "none", cursor: "pointer", fontWeight: 600 }}>{adding ? "Cancel" : "+ Record notice"}</button>}
      </div>

      {error && <div role="alert" style={{ padding: "7px 10px", marginBottom: 8, borderRadius: 7, fontSize: 12, color: "var(--hf-danger-text)", background: "var(--hf-danger-soft)" }}>{error}</div>}

      {adding && (
        <div style={{ background: "var(--hf-surface)", border: "1px solid var(--hf-border)", borderRadius: 8, padding: 12, marginBottom: 10 }}>
          <div style={{ display: "grid", gridTemplateColumns: "1fr 1fr 1fr", gap: 8, marginBottom: 8 }}>
            <select aria-label="Notice type" value={form.noticeType} onChange={e => setForm(f => ({ ...f, noticeType: e.target.value }))} style={inp}>
              <option value="">Type of notice…</option>
              {Object.entries(TYPE_LABEL).map(([k, v]) => <option key={k} value={k}>{v}</option>)}
            </select>
            <input aria-label="Template version" placeholder="Template version" value={form.noticeVersion} onChange={e => setForm(f => ({ ...f, noticeVersion: e.target.value }))} style={inp} />
            <select aria-label="Address source" value={form.addressSource} onChange={e => setForm(f => ({ ...f, addressSource: e.target.value }))} style={inp}>
              <option value="">Where the address came from…</option>
              {ADDRESS_SOURCES.map(s => <option key={s} value={s}>{s}</option>)}
            </select>
          </div>
          <textarea aria-label="Address used" rows={2} placeholder="Address the notice was sent to" value={form.addressUsed} onChange={e => setForm(f => ({ ...f, addressUsed: e.target.value }))} style={{ ...inp, resize: "vertical", marginBottom: 8 }} />
          <div style={{ display: "grid", gridTemplateColumns: "1fr 1fr 1fr 1fr", gap: 8, marginBottom: 8 }}>
            <select aria-label="Dispatch method" value={form.dispatchMethod} onChange={e => setForm(f => ({ ...f, dispatchMethod: e.target.value }))} style={inp}>
              <option value="">Sent by…</option>
              {Object.entries(METHOD_LABEL).map(([k, v]) => <option key={k} value={k}>{v}</option>)}
            </select>
            <input aria-label="Date sent" type="date" value={form.dispatchedDate} onChange={e => setForm(f => ({ ...f, dispatchedDate: e.target.value }))} style={inp} />
            <input aria-label="Tracking number" placeholder="Tracking number" value={form.trackingReference} onChange={e => setForm(f => ({ ...f, trackingReference: e.target.value }))} style={inp} />
            <input aria-label="Date debtor defaulted" type="date" title="Date the debtor fell into default, if known" value={form.defaultDate} onChange={e => setForm(f => ({ ...f, defaultDate: e.target.value }))} style={inp} />
          </div>
          {formProblem && <div style={{ fontSize: 11, color: "var(--hf-text-muted)", marginBottom: 6 }}>{formProblem}</div>}
          <button style={btn} disabled={!!formProblem || record.isPending} onClick={() => record.mutate()}>Save notice</button>
        </div>
      )}

      {notices.length === 0 ? (
        <div style={{ fontSize: 12, color: "var(--hf-text-faint)" }}>No legal notices recorded on this case.</div>
      ) : (
        <div style={{ display: "flex", flexDirection: "column", gap: 6 }}>
          {notices.map(n => (
            <div key={n.id} style={{ background: "var(--hf-surface)", border: "1px solid var(--hf-border)", borderRadius: 8, padding: "9px 12px", fontSize: 12 }}>
              <div style={{ display: "flex", justifyContent: "space-between" }}>
                <strong>{TYPE_LABEL[n.noticeType] ?? n.noticeType} (v{n.noticeVersion})</strong>
                <span style={{ fontWeight: 700 }}>{DELIVERY_LABEL[n.deliveryStatus] ?? n.deliveryStatus}</span>
              </div>
              <div style={{ color: "var(--hf-text-muted)", margin: "4px 0" }}>
                Sent {fmtD(n.dispatchedDate)}{n.dispatchMethod ? ` by ${METHOD_LABEL[n.dispatchMethod] ?? n.dispatchMethod}` : ""}{n.trackingReference ? ` · tracking ${n.trackingReference}` : ""}
                {n.deliveredDate ? ` · delivered ${fmtD(n.deliveredDate)}` : ""} · to {n.addressUsed}
              </div>
              <div>{REVIEW_LABEL[n.reviewStatus] ?? n.reviewStatus}{n.reviewedByName ? ` by ${n.reviewedByName}` : ""}{n.reviewNote ? ` — ${n.reviewNote}` : ""}</div>
              {n.advisory && (
                <div style={{ marginTop: 4, color: "var(--hf-text-secondary)" }}>
                  {n.advisory.earliestIfBothConditionsMet && <div>Earliest date to consider next steps: {fmtD(n.advisory.earliestIfBothConditionsMet)} (advisory only, not a legal ruling).</div>}
                  {n.advisory.publicHolidaysConfigured === false && <div>Public holidays are not set up, so these business-day dates may be wrong.</div>}
                  {n.advisory.caveat && <div>{n.advisory.caveat}</div>}
                </div>
              )}
              {(canManage || (canAdmin && canReview(n.reviewStatus, n.deliveryStatus))) && (
                <div style={{ display: "flex", gap: 8, marginTop: 8 }}>
                  {canManage && <button style={btn} onClick={() => { closeAct(); setActing({ id: n.id, kind: "delivery" }) }}>Record delivery</button>}
                  {canAdmin && canReview(n.reviewStatus, n.deliveryStatus) && <button style={btn} onClick={() => { closeAct(); setActing({ id: n.id, kind: "review" }) }}>Legal review</button>}
                </div>
              )}
              {acting && acting.id === n.id && acting.kind === "delivery" && (
                <div style={{ marginTop: 8 }}>
                  <div style={{ display: "grid", gridTemplateColumns: "1fr 1fr", gap: 8, marginBottom: 6 }}>
                    <select aria-label="What happened" value={dStatus} onChange={e => setDStatus(e.target.value)} style={inp}>
                      <option value="">What happened…</option>
                      {["DELIVERED", "RETURNED_UNCOLLECTED", "FAILED"].map(k => <option key={k} value={k}>{DELIVERY_LABEL[k]}</option>)}
                    </select>
                    <input aria-label="Date delivered" type="date" disabled={dStatus !== "DELIVERED"} value={dDate} onChange={e => setDDate(e.target.value)} style={inp} />
                  </div>
                  <input aria-label="Delivery detail" placeholder="Detail (optional)" value={dDetail} onChange={e => setDDetail(e.target.value)} style={{ ...inp, marginBottom: 6 }} />
                  <div style={{ fontSize: 11, color: "var(--hf-text-muted)", marginBottom: 6 }}>Saving new delivery facts clears any earlier legal review.</div>
                  {deliveryProblem(dStatus, dDate) && <div style={{ fontSize: 11, color: "var(--hf-text-muted)", marginBottom: 6 }}>{deliveryProblem(dStatus, dDate)}</div>}
                  <div style={{ display: "flex", gap: 8 }}>
                    <button style={btn} disabled={!!deliveryProblem(dStatus, dDate) || delivery.isPending} onClick={() => delivery.mutate(n.id)}>Save delivery</button>
                    <button style={btn} onClick={closeAct}>Back</button>
                  </div>
                </div>
              )}
              {acting && acting.id === n.id && acting.kind === "review" && (
                <div style={{ marginTop: 8 }}>
                  <select aria-label="Review decision" value={outcome} onChange={e => setOutcome(e.target.value)} style={{ ...inp, marginBottom: 6 }}>
                    <option value="">Decision…</option>
                    <option value="ACCEPTED">Accept the evidence</option>
                    <option value="REJECTED">Reject the evidence</option>
                  </select>
                  <textarea aria-label="Review note" rows={2} placeholder="Why" value={note} onChange={e => setNote(e.target.value)} style={{ ...inp, resize: "vertical", marginBottom: 6 }} />
                  <div style={{ fontSize: 11, color: "var(--hf-text-muted)", marginBottom: 6 }}>The reviewer must be a different person from whoever recorded the notice.</div>
                  {reviewProblem(outcome, note) && <div style={{ fontSize: 11, color: "var(--hf-text-muted)", marginBottom: 6 }}>{reviewProblem(outcome, note)}</div>}
                  <div style={{ display: "flex", gap: 8 }}>
                    <button style={btn} disabled={!!reviewProblem(outcome, note) || review.isPending} onClick={() => review.mutate(n.id)}>Save review</button>
                    <button style={btn} onClick={closeAct}>Back</button>
                  </div>
                </div>
              )}
            </div>
          ))}
        </div>
      )}
    </div>
  )
}
