import { useState } from "react"
import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query"
import { apiClient } from "../../api/client"
import { money } from "./auditPractice.logic"

const BASE = "/api/v1/audit-practice/engagements"
const unwrap = (r: any) => r?.data?.data ?? r?.data
const inp: React.CSSProperties = { padding: "7px 10px", border: "1.5px solid var(--hf-border)", borderRadius: 7, fontSize: 13, background: "var(--hf-surface)", color: "var(--hf-text)" }
const btn: React.CSSProperties = { padding: "6px 12px", border: "1px solid var(--hf-border)", borderRadius: 7, background: "var(--hf-surface)", fontSize: 12, fontWeight: 600, cursor: "pointer" }

interface LinkRow { id: string; confirmationId: string; status: string; showAmount: boolean; expiresAt: string; createdAt: string; answeredAt: string | null; emailedTo?: string | null; emailedAt?: string | null }
interface RespRow { id: string; confirmationId: string; agrees: boolean; amount: number | null; responderName: string; responderRole: string | null; comment: string | null; receivedAt: string; reviewStatus: string; reviewNote: string | null }
interface Net { links: LinkRow[]; responses: RespRow[] }
const day = (s: string | null) => (s ? s.slice(0, 10) : "")

/** The other party's side of one confirmation: make a one-time link, see the answer, accept it into the register or set it aside. */
export function ConfirmationNetwork({ engagementId, confId, reference, status, bookAmount, currency, open, manage, onChanged }: {
  engagementId: string; confId: string; reference: string; status: string; bookAmount: number | null; currency: string | null; open: boolean; manage: boolean; onChanged?: () => void
}) {
  const qc = useQueryClient()
  const [error, setError] = useState<string | null>(null)
  const [making, setMaking] = useState<{ days: string; showAmount: boolean; email: string } | null>(null)
  const [created, setCreated] = useState<{ url: string; emailQueued: boolean } | null>(null)
  const [rev, setRev] = useState<{ id: string; action: "accept" | "dismiss"; note: string } | null>(null)
  const q = useQuery<Net>({
    queryKey: ["ap-conf-net", engagementId],
    queryFn: async () => { const d = unwrap(await apiClient.get(`${BASE}/${engagementId}/confirmation-links`)); return { links: Array.isArray(d?.links) ? d.links : [], responses: Array.isArray(d?.responses) ? d.responses : [] } },
  })
  const fail = (e: any) => setError(e?.response?.data?.message ?? "Could not save. Please try again.")
  const refresh = () => { setError(null); qc.invalidateQueries({ queryKey: ["ap-conf-net", engagementId] }); qc.invalidateQueries({ queryKey: ["ap-conf", engagementId] }); onChanged?.() }
  const make = useMutation({
    mutationFn: async () => unwrap(await apiClient.post(`${BASE}/${engagementId}/confirmation-links/${confId}`, { days: making!.days.trim() === "" ? null : Number(making!.days), showAmount: making!.showAmount, email: making!.email.trim() === "" ? null : making!.email.trim() })),
    onSuccess: (d: any) => { setMaking(null); setCreated(d?.url ? { url: d.url, emailQueued: !!d.emailQueued } : null); refresh() }, onError: fail,
  })
  const revoke = useMutation({ mutationFn: (lid: string) => apiClient.post(`${BASE}/${engagementId}/confirmation-links/${confId}/${lid}/revoke`, {}), onSuccess: () => { setCreated(null); refresh() }, onError: fail })
  const review = useMutation({
    mutationFn: () => apiClient.post(`${BASE}/${engagementId}/confirmation-links/${confId}/responses/${rev!.id}`, { action: rev!.action, note: rev!.note.trim() || null }),
    onSuccess: () => { setRev(null); refresh() }, onError: fail,
  })
  const links = (q.data?.links ?? []).filter(l => l.confirmationId === confId)
  const live = links.find(l => l.status === "ACTIVE" && new Date(l.expiresAt).getTime() > Date.now())
  const responses = (q.data?.responses ?? []).filter(r => r.confirmationId === confId)
  const canLink = manage && open && (status === "SENT" || status === "NO_REPLY") && !live
  if (!live && responses.length === 0 && !canLink) return null
  return (
    <div style={{ marginTop: 4, fontSize: 13 }}>
      {error && <p role="alert" style={{ color: "var(--hf-danger-text)", margin: "2px 0" }}>{error}</p>}
      {live && (
        <div style={{ color: "var(--hf-text-secondary)" }}>
          A link for {reference} is out, open until {day(live.expiresAt)}{live.showAmount ? " (shows the books amount)" : ""}{live.emailedTo ? `, emailed to ${live.emailedTo} on ${day(live.emailedAt ?? null)}` : ""}.{" "}
          {manage && open && <button style={btn} onClick={() => revoke.mutate(live.id)}>Cancel the link for {reference}</button>}
        </div>
      )}
      {created && (
        <div style={{ margin: "4px 0" }}>
          <div>{created.emailQueued ? "An email with the link has been queued. If it does not arrive, send this link yourself. " : "Send this link to the other party. "}It is shown only now and works once:</div>
          <input readOnly aria-label={`Link for ${reference}`} style={{ ...inp, width: "100%", boxSizing: "border-box" }} value={created.url} onFocus={e => e.currentTarget.select()} />
        </div>
      )}
      {responses.map(r => (
        <div key={r.id} style={{ margin: "4px 0", padding: "4px 8px", borderLeft: "2px solid var(--hf-border-subtle)" }}>
          <strong>Answer from {r.responderName}</strong>{r.responderRole ? `, ${r.responderRole}` : ""} · {day(r.receivedAt)} · {r.agrees ? "says it is correct" : "says it differs"}
          {r.amount !== null && <> · {currency ?? ""} {money(r.amount)}</>}
          {r.comment && <div>Comment: {r.comment}</div>}
          {r.reviewStatus === "PENDING" && manage && open && rev?.id !== r.id && (
            <div style={{ display: "flex", gap: 6, marginTop: 3 }}>
              <button style={btn} onClick={() => setRev({ id: r.id, action: "accept", note: "" })}>Accept answer for {reference}</button>
              <button style={btn} onClick={() => setRev({ id: r.id, action: "dismiss", note: "" })}>Set answer aside for {reference}</button>
            </div>
          )}
          {r.reviewStatus === "PENDING" && !(manage && open) && <div style={{ color: "var(--hf-text-muted)" }}>Waiting for review.</div>}
          {r.reviewStatus === "ACCEPTED" && <div style={{ color: "var(--hf-text-secondary)" }}>Accepted into the register as a reply received directly.{r.reviewNote ? ` Note: ${r.reviewNote}` : ""}</div>}
          {r.reviewStatus === "DISMISSED" && <div style={{ color: "var(--hf-text-secondary)" }}>Set aside: {r.reviewNote}</div>}
          {rev?.id === r.id && (
            <div style={{ display: "flex", gap: 6, flexWrap: "wrap", marginTop: 3, alignItems: "center" }}>
              <input aria-label="Review note" style={{ ...inp, minWidth: 280 }} value={rev.note} onChange={e => setRev({ ...rev, note: e.target.value })}
                placeholder={rev.action === "accept" ? "Explanation of any difference (optional)" : "Why it is set aside"} />
              <button style={btn} disabled={(rev.action === "dismiss" && !rev.note.trim()) || review.isPending} onClick={() => review.mutate()}>{rev.action === "accept" ? "Confirm: accept" : "Confirm: set aside"}</button>
              <button style={btn} onClick={() => setRev(null)}>Cancel</button>
            </div>
          )}
        </div>
      ))}
      {canLink && !making && <button style={btn} onClick={() => setMaking({ days: "", showAmount: false, email: "" })}>Make a link for {reference}</button>}
      {making && (
        <div style={{ display: "flex", gap: 6, flexWrap: "wrap", alignItems: "center", marginTop: 3 }}>
          <input aria-label="Days the link stays open" style={{ ...inp, width: 150 }} inputMode="numeric" placeholder="Days open (30)" value={making.days} onChange={e => setMaking({ ...making, days: e.target.value })} />
          {bookAmount !== null && <label><input type="checkbox" checked={making.showAmount} onChange={e => setMaking({ ...making, showAmount: e.target.checked })} /> Show the books amount to the other party</label>}
          <input aria-label="Email the link to" style={{ ...inp, minWidth: 220 }} placeholder="Email the link to (optional)" value={making.email} onChange={e => setMaking({ ...making, email: e.target.value })} />
          <button style={btn} disabled={make.isPending} onClick={() => make.mutate()}>Make link</button>
          <button style={btn} onClick={() => setMaking(null)}>Cancel</button>
        </div>
      )}
    </div>
  )
}
