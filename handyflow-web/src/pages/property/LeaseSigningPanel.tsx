// Prepare the lease document, send the signing link, watch who has signed, and download the signed PDF (PR-16).
import { useState } from "react"
import { useQuery, useMutation, useQueryClient } from "@tanstack/react-query"
import { signingApi, signingPdf } from "../../api/propertySigning.api"
import { toast, errorMessage } from "../../store/toast.store"
import { usePermission } from "../../hooks/usePermission"
import { downloadFile } from "../agriculture/agDownload"
import { day } from "./format"
import { Btn, Pill, Banner, Field, inp } from "./ui"

const DOC: Record<string, string> = { DRAFT: "Prepared", SENT: "Out for signing", EXECUTED: "Signed by both", SUPERSEDED: "Replaced by a newer signed version", VOID: "Withdrawn" }
const EVENT: Record<string, string> = { PREPARED: "Prepared", INVITED: "Link sent", REVOKED: "Old link cancelled", OTP_SENT: "Code sent", OTP_FAILED: "Wrong code", VIEWED: "Opened", SIGNED: "Signed", EXECUTED: "Signed copy stored", VOIDED: "Withdrawn" }

export default function LeaseSigningPanel({ leaseId, status }: { leaseId: string; status: string }) {
  const qc = useQueryClient()
  const canLease = usePermission("PROPERTY_LEASE")
  const q = useQuery({ queryKey: ["property-signing", leaseId], queryFn: () => signingApi.view(leaseId) })
  const [note, setNote] = useState("")
  const refresh = () => qc.invalidateQueries({ queryKey: ["property-signing", leaseId] })
  const fail = (m: string) => (e: unknown) => toast.error(errorMessage(e, m))
  const prepare = useMutation({ mutationFn: () => signingApi.prepare(leaseId, note || undefined), onSuccess: () => { toast.success("Lease document prepared."); setNote(""); refresh() }, onError: fail("Not prepared.") })
  const invite = useMutation({ mutationFn: () => signingApi.invite(leaseId), onSuccess: () => { toast.success("Signing link sent."); refresh() }, onError: fail("The link was not sent.") })
  const withdraw = useMutation({ mutationFn: () => signingApi.void(leaseId, "Withdrawn by staff"), onSuccess: () => { toast.success("Withdrawn. Old links no longer work."); refresh() }, onError: fail("Not withdrawn.") })
  const v = q.data
  if (!v || !Array.isArray(v.signers)) return null
  const cur = v.current
  const open = cur && (cur.status === "DRAFT" || cur.status === "SENT")
  const running = !["DRAFT", "UNDER_REVIEW", "PENDING_SIGNATURES"].includes(status)
  const needsAmendment = !!cur && (cur.status === "EXECUTED" || cur.status === "SUPERSEDED") || (running && !cur)
  return (
    <div style={{ marginBottom: 12 }}>
      <h4 style={{ margin: "14px 0 6px" }}>Signing</h4>
      {!v.termsReady && <Banner tone="warn">Your lease terms are not set yet. Add them under Settings, then prepare the document.</Banner>}
      {!v.ownerReady && <Banner tone="warn">This property has no owner. The owner signs as the landlord, so assign one first.</Banner>}
      {cur && (
        <div style={{ display: "flex", gap: 8, alignItems: "center", flexWrap: "wrap", marginBottom: 6 }}>
          <Pill tone={cur.status === "EXECUTED" ? "ok" : "warn"}>{DOC[cur.status] ?? cur.status}</Pill>
          <span style={{ fontSize: 12, color: "var(--hf-text-muted)" }}>{cur.kind === "AMENDMENT" ? "Amendment" : "Lease"} version {cur.version}</span>
          {cur.executedPdfHash && <span style={{ fontSize: 11, color: "var(--hf-text-faint)" }} title={cur.executedPdfHash}>fingerprint {cur.executedPdfHash.slice(0, 12)}…</span>}
        </div>)}
      {v.signers.map(s => (
        <div key={s.role} style={{ fontSize: 13, display: "flex", gap: 8, alignItems: "center", marginBottom: 2 }}>
          <strong style={{ width: 70 }}>{s.role === "LANDLORD" ? "Landlord" : "Tenant"}</strong><span>{s.name}</span>
          <Pill tone={s.status === "SIGNED" ? "ok" : s.status === "INVITED" ? "warn" : undefined}>{s.status === "SIGNED" ? `Signed ${s.signedAt ? day(s.signedAt.slice(0, 10)) : ""}` : s.status === "INVITED" ? "Link sent" : "Waiting"}</Pill>
        </div>))}
      {canLease && (
        <div style={{ display: "flex", gap: 8, flexWrap: "wrap", marginTop: 8 }}>
          {(!cur || !open) && !needsAmendment && <Btn disabled={prepare.isPending || !v.termsReady || !v.ownerReady} onClick={() => prepare.mutate()}>Prepare lease document</Btn>}
          {open && <Btn kind="ghost" onClick={() => downloadFile(signingPdf.preview(leaseId, cur!.id), {}, "Lease preview.pdf")}>Preview PDF</Btn>}
          {open && <Btn disabled={invite.isPending} onClick={() => invite.mutate()}>{cur!.status === "SENT" ? "Resend link" : "Send for signing"}</Btn>}
          {open && <Btn kind="ghost" disabled={withdraw.isPending} onClick={() => withdraw.mutate()}>Withdraw</Btn>}
          {cur?.status === "EXECUTED" && <Btn kind="ghost" onClick={() => downloadFile(signingPdf.executed(leaseId), {}, "Signed lease.pdf")}>Download signed lease</Btn>}
        </div>)}
      {canLease && needsAmendment && !open && (
        <div style={{ border: "1px solid var(--hf-border)", borderRadius: 8, padding: 10, marginTop: 8 }}>
          <strong style={{ fontSize: 13 }}>Amendment</strong>
          <div style={{ fontSize: 12, color: "var(--hf-text-muted)" }}>A signed lease is never changed. A change becomes a new version that both parties sign.</div>
          <Field label="What changes"><input aria-label="What changes" value={note} onChange={e => setNote(e.target.value)} style={inp} /></Field>
          <Btn disabled={prepare.isPending || note.trim().length < 3 || !v.termsReady || !v.ownerReady} onClick={() => prepare.mutate()}>Prepare amendment</Btn>
        </div>)}
      {v.events.length > 0 && (
        <details style={{ marginTop: 8, fontSize: 12 }}>
          <summary style={{ cursor: "pointer" }}>Signing history ({v.events.length})</summary>
          <ul style={{ margin: "6px 0 0", paddingLeft: 18 }}>{v.events.map((e, i) => <li key={i}>{day(e.at.slice(0, 10))} · {EVENT[e.event] ?? e.event}{e.signer ? ` · ${e.signer === "LANDLORD" ? "landlord" : "tenant"}` : ""}{e.detail ? ` · ${e.detail}` : ""}</li>)}</ul>
        </details>)}
    </div>
  )
}
