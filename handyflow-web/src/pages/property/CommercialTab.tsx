// Commercial leases (operating cost share, turnover rent) and late payment interest and fees.
import { useState } from "react"
import { useQuery, useMutation, useQueryClient } from "@tanstack/react-query"
import { commercialApi, type LateSettings, type OpexView } from "../../api/propertyCommercial.api"
import { toast, errorMessage } from "../../store/toast.store"
import { usePermission } from "../../hooks/usePermission"
import { money, parseAmount } from "./format"
import LeasePicker from "./LeasePicker"
import RecoveryPanel from "./RecoveryPanel"
import { Btn, Pill, Banner, Empty, Field, Table, Tile, th, td, inp } from "./ui"

export default function CommercialTab({ part }: { part: "commercial" | "late" }) {
  return part === "late" ? <Late /> : <Commercial />
}

const MONTHS = ["Jan", "Feb", "Mar", "Apr", "May", "Jun", "Jul", "Aug", "Sep", "Oct", "Nov", "Dec"]

function Late() {
  const qc = useQueryClient()
  const admin = usePermission("PROPERTY_ADMIN"), fin = usePermission("PROPERTY_FINANCE")
  const now = new Date(); const prev = new Date(now.getFullYear(), now.getMonth() - 1, 1)
  const [year, setYear] = useState(prev.getFullYear()); const [month, setMonth] = useState(prev.getMonth() + 1)
  const [rate, setRate] = useState<string | null>(null), [fee, setFee] = useState<string | null>(null)
  const s = useQuery<LateSettings>({ queryKey: ["property-late-settings"], queryFn: commercialApi.lateSettings })
  const pv = useQuery({ queryKey: ["property-late-preview", year, month], queryFn: () => commercialApi.latePreview(year, month) })
  const save = useMutation({
    mutationFn: () => commercialApi.saveLateSettings({
      interestRatePercent: (rate ?? String(s.data?.interestRatePercent ?? "")).trim() === "" ? null : parseAmount(rate ?? String(s.data?.interestRatePercent)) ?? null,
      lateFee: (fee ?? String(s.data?.lateFee ?? "")).trim() === "" ? null : parseAmount(fee ?? String(s.data?.lateFee)) ?? null }),
    onSuccess: () => { toast.success("Saved."); setRate(null); setFee(null); qc.invalidateQueries({ queryKey: ["property-late-settings"] }); qc.invalidateQueries({ queryKey: ["property-late-preview"] }) },
    onError: e => toast.error(errorMessage(e, "Could not save.")),
  })
  const run = useMutation({
    mutationFn: () => commercialApi.lateRun(year, month),
    onSuccess: r => { toast.success(r.posted === 0 ? "Nothing new was charged." : `${r.posted} charge(s) posted.`); qc.invalidateQueries({ queryKey: ["property-late-preview"] }) },
    onError: e => toast.error(errorMessage(e, "Could not run.")),
  })
  const rows = pv.data?.rows ?? []
  return (
    <div>
      <Banner tone="info">Interest is simple daily interest on what is overdue (after the grace days). Interest and fees together never go above the capital owing (in duplum). Both are off until you set them. It runs on the 1st for the month before, and posting twice does nothing.</Banner>
      <div style={{ display: "flex", gap: 12, flexWrap: "wrap", margin: "12px 0", alignItems: "flex-end" }}>
        <Field label="Interest a year (%)"><input style={{ ...inp, width: 130 }} disabled={!admin} inputMode="decimal" value={rate ?? String(s.data?.interestRatePercent ?? "")} onChange={e => setRate(e.target.value)} /></Field>
        <Field label="Late fee per month (R)"><input style={{ ...inp, width: 130 }} disabled={!admin} inputMode="decimal" value={fee ?? String(s.data?.lateFee ?? "")} onChange={e => setFee(e.target.value)} /></Field>
        {admin && <div style={{ marginBottom: 12 }}><Btn disabled={save.isPending} onClick={() => save.mutate()}>Save</Btn></div>}
      </div>
      <div style={{ display: "flex", gap: 8, alignItems: "center", marginBottom: 12 }}>
        <select aria-label="Month" style={{ ...inp, width: 110 }} value={month} onChange={e => setMonth(Number(e.target.value))}>{MONTHS.map((m, i) => <option key={m} value={i + 1}>{m}</option>)}</select>
        <input aria-label="Year" style={{ ...inp, width: 90 }} inputMode="numeric" value={year} onChange={e => setYear(Number(e.target.value) || year)} />
        {fin && <Btn disabled={run.isPending || rows.length === 0} onClick={() => run.mutate()}>Charge these</Btn>}
      </div>
      {pv.isError && <Banner tone="bad">{errorMessage(pv.error, "Could not work this out.")}</Banner>}
      {rows.length === 0 ? <Empty>{pv.isLoading ? "Working it out…" : "Nothing to charge for this month."}</Empty> : (
        <Table><thead><tr><th style={th}>Tenant</th><th style={{ ...th, textAlign: "right" }}>Overdue</th><th style={{ ...th, textAlign: "right" }}>Interest</th><th style={{ ...th, textAlign: "right" }}>Fee</th></tr></thead>
          <tbody>{rows.map(r => <tr key={r.leaseId}><td style={td}>{r.lessee}{r.unit ? ` (${r.unit})` : ""}</td><td style={{ ...td, textAlign: "right" }}>{money(r.overdue)}</td><td style={{ ...td, textAlign: "right" }}>{money(r.interest)}</td><td style={{ ...td, textAlign: "right" }}>{money(r.fee)}</td></tr>)}</tbody></Table>)}
    </div>
  )
}

function Commercial() {
  const [lease, setLease] = useState<string>()
  return (
    <div>
      <RecoveryPanel />
      <Banner tone="info">For commercial leases: the tenant's share of the building's running costs (with a yearly true-up) and rent based on turnover.</Banner>
      <div style={{ margin: "12px 0", maxWidth: 420 }}><Field label="Tenant"><LeasePicker value={lease} statuses={["ACTIVE"]} onChange={l => setLease(l.id)} /></Field></div>
      {lease && <LeaseCommercial key={lease} leaseId={lease} />}
    </div>
  )
}

function LeaseCommercial({ leaseId }: { leaseId: string }) {
  const qc = useQueryClient()
  const canLease = usePermission("PROPERTY_LEASE"), fin = usePermission("PROPERTY_FINANCE")
  const t = useQuery({ queryKey: ["property-commercial", leaseId], queryFn: () => commercialApi.terms(leaseId) })
  const [type, setType] = useState<string | null>(null), [opex, setOpex] = useState<string | null>(null), [tpct, setTpct] = useState<string | null>(null)
  const year = new Date().getFullYear() - (new Date().getMonth() === 0 ? 1 : 0)
  const [yr, setYr] = useState(year)
  const save = useMutation({
    mutationFn: () => commercialApi.setTerms(leaseId, {
      leaseType: type ?? t.data?.leaseType ?? "RESIDENTIAL",
      opexSharePercent: (opex ?? String(t.data?.opexSharePercent ?? "")).trim() === "" ? null : parseAmount(opex ?? String(t.data?.opexSharePercent)) ?? null,
      turnoverRentPercent: (tpct ?? String(t.data?.turnoverRentPercent ?? "")).trim() === "" ? null : parseAmount(tpct ?? String(t.data?.turnoverRentPercent)) ?? null }),
    onSuccess: () => { toast.success("Saved."); setType(null); setOpex(null); setTpct(null); qc.invalidateQueries({ queryKey: ["property-commercial", leaseId] }) },
    onError: e => toast.error(errorMessage(e, "Could not save.")),
  })
  if (!t.data) return <Empty>{t.isError ? "Could not load." : "Loading…"}</Empty>
  const cur = type ?? t.data.leaseType
  return (
    <div>
      <div style={{ display: "flex", gap: 12, flexWrap: "wrap", alignItems: "flex-end" }}>
        <Field label="Lease type"><select style={{ ...inp, width: 160 }} disabled={!canLease} value={cur} onChange={e => setType(e.target.value)}><option value="RESIDENTIAL">Residential</option><option value="COMMERCIAL">Commercial</option></select></Field>
        {cur === "COMMERCIAL" && <>
          <Field label="Share of operating costs (%)"><input style={{ ...inp, width: 150 }} disabled={!canLease} inputMode="decimal" value={opex ?? String(t.data.opexSharePercent ?? "")} onChange={e => setOpex(e.target.value)} /></Field>
          <Field label="Turnover rent (% of turnover)"><input style={{ ...inp, width: 170 }} disabled={!canLease} inputMode="decimal" value={tpct ?? String(t.data.turnoverRentPercent ?? "")} onChange={e => setTpct(e.target.value)} /></Field></>}
        {canLease && <div style={{ marginBottom: 12 }}><Btn disabled={save.isPending} onClick={() => save.mutate()}>Save</Btn></div>}
      </div>
      {t.data.leaseType === "COMMERCIAL" && <>
        <div style={{ margin: "8px 0" }}><input aria-label="Year" style={{ ...inp, width: 100 }} inputMode="numeric" value={yr} onChange={e => setYr(Number(e.target.value) || yr)} /></div>
        {t.data.opexSharePercent != null && <Opex leaseId={leaseId} year={yr} fin={fin} />}
        {t.data.turnoverRentPercent != null && <Turnover leaseId={leaseId} year={yr} fin={fin} />}</>}
    </div>
  )
}

function Opex({ leaseId, year, fin }: { leaseId: string; year: number; fin: boolean }) {
  const [cost, setCost] = useState("")
  const [view, setView] = useState<OpexView | null>(null)
  const amt = parseAmount(cost)
  const prev = useMutation({ mutationFn: () => commercialApi.opexPreview(leaseId, year, amt!), onSuccess: setView, onError: e => toast.error(errorMessage(e, "Could not work it out.")) })
  const post = useMutation({ mutationFn: () => commercialApi.opexCharge(leaseId, year, amt!), onSuccess: v => { setView(v); toast.success("Charged.") }, onError: e => toast.error(errorMessage(e, "Could not charge.")) })
  return (
    <div style={{ borderTop: "1px solid var(--hf-border)", paddingTop: 12, marginTop: 12 }}>
      <h3 style={{ fontSize: 14, margin: "0 0 8px" }}>Operating cost true-up {year}</h3>
      <div style={{ display: "flex", gap: 8, flexWrap: "wrap", alignItems: "flex-end" }}>
        <Field label="Building's actual operating costs for the year (R)"><input style={{ ...inp, width: 220 }} inputMode="decimal" value={cost} onChange={e => setCost(e.target.value)} /></Field>
        <div style={{ marginBottom: 12 }}><Btn kind="ghost" disabled={amt == null || prev.isPending} onClick={() => prev.mutate()}>Work it out</Btn></div>
      </div>
      {view && <><div style={{ display: "flex", gap: 10, flexWrap: "wrap", marginBottom: 8 }}>
        <Tile label="Tenant's share" value={money(view.actualCosts * view.sharePercent / 100)} /><Tile label="Estimates billed" value={money(view.billed)} /><Tile label={view.trueUp >= 0 ? "Tenant owes" : "Owed back"} value={money(Math.abs(view.trueUp))} tone={view.trueUp > 0 ? "warn" : "ok"} /></div>
        <p style={{ fontSize: 13 }}>{view.message}</p>
        {view.posted ? <Pill tone="ok">Already charged</Pill> : fin && view.trueUp > 0 && <Btn disabled={post.isPending} onClick={() => post.mutate()}>Charge {money(view.trueUp)}</Btn>}</>}
    </div>
  )
}

function Turnover({ leaseId, year, fin }: { leaseId: string; year: number; fin: boolean }) {
  const qc = useQueryClient()
  const q = useQuery({ queryKey: ["property-turnover", leaseId, year], queryFn: () => commercialApi.turnover(leaseId, year) })
  const [m, setM] = useState(1); const [v, setV] = useState("")
  const amt = parseAmount(v)
  const refresh = () => qc.invalidateQueries({ queryKey: ["property-turnover", leaseId, year] })
  const save = useMutation({ mutationFn: () => commercialApi.recordTurnover(leaseId, year, m, amt!), onSuccess: () => { setV(""); refresh() }, onError: e => toast.error(errorMessage(e, "Could not save.")) })
  const post = useMutation({ mutationFn: () => commercialApi.chargeTurnover(leaseId, year, q.data!.months.length < 12), onSuccess: () => { toast.success("Charged."); refresh() }, onError: e => toast.error(errorMessage(e, "Could not charge.")) })
  const d = q.data
  return (
    <div style={{ borderTop: "1px solid var(--hf-border)", paddingTop: 12, marginTop: 12 }}>
      <h3 style={{ fontSize: 14, margin: "0 0 8px" }}>Turnover rent {year}</h3>
      {fin && !d?.posted && <div style={{ display: "flex", gap: 8, flexWrap: "wrap", alignItems: "flex-end" }}>
        <Field label="Month"><select style={{ ...inp, width: 100 }} value={m} onChange={e => setM(Number(e.target.value))}>{MONTHS.map((x, i) => <option key={x} value={i + 1}>{x}</option>)}</select></Field>
        <Field label="Turnover reported (R)"><input style={{ ...inp, width: 200 }} inputMode="decimal" value={v} onChange={e => setV(e.target.value)} /></Field>
        <div style={{ marginBottom: 12 }}><Btn disabled={amt == null || save.isPending} onClick={() => save.mutate()}>Save month</Btn></div></div>}
      {d && <><div style={{ display: "flex", gap: 10, flexWrap: "wrap", marginBottom: 8 }}>
        <Tile label={`Turnover (${d.months.length} of 12 months)`} value={money(d.totalTurnover)} /><Tile label="Base rent charged" value={money(d.baseRentCharged)} /><Tile label={`${d.percent}% turnover rent due`} value={money(d.topUp)} tone={d.topUp > 0 ? "warn" : "ok"} /></div>
        {d.posted ? <Pill tone="ok">Already charged</Pill> : fin && d.topUp > 0 && <Btn disabled={post.isPending} onClick={() => post.mutate()}>Charge {money(d.topUp)}</Btn>}</>}
    </div>
  )
}
