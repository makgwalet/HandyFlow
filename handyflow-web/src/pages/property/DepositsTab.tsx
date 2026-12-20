// Deposit register: what is held for each tenant, interest earned, deductions with evidence, refund deadline, settlement.
import { useState } from "react"
import { useQuery, useMutation, useQueryClient } from "@tanstack/react-query"
import { propertyApi, pdfPath, isPending } from "../../api/propertyLedger.api"
import { fetchBankAccounts } from "../../api/bankAccounts"
import { downloadFile } from "../agriculture/agDownload"
import { toast, errorMessage } from "../../store/toast.store"
import { usePermission } from "../../hooks/usePermission"
import { money, day, parseAmount } from "./format"
import { findingsApi } from "../../api/propertyInspections.api"
import { todayLocal } from "./dateHelpers"
import { Btn, Tile, Pill, Banner, Empty, Field, Modal, Table, th, td, num, inp } from "./ui"

const STATUS: Record<string, [string, "ok" | "warn" | "bad" | "info" | undefined]> = {
  NOT_PAID: ["Not paid", "warn"], PART_PAID: ["Part paid", "warn"], HELD: ["Held", "info"], SETTLED: ["Settled", "ok"],
}

export default function DepositsTab() {
  const [leaseId, setLeaseId] = useState<string | null>(null)
  const [showRates, setShowRates] = useState(false)
  const canAdmin = usePermission("PROPERTY_ADMIN")
  const reg = useQuery({ queryKey: ["property-deposits"], queryFn: propertyApi.depositRegister })
  const rows = reg.data ?? []
  const held = rows.filter(r => r.status !== "SETTLED").reduce((s, r) => s + r.held, 0)
  const overdue = rows.filter(r => r.refundOverdue).length
  return (
    <div>
      <div style={{ display: "flex", gap: 10, flexWrap: "wrap", marginBottom: 12 }}>
        <Tile label="Held for tenants" value={money(held)} /><Tile label="Refunds overdue" value={String(overdue)} tone={overdue ? "bad" : "ok"} />
        <div style={{ marginLeft: "auto", alignSelf: "center" }}><Btn kind="ghost" onClick={() => setShowRates(true)}>Interest rates</Btn></div>
      </div>
      {reg.isError && <Banner tone="bad">{errorMessage(reg.error, "Could not load deposits.")}</Banner>}
      {rows.length === 0 ? <Empty>{reg.isLoading ? "Loading…" : "No deposits on any lease."}</Empty> : (
        <Table>
          <thead><tr><th style={th}>Tenant</th><th style={th}>Unit</th><th style={th}>Status</th><th style={{ ...th, ...num }}>Required</th><th style={{ ...th, ...num }}>Held</th><th style={{ ...th, ...num }}>Interest</th><th style={th}>Refund due</th></tr></thead>
          <tbody>{rows.map(r => {
            const [label, tone] = STATUS[r.status] ?? [r.status, undefined]
            return (
              <tr key={r.leaseId} onClick={() => setLeaseId(r.leaseId)} style={{ cursor: "pointer" }}>
                <td style={td}><strong>{r.lessee}</strong></td><td style={td}>{r.unit}</td><td style={td}><Pill tone={tone}>{label}</Pill></td>
                <td style={{ ...td, ...num }}>{money(r.required)}</td><td style={{ ...td, ...num }}>{money(r.held)}</td><td style={{ ...td, ...num }}>{money(r.interest)}</td>
                <td style={td}>{r.refundDeadline ? <span style={{ color: r.refundOverdue ? "var(--hf-danger-text)" : undefined, fontWeight: r.refundOverdue ? 700 : 400 }}>{day(r.refundDeadline)}{r.refundOverdue && " (overdue)"}</span> : "—"}</td>
              </tr>)
          })}</tbody>
        </Table>
      )}
      {leaseId && <DepositDrawer leaseId={leaseId} onClose={() => setLeaseId(null)} />}
      {showRates && <RatesDialog canAdmin={canAdmin} onClose={() => setShowRates(false)} />}
    </div>
  )
}

function DepositDrawer({ leaseId, onClose }: { leaseId: string; onClose: () => void }) {
  const qc = useQueryClient()
  const canManage = usePermission("PROPERTY_FINANCE")
  const q = useQuery({ queryKey: ["property-deposit", leaseId], queryFn: () => propertyApi.deposit(leaseId) })
  const [item, setItem] = useState(""); const [reason, setReason] = useState(""); const [evidence, setEvidence] = useState(""); const [amount, setAmount] = useState("")
  const [settling, setSettling] = useState(false)
  const findings = useQuery({ queryKey: ["property-inspection-findings", leaseId], queryFn: () => findingsApi.forLease(leaseId), retry: false })
  const done = () => { qc.invalidateQueries({ queryKey: ["property-deposit", leaseId] }); qc.invalidateQueries({ queryKey: ["property-deposits"] }) }
  const add = useMutation({
    mutationFn: () => propertyApi.addDeduction(leaseId, { item: item.trim(), reason: reason.trim(), evidence: evidence.trim(), amount: parseAmount(amount)! }),
    onSuccess: () => { setItem(""); setReason(""); setEvidence(""); setAmount(""); done() }, onError: e => toast.error(errorMessage(e, "Could not add the deduction.")),
  })
  const del = useMutation({ mutationFn: (id: string) => propertyApi.removeDeduction(leaseId, id), onSuccess: done, onError: e => toast.error(errorMessage(e)) })
  const s = q.data
  const settled = s?.status === "SETTLED"
  const addOk = item.trim().length > 1 && reason.trim().length > 2 && evidence.trim().length > 2 && parseAmount(amount) !== null
  return (
    <Modal title={s ? `Deposit: ${s.lessee}` : "Deposit"} onClose={onClose}>
      {q.isError && <Banner tone="bad">{errorMessage(q.error, "Could not load this deposit.")}</Banner>}
      {s && <>
        {s.warnings.map(w => <Banner key={w} tone="warn">{w}</Banner>)}
        <div style={{ display: "flex", gap: 8, flexWrap: "wrap", marginBottom: 12 }}>
          <Tile label="Held" value={money(s.held)} sub={`of ${money(s.required)}`} /><Tile label="Interest" value={money(s.interest)} />
          <Tile label={settled ? "Refunded" : "Refund if settled today"} value={money(settled ? s.settlement!.refunded : s.refundIfSettledToday)} tone="ok" />
        </div>
        {s.refundDeadline && <p style={{ fontSize: 13, margin: "0 0 10px" }}>Refund due by <strong>{day(s.refundDeadline)}</strong>{s.refundOverdue && <Pill tone="bad"> overdue</Pill>}</p>}
        {settled && s.settlement!.shortfall > 0 && <Banner tone="warn">Costs were {money(s.settlement!.shortfall)} more than the deposit. It is now a charge on the tenant's account.</Banner>}

        <h4 style={{ margin: "14px 0 6px", fontSize: 14 }}>Deductions</h4>
        {s.deductionItems.length === 0 ? <div style={{ fontSize: 13, color: "var(--hf-text-faint)" }}>None.</div> : (
          <Table><tbody>{s.deductionItems.map(d => (
            <tr key={d.id}><td style={td}><strong>{d.item}</strong><div style={{ fontSize: 12 }}>{d.reason}</div><div style={{ fontSize: 12, color: "var(--hf-text-muted)" }}>Evidence: {d.evidence}</div></td>
              <td style={{ ...td, ...num }}>{money(d.amount)}</td>
              <td style={td}>{canManage && !settled && <Btn kind="danger" onClick={() => del.mutate(d.id)}>Remove</Btn>}</td></tr>))}</tbody></Table>
        )}
        {canManage && !settled && (
          <div style={{ marginTop: 10, padding: 12, border: "1px dashed var(--hf-border)", borderRadius: 9 }}>
            {(findings.data ?? []).length > 0 && (
              <Field label="From the move-out inspection" hint="Fills in the boxes below from the signed report. Check them before adding.">
                <select aria-label="From the move-out inspection" value="" style={inp} onChange={e => {
                  const f = (findings.data ?? [])[Number(e.target.value)]; if (!f) return
                  setItem(f.label); setReason(`Damage found at move-out (${f.condition.toLowerCase()})${f.notes ? ": " + f.notes : ""}`)
                  setEvidence(`Inspection report ${f.report ?? ""}${f.photos ? `, photos ${f.photos}` : ""}`.trim()); setAmount(f.estCost != null ? String(f.estCost) : "")
                }}>
                  <option value="">Choose a finding…</option>
                  {(findings.data ?? []).map((f, i) => <option key={i} value={i}>{f.label}{f.estCost != null ? ` · ${money(f.estCost)}` : ""}</option>)}
                </select>
              </Field>)}
            <Field label="What for"><input value={item} onChange={e => setItem(e.target.value)} style={inp} maxLength={200} /></Field>
            <Field label="Why it is the tenant's cost"><input value={reason} onChange={e => setReason(e.target.value)} style={inp} maxLength={500} /></Field>
            <Field label="Evidence" hint="For example: inspection report item, photo reference, invoice number."><input value={evidence} onChange={e => setEvidence(e.target.value)} style={inp} maxLength={500} /></Field>
            <Field label="Amount"><input inputMode="decimal" value={amount} onChange={e => setAmount(e.target.value)} style={inp} /></Field>
            <Btn disabled={!addOk || add.isPending} onClick={() => add.mutate()}>Add deduction</Btn>
          </div>)}

        <h4 style={{ margin: "16px 0 6px", fontSize: 14 }}>Interest</h4>
        {s.interestMonths.length === 0 ? <div style={{ fontSize: 13, color: "var(--hf-text-faint)" }}>No interest yet.</div> : (
          <Table><thead><tr><th style={th}>Month</th><th style={{ ...th, ...num }}>Rate</th><th style={{ ...th, ...num }}>Interest</th><th style={{ ...th, ...num }}>Closing</th></tr></thead>
            <tbody>{s.interestMonths.map(m => <tr key={m.month}><td style={td}>{m.month}</td><td style={{ ...td, ...num }}>{m.ratePercent ?? "—"}%</td><td style={{ ...td, ...num }}>{money(m.interest)}</td><td style={{ ...td, ...num }}>{money(m.closing)}</td></tr>)}</tbody></Table>
        )}
        <div style={{ display: "flex", gap: 8, marginTop: 16, justifyContent: "flex-end", flexWrap: "wrap" }}>
          <Btn kind="ghost" onClick={() => downloadFile(pdfPath.deposit(leaseId), {}, "Deposit statement.pdf")}>Statement PDF</Btn>
          {canManage && !settled && <Btn onClick={() => setSettling(true)}>Settle deposit</Btn>}
        </div>
        {settling && <SettleDialog leaseId={leaseId} refund={s.refundIfSettledToday} onClose={() => setSettling(false)} onDone={() => { setSettling(false); done() }} />}
      </>}
    </Modal>
  )
}

function SettleDialog({ leaseId, refund, onClose, onDone }: { leaseId: string; refund: number; onClose: () => void; onDone: () => void }) {
  const [attended, setAttended] = useState(true); const [restored, setRestored] = useState(""); const [bank, setBank] = useState("")
  const banks = useQuery({ queryKey: ["bank-accounts-options"], queryFn: fetchBankAccounts, staleTime: 60_000 })
  const active = (banks.data ?? []).filter(b => b.active !== false)
  const go = useMutation({
    mutationFn: () => propertyApi.settleDeposit(leaseId, { outgoingInspectionAttended: attended, restoredOn: restored || undefined, bankAccountId: bank || undefined }),
    onSuccess: r => { toast.success(isPending(r) ? "Sent for approval. A second person must approve it before the deposit is settled." : "Deposit settled."); onDone() }, onError: e => toast.error(errorMessage(e, "Could not settle the deposit.")),
  })
  return (
    <Modal title="Settle the deposit" onClose={onClose}>
      <Banner tone="warn">This adds the interest, applies the deductions and posts the refund of about <strong>{money(refund)}</strong>. It cannot be undone here.</Banner>
      <Field label="Did the tenant attend the outgoing inspection?"><select value={attended ? "y" : "n"} onChange={e => setAttended(e.target.value === "y")} style={inp}><option value="y">Yes</option><option value="n">No</option></select></Field>
      <Field label="Date the unit was restored" hint="Only if repairs were done before the refund. Optional."><input type="date" max={todayLocal()} value={restored} onChange={e => setRestored(e.target.value)} style={inp} /></Field>
      {active.length > 1 && <Field label="Refund paid from"><select value={bank} onChange={e => setBank(e.target.value)} style={inp}><option value="">Choose the bank account</option>{active.map(b => <option key={b.id} value={b.id}>{b.bankName} {b.accountName}</option>)}</select></Field>}
      <div style={{ display: "flex", justifyContent: "flex-end", gap: 8 }}><Btn kind="ghost" onClick={onClose}>Cancel</Btn><Btn disabled={go.isPending || (active.length > 1 && !bank && refund > 0)} onClick={() => go.mutate()}>{go.isPending ? "Settling…" : "Settle"}</Btn></div>
    </Modal>
  )
}

function RatesDialog({ canAdmin, onClose }: { canAdmin: boolean; onClose: () => void }) {
  const qc = useQueryClient()
  const q = useQuery({ queryKey: ["property-rates"], queryFn: propertyApi.rates })
  const [from, setFrom] = useState(todayLocal()); const [pct, setPct] = useState("")
  const p = Number(pct.replace(",", "."))
  const add = useMutation({
    mutationFn: () => propertyApi.addRate({ effectiveFrom: from, annualPercent: p }),
    onSuccess: () => { setPct(""); qc.invalidateQueries({ queryKey: ["property-rates"] }); qc.invalidateQueries({ queryKey: ["property-deposit"] }) }, onError: e => toast.error(errorMessage(e)),
  })
  return (
    <Modal title="Deposit interest rates" onClose={onClose}>
      <p style={{ fontSize: 13, marginTop: 0 }}>The yearly rate your deposit account pays. The rate in force on each day is used.</p>
      {(q.data ?? []).length === 0 ? <div style={{ fontSize: 13, color: "var(--hf-text-faint)" }}>No rate set. No interest is being added.</div> :
        <ul style={{ paddingLeft: 18, fontSize: 13 }}>{q.data!.map(r => <li key={r.effectiveFrom}>From {day(r.effectiveFrom)}: {r.annualPercent}%</li>)}</ul>}
      {canAdmin && <div style={{ display: "flex", gap: 8, alignItems: "end", flexWrap: "wrap" }}>
        <Field label="From"><input type="date" value={from} onChange={e => setFrom(e.target.value)} style={inp} /></Field>
        <Field label="Percent a year"><input inputMode="decimal" value={pct} onChange={e => setPct(e.target.value)} style={inp} /></Field>
        <div style={{ marginBottom: 12 }}><Btn disabled={!from || !(p >= 0) || pct.trim() === "" || add.isPending} onClick={() => add.mutate()}>Add</Btn></div></div>}
    </Modal>
  )
}
