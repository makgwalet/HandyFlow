// Getting paid without a payments provider: bank statement import, debit order register, tenant screening records.
import { useRef, useState } from "react"
import { useQuery, useMutation, useQueryClient } from "@tanstack/react-query"
import { collectionsApi, type BankLine, type DebitOrder, type Screening } from "../../api/propertyCollections.api"
import { downloadFile } from "../agriculture/agDownload"
import { toast, errorMessage } from "../../store/toast.store"
import { usePermission } from "../../hooks/usePermission"
import { money, day, parseAmount } from "./format"
import LeasePicker from "./LeasePicker"
import ApplicationsPanel from "./ApplicationsPanel"
import { Btn, Pill, Banner, Empty, Field, Modal, Table, th, td, inp } from "./ui"

export default function CollectionsTab({ part }: { part: "bank" | "debit" | "screening" }) {
  return part === "bank" ? <Bank /> : part === "debit" ? <Debit /> : <><ApplicationsPanel /><Screenings /></>
}

const LINE: Record<string, string> = { NEW: "Not matched", MATCHED: "Matched", POSTED: "Posted", IGNORED: "Ignored" }

function Bank() {
  const qc = useQueryClient()
  const canPost = usePermission("PROPERTY_FINANCE")
  const file = useRef<HTMLInputElement>(null)
  const [status, setStatus] = useState("MATCHED")
  const [assign, setAssign] = useState<BankLine | null>(null)
  const q = useQuery<BankLine[]>({ queryKey: ["property-bank-lines", status], queryFn: () => collectionsApi.lines(status || undefined) })
  const refresh = () => qc.invalidateQueries({ queryKey: ["property-bank-lines"] })
  const up = useMutation({
    mutationFn: (f: File) => collectionsApi.upload(f),
    onSuccess: r => { toast.success(`${r.lines} line(s) read, ${r.matched} matched${r.duplicates ? `, ${r.duplicates} already loaded` : ""}.`); if (r.problems.length) toast.info(r.problems.slice(0, 2).join(" ")); setStatus("MATCHED"); refresh() },
    onError: e => toast.error(errorMessage(e, "That file could not be imported.")),
  })
  const one = useMutation({ mutationFn: ({ id, act }: { id: string; act: "post" | "ignore" }) => act === "post" ? collectionsApi.post(id) : collectionsApi.ignore(id), onSuccess: refresh, onError: e => toast.error(errorMessage(e)) })
  const all = useMutation({ mutationFn: (high: boolean) => collectionsApi.postAll(high), onSuccess: r => { toast.success(`${r.posted} receipt(s) posted${r.failed ? `, ${r.failed} failed` : ""}.`); refresh() }, onError: e => toast.error(errorMessage(e)) })
  const rows = q.data ?? []
  return (
    <div>
      <Banner tone="info">Upload the CSV from your bank. Money in is matched to tenants by unit, name and amount. Nothing is posted until you press Post. A line already loaded is skipped.</Banner>
      <div style={{ display: "flex", gap: 8, flexWrap: "wrap", margin: "12px 0" }}>
        {canPost && <><input ref={file} type="file" accept=".csv,text/csv" hidden onChange={e => { const f = e.target.files?.[0]; if (f) up.mutate(f); e.target.value = "" }} />
          <Btn disabled={up.isPending} onClick={() => file.current?.click()}>{up.isPending ? "Reading…" : "Upload bank CSV"}</Btn>
          <Btn kind="ghost" disabled={all.isPending} onClick={() => all.mutate(true)}>Post all sure matches</Btn></>}
        <select aria-label="Show" value={status} onChange={e => setStatus(e.target.value)} style={{ ...inp, width: 180 }}>
          {Object.entries(LINE).map(([k, v]) => <option key={k} value={k}>{v}</option>)}<option value="">All</option>
        </select>
      </div>
      {q.isError && <Banner tone="bad">{errorMessage(q.error, "Could not load the lines.")}</Banner>}
      {rows.length === 0 ? <Empty>{q.isLoading ? "Loading…" : "No lines here."}</Empty> : (
        <Table><thead><tr><th style={th}>Date</th><th style={th}>Bank text</th><th style={{ ...th, textAlign: "right" }}>Amount</th><th style={th}>Tenant</th><th style={th}></th></tr></thead>
          <tbody>{rows.map(l => (
            <tr key={l.id}>
              <td style={td}>{day(l.date)}</td>
              <td style={td}>{l.description}<div style={{ fontSize: 12, color: "var(--hf-text-muted)" }}>{l.reference}</div></td>
              <td style={{ ...td, textAlign: "right", color: l.amount < 0 ? "var(--hf-danger-text)" : undefined }}>{money(l.amount)}</td>
              <td style={td}>{l.lessee ? <>{l.lessee}{l.unit ? ` (${l.unit})` : ""} {l.confidence === "HIGH" ? <Pill tone="ok">Sure</Pill> : <Pill tone="warn">Check</Pill>}</> : <Pill>{LINE[l.status]}</Pill>}</td>
              <td style={td}>{canPost && l.amount > 0 && (l.status === "NEW" || l.status === "MATCHED") && (
                <span style={{ display: "inline-flex", gap: 6, flexWrap: "wrap" }}>
                  {l.status === "MATCHED" && <Btn disabled={one.isPending} onClick={() => one.mutate({ id: l.id, act: "post" })}>Post</Btn>}
                  <Btn kind="ghost" onClick={() => setAssign(l)}>{l.status === "MATCHED" ? "Change" : "Match to…"}</Btn>
                  <Btn kind="ghost" onClick={() => one.mutate({ id: l.id, act: "ignore" })}>Ignore</Btn></span>)}</td>
            </tr>))}</tbody></Table>)}
      {assign && <AssignDialog line={assign} onClose={() => setAssign(null)} onDone={() => { setAssign(null); refresh() }} />}
    </div>
  )
}

function AssignDialog({ line, onClose, onDone }: { line: BankLine; onClose: () => void; onDone: () => void }) {
  const [lease, setLease] = useState<string>()
  const save = useMutation({ mutationFn: () => collectionsApi.assign(line.id, lease!), onSuccess: onDone, onError: e => toast.error(errorMessage(e, "Could not match this line.")) })
  return (
    <Modal title={`Match ${money(line.amount)} to a tenant`} onClose={onClose}>
      <p style={{ fontSize: 13, margin: "0 0 10px" }}>{line.description} {line.reference}</p>
      <LeasePicker value={lease} statuses={["ACTIVE"]} onChange={l => setLease(l.id)} />
      <div style={{ display: "flex", justifyContent: "flex-end", gap: 8, marginTop: 14 }}><Btn kind="ghost" onClick={onClose}>Cancel</Btn><Btn disabled={!lease || save.isPending} onClick={() => save.mutate()}>Match</Btn></div>
    </Modal>
  )
}

function Debit() {
  const qc = useQueryClient()
  const can = usePermission("PROPERTY_FINANCE")
  const [add, setAdd] = useState(false)
  const [date, setDate] = useState(new Date().toISOString().slice(0, 10))
  const q = useQuery<DebitOrder[]>({ queryKey: ["property-debit-orders"], queryFn: collectionsApi.debitOrders })
  const set = useMutation({ mutationFn: ({ id, s }: { id: string; s: string }) => collectionsApi.debitStatus(id, s), onSuccess: () => qc.invalidateQueries({ queryKey: ["property-debit-orders"] }), onError: e => toast.error(errorMessage(e)) })
  const rows = q.data ?? []
  return (
    <div>
      <Banner tone="info">Keep each tenant's signed debit order mandate. The collection file lists what is due and unpaid for the chosen date. You load it into your bank's system; nothing is sent from here. Payments show up when you import the bank statement.</Banner>
      {can && <div style={{ display: "flex", gap: 8, flexWrap: "wrap", alignItems: "center", margin: "12px 0" }}>
        <Btn onClick={() => setAdd(true)}>Add debit order</Btn>
        <input aria-label="Collection date" type="date" value={date} onChange={e => setDate(e.target.value)} style={{ ...inp, width: 160 }} />
        <Btn kind="ghost" onClick={() => downloadFile("/api/v1/property/debit-orders/batch", { date }, `debit-orders-${date}.csv`)}>Download collection file</Btn></div>}
      {rows.length === 0 ? <Empty>{q.isLoading ? "Loading…" : "No debit orders yet."}</Empty> : (
        <Table><thead><tr><th style={th}>Tenant</th><th style={th}>Account</th><th style={th}>Day</th><th style={th}>Mandate signed</th><th style={th}>Status</th><th style={th}></th></tr></thead>
          <tbody>{rows.map(o => (
            <tr key={o.id}><td style={td}>{o.lessee}{o.unit ? ` (${o.unit})` : ""}</td><td style={td}>{o.holder}<div style={{ fontSize: 12, color: "var(--hf-text-muted)" }}>{o.bank} {o.accountMasked}</div></td>
              <td style={td}>{o.collectionDay}</td><td style={td}>{day(o.mandateSignedOn)}</td>
              <td style={td}><Pill tone={o.status === "ACTIVE" ? "ok" : o.status === "SUSPENDED" ? "warn" : undefined}>{o.status.toLowerCase()}</Pill></td>
              <td style={td}>{can && o.status !== "CANCELLED" && <span style={{ display: "inline-flex", gap: 6 }}>
                <Btn kind="ghost" onClick={() => set.mutate({ id: o.id, s: o.status === "ACTIVE" ? "SUSPENDED" : "ACTIVE" })}>{o.status === "ACTIVE" ? "Suspend" : "Resume"}</Btn>
                <Btn kind="danger" onClick={() => set.mutate({ id: o.id, s: "CANCELLED" })}>Cancel</Btn></span>}</td></tr>))}</tbody></Table>)}
      {add && <AddDebit onClose={() => setAdd(false)} onDone={() => { setAdd(false); qc.invalidateQueries({ queryKey: ["property-debit-orders"] }) }} />}
    </div>
  )
}

function AddDebit({ onClose, onDone }: { onClose: () => void; onDone: () => void }) {
  const [lease, setLease] = useState<string>(); const [holder, setHolder] = useState(""); const [bank, setBank] = useState(""); const [branch, setBranch] = useState("")
  const [acct, setAcct] = useState(""); const [type, setType] = useState("CURRENT"); const [dayN, setDayN] = useState("1"); const [signed, setSigned] = useState("")
  const save = useMutation({
    mutationFn: () => collectionsApi.addDebitOrder({ leaseId: lease!, holder: holder.trim(), bank: bank.trim() || undefined, branch: branch.trim(), account: acct.trim(), accountType: type, collectionDay: Number(dayN), mandateSignedOn: signed }),
    onSuccess: () => { toast.success("Debit order saved."); onDone() }, onError: e => toast.error(errorMessage(e, "Could not save the debit order.")),
  })
  const ok = !!lease && holder.trim() && /^\d{6}$/.test(branch.trim()) && /^\d{6,16}$/.test(acct.trim()) && Number(dayN) >= 1 && Number(dayN) <= 31 && !!signed
  return (
    <Modal title="Add a debit order" onClose={onClose}>
      <Field label="Tenant"><LeasePicker value={lease} statuses={["ACTIVE"]} onChange={l => setLease(l.id)} /></Field>
      <Field label="Account holder"><input style={inp} value={holder} onChange={e => setHolder(e.target.value)} /></Field>
      <Field label="Bank"><input style={inp} value={bank} onChange={e => setBank(e.target.value)} /></Field>
      <Field label="Branch code" hint="Six digits"><input style={inp} inputMode="numeric" value={branch} onChange={e => setBranch(e.target.value)} /></Field>
      <Field label="Account number"><input style={inp} inputMode="numeric" value={acct} onChange={e => setAcct(e.target.value)} /></Field>
      <Field label="Account type"><select style={inp} value={type} onChange={e => setType(e.target.value)}><option value="CURRENT">Current</option><option value="SAVINGS">Savings</option><option value="TRANSMISSION">Transmission</option></select></Field>
      <Field label="Collection day of the month"><input style={inp} inputMode="numeric" value={dayN} onChange={e => setDayN(e.target.value)} /></Field>
      <Field label="Date the tenant signed the mandate"><input style={inp} type="date" value={signed} onChange={e => setSigned(e.target.value)} /></Field>
      <div style={{ display: "flex", justifyContent: "flex-end", gap: 8 }}><Btn kind="ghost" onClick={onClose}>Cancel</Btn><Btn disabled={!ok || save.isPending} onClick={() => save.mutate()}>Save</Btn></div>
    </Modal>
  )
}

function Screenings() {
  const qc = useQueryClient()
  const can = usePermission("PROPERTY_LEASE")
  const [add, setAdd] = useState(false); const [decide, setDecide] = useState<Screening | null>(null)
  const q = useQuery<Screening[]>({ queryKey: ["property-screenings"], queryFn: collectionsApi.screenings })
  const refresh = () => qc.invalidateQueries({ queryKey: ["property-screenings"] })
  const rows = q.data ?? []
  return (
    <div>
      <Banner tone="info">A record of each credit or background check and the decision. The check itself is done with your provider; fill in the result here. A check linked to a lease needs the tenant's consent recorded first.</Banner>
      {can && <div style={{ margin: "12px 0" }}><Btn onClick={() => setAdd(true)}>New screening</Btn></div>}
      {rows.length === 0 ? <Empty>{q.isLoading ? "Loading…" : "No screenings yet."}</Empty> : (
        <Table><thead><tr><th style={th}>Applicant</th><th style={th}>Provider</th><th style={th}>Score</th><th style={th}>Status</th><th style={th}></th></tr></thead>
          <tbody>{rows.map(s => (
            <tr key={s.id}><td style={td}><strong>{s.applicant}</strong><div style={{ fontSize: 12, color: "var(--hf-text-muted)" }}>{day(s.createdOn)}{s.notes ? ` · ${s.notes}` : ""}</div></td>
              <td style={td}>{s.provider ?? "—"}</td><td style={td}>{s.score ?? "—"}</td>
              <td style={td}><Pill tone={s.status === "PASSED" ? "ok" : s.status === "FAILED" ? "bad" : s.status === "PENDING" ? "warn" : "info"}>{s.status.toLowerCase()}</Pill></td>
              <td style={td}>{can && s.status === "PENDING" && <Btn kind="ghost" onClick={() => setDecide(s)}>Record result</Btn>}</td></tr>))}</tbody></Table>)}
      {add && <AddScreening onClose={() => setAdd(false)} onDone={() => { setAdd(false); refresh() }} />}
      {decide && <Decide s={decide} onClose={() => setDecide(null)} onDone={() => { setDecide(null); refresh() }} />}
    </div>
  )
}

function AddScreening({ onClose, onDone }: { onClose: () => void; onDone: () => void }) {
  const [name, setName] = useState(""); const [prov, setProv] = useState(""); const [lease, setLease] = useState<string>()
  const save = useMutation({ mutationFn: () => collectionsApi.addScreening({ applicant: name.trim(), provider: prov.trim() || undefined, leaseId: lease }), onSuccess: onDone, onError: e => toast.error(errorMessage(e, "Could not save.")) })
  return (
    <Modal title="New screening" onClose={onClose}>
      <Field label="Applicant name"><input style={inp} value={name} onChange={e => setName(e.target.value)} /></Field>
      <Field label="Provider"><input style={inp} value={prov} onChange={e => setProv(e.target.value)} /></Field>
      <Field label="Linked lease (optional)" hint="If chosen, the tenant's credit check consent must be on file."><LeasePicker value={lease} onChange={l => setLease(l.id)} /></Field>
      <div style={{ display: "flex", justifyContent: "flex-end", gap: 8 }}><Btn kind="ghost" onClick={onClose}>Cancel</Btn><Btn disabled={!name.trim() || save.isPending} onClick={() => save.mutate()}>Save</Btn></div>
    </Modal>
  )
}

function Decide({ s, onClose, onDone }: { s: Screening; onClose: () => void; onDone: () => void }) {
  const [status, setStatus] = useState("PASSED"); const [score, setScore] = useState(""); const [ref, setRef] = useState(""); const [notes, setNotes] = useState("")
  const sc = score.trim() === "" ? undefined : parseAmount(score)
  const save = useMutation({ mutationFn: () => collectionsApi.decide(s.id, { status, score: sc == null ? undefined : Math.round(sc), reportRef: ref.trim() || undefined, notes: notes.trim() || undefined }),
    onSuccess: () => { toast.success("Saved."); onDone() }, onError: e => toast.error(errorMessage(e, "Could not save.")) })
  return (
    <Modal title={`Result for ${s.applicant}`} onClose={onClose}>
      <Field label="Result"><select style={inp} value={status} onChange={e => setStatus(e.target.value)}><option value="PASSED">Passed</option><option value="FAILED">Failed</option><option value="WAIVED">Waived (say why)</option></select></Field>
      <Field label="Score (0 to 1000)"><input style={inp} inputMode="numeric" value={score} onChange={e => setScore(e.target.value)} /></Field>
      <Field label="Report reference"><input style={inp} value={ref} onChange={e => setRef(e.target.value)} /></Field>
      <Field label="Notes"><textarea style={{ ...inp, minHeight: 70 }} value={notes} onChange={e => setNotes(e.target.value)} maxLength={1000} /></Field>
      <div style={{ display: "flex", justifyContent: "flex-end", gap: 8 }}><Btn kind="ghost" onClick={onClose}>Cancel</Btn><Btn disabled={save.isPending || (status === "WAIVED" && !notes.trim())} onClick={() => save.mutate()}>Save</Btn></div>
    </Modal>
  )
}
