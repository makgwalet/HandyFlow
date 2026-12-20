// What happened to a statement's ledger journals, with "post again" when one failed (PR-20). Shows nothing while posting is off.
import { useQuery, useMutation, useQueryClient } from "@tanstack/react-query"
import { ownerGlApi, type OwnerGlPost } from "../../api/propertyOwnerGl.api"
import { toast, errorMessage } from "../../store/toast.store"
import { Btn, Pill } from "./ui"

export default function OwnerGlStatus({ id, status, canRetry, bankAccountId }: { id: string; status: string; canRetry: boolean; bankAccountId?: string }) {
  const qc = useQueryClient()
  const cfg = useQuery({ queryKey: ["property-owner-gl"], queryFn: ownerGlApi.settings })
  const on = !!cfg.data?.enabled && status !== "DRAFT"
  const q = useQuery({ queryKey: ["property-owner-gl-posts", id, status], queryFn: () => ownerGlApi.posts(id), enabled: on })
  const again = useMutation({
    mutationFn: (event: string) => ownerGlApi.retry(id, event, bankAccountId),
    onSuccess: () => { toast.success("Tried again."); qc.invalidateQueries({ queryKey: ["property-owner-gl-posts", id] }) },
    onError: e => toast.error(errorMessage(e, "Could not post it.")),
  })
  if (!on) return null
  const posts = Array.isArray(q.data) ? q.data : []
  const latest = (ev: string): OwnerGlPost | undefined => posts.find(p => p.event === ev)
  const events = status === "PAID" ? ["ISSUE", "PAID"] : ["ISSUE"]
  return (
    <div style={{ display: "flex", gap: 6, flexWrap: "wrap", marginTop: 4 }}>
      {events.map(ev => {
        const p = latest(ev)
        const label = ev === "ISSUE" ? "Statement" : "Payout"
        if (!p) return <Pill key={ev} tone="warn">{label}: not in ledger</Pill>
        return (
          <span key={ev} style={{ display: "inline-flex", gap: 4, alignItems: "center" }} title={p.message ?? undefined}>
            <Pill tone={p.status === "POSTED" ? "ok" : p.status === "FAILED" ? "bad" : undefined}>{label}: {p.status === "POSTED" ? "in ledger" : p.status === "SKIPPED" ? "nothing to post" : "not posted"}</Pill>
            {p.status === "FAILED" && canRetry && <Btn kind="ghost" disabled={again.isPending} onClick={() => again.mutate(ev)}>Post again</Btn>}
          </span>)
      })}
    </div>
  )
}
