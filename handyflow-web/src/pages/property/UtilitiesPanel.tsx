// Meters, readings, rates and utility billing for one property (PR-27). Sits under the monthly billing run.
import { useState } from "react"
import { useQuery, useMutation, useQueryClient } from "@tanstack/react-query"
import { ownersApi } from "../../api/propertyOwners.api"
import { utilitiesApi, UTIL_KIND, type UtilKind, type UtilResult } from "../../api/propertyUtilities.api"
import { toast, errorMessage } from "../../store/toast.store"
import { usePermission } from "../../hooks/usePermission"
import { Btn, Banner, Field, Pill, Table, th, td, num, inp } from "./ui"
import { money, day } from "./format"

export default function UtilitiesPanel() {
  const qc = useQueryClient()
  const canBill = usePermission("PROPERTY_FINANCE") || usePermission("PROPERTY_ADMIN")
  const canRead = usePermission("PROPERTY_LEASE") || usePermission("PROPERTY_FINANCE") || usePermission("PROPERTY_MANAGE") || usePermission("PROPERTY_ADMIN")
  const canSetup = usePermission("PROPERTY_SETUP") || usePermission("PROPERTY_ADMIN")
  const props = useQuery({ queryKey: ["property-owner-props"], queryFn: ownersApi.properties })
  const [pid, setPid] = useState(""), [kind, setKind] = useState<UtilKind>("ELECTRICITY")
  const now = new Date()
  const [year, setYear] = useState(now.getFullYear()), [month, setMonth] = useState(now.getMonth() + 1)
  const [rate, setRate] = useState(""), [basic, setBasic] = useState(""), [from, setFrom] = useState(`${now.getFullYear()}-${String(now.getMonth() + 1).padStart(2, "0")}-01`)
  const [shared, setShared] = useState(""), [method, setMethod] = useState<"BY_USE" | "EQUAL">("BY_USE")
  const [readFor, setReadFor] = useState(""), [readDate, setReadDate] = useState(now.toISOString().slice(0, 10)), [readVal, setReadVal] = useState("")
  const [unitPick, setUnitPick] = useState(""), [num_, setNum] = useState("")
  const [result, setResult] = useState<UtilResult | null>(null)
  const meters = useQuery({ queryKey: ["util-meters", pid], queryFn: () => utilitiesApi.meters(pid), enabled: !!pid })
  const units = useQuery({ queryKey: ["util-units", pid], queryFn: () => utilitiesApi.units(pid), enabled: !!pid })
  const tariffs = useQuery({ queryKey: ["util-tariffs", pid], queryFn: () => utilitiesApi.tariffs(pid), enabled: !!pid })
  const fail = (m: string) => (e: unknown) => toast.error(errorMessage(e, m))
  const done = (m: string, r: UtilResult) => { setResult(r); toast.success(m); qc.invalidateQueries({ queryKey: ["util-meters", pid] }) }
  const preview = useMutation({ mutationFn: () => utilitiesApi.preview(pid, kind, year, month), onSuccess: r => setResult(r), onError: fail("Could not work that out.") })
  const bill = useMutation({ mutationFn: () => utilitiesApi.bill(pid, kind, year, month), onSuccess: r => done(`Billed ${r.billed}. Left out ${r.skipped}.`, r), onError: fail("That was not billed.") })
  const share = useMutation({ mutationFn: (post: boolean) => utilitiesApi.apportion(pid, { kind, year, month, billTotal: Number(shared), method, post }), onSuccess: (r, post) => post ? done(`Billed ${r.billed}.`, r) : setResult(r), onError: fail("That did not work.") })
  const saveRate = useMutation({ mutationFn: () => utilitiesApi.saveTariff(pid, { kind, effectiveFrom: from, ratePerUnit: Number(rate), basicCharge: Number(basic || 0) }), onSuccess: () => { toast.success("Rate saved."); qc.invalidateQueries({ queryKey: ["util-tariffs", pid] }) }, onError: fail("That was not saved.") })
  const addMeter = useMutation({ mutationFn: () => utilitiesApi.addMeter(pid, { unitId: unitPick || null, kind, number: num_ }), onSuccess: () => { toast.success("Meter added."); setNum(""); qc.invalidateQueries({ queryKey: ["util-meters", pid] }) }, onError: fail("That was not saved.") })
  const addRead = useMutation({ mutationFn: () => utilitiesApi.reading(pid, readFor, { date: readDate, reading: Number(readVal), note: "" }), onSuccess: () => { toast.success("Reading saved."); setReadVal(""); qc.invalidateQueries({ queryKey: ["util-meters", pid] }) }, onError: fail("That was not saved.") })
  if (!canRead) return null
  const ms = (meters.data ?? []).filter(m => m.kind === kind)
  const t = (tariffs.data ?? []).filter(x => x.kind === kind)[0]
  return (
    <div style={{ marginTop: 28 }}>
      <h3 style={{ fontSize: 15 }}>Utilities</h3>
      <div style={{ display: "flex", gap: 10, flexWrap: "wrap", alignItems: "end" }}>
        <Field label="Property"><select aria-label="Utilities property" style={{ ...inp, minWidth: 200 }} value={pid} onChange={e => { setPid(e.target.value); setResult(null) }}><option value="">Choose…</option>{(props.data ?? []).map(p => <option key={p.propertyId} value={p.propertyId}>{p.name}</option>)}</select></Field>
        <Field label="Utility"><select aria-label="Utility kind" style={inp} value={kind} onChange={e => { setKind(e.target.value as UtilKind); setResult(null) }}>{(Object.keys(UTIL_KIND) as UtilKind[]).map(k => <option key={k} value={k}>{UTIL_KIND[k]}</option>)}</select></Field>
        <Field label="Month"><input aria-label="Utility month" type="month" style={inp} value={`${year}-${String(month).padStart(2, "0")}`} onChange={e => { const [y, m] = e.target.value.split("-"); if (y && m) { setYear(Number(y)); setMonth(Number(m)) } }} /></Field>
      </div>
      {pid && <>
        <h4 style={{ margin: "14px 0 6px" }}>Meters and readings</h4>
        {ms.length === 0 ? <p style={{ fontSize: 13, color: "var(--hf-text-muted)" }}>No {UTIL_KIND[kind].toLowerCase()} meters yet.</p> : (
          <Table><thead><tr><th style={th}>Meter</th><th style={th}>Unit</th><th style={{ ...th, ...num }}>Last reading</th><th style={th}>Date</th></tr></thead>
            <tbody>{ms.map(m => <tr key={m.id}><td style={td}>{m.number}</td><td style={td}>{m.unit ?? "Whole building"}</td><td style={{ ...td, ...num }}>{m.lastReading ?? "–"}</td><td style={td}>{m.lastDate ? day(m.lastDate) : ""}</td></tr>)}</tbody></Table>)}
        {canRead && ms.length > 0 && <div style={{ display: "flex", gap: 8, alignItems: "end", flexWrap: "wrap", marginTop: 8 }}>
          <Field label="Meter"><select aria-label="Reading meter" style={inp} value={readFor} onChange={e => setReadFor(e.target.value)}><option value="">Choose…</option>{ms.map(m => <option key={m.id} value={m.id}>{m.number} ({m.unit ?? "building"})</option>)}</select></Field>
          <Field label="Date"><input aria-label="Reading date" type="date" style={inp} value={readDate} onChange={e => setReadDate(e.target.value)} /></Field>
          <Field label="Reading"><input aria-label="Reading value" style={{ ...inp, width: 120 }} value={readVal} onChange={e => setReadVal(e.target.value)} /></Field>
          <Btn disabled={!readFor || !readVal || !Number.isFinite(Number(readVal)) || addRead.isPending} onClick={() => addRead.mutate()}>Save reading</Btn></div>}
        {canSetup && <div style={{ display: "flex", gap: 8, alignItems: "end", flexWrap: "wrap", marginTop: 8 }}>
          <Field label="New meter on"><select aria-label="Meter unit" style={inp} value={unitPick} onChange={e => setUnitPick(e.target.value)}><option value="">Whole building</option>{(units.data ?? []).map(u => <option key={u.id} value={u.id}>Unit {u.unitNumber}</option>)}</select></Field>
          <Field label="Meter number"><input aria-label="Meter number" style={inp} value={num_} onChange={e => setNum(e.target.value)} /></Field>
          <Btn kind="ghost" disabled={num_.trim().length < 2 || addMeter.isPending} onClick={() => addMeter.mutate()}>Add meter</Btn></div>}

        <h4 style={{ margin: "14px 0 6px" }}>Rate</h4>
        <p style={{ fontSize: 13 }}>{t ? `${money(t.ratePerUnit)} a unit${t.basicCharge ? ` plus ${money(t.basicCharge)} a month` : ""}, from ${day(t.effectiveFrom)}.` : "No rate yet."}</p>
        {(canBill || canSetup) && <div style={{ display: "flex", gap: 8, alignItems: "end", flexWrap: "wrap" }}>
          <Field label="Rate per unit"><input aria-label="Rate per unit" style={{ ...inp, width: 120 }} value={rate} onChange={e => setRate(e.target.value)} /></Field>
          <Field label="Fixed monthly charge"><input aria-label="Fixed monthly charge" style={{ ...inp, width: 120 }} value={basic} onChange={e => setBasic(e.target.value)} /></Field>
          <Field label="From"><input aria-label="Rate from" type="date" style={inp} value={from} onChange={e => setFrom(e.target.value)} /></Field>
          <Btn kind="ghost" disabled={!rate || !Number.isFinite(Number(rate)) || saveRate.isPending} onClick={() => saveRate.mutate()}>Save rate</Btn></div>}

        <h4 style={{ margin: "14px 0 6px" }}>Charge the month</h4>
        <div style={{ display: "flex", gap: 8, flexWrap: "wrap" }}>
          <Btn kind="ghost" disabled={preview.isPending} onClick={() => preview.mutate()}>Look at the month</Btn>
          {canBill && <Btn disabled={bill.isPending} onClick={() => bill.mutate()}>Charge from readings</Btn>}
        </div>
        {canBill && <div style={{ display: "flex", gap: 8, alignItems: "end", flexWrap: "wrap", marginTop: 10 }}>
          <Field label="Or share the municipal bill (before VAT)"><input aria-label="Municipal bill" style={{ ...inp, width: 150 }} value={shared} onChange={e => setShared(e.target.value)} /></Field>
          <Field label="Share by"><select aria-label="Share by" style={inp} value={method} onChange={e => setMethod(e.target.value as "BY_USE" | "EQUAL")}><option value="BY_USE">What each unit used</option><option value="EQUAL">Equal shares</option></select></Field>
          <Btn kind="ghost" disabled={!shared || !Number.isFinite(Number(shared)) || share.isPending} onClick={() => share.mutate(false)}>Look at shares</Btn>
          <Btn disabled={!shared || !Number.isFinite(Number(shared)) || share.isPending} onClick={() => share.mutate(true)}>Charge shares</Btn></div>}
        {result && (result.lines.length === 0 ? <Banner tone="info">No units found.</Banner> : (
          <Table><thead><tr><th style={th}>Unit</th><th style={th}>Tenant</th><th style={{ ...th, ...num }}>Used</th><th style={{ ...th, ...num }}>Amount</th><th style={th}>Note</th></tr></thead>
            <tbody>{result.lines.map(l => <tr key={l.unitId}><td style={td}>{l.unit}</td><td style={td}>{l.lessee ?? ""}</td><td style={{ ...td, ...num }}>{l.consumption ?? ""}</td><td style={{ ...td, ...num }}>{l.amount != null ? money(l.amount) : ""}</td>
              <td style={td}>{l.billed ? <Pill tone="ok">Charged</Pill> : l.problem ?? ""}</td></tr>)}</tbody></Table>))}
      </>}
    </div>
  )
}
