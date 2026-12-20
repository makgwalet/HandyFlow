// One lease on one page: money, deposit, notices, documents and the tenant's personal data (consent, export, removal).
import { useState } from "react"
import { useQuery, useMutation, useQueryClient } from "@tanstack/react-query"
import { propertyApi, pdfPath } from "../../api/propertyLedger.api"
import { detailApi, PURPOSES } from "../../api/propertyDetail.api"
import { toast, errorMessage } from "../../store/toast.store"
import { usePermission } from "../../hooks/usePermission"
import { downloadFile } from "../agriculture/agDownload"
import { money, day } from "./format"
import LeaseLifecyclePanel from "./LeaseLifecyclePanel"
import LeaseSigningPanel from "./LeaseSigningPanel"
import LeaseRequestsPanel from "./LeaseRequestsPanel"
import EscalationPlanPanel from "./EscalationPlanPanel"
import HandoverPanel from "./HandoverPanel"
import { Btn, Pill, Banner, Empty, Field, Modal, Table, Tile, td, inp } from "./ui"

export interface LeaseSummary { id: string; lesseeName: string; lesseeEmail?: string | null; lesseePhone?: string | null; status: string; startDate: string; endDate?: string | null; monthlyRent: number; depositAmount?: number; paymentDay?: number; escalationRate?: number; unitNumber?: string }

export default function LeaseDetail({ lease, onClose }: { lease: LeaseSummary; onClose: () => void }) {
  const qc = useQueryClient()
  const canLease = usePermission("PROPERTY_LEASE"), canPopia = usePermission("PROPERTY_POPIA")
  const [erase, setErase] = useState(false)
  const ledger = useQuery({ queryKey: ["lease-detail-ledger", lease.id], queryFn: () => propertyApi.ledger(lease.id) })
  const deposit = useQuery({ queryKey: ["lease-detail-deposit", lease.id], queryFn: () => propertyApi.deposit(lease.id) })
  const cpa = useQuery({ queryKey: ["lease-detail-cpa", lease.id], queryFn: () => propertyApi.cpa(lease.id) })
  const consents = useQuery({ queryKey: ["lease-consent", lease.id], queryFn: () => detailApi.consents(lease.id) })
  const given = (p: string) => (consents.data ?? []).find(c => c.purpose === p)?.given === true
  const setConsent = useMutation({
    mutationFn: (v: { p: string; g: boolean }) => detailApi.setConsent(lease.id, v.p, v.g, "STAFF"),
    onSuccess: () => qc.invalidateQueries({ queryKey: ["lease-consent", lease.id] }), onError: e => toast.error(errorMessage(e, "Could not save the consent.")),
  })
  const exportData = useMutation({
    mutationFn: () => detailApi.exportData(lease.id),
    onSuccess: data => {
      const url = URL.createObjectURL(new Blob([JSON.stringify(data, null, 2)], { type: "application/json" }))
      const a = document.createElement("a"); a.href = url; a.download = `Personal data ${lease.lesseeName}.json`; a.click(); URL.revokeObjectURL(url)
      toast.success("Downloaded. This export is logged.")
    },
    onError: e => toast.error(errorMessage(e, "Could not export.")),
  })
  const wipe = useMutation({ mutationFn: () => detailApi.erase(lease.id), onSuccess: () => { toast.success("Personal details removed."); setErase(false); onClose() }, onError: e => toast.error(errorMessage(e, "Could not remove the details.")) })
  const send = useMutation({ mutationFn: () => propertyApi.sendStatement(lease.id), onSuccess: () => toast.success("Statement sent."), onError: e => toast.error(errorMessage(e, "Could not send.")) })

  const l = ledger.data
  const rows = (l?.rows ?? []).slice(-8).reverse()
  const dep = deposit.data
  return (
    <Modal title={`${lease.lesseeName}${lease.unitNumber ? ` · Unit ${lease.unitNumber}` : ""}`} onClose={onClose}>
      <div style={{ display: "flex", gap: 8, flexWrap: "wrap", marginBottom: 10 }}>
        <Pill tone={lease.status === "ACTIVE" ? "ok" : "warn"}>{lease.status}</Pill>
        <span style={{ fontSize: 12, color: "var(--hf-text-muted)" }}>{day(lease.startDate)} to {lease.endDate ? day(lease.endDate) : "month to month"} · {money(lease.monthlyRent)} a month{lease.paymentDay ? `, due day ${lease.paymentDay}` : ""}</span>
      </div>
      <LeaseRequestsPanel leaseId={lease.id} />
      <EscalationPlanPanel leaseId={lease.id} />
      <HandoverPanel leaseId={lease.id} />
      <LeaseLifecyclePanel leaseId={lease.id} />
      <LeaseSigningPanel leaseId={lease.id} status={lease.status} />
      <div style={{ display: "flex", gap: 10, flexWrap: "wrap", marginBottom: 12 }}>
        <Tile label="Owing" value={l ? money(l.owing) : "…"} tone={l && l.owing > 0 ? "bad" : undefined} />
        <Tile label="Overdue" value={l ? money(l.overdue) : "…"} tone={l && l.overdue > 0 ? "bad" : undefined} />
        <Tile label="Deposit held" value={dep ? money(dep.held) : "…"} sub={dep ? `of ${money(dep.required)}` : undefined} />
      </div>
      {dep?.warnings.map(w => <Banner key={w} tone="warn">{w}</Banner>)}
      {cpa.data && <Banner tone={cpa.data.applies ? "info" : "info"}>{cpa.data.message}</Banner>}

      <h4 style={{ margin: "14px 0 6px" }}>Recent account activity</h4>
      {rows.length === 0 ? <Empty>{ledger.isLoading ? "Loading…" : "Nothing on the account yet."}</Empty> : (
        <Table><tbody>{rows.map(r => <tr key={r.id}><td style={td}>{day(r.date)}</td><td style={td}>{r.description ?? r.type}{r.reversed ? " (reversed)" : ""}</td><td style={{ ...td, textAlign: "right" }}>{money(r.amount)}</td></tr>)}</tbody></Table>)}

      <h4 style={{ margin: "14px 0 6px" }}>Documents</h4>
      <div style={{ display: "flex", gap: 8, flexWrap: "wrap" }}>
        <Btn kind="ghost" onClick={() => downloadFile(pdfPath.statement(lease.id), {}, "Statement.pdf")}>Statement PDF</Btn>
        <Btn kind="ghost" onClick={() => downloadFile(pdfPath.deposit(lease.id), {}, "Deposit statement.pdf")}>Deposit PDF</Btn>
        {canLease && lease.lesseeEmail && <Btn kind="ghost" disabled={send.isPending} onClick={() => send.mutate()}>Email statement</Btn>}
      </div>

      <h4 style={{ margin: "14px 0 6px" }}>Personal data (POPIA)</h4>
      {(Object.keys(PURPOSES)).map(p => (
        <label key={p} style={{ display: "flex", gap: 8, alignItems: "center", fontSize: 13, marginBottom: 4 }}>
          <input type="checkbox" disabled={!canLease || setConsent.isPending} checked={given(p)} onChange={e => setConsent.mutate({ p, g: e.target.checked })} /> {PURPOSES[p]}</label>))}
      {canPopia && <div style={{ display: "flex", gap: 8, marginTop: 10 }}>
        <Btn kind="ghost" disabled={exportData.isPending} onClick={() => exportData.mutate()}>Download their data</Btn>
        <Btn kind="ghost" onClick={() => setErase(true)}>Remove their details</Btn></div>}
      {erase && <EraseConfirm name={lease.lesseeName} busy={wipe.isPending} onCancel={() => setErase(false)} onConfirm={() => wipe.mutate()} />}
    </Modal>
  )
}

function EraseConfirm({ name, busy, onCancel, onConfirm }: { name: string; busy: boolean; onCancel: () => void; onConfirm: () => void }) {
  const [t, setT] = useState("")
  return (
    <div style={{ marginTop: 10 }}>
      <Banner tone="bad">This removes {name}'s personal details from the lease. It cannot be undone. The money records stay. Type REMOVE to go ahead.</Banner>
      <Field label="Type REMOVE"><input aria-label="Type REMOVE" style={inp} value={t} onChange={e => setT(e.target.value)} /></Field>
      <div style={{ display: "flex", gap: 8 }}><Btn kind="ghost" onClick={onCancel}>Cancel</Btn><Btn disabled={t !== "REMOVE" || busy} onClick={onConfirm}>Remove details</Btn></div>
    </div>
  )
}
