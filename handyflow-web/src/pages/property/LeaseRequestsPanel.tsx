// What the tenant has asked for (renew or end the lease), and the answer (PR-19). Answering does not change the lease; staff then use Renew or Terminate.
import { useState } from "react"
import { useQuery, useMutation, useQueryClient } from "@tanstack/react-query"
import { staffRequests, KIND, STATE } from "../../api/propertyRequests.api"
import { toast, errorMessage } from "../../store/toast.store"
import { usePermission } from "../../hooks/usePermission"
import { day } from "./format"
import { Btn, Pill, Field, inp } from "./ui"

export default function LeaseRequestsPanel({ leaseId }: { leaseId: string }) {
  const qc = useQueryClient()
  const can = usePermission("PROPERTY_MANAGE") || usePermission("PROPERTY_ADMIN")
  const key = ["property-lease-requests", leaseId]
  const q = useQuery({ queryKey: key, queryFn: () => staffRequests.list(leaseId) })
  const [open, setOpen] = useState<{ id: string; accept: boolean } | null>(null); const [note, setNote] = useState("")
  const go = useMutation({
    mutationFn: () => staffRequests.decide(open!.id, open!.accept, note),
    onSuccess: () => { toast.success("The tenant has been told."); setOpen(null); setNote(""); qc.invalidateQueries({ queryKey: key }); qc.invalidateQueries({ queryKey: ["property-lifecycle", leaseId] }) },
    onError: e => toast.error(errorMessage(e, "That was not saved.")),
  })
  const rows = Array.isArray(q.data) ? q.data : []
  if (rows.length === 0) return null
  return (
    <div style={{ marginBottom: 12 }}>
      <strong style={{ fontSize: 13 }}>Tenant requests</strong>
      {rows.map(r => (
        <div key={r.id} style={{ border: "1px solid var(--hf-border)", borderRadius: 8, padding: 10, marginTop: 6, fontSize: 13 }}>
          <div style={{ display: "flex", gap: 8, alignItems: "center", flexWrap: "wrap" }}>
            <strong>{KIND[r.kind]}: {day(r.wantedDate)}</strong>
            <Pill tone={r.status === "PENDING" ? "warn" : r.status === "ACCEPTED" ? "ok" : undefined}>{STATE[r.status] ?? r.status}</Pill>
            <span style={{ color: "var(--hf-text-faint)", fontSize: 12 }}>Sent {day(r.requestedAt)}</span>
          </div>
          {r.note && <div style={{ marginTop: 4 }}>{r.note}</div>}
          {r.decisionNote && <div style={{ marginTop: 4, color: "var(--hf-text-muted)" }}>Our answer: {r.decisionNote}</div>}
          {r.status === "PENDING" && can && (
            <div style={{ display: "flex", gap: 8, marginTop: 6 }}>
              <Btn onClick={() => { setOpen({ id: r.id, accept: true }); setNote("") }}>Accept</Btn>
              <Btn kind="ghost" onClick={() => { setOpen({ id: r.id, accept: false }); setNote("") }}>Decline</Btn>
            </div>)}
          {open?.id === r.id && (
            <div style={{ marginTop: 8 }}>
              <Field label={open.accept ? "Message to the tenant (optional)" : "Reason (the tenant will read this)"}>
                <input aria-label="Answer note" value={note} onChange={e => setNote(e.target.value)} style={inp} /></Field>
              <div style={{ display: "flex", gap: 8, marginTop: 6 }}>
                <Btn disabled={go.isPending || (!open.accept && note.trim().length < 3)} onClick={() => go.mutate()}>{open.accept ? "Send acceptance" : "Send decline"}</Btn>
                <Btn kind="ghost" onClick={() => setOpen(null)}>Not now</Btn>
              </div>
              {open.accept && <p style={{ fontSize: 12, color: "var(--hf-text-muted)", margin: "6px 0 0" }}>This tells the tenant. To change the lease itself, use Renew or End the lease.</p>}
            </div>)}
        </div>))}
    </div>
  )
}
