// How a lease's rent goes up each year: fixed, stepped or CPI (PR-24). Shows the next increases it will make.
import { useEffect, useState } from "react"
import { useQuery, useMutation, useQueryClient } from "@tanstack/react-query"
import { escalationApi, type EscKind } from "../../api/propertyEscalation.api"
import { toast, errorMessage } from "../../store/toast.store"
import { usePermission } from "../../hooks/usePermission"
import { Btn, Banner, Field, inp } from "./ui"
import { money, day } from "./format"

const KINDS: Record<EscKind, string> = { FIXED: "Same percent every year", STEPPED: "A set percent for each year", CPI: "Follow CPI" }

export default function EscalationPlanPanel({ leaseId }: { leaseId: string }) {
  const qc = useQueryClient()
  const can = usePermission("PROPERTY_LEASE") || usePermission("PROPERTY_MANAGE") || usePermission("PROPERTY_ADMIN")
  const canCpi = usePermission("PROPERTY_SETUP") || usePermission("PROPERTY_FINANCE") || usePermission("PROPERTY_ADMIN")
  const plan = useQuery({ queryKey: ["esc-plan", leaseId], queryFn: () => escalationApi.plan(leaseId) })
  const cpi = useQuery({ queryKey: ["cpi-rates"], queryFn: escalationApi.cpi })
  const [kind, setKind] = useState<EscKind>("FIXED")
  const [margin, setMargin] = useState(""), [cap, setCap] = useState(""), [steps, setSteps] = useState("")
  const [year, setYear] = useState(String(new Date().getFullYear() + 1)), [pct, setPct] = useState("")
  useEffect(() => {
    const p = plan.data
    if (!p) return
    setKind(p.kind); setMargin(p.cpiMargin ? String(p.cpiMargin) : ""); setCap(p.cpiCap ? String(p.cpiCap) : "")
    setSteps((p.steps ?? []).map(s => s.percent).join(", "))
  }, [plan.data])
  const parsedSteps = steps.split(/[,\s]+/).filter(Boolean).map((v, i) => ({ anniversary: i + 1, percent: Number(v) }))
  const stepsOk = parsedSteps.every(s => Number.isFinite(s.percent) && s.percent >= 0 && s.percent <= 100)
  const save = useMutation({
    mutationFn: () => escalationApi.save(leaseId, { kind, cpiMargin: kind === "CPI" && margin ? Number(margin) : null, cpiCap: kind === "CPI" && cap ? Number(cap) : null, steps: kind === "STEPPED" ? parsedSteps : [] }),
    onSuccess: () => { toast.success("Saved."); qc.invalidateQueries({ queryKey: ["esc-plan", leaseId] }) },
    onError: e => toast.error(errorMessage(e, "That was not saved.")),
  })
  const saveCpi = useMutation({
    mutationFn: () => escalationApi.saveCpi({ year: Number(year), percent: Number(pct), note: null }),
    onSuccess: () => { toast.success("CPI saved."); setPct(""); qc.invalidateQueries({ queryKey: ["cpi-rates"] }); qc.invalidateQueries({ queryKey: ["esc-plan", leaseId] }) },
    onError: e => toast.error(errorMessage(e, "That was not saved.")),
  })
  const p = plan.data
  if (!p || !p.kind) return null
  const missingCpi = kind === "CPI" && (cpi.data ?? []).length === 0
  return (
    <div style={{ marginTop: 20 }}>
      <h4 style={{ margin: "0 0 8px" }}>Yearly rent increase</h4>
      <Field label="How the rent goes up">
        <select aria-label="Increase type" style={inp} value={kind} disabled={!can} onChange={e => setKind(e.target.value as EscKind)}>
          {(Object.keys(KINDS) as EscKind[]).map(k => <option key={k} value={k}>{KINDS[k]}</option>)}
        </select>
      </Field>
      {kind === "FIXED" && <p style={{ fontSize: 13 }}>{p.fixedRate ? `${p.fixedRate}% each year, from the lease terms.` : "No yearly increase is set in the lease terms."}</p>}
      {kind === "STEPPED" && <Field label="Percent for year 1, 2, 3 …" hint="Separate with commas, for example 6, 7, 8. A year with no figure has no increase."><input aria-label="Steps" style={inp} value={steps} disabled={!can} onChange={e => setSteps(e.target.value)} /></Field>}
      {kind === "CPI" && (
        <div style={{ display: "grid", gridTemplateColumns: "repeat(auto-fit, minmax(180px, 1fr))", gap: 10 }}>
          <Field label="Extra percent on top of CPI"><input aria-label="CPI margin" style={inp} value={margin} disabled={!can} onChange={e => setMargin(e.target.value)} /></Field>
          <Field label="Highest increase allowed" hint="Empty means no limit."><input aria-label="CPI cap" style={inp} value={cap} disabled={!can} onChange={e => setCap(e.target.value)} /></Field>
        </div>
      )}
      {kind === "CPI" && <>
        <Banner tone="info">The CPI figure for a year is used for increases that start in that year. If no figure is entered, the increase waits and the rent does not change.</Banner>
        <p style={{ fontSize: 13 }}>{(cpi.data ?? []).length ? "CPI figures: " + (cpi.data ?? []).map(c => `${c.year}: ${c.percent}%`).join(" · ") : "No CPI figures yet."}</p>
        {canCpi && <div style={{ display: "flex", gap: 8, alignItems: "end", flexWrap: "wrap" }}>
          <Field label="Year"><input aria-label="CPI year" style={{ ...inp, width: 100 }} value={year} onChange={e => setYear(e.target.value)} /></Field>
          <Field label="CPI percent"><input aria-label="CPI percent" style={{ ...inp, width: 100 }} value={pct} onChange={e => setPct(e.target.value)} /></Field>
          <Btn kind="ghost" disabled={saveCpi.isPending || !pct || !Number.isFinite(Number(pct))} onClick={() => saveCpi.mutate()}>Save CPI</Btn>
        </div>}
      </>}
      {can && <div style={{ marginTop: 10 }}><Btn disabled={save.isPending || (kind === "STEPPED" && (!steps.trim() || !stepsOk))} onClick={() => save.mutate()}>Save</Btn></div>}
      {missingCpi && <p style={{ fontSize: 12, color: "var(--hf-text-muted)" }}>Enter a CPI figure to see the next increase.</p>}
      {(p.upcoming ?? []).length > 0 && <p style={{ fontSize: 13 }}>Next increases: {(p.upcoming ?? []).map(u => `${day(u.effectiveFrom)} to ${money(u.newRent)}`).join(" · ")}</p>}
    </div>
  )
}
