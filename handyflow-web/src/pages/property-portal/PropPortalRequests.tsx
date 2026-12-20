// "Renew my lease" and "End my lease" requests from the tenant portal (PR-19). Sending a request does not change the lease.
import { useState } from "react"
import { useQuery, useMutation, useQueryClient } from "@tanstack/react-query"
import { portalRequests, KIND, STATE } from "../../api/propertyRequests.api"
import { toast, errorMessage } from "../../store/toast.store"
import { day } from "../property/format"

const card: React.CSSProperties = { background: "var(--hf-surface)", border: "1px solid var(--hf-border)", borderRadius: 12, padding: "14px 16px", marginBottom: 8 }
const btn: React.CSSProperties = { padding: "9px 14px", borderRadius: 8, border: "1px solid var(--hf-border)", background: "var(--hf-surface)", fontSize: 13, fontWeight: 600, cursor: "pointer", minHeight: 40 }
const inp: React.CSSProperties = { width: "100%", padding: "10px 12px", border: "1.5px solid var(--hf-border)", borderRadius: 8, fontSize: 15, boxSizing: "border-box", background: "var(--hf-surface)" }
const h: React.CSSProperties = { fontSize: 12, fontWeight: 700, color: "var(--hf-text-secondary)", textTransform: "uppercase", letterSpacing: 0.4, margin: "24px 0 10px" }

export default function PropPortalRequests({ leaseId, readOnly }: { leaseId: string; readOnly: boolean }) {
  const qc = useQueryClient()
  const key = ["prop-portal-requests", leaseId]
  const { data = [] } = useQuery({ queryKey: key, queryFn: () => portalRequests.list(leaseId) })
  const [kind, setKind] = useState<string | null>(null); const [date, setDate] = useState(""); const [note, setNote] = useState("")
  const send = useMutation({
    mutationFn: () => portalRequests.create(leaseId, kind!, date, note),
    onSuccess: () => { toast.success("Your request was sent."); setKind(null); setDate(""); setNote(""); qc.invalidateQueries({ queryKey: key }) },
    onError: e => toast.error(errorMessage(e, "Your request was not sent.")),
  })
  const withdraw = useMutation({ mutationFn: (id: string) => portalRequests.withdraw(leaseId, id), onSuccess: () => qc.invalidateQueries({ queryKey: key }), onError: e => toast.error(errorMessage(e)) })
  const list = Array.isArray(data) ? data : []
  return (
    <>
      <div style={h}>Renew or end your lease</div>
      {!readOnly && !kind && (
        <div style={{ display: "flex", gap: 8, flexWrap: "wrap", marginBottom: 10 }}>
          <button style={btn} onClick={() => setKind("RENEWAL")}>I want to renew my lease</button>
          <button style={btn} onClick={() => setKind("TERMINATION")}>I want to end my lease</button>
        </div>)}
      {kind && (
        <div style={card}>
          <strong style={{ fontSize: 14 }}>{KIND[kind]}</strong>
          <label style={{ display: "block", fontSize: 13, fontWeight: 600, margin: "10px 0" }}>{kind === "RENEWAL" ? "Renew until" : "Last day I will stay"}
            <input type="date" style={inp} value={date} onChange={e => setDate(e.target.value)} /></label>
          {kind === "TERMINATION" && <p style={{ fontSize: 12, color: "var(--hf-text-muted)", margin: "0 0 10px" }}>You need to give at least 20 business days' notice.</p>}
          <label style={{ display: "block", fontSize: 13, fontWeight: 600, marginBottom: 10 }}>Anything you want to tell us (optional)
            <textarea style={{ ...inp, minHeight: 70 }} value={note} maxLength={1000} onChange={e => setNote(e.target.value)} /></label>
          <div style={{ display: "flex", gap: 8 }}>
            <button style={btn} onClick={() => setKind(null)}>Not now</button>
            <button style={{ ...btn, background: "var(--hf-accent)", color: "var(--hf-text-on-solid)" }} disabled={!date || send.isPending} onClick={() => send.mutate()}>Send request</button>
          </div>
        </div>)}
      {list.map(r => (
        <div key={r.id} style={{ ...card, padding: "10px 14px" }}>
          <div style={{ display: "flex", justifyContent: "space-between", gap: 8, fontSize: 13 }}><strong>{KIND[r.kind]}: {day(r.wantedDate)}</strong><span>{STATE[r.status] ?? r.status}</span></div>
          <div style={{ fontSize: 12, color: "var(--hf-text-faint)" }}>Sent {day(r.requestedAt)}</div>
          {r.decisionNote && <div style={{ fontSize: 12, marginTop: 4 }}>From your landlord: {r.decisionNote}</div>}
          {r.status === "PENDING" && !readOnly && <button style={{ ...btn, border: "none", minHeight: 32, padding: "6px 4px", color: "var(--hf-accent-text)", fontSize: 12 }} onClick={() => withdraw.mutate(r.id)}>Withdraw this request</button>}
        </div>))}
      {list.length === 0 && !kind && <p style={{ fontSize: 12, color: "var(--hf-text-faint)" }}>No requests yet.</p>}
    </>
  )
}
