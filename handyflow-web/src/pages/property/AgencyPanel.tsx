// Agency edition: mandates, the monthly trust reconciliation, the audit pack and auditor links (PR-31).
import { useState } from "react"
import { useQuery, useMutation, useQueryClient } from "@tanstack/react-query"
import { agencyApi, MANDATE_KIND, ITEM_KIND, type Rec } from "../../api/propertyAgency.api"
import { toast, errorMessage } from "../../store/toast.store"
import { usePermission } from "../../hooks/usePermission"
import { Btn, Banner, Empty, Field, Pill, Table, th, td, num, inp } from "./ui"
import { money, day, parseAmount } from "./format"

const STATE: Record<string, [string, "ok" | "warn" | "bad" | "info"]> = { ACTIVE: ["Active", "ok"], EXPIRING: ["Ending soon", "warn"], EXPIRED: ["Ran out", "bad"], NOT_STARTED: ["Not started", "info"], ENDED: ["Ended", "info"] }
const today = () => new Date().toISOString().slice(0, 10)

export default function AgencyPanel() {
  return (
    <div style={{ marginTop: 32 }}>
      <TrustRec />
      <Mandates />
      <AuditSection />
    </div>
  )
}

function TrustRec() {
  const qc = useQueryClient()
  const fin = usePermission("PROPERTY_FINANCE") || usePermission("PROPERTY_ADMIN")
  const approve = usePermission("PROPERTY_APPROVE") || usePermission("PROPERTY_ADMIN")
  const recs = useQuery({ queryKey: ["trust-recs"], queryFn: agencyApi.recs, enabled: fin || approve })
  const [asOf, setAsOf] = useState(today()), [bank, setBank] = useState(""), [note, setNote] = useState("")
  const [items, setItems] = useState<{ kind: string; amount: string; description: string }[]>([])
  const refresh = () => qc.invalidateQueries({ queryKey: ["trust-recs"] })
  const err = (e: unknown) => toast.error(errorMessage(e, "That did not work."))
  const prep = useMutation({ mutationFn: () => agencyApi.prepare({ asOf, bankBalance: parseAmount(bank) ?? 0, note, items: items.map(i => ({ kind: i.kind, amount: parseAmount(i.amount) ?? 0, description: i.description })) }), onSuccess: () => { toast.success("Worked out."); refresh() }, onError: err })
  const sign = useMutation({ mutationFn: (r: Rec) => agencyApi.signOff(r.id, note), onSuccess: () => { toast.success("Signed off."); refresh() }, onError: err })
  if (!fin && !approve) return null
  return (
    <div style={{ marginBottom: 28 }}>
      <h3 style={{ margin: "0 0 8px" }}>Monthly trust reconciliation</h3>
      <Banner tone="info">Type in the closing balance from the trust account's bank statement. It is compared with what the system says you must hold: owners' money, reserves, this month's rent and all deposits held. The bank side is what you type in, because the books do not give a balance yet. A person who did not prepare it signs it off.</Banner>
      {fin && (
        <div style={{ margin: "12px 0" }}>
          <div style={{ display: "flex", gap: 8, flexWrap: "wrap", alignItems: "flex-end" }}>
            <Field label="As at"><input aria-label="Reconciliation date" type="date" style={inp} value={asOf} max={today()} onChange={e => setAsOf(e.target.value)} /></Field>
            <Field label="Bank statement balance"><input aria-label="Bank statement balance" inputMode="decimal" style={inp} value={bank} onChange={e => setBank(e.target.value)} /></Field>
            <Btn kind="ghost" onClick={() => setItems([...items, { kind: "DEPOSIT_IN_TRANSIT", amount: "", description: "" }])}>Add reconciling item</Btn>
          </div>
          {items.map((it, i) => (
            <div key={i} style={{ display: "flex", gap: 8, margin: "6px 0", flexWrap: "wrap" }}>
              <select aria-label={`Item type ${i + 1}`} style={inp} value={it.kind} onChange={e => setItems(items.map((x, j) => j === i ? { ...x, kind: e.target.value } : x))}>{Object.entries(ITEM_KIND).map(([k, v]) => <option key={k} value={k}>{v}</option>)}</select>
              <input aria-label={`Item amount ${i + 1}`} style={{ ...inp, width: 120 }} placeholder="Amount" value={it.amount} onChange={e => setItems(items.map((x, j) => j === i ? { ...x, amount: e.target.value } : x))} />
              <input aria-label={`Item text ${i + 1}`} style={{ ...inp, flex: 1 }} placeholder="What it is" value={it.description} onChange={e => setItems(items.map((x, j) => j === i ? { ...x, description: e.target.value } : x))} />
              <Btn kind="ghost" onClick={() => setItems(items.filter((_, j) => j !== i))}>Remove</Btn>
            </div>))}
          <Field label="Note (needed if the figures differ)"><input aria-label="Reconciliation note" style={inp} value={note} onChange={e => setNote(e.target.value)} /></Field>
          <Btn disabled={prep.isPending || parseAmount(bank) == null} onClick={() => prep.mutate()}>Work out reconciliation</Btn>
        </div>)}
      {(recs.data ?? []).length === 0 ? <Empty>No reconciliations yet.</Empty> : (
        <Table><thead><tr><th style={th}>As at</th><th style={{ ...th, textAlign: "right" }}>Bank (adjusted)</th><th style={{ ...th, textAlign: "right" }}>Must be held</th><th style={{ ...th, textAlign: "right" }}>Difference</th><th style={th}>Status</th><th style={th}></th></tr></thead>
          <tbody>{(recs.data ?? []).map(r => (
            <tr key={r.id}><td style={td}>{day(r.asOf)}</td><td style={{ ...td, ...num }}>{money(r.adjustedBank)}</td><td style={{ ...td, ...num }}>{money(r.ledgerTotal)}</td>
              <td style={{ ...td, ...num }}>{r.shortfall ? <Pill tone="bad">Short {money(-r.bankDifference)}</Pill> : r.bankDifference === 0 ? <Pill tone="ok">Agrees</Pill> : <Pill tone="warn">Over {money(r.bankDifference)}</Pill>}
                {r.depositDifference !== 0 && <div style={{ fontSize: 11 }}>{money(r.depositDifference)} deposits on ended leases</div>}</td>
              <td style={td}>{r.status === "SIGNED_OFF" ? "Signed off" : "Draft"}</td>
              <td style={td}>{approve && r.status === "DRAFT" && <Btn kind="ghost" disabled={sign.isPending} onClick={() => sign.mutate(r)}>Sign off</Btn>}</td></tr>))}</tbody></Table>)}
    </div>
  )
}

function Mandates() {
  const qc = useQueryClient()
  const can = usePermission("PROPERTY_MANAGE") || usePermission("PROPERTY_ADMIN")
  const q = useQuery({ queryKey: ["mandates"], queryFn: agencyApi.mandates })
  const owners = useQuery({ queryKey: ["agency-owners"], queryFn: agencyApi.owners, enabled: can })
  const [adding, setAdding] = useState(false)
  const [owner, setOwner] = useState(""), [kind, setKind] = useState("FULL"), [start, setStart] = useState(today()), [end, setEnd] = useState(""), [pct, setPct] = useState(""), [docRef, setDocRef] = useState("")
  const refresh = () => qc.invalidateQueries({ queryKey: ["mandates"] })
  const err = (e: unknown) => toast.error(errorMessage(e, "That did not work."))
  const add = useMutation({ mutationFn: () => agencyApi.addMandate({ ownerId: owner, kind, start, end: end || null, noticeDays: 60, commissionPct: pct.trim() === "" ? null : parseAmount(pct) ?? null, documentRef: docRef }), onSuccess: () => { toast.success("Mandate saved."); setAdding(false); refresh() }, onError: err })
  const end_ = useMutation({ mutationFn: (id: string) => agencyApi.endMandate(id, window.prompt("Why is this mandate ending?") ?? ""), onSuccess: refresh, onError: err })
  const rows = q.data ?? []
  return (
    <div style={{ marginBottom: 28 }}>
      <h3 style={{ margin: "0 0 8px" }}>Owner mandates</h3>
      <Banner tone="info">The signed agreement that lets you manage an owner's property. Keep the start and end dates here and where the signed copy is kept. You are warned 60 days before one ends.</Banner>
      {can && <div style={{ margin: "12px 0" }}><Btn onClick={() => setAdding(true)}>New mandate</Btn></div>}
      {adding && (
        <div style={{ display: "flex", gap: 8, flexWrap: "wrap", alignItems: "flex-end", margin: "8px 0" }}>
          <Field label="Owner"><select aria-label="Mandate owner" style={inp} value={owner} onChange={e => setOwner(e.target.value)}><option value="">Choose</option>{(owners.data ?? []).map(o => <option key={o.id} value={o.id}>{o.name}</option>)}</select></Field>
          <Field label="Type"><select aria-label="Mandate type" style={inp} value={kind} onChange={e => setKind(e.target.value)}>{Object.entries(MANDATE_KIND).map(([k, v]) => <option key={k} value={k}>{v}</option>)}</select></Field>
          <Field label="Starts"><input aria-label="Mandate start" type="date" style={inp} value={start} onChange={e => setStart(e.target.value)} /></Field>
          <Field label="Ends (optional)"><input aria-label="Mandate end" type="date" style={inp} value={end} onChange={e => setEnd(e.target.value)} /></Field>
          <Field label="Commission % (optional)"><input aria-label="Mandate commission" style={{ ...inp, width: 90 }} value={pct} onChange={e => setPct(e.target.value)} /></Field>
          <Field label="Where the signed copy is"><input aria-label="Mandate document" style={inp} value={docRef} onChange={e => setDocRef(e.target.value)} /></Field>
          <Btn disabled={!owner || add.isPending} onClick={() => add.mutate()}>Save</Btn> <Btn kind="ghost" onClick={() => setAdding(false)}>Cancel</Btn>
        </div>)}
      {rows.length === 0 ? <Empty>No mandates recorded.</Empty> : (
        <Table><thead><tr><th style={th}>Owner</th><th style={th}>Type</th><th style={th}>Runs</th><th style={th}>State</th><th style={th}></th></tr></thead>
          <tbody>{rows.map(m => { const [label, tone] = STATE[m.state] ?? [m.state, "info" as const]; return (
            <tr key={m.id}><td style={td}>{m.owner}{m.property ? ` · ${m.property}` : ""}</td><td style={td}>{MANDATE_KIND[m.kind]}</td><td style={td}>{day(m.start)} to {m.end ? day(m.end) : "until cancelled"}</td>
              <td style={td}><Pill tone={tone}>{label}</Pill></td><td style={td}>{can && m.status === "ACTIVE" && <Btn kind="ghost" onClick={() => end_.mutate(m.id)}>End</Btn>}</td></tr>) })}</tbody></Table>)}
    </div>
  )
}

function AuditSection() {
  const qc = useQueryClient()
  const admin = usePermission("PROPERTY_ADMIN")
  const [from, setFrom] = useState(`${new Date().getFullYear()}-01-01`), [to, setTo] = useState(today())
  const [name, setName] = useState(""), [email, setEmail] = useState("")
  const pack = useQuery({ queryKey: ["audit-pack", from, to], queryFn: () => agencyApi.pack(from, to), enabled: false })
  const links = useQuery({ queryKey: ["auditor-links"], queryFn: agencyApi.links, enabled: admin })
  const err = (e: unknown) => toast.error(errorMessage(e, "That did not work."))
  const invite = useMutation({ mutationFn: () => agencyApi.invite({ name, email, from, to }), onSuccess: () => { toast.success("Link emailed to the auditor."); setName(""); setEmail(""); qc.invalidateQueries({ queryKey: ["auditor-links"] }) }, onError: err })
  const revoke = useMutation({ mutationFn: (id: string) => agencyApi.revoke(id), onSuccess: () => qc.invalidateQueries({ queryKey: ["auditor-links"] }), onError: err })
  const ex = pack.data?.exceptions ?? []
  return (
    <div style={{ marginBottom: 28 }}>
      <h3 style={{ margin: "0 0 8px" }}>Audit pack and auditor access</h3>
      <div style={{ display: "flex", gap: 8, flexWrap: "wrap", alignItems: "flex-end" }}>
        <Field label="From"><input aria-label="Audit from" type="date" style={inp} value={from} onChange={e => setFrom(e.target.value)} /></Field>
        <Field label="To"><input aria-label="Audit to" type="date" style={inp} value={to} onChange={e => setTo(e.target.value)} /></Field>
        <Btn kind="ghost" onClick={() => pack.refetch()}>Check for exceptions</Btn>
      </div>
      {pack.data && (ex.length === 0 ? <Banner tone="ok">No exceptions found for this period.</Banner> : <Banner tone="warn"><strong>{ex.length} exception(s):</strong><ul style={{ margin: "4px 0 0 18px" }}>{ex.map((e, i) => <li key={i}>{e}</li>)}</ul></Banner>)}
      {admin && (<>
        <div style={{ display: "flex", gap: 8, flexWrap: "wrap", alignItems: "flex-end", marginTop: 12 }}>
          <Field label="Auditor name"><input aria-label="Auditor name" style={inp} value={name} onChange={e => setName(e.target.value)} /></Field>
          <Field label="Auditor email"><input aria-label="Auditor email" style={inp} value={email} onChange={e => setEmail(e.target.value)} /></Field>
          <Btn disabled={invite.isPending || name.trim().length < 2 || !email.includes("@")} onClick={() => invite.mutate()}>Email read-only link</Btn>
        </div>
        <p style={{ fontSize: 12, color: "var(--hf-text-muted)" }}>The link shows only the period above, works for 30 days, and every visit is logged.</p>
        {(links.data ?? []).map(l => <p key={l.id} style={{ fontSize: 13, margin: "4px 0" }}>{l.name} ({l.email}) · {day(l.from)} to {day(l.to)} · {l.views} visit(s) · {l.revoked ? "withdrawn" : `expires ${day(l.expiresAt)}`}{!l.revoked && <> · <button style={{ border: 0, background: "none", color: "var(--hf-primary)", cursor: "pointer" }} onClick={() => revoke.mutate(l.id)}>Withdraw</button></>}</p>)}
      </>)}
    </div>
  )
}
