// Building running costs and the year-end reconciliation for all commercial tenants (PR-29).
import { useState } from "react"
import { useQuery, useMutation, useQueryClient } from "@tanstack/react-query"
import { recoveriesApi } from "../../api/propertyRecoveries.api"
import { toast, errorMessage } from "../../store/toast.store"
import { usePermission } from "../../hooks/usePermission"
import { Btn, Banner, Empty, Field, Pill, Table, th, td, num, inp } from "./ui"
import { money, parseAmount } from "./format"

export default function RecoveryPanel() {
  const qc = useQueryClient()
  const fin = usePermission("PROPERTY_FINANCE") || usePermission("PROPERTY_ADMIN")
  const [property, setProperty] = useState("")
  const [year, setYear] = useState(new Date().getFullYear() - 1)
  const [basis, setBasis] = useState("AREA"), [cap, setCap] = useState("")
  const [cat, setCat] = useState(""), [amt, setAmt] = useState(""), [rec, setRec] = useState(true)
  const props = useQuery({ queryKey: ["rec-properties"], queryFn: recoveriesApi.properties })
  const pool = useQuery({ queryKey: ["rec-pool", property, year], queryFn: () => recoveriesApi.pool(property, year), enabled: !!property })
  const run = useQuery({ queryKey: ["rec-run", property, year], queryFn: () => recoveriesApi.run(property, year), enabled: !!property })
  const refresh = () => { qc.invalidateQueries({ queryKey: ["rec-pool"] }); qc.invalidateQueries({ queryKey: ["rec-run"] }) }
  const err = (e: unknown) => toast.error(errorMessage(e, "That did not work."))
  const save = useMutation({ mutationFn: () => recoveriesApi.saveItem(property, year, { category: cat, amount: parseAmount(amt) ?? 0, recoverable: rec, note: "" }), onSuccess: () => { setCat(""); setAmt(""); refresh() }, onError: err })
  const del = useMutation({ mutationFn: (id: string) => recoveriesApi.removeItem(property, year, id), onSuccess: refresh, onError: err })
  const calc = useMutation({ mutationFn: () => recoveriesApi.calculate(property, year, { basis, capPercent: cap.trim() === "" ? null : parseAmount(cap) ?? null }), onSuccess: () => { toast.success("Worked out."); refresh() }, onError: err })
  const post = useMutation({ mutationFn: () => recoveriesApi.post(property, year), onSuccess: () => { toast.success("Charges posted."); refresh() }, onError: err })
  const r = run.data, items = pool.data?.items ?? [], posted = r?.status === "POSTED"
  return (
    <div style={{ marginBottom: 28 }}>
      <h3 style={{ margin: "0 0 8px" }}>Building running costs: year-end reconciliation</h3>
      <Banner tone="info">Enter the building's costs for the year, choose how each tenant's share is worked out, and check the result before posting. Space that is not let stays with you. Tenants who paid too much are listed, not refunded automatically.</Banner>
      <div style={{ display: "flex", gap: 12, margin: "12px 0", flexWrap: "wrap" }}>
        <Field label="Property"><select aria-label="Recovery property" style={inp} value={property} onChange={e => setProperty(e.target.value)}><option value="">Choose a property</option>{(props.data ?? []).map(p => <option key={p.id} value={p.id}>{p.name}</option>)}</select></Field>
        <Field label="Year"><input aria-label="Recovery year" style={{ ...inp, width: 90 }} inputMode="numeric" value={year} onChange={e => setYear(Number(e.target.value) || year)} /></Field>
      </div>
      {property && (<>
        {items.length === 0 ? <Empty>No costs entered for {year}.</Empty> : (
          <Table><thead><tr><th style={th}>Cost</th><th style={{ ...th, textAlign: "right" }}>Amount</th><th style={th}>Recoverable</th><th style={th}></th></tr></thead>
            <tbody>{items.map(i => <tr key={i.id}><td style={td}>{i.category}</td><td style={{ ...td, ...num }}>{money(i.amount)}</td><td style={td}>{i.recoverable ? "Yes" : "No"}</td>
              <td style={td}>{fin && !posted && <Btn kind="ghost" onClick={() => del.mutate(i.id)}>Remove</Btn>}</td></tr>)}</tbody></Table>)}
        {pool.data && items.length > 0 && <p style={{ fontSize: 13 }}>Recoverable from tenants: <strong>{money(pool.data.recoverableTotal)}</strong>. Kept by you: {money(pool.data.notRecoverable)}.</p>}
        {fin && !posted && (
          <div style={{ display: "flex", gap: 8, alignItems: "flex-end", flexWrap: "wrap", margin: "8px 0 16px" }}>
            <Field label="Cost"><input aria-label="Cost name" style={inp} value={cat} onChange={e => setCat(e.target.value)} /></Field>
            <Field label="Amount"><input aria-label="Cost amount" style={inp} inputMode="decimal" value={amt} onChange={e => setAmt(e.target.value)} /></Field>
            <label style={{ fontSize: 13 }}><input type="checkbox" checked={rec} onChange={e => setRec(e.target.checked)} /> Recoverable</label>
            <Btn disabled={save.isPending || cat.trim().length < 2 || parseAmount(amt) == null} onClick={() => save.mutate()}>Save cost</Btn>
          </div>)}
        {fin && !posted && items.length > 0 && (
          <div style={{ display: "flex", gap: 8, alignItems: "flex-end", flexWrap: "wrap", marginBottom: 12 }}>
            <Field label="Share worked out by"><select aria-label="Share basis" style={inp} value={basis} onChange={e => setBasis(e.target.value)}><option value="AREA">Floor area</option><option value="LEASE_PERCENT">Percentage in the lease</option></select></Field>
            <Field label="Cap on shortfall (% of estimates, optional)"><input aria-label="Recovery cap" style={inp} inputMode="decimal" value={cap} onChange={e => setCap(e.target.value)} /></Field>
            <Btn disabled={calc.isPending} onClick={() => calc.mutate()}>Work out reconciliation</Btn>
          </div>)}
        {r && (<>
          {r.warning && <Banner tone="bad">{r.warning}</Banner>}
          <Table><thead><tr><th style={th}>Tenant</th><th style={th}>Unit</th><th style={{ ...th, textAlign: "right" }}>Share</th><th style={{ ...th, textAlign: "right" }}>Billed</th><th style={{ ...th, textAlign: "right" }}>Difference</th><th style={{ ...th, textAlign: "right" }}>To charge</th><th style={th}></th></tr></thead>
            <tbody>{r.lines.map(l => <tr key={l.leaseId}><td style={td}>{l.lessee}</td><td style={td}>{l.unit}</td>
              <td style={{ ...td, ...num }}>{l.sharePercent}% · {money(l.shareAmount)}</td><td style={{ ...td, ...num }}>{money(l.billed)}</td><td style={{ ...td, ...num }}>{money(l.trueUp)}</td><td style={{ ...td, ...num }}>{money(l.charge)}</td>
              <td style={td}><Pill tone={l.outcome === "SKIPPED" ? "bad" : l.outcome === "REFUND_DUE" ? "warn" : l.outcome === "NIL" ? "info" : "ok"}>{l.outcome === "SKIPPED" ? "Skipped" : l.outcome === "REFUND_DUE" ? "Owed back" : l.outcome === "NIL" ? "Nothing" : l.outcome === "POSTED" ? "Posted" : "To charge"}</Pill>{l.problem ? ` ${l.problem}` : ""}</td></tr>)}</tbody></Table>
          <p style={{ fontSize: 13 }}>Total to charge: <strong>{money(r.totalCharge)}</strong>. Owed back to tenants: {money(r.totalRefundDue)} (refund or credit these by hand).</p>
          {fin && !posted && r.totalCharge > 0 && !r.warning && <Btn disabled={post.isPending} onClick={() => { if (window.confirm(`Post ${money(r.totalCharge)} of charges to the tenants' accounts?`)) post.mutate() }}>Post charges</Btn>}
          {posted && <Banner tone="ok">This year is posted.</Banner>}
        </>)}
      </>)}
    </div>
  )
}
