// Community schemes (body corporate / HOA): members and quotas, yearly budget, monthly and special levies, receipts, arrears (PR-32).
import { useState } from "react"
import { useQuery, useMutation, useQueryClient } from "@tanstack/react-query"
import { schemesApi } from "../../api/propertySchemes.api"
import { toast, errorMessage } from "../../store/toast.store"
import { usePermission } from "../../hooks/usePermission"
import { Btn, Banner, Empty, Field, Pill, Table, th, td, num, inp } from "./ui"
import { money, parseAmount } from "./format"

export default function SchemePanel() {
  const qc = useQueryClient()
  const fin = usePermission("PROPERTY_FINANCE") || usePermission("PROPERTY_ADMIN")
  const setup = usePermission("PROPERTY_SETUP") || usePermission("PROPERTY_ADMIN")
  const now = new Date()
  const [property, setProperty] = useState(""), [year, setYear] = useState(now.getFullYear()), [month, setMonth] = useState(now.getMonth() + 1)
  const [name, setName] = useState(""), [unit, setUnit] = useState(""), [mName, setMName] = useState(""), [quota, setQuota] = useState("")
  const [line, setLine] = useState(""), [kind, setKind] = useState("OPERATING"), [amt, setAmt] = useState("")
  const [spTotal, setSpTotal] = useState(""), [spWhy, setSpWhy] = useState("")
  const [payMember, setPayMember] = useState(""), [payAmt, setPayAmt] = useState(""), [payRef, setPayRef] = useState("")
  const props = useQuery({ queryKey: ["scheme-properties"], queryFn: schemesApi.properties })
  const scheme = useQuery({ queryKey: ["scheme", property], queryFn: () => schemesApi.get(property), enabled: !!property })
  const sid = scheme.data?.id
  const members = useQuery({ queryKey: ["scheme-members", property, sid], queryFn: () => schemesApi.members(property, sid!), enabled: !!sid })
  const budget = useQuery({ queryKey: ["scheme-budget", property, sid, year], queryFn: () => schemesApi.budget(property, sid!, year), enabled: !!sid })
  const units = useQuery({ queryKey: ["scheme-units", property], queryFn: () => schemesApi.units(property), enabled: !!property && setup })
  const refresh = () => { for (const k of ["scheme", "scheme-members", "scheme-budget"]) qc.invalidateQueries({ queryKey: [k] }) }
  const err = (e: unknown) => toast.error(errorMessage(e, "That did not work."))
  const create = useMutation({ mutationFn: () => schemesApi.create(property, name), onSuccess: () => { toast.success("Scheme created."); refresh() }, onError: err })
  const addM = useMutation({ mutationFn: () => schemesApi.addMember(property, sid!, { unitId: unit, name: mName, email: "", phone: "", quota: parseAmount(quota) ?? 0 }), onSuccess: () => { setMName(""); setQuota(""); refresh() }, onError: err })
  const saveL = useMutation({ mutationFn: () => schemesApi.saveLine(property, sid!, year, { line, kind, amount: parseAmount(amt) ?? 0 }), onSuccess: () => { setLine(""); setAmt(""); refresh() }, onError: err })
  const raise = useMutation({ mutationFn: () => schemesApi.raise(property, sid!, year, month), onSuccess: r => { toast.success(`${r.raised} levies raised (${money(r.total)}). ${r.alreadyRaised} were already there.`); refresh() }, onError: err })
  const special = useMutation({ mutationFn: () => schemesApi.special(property, sid!, { year, month, total: parseAmount(spTotal) ?? 0, reason: spWhy }), onSuccess: r => { toast.success(`Special levy raised: ${money(r.total)}.`); setSpTotal(""); setSpWhy(""); refresh() }, onError: err })
  const pay = useMutation({ mutationFn: () => schemesApi.receipt(property, sid!, { memberId: payMember, paidOn: new Date().toISOString().slice(0, 10), amount: parseAmount(payAmt) ?? 0, reference: payRef }), onSuccess: () => { setPayAmt(""); setPayRef(""); refresh() }, onError: err })
  const s = scheme.data, rows = members.data ?? []
  return (
    <div style={{ marginTop: 32 }}>
      <h3 style={{ margin: "0 0 8px" }}>Community schemes (body corporate / HOA)</h3>
      <Banner tone="info">Each owner in the scheme pays a monthly levy by their participation quota. Levies and payments are kept on the scheme's own member accounts. They are not posted to Accounting yet.</Banner>
      <div style={{ margin: "12px 0" }}><Field label="Property"><select aria-label="Scheme property" style={inp} value={property} onChange={e => setProperty(e.target.value)}><option value="">Choose a property</option>{(props.data ?? []).map(p => <option key={p.id} value={p.id}>{p.name}</option>)}</select></Field></div>
      {property && !scheme.isLoading && !s && (setup ? (
        <div style={{ display: "flex", gap: 8, alignItems: "flex-end" }}><Field label="Scheme name"><input aria-label="Scheme name" style={inp} value={name} onChange={e => setName(e.target.value)} /></Field>
          <Btn disabled={create.isPending || name.trim().length < 2} onClick={() => create.mutate()}>Make this property a scheme</Btn></div>) : <Empty>This property is not set up as a scheme.</Empty>)}
      {s && (<>
        {s.quotaProblem && <Banner tone="bad">{s.quotaProblem}</Banner>}
        <h4 style={{ margin: "16px 0 8px" }}>{s.name}: members ({s.members}, quotas {s.quotaTotal}%)</h4>
        {rows.length === 0 ? <Empty>No members yet.</Empty> : (
          <Table><thead><tr><th style={th}>Unit</th><th style={th}>Member</th><th style={{ ...th, textAlign: "right" }}>Quota</th><th style={{ ...th, textAlign: "right" }}>Owing</th><th style={th}></th></tr></thead>
            <tbody>{rows.map(m => <tr key={m.id}><td style={td}>{m.unit}</td><td style={td}>{m.name}</td><td style={{ ...td, ...num }}>{m.quota}%</td><td style={{ ...td, ...num }}>{money(m.balance)}</td>
              <td style={td}>{m.monthsInArrears >= 3 ? <Pill tone="bad">{m.monthsInArrears} months behind</Pill> : m.monthsInArrears >= 1 ? <Pill tone="warn">{m.monthsInArrears} month behind</Pill> : m.balance < 0 ? <Pill tone="info">In credit</Pill> : <Pill tone="ok">Up to date</Pill>}</td></tr>)}</tbody></Table>)}
        {setup && <div style={{ display: "flex", gap: 8, flexWrap: "wrap", alignItems: "flex-end", margin: "10px 0" }}>
          <Field label="Unit"><select aria-label="Member unit" style={inp} value={unit} onChange={e => setUnit(e.target.value)}><option value="">Choose</option>{(units.data ?? []).map(u => <option key={u.id} value={u.id}>{u.unitNumber}</option>)}</select></Field>
          <Field label="Member name"><input aria-label="Member name" style={inp} value={mName} onChange={e => setMName(e.target.value)} /></Field>
          <Field label="Quota %"><input aria-label="Member quota" style={{ ...inp, width: 90 }} value={quota} onChange={e => setQuota(e.target.value)} /></Field>
          <Btn disabled={addM.isPending || !unit || mName.trim().length < 2 || parseAmount(quota) == null} onClick={() => addM.mutate()}>Add member</Btn></div>}
        <h4 style={{ margin: "20px 0 8px" }}>Budget for {year}</h4>
        <Field label="Year"><input aria-label="Scheme year" style={{ ...inp, width: 90 }} inputMode="numeric" value={year} onChange={e => setYear(Number(e.target.value) || year)} /></Field>
        {(budget.data?.lines ?? []).map(l => <p key={l.id} style={{ fontSize: 13, margin: "3px 0" }}>{l.line} ({l.kind === "RESERVE" ? "reserve fund" : "running costs"}): {money(l.amount)}</p>)}
        {budget.data && <p style={{ fontSize: 13 }}>Running costs <strong>{money(budget.data.operating)}</strong>, reserve fund <strong>{money(budget.data.reserve)}</strong> for the year.</p>}
        {fin && <div style={{ display: "flex", gap: 8, flexWrap: "wrap", alignItems: "flex-end" }}>
          <Field label="Budget line"><input aria-label="Budget line" style={inp} value={line} onChange={e => setLine(e.target.value)} /></Field>
          <Field label="Type"><select aria-label="Budget type" style={inp} value={kind} onChange={e => setKind(e.target.value)}><option value="OPERATING">Running costs</option><option value="RESERVE">Reserve fund</option></select></Field>
          <Field label="Yearly amount"><input aria-label="Budget amount" style={inp} inputMode="decimal" value={amt} onChange={e => setAmt(e.target.value)} /></Field>
          <Btn kind="ghost" disabled={saveL.isPending || line.trim().length < 2 || parseAmount(amt) == null} onClick={() => saveL.mutate()}>Save line</Btn></div>}
        {fin && (<>
          <h4 style={{ margin: "20px 0 8px" }}>Levies</h4>
          <div style={{ display: "flex", gap: 8, alignItems: "flex-end", flexWrap: "wrap" }}>
            <Field label="Month"><select aria-label="Levy month" style={inp} value={month} onChange={e => setMonth(Number(e.target.value))}>{Array.from({ length: 12 }, (_, i) => <option key={i} value={i + 1}>{i + 1}</option>)}</select></Field>
            <Btn disabled={raise.isPending || !!s.quotaProblem} onClick={() => raise.mutate()}>Raise {year}-{String(month).padStart(2, "0")} levies</Btn></div>
          <div style={{ display: "flex", gap: 8, alignItems: "flex-end", flexWrap: "wrap", marginTop: 8 }}>
            <Field label="Special levy total"><input aria-label="Special levy total" style={inp} inputMode="decimal" value={spTotal} onChange={e => setSpTotal(e.target.value)} /></Field>
            <Field label="What for, and which meeting approved it"><input aria-label="Special levy reason" style={{ ...inp, minWidth: 260 }} value={spWhy} onChange={e => setSpWhy(e.target.value)} /></Field>
            <Btn kind="ghost" disabled={special.isPending || !!s.quotaProblem || parseAmount(spTotal) == null || spWhy.trim().length < 5} onClick={() => special.mutate()}>Raise special levy</Btn></div>
          <h4 style={{ margin: "20px 0 8px" }}>Payments received</h4>
          <div style={{ display: "flex", gap: 8, alignItems: "flex-end", flexWrap: "wrap" }}>
            <Field label="Member"><select aria-label="Payment member" style={inp} value={payMember} onChange={e => setPayMember(e.target.value)}><option value="">Choose</option>{rows.map(m => <option key={m.id} value={m.id}>{m.unit} {m.name}</option>)}</select></Field>
            <Field label="Amount"><input aria-label="Payment amount" style={inp} inputMode="decimal" value={payAmt} onChange={e => setPayAmt(e.target.value)} /></Field>
            <Field label="Reference"><input aria-label="Payment reference" style={inp} value={payRef} onChange={e => setPayRef(e.target.value)} /></Field>
            <Btn disabled={pay.isPending || !payMember || parseAmount(payAmt) == null} onClick={() => pay.mutate()}>Record payment</Btn></div>
        </>)}
      </>)}
    </div>
  )
}
