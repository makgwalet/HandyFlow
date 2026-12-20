// Monthly billing run: look at what will be charged, then post it. Posting twice is safe (the server skips what exists).
import { useState } from "react"
import { useQuery, useMutation, useQueryClient } from "@tanstack/react-query"
import { propertyApi } from "../../api/propertyLedger.api"
import { toast, errorMessage } from "../../store/toast.store"
import { usePermission } from "../../hooks/usePermission"
import { money, day } from "./format"
import UtilitiesPanel from "./UtilitiesPanel"
import SchemePanel from "./SchemePanel"
import { Btn, Tile, Pill, Banner, Empty, Table, th, td, num, inp, lbl } from "./ui"

export default function BillingTab() {
  const qc = useQueryClient()
  const canRun = usePermission("PROPERTY_FINANCE")
  const now = new Date()
  const [year, setYear] = useState(now.getFullYear())
  const [month, setMonth] = useState(now.getMonth() + 1)
  const [confirm, setConfirm] = useState(false)

  const preview = useQuery({ queryKey: ["property-billing-preview", year, month], queryFn: () => propertyApi.billingPreview(year, month) })
  const runs = useQuery({ queryKey: ["property-billing-runs"], queryFn: propertyApi.billingRuns })
  const run = useMutation({
    mutationFn: () => propertyApi.billingRun(year, month),
    onSuccess: r => {
      toast.success(`Billed ${r.chargesMade} charge(s)${r.failed ? `, ${r.failed} failed` : ""}.`)
      setConfirm(false)
      qc.invalidateQueries({ queryKey: ["property-billing-preview"] }); qc.invalidateQueries({ queryKey: ["property-billing-runs"] })
    },
    onError: e => toast.error(errorMessage(e, "The billing run did not complete.")),
  })

  const p = preview.data && Array.isArray(preview.data.lines) ? preview.data : undefined
  const fresh = (p?.lines ?? []).filter(l => l.status === "NEW")
  return (
    <div>
      <div style={{ display: "flex", gap: 12, alignItems: "end", flexWrap: "wrap", marginBottom: 14 }}>
        <div><span style={lbl}>Month</span>
          <select aria-label="Month" value={month} onChange={e => setMonth(Number(e.target.value))} style={{ ...inp, width: 150 }}>
            {["January", "February", "March", "April", "May", "June", "July", "August", "September", "October", "November", "December"].map((m, i) => <option key={m} value={i + 1}>{m}</option>)}
          </select></div>
        <div><span style={lbl}>Year</span><input aria-label="Year" type="number" value={year} min={2020} max={2100} onChange={e => setYear(Number(e.target.value))} style={{ ...inp, width: 100 }} /></div>
        <Btn disabled={!canRun || !p || p.newCharges === 0 || run.isPending} onClick={() => setConfirm(true)}
          title={canRun ? undefined : "You need permission to run billing"}>Post {p?.newCharges ?? 0} charge(s)</Btn>
      </div>

      {preview.isError && <Banner tone="bad">{errorMessage(preview.error, "Could not work out the preview.")}</Banner>}
      {confirm && p && (
        <Banner tone="warn">
          This will charge <strong>{money(p.totalGross)}</strong> ({p.newCharges} charges) for {month}/{year}. Charges already posted are skipped.{" "}
          <Btn onClick={() => run.mutate()} disabled={run.isPending}>{run.isPending ? "Posting…" : "Yes, post them"}</Btn>{" "}
          <Btn kind="ghost" onClick={() => setConfirm(false)}>Cancel</Btn>
        </Banner>
      )}

      {p && (
        <>
          <div style={{ display: "flex", gap: 10, flexWrap: "wrap", marginBottom: 14 }}>
            <Tile label="To charge" value={money(p.totalGross)} sub={`${p.newCharges} new`} />
            <Tile label="VAT included" value={money(p.totalVat)} />
            <Tile label="Already billed" value={String(p.skipped)} sub="skipped" />
          </div>
          {p.lines.length === 0 ? <Empty>No active leases to bill for this month.</Empty> : (
            <Table>
              <thead><tr><th style={th}>Tenant</th><th style={th}>Unit</th><th style={th}>Charge</th><th style={th}>Due</th><th style={{ ...th, ...num }}>Excl.</th><th style={{ ...th, ...num }}>VAT</th><th style={{ ...th, ...num }}>Total</th><th style={th}>Status</th></tr></thead>
              <tbody>{p.lines.map((l, i) => (
                <tr key={`${l.leaseId}-${l.chargeType}-${l.description}-${i}`}>
                  <td style={td}>{l.lessee}</td><td style={td}>{l.unit}</td>
                  <td style={td}>{l.description}{l.note && <div style={{ fontSize: 12, color: "var(--hf-text-muted)" }}>{l.note}</div>}</td>
                  <td style={td}>{day(l.dueDate)}</td>
                  <td style={{ ...td, ...num }}>{money(l.excl)}</td><td style={{ ...td, ...num }}>{money(l.vat)}</td><td style={{ ...td, ...num }}><strong>{money(l.gross)}</strong></td>
                  <td style={td}><Pill tone={l.status === "NEW" ? "info" : "ok"}>{l.status === "NEW" ? "New" : "Already billed"}</Pill></td>
                </tr>))}</tbody>
            </Table>
          )}
          {fresh.length === 0 && p.lines.length > 0 && <Banner tone="ok">Everything for this month is already billed.</Banner>}
        </>
      )}

      <h3 style={{ fontSize: 15, margin: "26px 0 8px" }}>Earlier runs</h3>
      {(runs.data ?? []).length === 0 ? <Empty>No billing runs yet.</Empty> : (
        <Table>
          <thead><tr><th style={th}>Month</th><th style={th}>Status</th><th style={{ ...th, ...num }}>Leases</th><th style={{ ...th, ...num }}>Charges</th><th style={{ ...th, ...num }}>Skipped</th><th style={{ ...th, ...num }}>Failed</th><th style={{ ...th, ...num }}>Total</th></tr></thead>
          <tbody>{runs.data!.map(r => (
            <tr key={r.id}><td style={td}>{r.month}/{r.year}</td><td style={td}><Pill tone={r.status === "COMPLETE" ? "ok" : "warn"}>{r.status}</Pill>
              {r.failures.length > 0 && <div style={{ fontSize: 12, color: "var(--hf-danger-text)" }}>{r.failures.slice(0, 3).join("; ")}</div>}</td>
              <td style={{ ...td, ...num }}>{r.leasesSeen}</td><td style={{ ...td, ...num }}>{r.chargesMade}</td><td style={{ ...td, ...num }}>{r.skipped}</td><td style={{ ...td, ...num }}>{r.failed}</td><td style={{ ...td, ...num }}>{money(r.totalAmount)}</td></tr>))}</tbody>
        </Table>
      )}
      <UtilitiesPanel />
      <SchemePanel />
    </div>
  )
}
