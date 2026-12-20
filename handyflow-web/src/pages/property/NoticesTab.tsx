// Statutory notices for a lease: the Consumer Protection Act expiry notice (with its window), tenant cancellation, breach.
import { useState } from "react"
import { useQuery, useMutation, useQueryClient } from "@tanstack/react-query"
import { propertyApi, pdfPath, type Notice } from "../../api/propertyLedger.api"
import { downloadFile } from "../agriculture/agDownload"
import { toast, errorMessage } from "../../store/toast.store"
import { usePermission } from "../../hooks/usePermission"
import { money, day } from "./format"
import { todayLocal } from "./dateHelpers"
import LeasePicker from "./LeasePicker"
import { Btn, Pill, Banner, Empty, Field, Modal, Table, th, td, inp } from "./ui"

const TYPE: Record<string, string> = { CPA_EXPIRY: "Lease expiry", TENANT_CANCELLATION: "Tenant cancellation", BREACH: "Breach" }

export default function NoticesTab() {
  const qc = useQueryClient()
  const canManage = usePermission("PROPERTY_LEASE")
  const [id, setId] = useState<string>()
  const [giving, setGiving] = useState<null | "expiry" | "cancellation" | "breach">(null)
  const cpa = useQuery({ queryKey: ["property-cpa", id], enabled: !!id, queryFn: () => propertyApi.cpa(id!) })
  const list = useQuery({ queryKey: ["property-notices", id], enabled: !!id, queryFn: () => propertyApi.notices(id!) })
  const refresh = () => { qc.invalidateQueries({ queryKey: ["property-cpa", id] }); qc.invalidateQueries({ queryKey: ["property-notices", id] }); qc.invalidateQueries({ queryKey: ["property-messages", id] }) }
  const send = useMutation({ mutationFn: (n: Notice) => propertyApi.sendNotice(id!, n.id), onSuccess: () => { toast.success("Notice emailed."); refresh() }, onError: e => toast.error(errorMessage(e, "The email could not be sent.")) })
  const cancel = useMutation({ mutationFn: (n: Notice) => propertyApi.cancelForBreach(id!, n.id), onSuccess: () => { toast.success("Lease cancelled."); refresh() }, onError: e => toast.error(errorMessage(e, "The lease cannot be cancelled yet.")) })
  const c = cpa.data
  return (
    <div style={{ display: "flex", gap: 16, flexWrap: "wrap", alignItems: "flex-start" }}>
      <LeasePicker value={id} onChange={l => setId(l.id)} />
      <div style={{ flex: "1 1 520px", minWidth: 0 }}>
        {!id && <Empty>Choose a tenant to see their notices.</Empty>}
        {cpa.isError && <Banner tone="bad">{errorMessage(cpa.error, "Could not load the notice window.")}</Banner>}
        {c && <>
          <Banner tone={c.timingToday === "IN_WINDOW" && !c.expiryNotice ? "warn" : "info"}>
            {c.message}
            {c.windowFrom && c.windowTo && <div style={{ marginTop: 4 }}>Window: {day(c.windowFrom)} to {day(c.windowTo)}{c.timingToday === "IN_WINDOW" && ` · ${c.businessDaysLeft} business days left`}</div>}
            {c.proposedRent != null && <div>Rent offered on renewal: {money(c.proposedRent)}</div>}
          </Banner>
          <div style={{ display: "flex", gap: 8, flexWrap: "wrap", marginBottom: 14 }}>
            <Btn disabled={!canManage || !c.applies || !c.endDate || !!c.expiryNotice} onClick={() => setGiving("expiry")}>Record expiry notice</Btn>
            <Btn kind="ghost" disabled={!canManage} onClick={() => setGiving("cancellation")}>Tenant cancelled</Btn>
            <Btn kind="ghost" disabled={!canManage} onClick={() => setGiving("breach")}>Breach notice</Btn>
          </div>
        </>}
        {id && (list.data ?? []).length === 0 ? <Empty>No notices given on this lease.</Empty> : id && (
          <Table>
            <thead><tr><th style={th}>Notice</th><th style={th}>Given</th><th style={th}>Detail</th><th style={th}></th></tr></thead>
            <tbody>{list.data!.map(n => (
              <tr key={n.id}>
                <td style={td}><strong>{TYPE[n.type] ?? n.type}</strong><div style={{ fontSize: 11, color: "var(--hf-text-muted)" }}>{n.number}</div>
                  {n.status === "VOID" && <Pill>Void</Pill>}{n.timing && n.timing !== "IN_WINDOW" && <Pill tone="warn">{n.timing === "TOO_EARLY" ? "Too early" : "Too late"}</Pill>}</td>
                <td style={td}>{day(n.givenOn)}<div style={{ fontSize: 11, color: "var(--hf-text-muted)" }}>{n.channel.replace("_", " ").toLowerCase()}</div></td>
                <td style={td}>{n.type === "BREACH" ? <>Remedy by <strong>{day(n.effectiveDate)}</strong><div style={{ fontSize: 12 }}>{n.details}</div></> : n.type === "TENANT_CANCELLATION" ? <>Lease ends <strong>{day(n.effectiveDate)}</strong></> : <>Lease ends {day(n.termEnd)}{n.proposedRent != null && `, offered ${money(n.proposedRent)}`}</>}</td>
                <td style={{ ...td, whiteSpace: "nowrap" }}>
                  {n.type !== "TENANT_CANCELLATION" && <Btn kind="ghost" onClick={() => downloadFile(pdfPath.notice(id!, n.id), {}, "Notice.pdf")}>PDF</Btn>}{" "}
                  {canManage && n.type !== "TENANT_CANCELLATION" && <Btn kind="ghost" disabled={send.isPending} onClick={() => send.mutate(n)}>Email</Btn>}{" "}
                  {canManage && n.type === "BREACH" && <Btn kind="danger" disabled={cancel.isPending} onClick={() => { if (window.confirm("End this lease for breach?")) cancel.mutate(n) }}>Cancel lease</Btn>}
                </td>
              </tr>))}</tbody>
          </Table>
        )}
      </div>
      {giving && id && <GiveDialog kind={giving} leaseId={id} onClose={() => setGiving(null)} onDone={n => { setGiving(null); refresh(); if (n.warning) toast.info(n.warning) }} />}
    </div>
  )
}

function GiveDialog({ kind, leaseId, onClose, onDone }: { kind: "expiry" | "cancellation" | "breach"; leaseId: string; onClose: () => void; onDone: (n: Notice) => void }) {
  const [given, setGiven] = useState(todayLocal()); const [channel, setChannel] = useState("EMAIL"); const [details, setDetails] = useState("")
  const go = useMutation({
    mutationFn: () => propertyApi.giveNotice(leaseId, kind, { givenOn: given, channel, details: details.trim() || undefined }),
    onSuccess: n => { toast.success("Notice recorded."); onDone(n) }, onError: e => toast.error(errorMessage(e, "Could not record the notice.")),
  })
  const title = kind === "expiry" ? "Record the expiry notice" : kind === "cancellation" ? "Tenant gave notice to cancel" : "Give breach notice"
  return (
    <Modal title={title} onClose={onClose}>
      <Field label="Date given"><input type="date" max={todayLocal()} value={given} onChange={e => setGiven(e.target.value)} style={inp} /></Field>
      <Field label="How it was given"><select value={channel} onChange={e => setChannel(e.target.value)} style={inp}><option value="EMAIL">Email</option><option value="HAND">By hand</option><option value="REGISTERED_POST">Registered post</option><option value="PORTAL">Portal</option></select></Field>
      <Field label={kind === "breach" ? "What the tenant must put right" : "Notes"}><textarea value={details} onChange={e => setDetails(e.target.value)} style={{ ...inp, minHeight: 80 }} maxLength={1000} /></Field>
      <div style={{ display: "flex", justifyContent: "flex-end", gap: 8 }}><Btn kind="ghost" onClick={onClose}>Cancel</Btn><Btn disabled={go.isPending || (kind === "breach" && details.trim().length < 3)} onClick={() => go.mutate()}>Record</Btn></div>
    </Modal>
  )
}
