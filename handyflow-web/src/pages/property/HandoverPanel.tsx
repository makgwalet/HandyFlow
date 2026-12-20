// Handing an arrears lease to a collector or attorney (PR-24): the pack of what was already sent, the record, and closing it.
import { useState } from "react"
import { useQuery, useMutation, useQueryClient } from "@tanstack/react-query"
import { handoverApi } from "../../api/propertyEscalation.api"
import { toast, errorMessage } from "../../store/toast.store"
import { usePermission } from "../../hooks/usePermission"
import { Btn, Banner, Field, Pill, inp } from "./ui"
import { money, day } from "./format"

export default function HandoverPanel({ leaseId }: { leaseId: string }) {
  const qc = useQueryClient()
  const can = usePermission("PROPERTY_FINANCE") || usePermission("PROPERTY_ADMIN")
  const list = useQuery({ queryKey: ["handover", leaseId], queryFn: () => handoverApi.list(leaseId) })
  const [open, setOpen] = useState(false)
  const pack = useQuery({ queryKey: ["handover-pack", leaseId], queryFn: () => handoverApi.pack(leaseId), enabled: open, retry: false })
  const [to, setTo] = useState(""), [ref, setRef] = useState(""), [note, setNote] = useState("")
  const done = () => { qc.invalidateQueries({ queryKey: ["handover", leaseId] }); setOpen(false); setTo(""); setRef(""); setNote("") }
  const go = useMutation({ mutationFn: () => handoverApi.handOver(leaseId, { handedTo: to, reference: ref, note }), onSuccess: () => { toast.success("Handed over."); done() }, onError: e => toast.error(errorMessage(e, "That did not work.")) })
  const close = useMutation({ mutationFn: (v: { id: string; settled: boolean }) => handoverApi.close(leaseId, v.id, { settled: v.settled, note: "" }), onSuccess: () => { toast.success("Closed."); done() }, onError: e => toast.error(errorMessage(e, "That did not work.")) })
  const current = (list.data ?? []).find(h => h.status === "HANDED")
  if (!can && !(list.data ?? []).length) return null
  return (
    <div style={{ marginTop: 20 }}>
      <h4 style={{ margin: "0 0 8px" }}>Hand-over for collection</h4>
      {(list.data ?? []).map(h => (
        <p key={h.id} style={{ fontSize: 13, margin: "4px 0" }}><Pill tone={h.status === "HANDED" ? "warn" : h.status === "SETTLED" ? "ok" : "info"}>{h.status === "HANDED" ? "With collector" : h.status === "SETTLED" ? "Settled" : "Withdrawn"}</Pill>{" "}
          {h.handedTo}{h.reference ? ` (${h.reference})` : ""} · {money(h.amountOwing)} on {day(h.handedAt)}
          {h.status === "HANDED" && can && <> · <button style={{ border: 0, background: "none", color: "var(--hf-primary)", cursor: "pointer" }} onClick={() => close.mutate({ id: h.id, settled: true })}>Mark settled</button> · <button style={{ border: 0, background: "none", color: "var(--hf-primary)", cursor: "pointer" }} onClick={() => close.mutate({ id: h.id, settled: false })}>Take back</button></>}</p>
      ))}
      {can && !current && !open && <Btn kind="ghost" onClick={() => setOpen(true)}>Hand over for collection</Btn>}
      {open && (
        <div>
          {pack.isError && <Banner tone="warn">This lease has no overdue amount, so there is nothing to hand over.</Banner>}
          {pack.data && <>
            <Banner tone="info">{pack.data.lessee}, {pack.data.unit}: {money(pack.data.overdue)} overdue, oldest {pack.data.daysOverdue} days.
              {" "}{pack.data.noticesSent.length} notice(s) and {pack.data.reminders.length} reminder(s) already sent.</Banner>
            <p style={{ fontSize: 12, color: "var(--hf-text-muted)" }}>This records the hand-over. It does not open a case in Debt Collection. Check the notices before you hand over.</p>
            <Field label="Handed to"><input aria-label="Handed to" style={inp} value={to} onChange={e => setTo(e.target.value)} /></Field>
            <Field label="Their reference"><input aria-label="Their reference" style={inp} value={ref} onChange={e => setRef(e.target.value)} /></Field>
            <Field label="Note"><input aria-label="Hand-over note" style={inp} value={note} onChange={e => setNote(e.target.value)} /></Field>
            <Btn disabled={go.isPending || to.trim().length < 2} onClick={() => go.mutate()}>Hand over</Btn>{" "}
          </>}
          <Btn kind="ghost" onClick={() => setOpen(false)}>Cancel</Btn>
        </div>
      )}
    </div>
  )
}
