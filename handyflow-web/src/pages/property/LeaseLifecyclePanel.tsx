// Where the lease is in its life, the next steps this user may take, and every move so far (PR-15).
import { useState } from "react"
import { useQuery, useMutation, useQueryClient } from "@tanstack/react-query"
import { lifecycleApi, STEP, ACTION, NEEDS_EVIDENCE, NEEDS_REASON } from "../../api/propertyLifecycle.api"
import { toast, errorMessage } from "../../store/toast.store"
import { day } from "./format"
import { Btn, Pill, Field, inp } from "./ui"

export default function LeaseLifecyclePanel({ leaseId }: { leaseId: string }) {
  const qc = useQueryClient()
  const q = useQuery({ queryKey: ["property-lifecycle", leaseId], queryFn: () => lifecycleApi.get(leaseId) })
  const [to, setTo] = useState<string | null>(null)
  const [reason, setReason] = useState(""); const [evidence, setEvidence] = useState("")
  const go = useMutation({
    mutationFn: () => lifecycleApi.move(leaseId, to!, reason, evidence),
    onSuccess: () => { toast.success("Lease updated."); setTo(null); setReason(""); setEvidence(""); qc.invalidateQueries({ queryKey: ["property-lifecycle", leaseId] }); qc.invalidateQueries({ queryKey: ["property-leases"] }) },
    onError: e => toast.error(errorMessage(e, "The lease was not changed.")),
  })
  const v = q.data
  if (!v || !v.lifecycle || !Array.isArray(v.next)) return null
  const needR = to ? NEEDS_REASON(to) : false, needE = to ? NEEDS_EVIDENCE.has(to) : false
  const ok = !!to && (!needR || reason.trim().length > 2) && (!needE || evidence.trim().length > 2)
  const tone = v.lifecycle === "ACTIVE" ? "ok" : ["TERMINATED", "EXPIRED", "CANCELLED"].includes(v.lifecycle) ? undefined : "warn"
  return (
    <div style={{ marginBottom: 12 }}>
      <div style={{ display: "flex", gap: 8, alignItems: "center", flexWrap: "wrap" }}>
        <strong style={{ fontSize: 13 }}>Lease stage</strong><Pill tone={tone}>{STEP[v.lifecycle] ?? v.lifecycle}</Pill>
        {v.next.map(n => <Btn key={n} kind="ghost" onClick={() => { setTo(n); setReason(""); setEvidence("") }}>{ACTION[n] ?? n}</Btn>)}
      </div>
      {to && (
        <div style={{ border: "1px solid var(--hf-border)", borderRadius: 8, padding: 10, marginTop: 8 }}>
          <strong style={{ fontSize: 13 }}>{ACTION[to] ?? to}</strong>
          {needR && <Field label="Reason"><input aria-label="Reason" value={reason} onChange={e => setReason(e.target.value)} style={inp} /></Field>}
          {needE && <Field label="Supporting evidence" hint="For example the notice, a letter, or a reference number."><input aria-label="Supporting evidence" value={evidence} onChange={e => setEvidence(e.target.value)} style={inp} /></Field>}
          <div style={{ display: "flex", gap: 8, marginTop: 6 }}>
            <Btn disabled={!ok || go.isPending} onClick={() => go.mutate()}>Confirm</Btn><Btn kind="ghost" onClick={() => setTo(null)}>Not now</Btn>
          </div>
        </div>)}
      {(v.history ?? []).length > 0 && (
        <details style={{ marginTop: 8, fontSize: 12 }}>
          <summary style={{ cursor: "pointer" }}>History ({(v.history ?? []).length})</summary>
          <ul style={{ margin: "6px 0 0", paddingLeft: 18 }}>
            {(v.history ?? []).map((h, i) => <li key={i}>{day(h.at.slice(0, 10))} · {h.from ? `${STEP[h.from] ?? h.from} → ` : ""}{STEP[h.to] ?? h.to} · {h.by}{h.reason ? ` · ${h.reason}` : ""}{h.evidence ? ` · Evidence: ${h.evidence}` : ""}</li>)}
          </ul>
        </details>)}
    </div>
  )
}
