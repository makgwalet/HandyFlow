// Owners of an agency: owner details, costs paid for them, monthly statements and the trust summary.
import { useState } from "react"
import { useQuery, useMutation, useQueryClient } from "@tanstack/react-query"
import { ownersApi, ownerPdfPath, type Owner, type OwnerForm, type OwnerStatement } from "../../api/propertyOwners.api"
import { toast, errorMessage } from "../../store/toast.store"
import { usePermission } from "../../hooks/usePermission"
import { downloadFile } from "../agriculture/agDownload"
import { fetchBankAccounts } from "../../api/bankAccounts"
import OwnerGlStatus from "./OwnerGlStatus"
import OwnerPortalAccess from "./OwnerPortalAccess"
import OwnerSpendLimit from "./OwnerSpendLimit"
import OwnerBankPanel from "./OwnerBankPanel"
import AgencyPanel from "./AgencyPanel"
import { money, day, parseAmount } from "./format"
import { Btn, Pill, Banner, Empty, Field, Modal, Table, Tile, th, td, inp } from "./ui"

const MONTHS = ["Jan", "Feb", "Mar", "Apr", "May", "Jun", "Jul", "Aug", "Sep", "Oct", "Nov", "Dec"]
const right = { textAlign: "right" as const }
const STATUS: Record<string, string> = { DRAFT: "Draft", ISSUED: "Issued", PAID: "Paid" }

export default function OwnersTab({ part }: { part: "owners" | "statements" | "trust" }) {
  return part === "owners" ? <Owners /> : part === "statements" ? <Statements /> : <><Trust /><AgencyPanel /></>
}

function Owners() {
  const qc = useQueryClient()
  const can = usePermission("PROPERTY_FINANCE")
  const [edit, setEdit] = useState<Owner | "new" | null>(null)
  const [costFor, setCostFor] = useState<Owner | null>(null)
  const [portalFor, setPortalFor] = useState<Owner | null>(null)
  const [limitFor, setLimitFor] = useState<Owner | null>(null)
  const q = useQuery({ queryKey: ["property-owners"], queryFn: ownersApi.list })
  const props = useQuery({ queryKey: ["property-owner-props"], queryFn: ownersApi.properties })
  const assign = useMutation({
    mutationFn: (v: { p: string; o: string | null }) => ownersApi.assign(v.p, v.o),
    onSuccess: () => { qc.invalidateQueries({ queryKey: ["property-owner-props"] }); qc.invalidateQueries({ queryKey: ["property-owners"] }) },
    onError: e => toast.error(errorMessage(e, "Could not change the owner.")),
  })
  const owners = q.data ?? []
  return (
    <div>
      <OwnerBankPanel />
      <Banner tone="info">For agencies that collect rent for landlords. Say who owns each property, then work out a statement each month. Owner bank account numbers are stored encrypted.</Banner>
      {can && <div style={{ margin: "12px 0" }}><Btn onClick={() => setEdit("new")}>Add owner</Btn></div>}
      {owners.length === 0 ? <Empty>{q.isLoading ? "Loading…" : "No owners yet."}</Empty> : (
        <Table><thead><tr><th style={th}>Owner</th><th style={th}>Bank account</th><th style={{ ...th, ...right }}>Commission</th><th style={{ ...th, ...right }}>Reserve a month</th><th style={{ ...th, ...right }}>Properties</th><th style={th} /></tr></thead>
          <tbody>{owners.map(o => (
            <tr key={o.id}><td style={td}>{o.name} {!o.active && <Pill tone="warn">Not active</Pill>}</td><td style={td}>{o.accountMasked ? `${o.bankName ?? ""} ${o.accountMasked}` : "—"}</td>
              <td style={{ ...td, ...right }}>{o.commissionPercent}%{o.commissionVat ? " + VAT" : ""}</td><td style={{ ...td, ...right }}>{money(o.reservePerMonth)}</td><td style={{ ...td, ...right }}>{o.properties}</td>
              <td style={td}>{can && <div style={{ display: "flex", gap: 6 }}><Btn kind="ghost" onClick={() => setEdit(o)}>Change</Btn><Btn kind="ghost" onClick={() => setCostFor(o)}>Add cost</Btn><Btn kind="ghost" onClick={() => setLimitFor(o)}>Limit</Btn><Btn kind="ghost" onClick={() => setPortalFor(o)}>Portal</Btn></div>}</td></tr>))}</tbody></Table>)}
      <h4 style={{ margin: "20px 0 8px" }}>Who owns which property</h4>
      {(props.data ?? []).length === 0 ? <Empty>No properties.</Empty> : (
        <Table><thead><tr><th style={th}>Property</th><th style={th}>Owner</th></tr></thead>
          <tbody>{(props.data ?? []).map(p => (
            <tr key={p.propertyId}><td style={td}>{p.name}</td><td style={td}>
              <select aria-label={`Owner of ${p.name}`} style={{ ...inp, maxWidth: 260 }} disabled={!can || assign.isPending} value={p.ownerId ?? ""} onChange={e => assign.mutate({ p: p.propertyId, o: e.target.value || null })}>
                <option value="">No owner</option>{owners.filter(o => o.active || o.id === p.ownerId).map(o => <option key={o.id} value={o.id}>{o.name}</option>)}</select></td></tr>))}</tbody></Table>)}
      {edit && <OwnerForm owner={edit === "new" ? null : edit} onClose={() => setEdit(null)} />}
      {costFor && <CostForm owner={costFor} onClose={() => setCostFor(null)} />}
      {limitFor && <OwnerSpendLimit ownerId={limitFor.id} ownerName={limitFor.name} canEdit={can} onClose={() => setLimitFor(null)} />}
      {portalFor && <OwnerPortalAccess ownerId={portalFor.id} ownerName={portalFor.name} email={portalFor.email} canEdit={can} onClose={() => setPortalFor(null)} />}
    </div>
  )
}

function OwnerForm({ owner, onClose }: { owner: Owner | null; onClose: () => void }) {
  const qc = useQueryClient()
  const [f, setF] = useState({ name: owner?.name ?? "", email: owner?.email ?? "", phone: owner?.phone ?? "", address: owner?.address ?? "", vatNumber: owner?.vatNumber ?? "", bankName: owner?.bankName ?? "",
    branchCode: owner?.branchCode ?? "", accountNumber: "", commission: String(owner?.commissionPercent ?? 8), commissionVat: owner?.commissionVat ?? false, reserve: String(owner?.reservePerMonth ?? 0), active: owner?.active ?? true })
  const set = (k: string) => (e: React.ChangeEvent<HTMLInputElement>) => setF({ ...f, [k]: e.target.value })
  const pct = parseAmount(f.commission), res = parseAmount(f.reserve)
  const ok = f.name.trim() && pct !== null && pct >= 0 && pct <= 100 && res !== null && res >= 0 && (f.branchCode === "" || /^\d{6}$/.test(f.branchCode)) && (f.accountNumber === "" || /^\d{6,16}$/.test(f.accountNumber))
  const save = useMutation({
    mutationFn: () => {
      const body: OwnerForm = { name: f.name, email: f.email, phone: f.phone, address: f.address, vatNumber: f.vatNumber, bankName: f.bankName, branchCode: f.branchCode, accountNumber: f.accountNumber,
        commissionPercent: pct ?? 0, commissionVat: f.commissionVat, reservePerMonth: res ?? 0, active: f.active }
      return owner ? ownersApi.update(owner.id, body) : ownersApi.add(body).then(() => undefined)
    },
    onSuccess: () => { toast.success("Saved."); qc.invalidateQueries({ queryKey: ["property-owners"] }); onClose() },
    onError: e => toast.error(errorMessage(e, "Could not save.")),
  })
  return (
    <Modal title={owner ? "Change owner" : "Add owner"} onClose={onClose}>
      <Field label="Name"><input style={inp} value={f.name} onChange={set("name")} /></Field>
      <Field label="Email"><input style={inp} value={f.email} onChange={set("email")} /></Field>
      <Field label="Phone"><input style={inp} value={f.phone} onChange={set("phone")} /></Field>
      <Field label="Address"><input style={inp} value={f.address} onChange={set("address")} /></Field>
      <Field label="VAT number (if any)"><input style={inp} value={f.vatNumber} onChange={set("vatNumber")} /></Field>
      <Field label="Bank"><input style={inp} value={f.bankName} onChange={set("bankName")} /></Field>
      <Field label="Branch code (6 digits)"><input style={inp} inputMode="numeric" value={f.branchCode} onChange={set("branchCode")} /></Field>
      <Field label="Account number" hint={owner?.accountMasked ? `On file: ${owner.accountMasked}. Leave empty to keep it.` : undefined}><input style={inp} inputMode="numeric" value={f.accountNumber} onChange={set("accountNumber")} /></Field>
      <Field label="Our commission (%)"><input style={inp} inputMode="decimal" value={f.commission} onChange={set("commission")} /></Field>
      <label style={{ display: "flex", gap: 8, alignItems: "center", fontSize: 13, margin: "0 0 12px" }}><input type="checkbox" checked={f.commissionVat} onChange={e => setF({ ...f, commissionVat: e.target.checked })} /> Add VAT to our commission</label>
      <Field label="Reserve held back each month (R)"><input style={inp} inputMode="decimal" value={f.reserve} onChange={set("reserve")} /></Field>
      {owner && <label style={{ display: "flex", gap: 8, alignItems: "center", fontSize: 13 }}><input type="checkbox" checked={f.active} onChange={e => setF({ ...f, active: e.target.checked })} /> Active</label>}
      <div style={{ display: "flex", justifyContent: "flex-end", gap: 8, marginTop: 14 }}><Btn kind="ghost" onClick={onClose}>Cancel</Btn><Btn disabled={!ok || save.isPending} onClick={() => save.mutate()}>Save</Btn></div>
    </Modal>
  )
}

function CostForm({ owner, onClose }: { owner: Owner; onClose: () => void }) {
  const qc = useQueryClient()
  const [date, setDate] = useState(new Date().toISOString().slice(0, 10))
  const [desc, setDesc] = useState(""), [supplier, setSupplier] = useState(""), [ref, setRef] = useState(""), [excl, setExcl] = useState(""), [vat, setVat] = useState("0")
  const a = parseAmount(excl), v = parseAmount(vat)
  const open = useQuery({ queryKey: ["property-owner-costs", owner.id], queryFn: () => ownersApi.expenses(owner.id) })
  const refresh = () => { qc.invalidateQueries({ queryKey: ["property-owner-costs", owner.id] }) }
  const save = useMutation({
    mutationFn: () => ownersApi.addExpense({ ownerId: owner.id, date, description: desc, supplier, invoiceRef: ref, amountExcl: a ?? 0, vat: v ?? 0 }),
    onSuccess: () => { toast.success("Added."); setDesc(""); setSupplier(""); setRef(""); setExcl(""); setVat("0"); refresh() },
    onError: e => toast.error(errorMessage(e, "Could not add the cost.")),
  })
  const del = useMutation({ mutationFn: (id: string) => ownersApi.deleteExpense(id), onSuccess: refresh, onError: e => toast.error(errorMessage(e, "Could not remove it.")) })
  return (
    <Modal title={`Cost paid for ${owner.name}`} onClose={onClose}>
      <p style={{ fontSize: 13, margin: "0 0 10px" }}>A repair or other cost we paid. It comes off the owner's next statement.</p>
      <Field label="Date"><input style={inp} type="date" value={date} onChange={e => setDate(e.target.value)} /></Field>
      <Field label="What was it for"><input style={inp} value={desc} onChange={e => setDesc(e.target.value)} /></Field>
      <Field label="Supplier"><input style={inp} value={supplier} onChange={e => setSupplier(e.target.value)} /></Field>
      <Field label="Invoice number"><input style={inp} value={ref} onChange={e => setRef(e.target.value)} /></Field>
      <div style={{ display: "flex", gap: 10 }}>
        <Field label="Amount before VAT (R)"><input style={inp} inputMode="decimal" value={excl} onChange={e => setExcl(e.target.value)} /></Field>
        <Field label="VAT (R)"><input style={inp} inputMode="decimal" value={vat} onChange={e => setVat(e.target.value)} /></Field>
      </div>
      <div style={{ display: "flex", justifyContent: "flex-end", gap: 8, margin: "6px 0 14px" }}><Btn disabled={!desc.trim() || !a || a <= 0 || v === null || save.isPending} onClick={() => save.mutate()}>Add cost</Btn></div>
      {(open.data ?? []).length > 0 && <>
        <h4 style={{ margin: "0 0 6px" }}>Not on a statement yet</h4>
        <Table><tbody>{(open.data ?? []).map(c => <tr key={c.id}><td style={td}>{day(c.date)}</td><td style={td}>{c.description}</td><td style={{ ...td, ...right }}>{money(c.excl + c.vat)}</td><td style={td}><Btn kind="ghost" onClick={() => del.mutate(c.id)}>Remove</Btn></td></tr>)}</tbody></Table></>}
    </Modal>
  )
}

function Statements() {
  const qc = useQueryClient()
  const can = usePermission("PROPERTY_FINANCE")
  const now = new Date(); const prev = new Date(now.getFullYear(), now.getMonth() - 1, 1)
  const [ownerId, setOwnerId] = useState(""), [year, setYear] = useState(prev.getFullYear()), [month, setMonth] = useState(prev.getMonth() + 1)
  const [pay, setPay] = useState<OwnerStatement | null>(null)
  const owners = useQuery({ queryKey: ["property-owners"], queryFn: ownersApi.list })
  const q = useQuery({ queryKey: ["property-owner-statements"], queryFn: () => ownersApi.statements() })
  const refresh = () => qc.invalidateQueries({ queryKey: ["property-owner-statements"] })
  const prepare = useMutation({ mutationFn: () => ownersApi.prepare(ownerId, year, month), onSuccess: () => { toast.success("Statement worked out. Check it, then issue it."); refresh() }, onError: e => toast.error(errorMessage(e, "Could not work it out.")) })
  const issue = useMutation({ mutationFn: (id: string) => ownersApi.issue(id), onSuccess: s => { toast.success(`Issued as ${s.number}.`); refresh(); qc.invalidateQueries({ queryKey: ["property-owner-trust"] }) }, onError: e => toast.error(errorMessage(e, "Could not issue it.")) })
  const rows = q.data ?? []
  return (
    <div>
      <Banner tone="info">Work out a draft, open the PDF to check it, then issue it. Once issued it cannot change, and the costs on it are locked to it. If the owner is owed nothing, the shortfall carries to next month.</Banner>
      {can && <div style={{ display: "flex", gap: 8, alignItems: "center", flexWrap: "wrap", margin: "12px 0" }}>
        <select aria-label="Owner" style={{ ...inp, width: 220 }} value={ownerId} onChange={e => setOwnerId(e.target.value)}><option value="">Choose owner</option>{(owners.data ?? []).filter(o => o.active).map(o => <option key={o.id} value={o.id}>{o.name}</option>)}</select>
        <select aria-label="Month" style={{ ...inp, width: 100 }} value={month} onChange={e => setMonth(Number(e.target.value))}>{MONTHS.map((m, i) => <option key={m} value={i + 1}>{m}</option>)}</select>
        <input aria-label="Year" style={{ ...inp, width: 90 }} inputMode="numeric" value={year} onChange={e => setYear(Number(e.target.value) || year)} />
        <Btn disabled={!ownerId || prepare.isPending} onClick={() => prepare.mutate()}>Work out statement</Btn>
      </div>}
      {rows.length === 0 ? <Empty>{q.isLoading ? "Loading…" : "No statements yet."}</Empty> : (
        <Table><thead><tr><th style={th}>Owner</th><th style={th}>Month</th><th style={{ ...th, ...right }}>Collected</th><th style={{ ...th, ...right }}>Commission</th><th style={{ ...th, ...right }}>Costs</th><th style={{ ...th, ...right }}>To pay</th><th style={th}>Status</th><th style={th} /></tr></thead>
          <tbody>{rows.map(s => (
            <tr key={s.id}><td style={td}>{s.owner}</td><td style={td}>{MONTHS[s.month - 1]} {s.year}{s.number ? ` · ${s.number}` : ""}</td>
              <td style={{ ...td, ...right }}>{money(s.collected)}</td><td style={{ ...td, ...right }}>{money(s.commission)}</td><td style={{ ...td, ...right }}>{money(s.expenses)}</td>
              <td style={{ ...td, ...right }}>{s.carriedForward < 0 ? `${money(0)} (carry ${money(-s.carriedForward)})` : money(s.payout)}</td>
              <td style={td}><Pill tone={s.status === "PAID" ? "ok" : s.status === "ISSUED" ? "info" : "warn"}>{STATUS[s.status]}</Pill><OwnerGlStatus id={s.id} status={s.status} canRetry={can} /></td>
              <td style={td}><div style={{ display: "flex", gap: 6 }}>
                <Btn kind="ghost" onClick={() => downloadFile(ownerPdfPath(s.id), {}, "Owner statement.pdf")}>PDF</Btn>
                {can && s.status === "DRAFT" && <Btn disabled={issue.isPending} onClick={() => issue.mutate(s.id)}>Issue</Btn>}
                {can && s.status === "ISSUED" && s.payout > 0 && <Btn onClick={() => setPay(s)}>Mark paid</Btn>}</div></td></tr>))}</tbody></Table>)}
      {pay && <PaidForm s={pay} onClose={() => setPay(null)} onDone={() => { setPay(null); refresh(); qc.invalidateQueries({ queryKey: ["property-owner-trust"] }) }} />}
    </div>
  )
}

function PaidForm({ s, onClose, onDone }: { s: OwnerStatement; onClose: () => void; onDone: () => void }) {
  const [date, setDate] = useState(new Date().toISOString().slice(0, 10)), [ref, setRef] = useState(""), [bank, setBank] = useState("")
  // With one bank account the server picks it; with several the person says which one the owner was paid from (the ledger needs it).
  const banks = useQuery({ queryKey: ["bank-accounts-options"], queryFn: fetchBankAccounts })
  const options = (Array.isArray(banks.data) ? banks.data : []).filter(b => b.active !== false)
  const save = useMutation({ mutationFn: () => ownersApi.paid(s.id, date, ref, bank), onSuccess: () => { toast.success("Marked as paid."); onDone() }, onError: e => toast.error(errorMessage(e, "Could not save.")) })
  return (
    <Modal title={`Paid ${money(s.payout)} to ${s.owner}`} onClose={onClose}>
      <Field label="Date paid"><input style={inp} type="date" value={date} onChange={e => setDate(e.target.value)} /></Field>
      <Field label="Bank reference"><input style={inp} value={ref} onChange={e => setRef(e.target.value)} /></Field>
      {options.length > 1 && <Field label="Paid from"><select aria-label="Paid from" style={inp} value={bank} onChange={e => setBank(e.target.value)}><option value="">Choose bank account</option>{options.map(b => <option key={b.id} value={b.id}>{b.bankName} {b.accountName}</option>)}</select></Field>}
      <div style={{ display: "flex", justifyContent: "flex-end", gap: 8, marginTop: 14 }}><Btn kind="ghost" onClick={onClose}>Cancel</Btn><Btn disabled={!date || save.isPending} onClick={() => save.mutate()}>Save</Btn></div>
    </Modal>
  )
}

function Trust() {
  const q = useQuery({ queryKey: ["property-owner-trust"], queryFn: ownersApi.trust })
  const rows = q.data ?? []
  const sum = (f: (r: (typeof rows)[number]) => number) => rows.reduce((a, r) => a + f(r), 0)
  return (
    <div>
      <Banner tone="info">What your trust account must hold today: money owed to owners, reserves held back, tenants' deposits, and this month's rent not yet on an issued statement. Compare the total with your bank balance.</Banner>
      <div style={{ display: "flex", gap: 10, flexWrap: "wrap", margin: "12px 0" }}>
        <Tile label="Must be held" value={money(sum(r => r.required))} />
        <Tile label="Owed to owners" value={money(sum(r => r.payoutsOwing))} />
        <Tile label="Deposits" value={money(sum(r => r.depositsHeld))} />
      </div>
      {rows.length === 0 ? <Empty>{q.isLoading ? "Loading…" : "No owners yet."}</Empty> : (
        <Table><thead><tr><th style={th}>Owner</th><th style={{ ...th, ...right }}>Owed</th><th style={{ ...th, ...right }}>Reserve</th><th style={{ ...th, ...right }}>Deposits</th><th style={{ ...th, ...right }}>This month</th><th style={{ ...th, ...right }}>Total</th></tr></thead>
          <tbody>{rows.map(r => <tr key={r.ownerId}><td style={td}>{r.owner}</td><td style={{ ...td, ...right }}>{money(r.payoutsOwing)}</td><td style={{ ...td, ...right }}>{money(r.reservesHeld)}</td><td style={{ ...td, ...right }}>{money(r.depositsHeld)}</td><td style={{ ...td, ...right }}>{money(r.thisMonthCollected)}</td><td style={{ ...td, ...right }}><b>{money(r.required)}</b></td></tr>)}</tbody></Table>)}
    </div>
  )
}
