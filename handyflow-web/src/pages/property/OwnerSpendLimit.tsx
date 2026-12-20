// What an owner allows to be spent on one maintenance job without an approver (PR-25).
import { useEffect, useState } from "react"
import { useQuery, useMutation } from "@tanstack/react-query"
import { jobsApi } from "../../api/propertyJobs.api"
import { toast, errorMessage } from "../../store/toast.store"
import { Btn, Banner, Field, Modal, inp } from "./ui"

export default function OwnerSpendLimit({ ownerId, ownerName, canEdit, onClose }: { ownerId: string; ownerName: string; canEdit: boolean; onClose: () => void }) {
  const q = useQuery({ queryKey: ["owner-limit", ownerId], queryFn: () => jobsApi.limit(ownerId) })
  const [v, setV] = useState("")
  useEffect(() => { if (q.data) setV(q.data.limit == null ? "" : String(q.data.limit)) }, [q.data])
  const ok = v.trim() === "" || (Number.isFinite(Number(v)) && Number(v) >= 0)
  const save = useMutation({
    mutationFn: () => jobsApi.saveLimit(ownerId, v.trim() === "" ? null : Number(v)),
    onSuccess: () => { toast.success("Saved."); onClose() }, onError: e => toast.error(errorMessage(e, "That was not saved.")),
  })
  return (
    <Modal title={`Spending limit: ${ownerName}`} onClose={onClose}>
      <Banner tone="info">A repair quote up to this amount (with VAT) can be approved by the person who manages maintenance. Above it, or when no limit is set, an approver must approve it.</Banner>
      <Field label="Limit per job (R, with VAT)"><input aria-label="Spending limit" style={inp} disabled={!canEdit} value={v} onChange={e => setV(e.target.value)} /></Field>
      <div style={{ display: "flex", justifyContent: "flex-end", gap: 8 }}><Btn kind="ghost" onClick={onClose}>Close</Btn>{canEdit && <Btn disabled={!ok || save.isPending} onClick={() => save.mutate()}>Save</Btn>}</div>
    </Modal>
  )
}
