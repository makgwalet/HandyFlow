// Staff invite an owner to the owner portal, and take access away (PR-21).
import { useState } from "react"
import { useQuery, useMutation, useQueryClient } from "@tanstack/react-query"
import { ownerAccessApi } from "../../api/propertyOwnerPortal.api"
import { toast, errorMessage } from "../../store/toast.store"
import { day } from "./format"
import { Btn, Pill, Field, Modal, inp } from "./ui"

const STATE: Record<string, string> = { PENDING: "Invited", ACTIVE: "Has access", REVOKED: "Removed" }

export default function OwnerPortalAccess({ ownerId, ownerName, email, canEdit, onClose }: { ownerId: string; ownerName: string; email: string | null; canEdit: boolean; onClose: () => void }) {
  const qc = useQueryClient()
  const key = ["property-owner-portal-access", ownerId]
  const q = useQuery({ queryKey: key, queryFn: () => ownerAccessApi.list(ownerId) })
  const [to, setTo] = useState(email ?? "")
  const invite = useMutation({
    mutationFn: () => ownerAccessApi.invite(ownerId, to),
    onSuccess: () => { toast.success("Invitation sent."); qc.invalidateQueries({ queryKey: key }) },
    onError: e => toast.error(errorMessage(e, "The invitation was not sent.")),
  })
  const revoke = useMutation({
    mutationFn: (id: string) => ownerAccessApi.revoke(ownerId, id),
    onSuccess: () => { toast.success("Access removed."); qc.invalidateQueries({ queryKey: key }) },
    onError: e => toast.error(errorMessage(e, "Could not remove access.")),
  })
  const rows = (Array.isArray(q.data) ? q.data : []).filter(g => g.status !== "REVOKED")
  return (
    <Modal title={`Owner portal for ${ownerName}`} onClose={onClose}>
      <p style={{ fontSize: 13, margin: "0 0 10px" }}>The owner can see statements, rent owing and signed leases online. They cannot change anything.</p>
      {rows.length === 0 && <p style={{ fontSize: 13, color: "var(--hf-text-muted)" }}>Nobody has been invited yet.</p>}
      {rows.map(g => (
        <div key={g.id} style={{ display: "flex", gap: 8, alignItems: "center", justifyContent: "space-between", padding: "6px 0", fontSize: 13 }}>
          <span>{g.email} <Pill tone={g.status === "ACTIVE" ? "ok" : "warn"}>{STATE[g.status]}</Pill> <span style={{ color: "var(--hf-text-faint)" }}>{g.status === "ACTIVE" ? day(g.acceptedAt) : day(g.invitedAt)}</span></span>
          {canEdit && <Btn kind="ghost" disabled={revoke.isPending} onClick={() => revoke.mutate(g.id)}>Remove</Btn>}
        </div>))}
      {canEdit && <>
        <Field label="Send an invitation to"><input aria-label="Invite email" style={inp} type="email" value={to} onChange={e => setTo(e.target.value)} /></Field>
        <div style={{ display: "flex", justifyContent: "flex-end", gap: 8, marginTop: 12 }}><Btn kind="ghost" onClick={onClose}>Close</Btn><Btn disabled={!to.includes("@") || invite.isPending} onClick={() => invite.mutate()}>Send invitation</Btn></div>
      </>}
    </Modal>
  )
}
