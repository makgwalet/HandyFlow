// src/pages/accountant/AttentionTab.tsx
// One page of what needs the partner's eye: late documents, FICA gaps, deadlines at risk, overloaded staff,
// old unbilled work, low realisation and recurring fees waiting to be billed. Read-only.
import { useState } from "react"
import { useQuery } from "@tanstack/react-query"
import { apiClient } from "../../api/client"
import { attentionCount, dueText, fmtR, RISK_LABEL, sparkPoints, TREND_LABEL } from "./practice.logic"
import { useGroupMap } from "./useGroupMap"

const unwrap = (r: any) => r.data?.data ?? r.data
const card: React.CSSProperties = { background: "var(--hf-surface)", border: "1px solid var(--hf-border)", borderRadius: 12, padding: 16, marginBottom: 14 }
const th: React.CSSProperties = { textAlign: "left", fontWeight: 600, color: "var(--hf-text-secondary)", padding: "4px 6px" }
const td: React.CSSProperties = { padding: "5px 6px", borderTop: "1px solid var(--hf-border)" }
const link: React.CSSProperties = { background: "none", border: "none", padding: 0, color: "var(--hf-primary, #2563eb)", cursor: "pointer", font: "inherit", textAlign: "left" }

function Section({ title, hint, empty, rows, children }: { title: string; hint?: string; empty: string; rows: number; children: React.ReactNode }) {
  return (
    <div style={{ ...card, overflowX: "auto" }}>
      <h3 style={{ marginTop: 0, marginBottom: 2 }}>{title}{rows > 0 && <span style={{ fontWeight: 400, color: "var(--hf-text-secondary)" }}> ({rows})</span>}</h3>
      {hint && <div style={{ fontSize: 12, color: "var(--hf-text-secondary)", marginBottom: 8 }}>{hint}</div>}
      {rows === 0 ? <div style={{ fontSize: 13, color: "var(--hf-text-secondary)" }}>{empty}</div>
        : <table style={{ width: "100%", borderCollapse: "collapse", fontSize: 12 }}>{children}</table>}
    </div>
  )
}

function Trends() {
  const [days, setDays] = useState(90)
  const { data: t } = useQuery<any>({
    queryKey: ["acc-attention-trends", days], queryFn: async () => unwrap(await apiClient.get("/api/v1/accountant/attention/trends", { params: { days } })),
  })
  if (!t || t.hidden) return null   // practice-wide figures are only for people who see all clients
  const shown = (m: any, n: number | null) => (n == null ? "—" : m.money ? fmtR(n) : String(n))
  const colour = (d: string) => (d === "BETTER" ? "#15803d" : d === "WORSE" ? "#b91c1c" : "var(--hf-text-secondary)")
  const days_ = t.dates?.length ?? 0
  return (
    <div style={{ ...card, overflowX: "auto" }}>
      <h3 style={{ marginTop: 0, marginBottom: 2 }}>Trends</h3>
      <div style={{ fontSize: 12, color: "var(--hf-text-secondary)", marginBottom: 8 }}>
        Practice-wide counts, recorded once a day{days_ > 0 ? ` (${days_} day${days_ === 1 ? "" : "s"} so far)` : ""}. Lower is better for every line. The change is from the first day shown to the last.{" "}
        <label>Show the last{" "}
          <select value={days} onChange={e => setDays(Number(e.target.value))}>
            <option value={30}>30 days</option><option value={90}>90 days</option><option value={180}>6 months</option><option value={365}>12 months</option>
          </select>
        </label>
      </div>
      {days_ < 2 ? <div style={{ fontSize: 13, color: "var(--hf-text-secondary)" }}>Trends start building from the first daily snapshot. Check back tomorrow.</div> : (
        <table style={{ width: "100%", borderCollapse: "collapse", fontSize: 12 }}>
          <thead><tr><th style={th}>Measure</th><th style={th}>Now</th><th style={th}>Change</th><th style={th}>Direction</th><th style={th}>Over time</th></tr></thead>
          <tbody>{t.metrics.map((m: any) => {
            const pts = sparkPoints(m.values, 120, 26)
            return (
              <tr key={m.key}>
                <td style={td}>{m.label}</td><td style={td}>{shown(m, m.latest)}</td>
                <td style={td}>{m.difference == null ? "—" : `${Number(m.difference) > 0 ? "+" : ""}${m.money ? fmtR(m.difference) : m.difference}${m.percent != null ? ` (${Number(m.percent) > 0 ? "+" : ""}${m.percent}%)` : ""}`}</td>
                <td style={{ ...td, fontWeight: 600, color: colour(m.direction) }}>{TREND_LABEL[m.direction] ?? m.direction}</td>
                <td style={td}>{pts && <svg width={120} height={26} role="img" aria-label={`${m.label} over time`}><polyline points={pts} fill="none" stroke={colour(m.direction) === "var(--hf-text-secondary)" ? "#6b7280" : colour(m.direction)} strokeWidth={2} strokeLinejoin="round" strokeLinecap="round" /></svg>}</td>
              </tr>)
          })}</tbody>
        </table>)}
    </div>
  )
}

export default function AttentionTab({ onNavigate }: { onNavigate?: (tab: string, clientId?: string) => void }) {
  const { byClient: groupOf } = useGroupMap()
  const { data: r, isLoading, isError } = useQuery<any>({
    queryKey: ["acc-attention"], queryFn: async () => unwrap(await apiClient.get("/api/v1/accountant/attention")),
  })
  if (isLoading) return <div>Loading…</div>
  if (isError || !r) return <div role="alert">The attention list could not be loaded. Try again in a moment.</div>
  const open = (name: string, id: string, tab: string) => (
    <>
      <button style={link} onClick={() => onNavigate?.(tab, id)}>{name}</button>
      {groupOf.get(id) && <span style={{ marginLeft: 6, fontSize: 11, color: "var(--hf-text-secondary)" }}>({groupOf.get(id)!.name})</span>}
    </>
  )
  const rec = r.recurring

  return (
    <div>
      <h2 style={{ marginTop: 0 }}>Needs attention{attentionCount(r) > 0 ? ` (${attentionCount(r)})` : ""}</h2>
      <p style={{ fontSize: 12, color: "var(--hf-text-secondary)", marginTop: -4 }}>
        As at {r.asOf}. You only see clients you are allowed to see. The limits used here are management defaults, not SARS rules.
      </p>

      <Trends />

      <div style={card}>
        <h3 style={{ marginTop: 0, marginBottom: 6 }}>Recurring fees to bill</h3>
        <div style={{ fontSize: 13 }}>
          Ready now: <b>{fmtR(rec.dueNow)}</b> ({rec.runsDueNow} run{rec.runsDueNow === 1 ? "" : "s"}). Next 30 days: <b>{fmtR(rec.next30Days)}</b> ({rec.runsNext30Days}).
          {rec.feesExcludeVat && <span style={{ color: "var(--hf-text-secondary)" }}> Fees are as set on the schedule, before any VAT.</span>}
        </div>
      </div>

      <Section title="Deadlines at risk" hint="Overdue, or due within 14 days. At risk means the client still owes documents or has no completed FICA." rows={r.deadlines.length} empty="No deadlines at risk.">
        <thead><tr><th style={th}>Client</th><th style={th}>Deadline</th><th style={th}>When</th><th style={th}>Status</th><th style={th}>Why</th></tr></thead>
        <tbody>{r.deadlines.map((d: any, i: number) => (
          <tr key={i}>
            <td style={td}>{open(d.clientName, d.clientId, "deadlines")}</td><td style={td}>{d.deadlineType}</td><td style={td}>{dueText(d.daysToDue)}</td>
            <td style={{ ...td, fontWeight: 600 }}>{RISK_LABEL[d.risk] ?? d.risk}</td>
            <td style={td}>{[d.documentsOverdue && "documents overdue", d.ficaIncomplete && "FICA not complete"].filter(Boolean).join(", ") || "—"}</td>
          </tr>))}</tbody>
      </Section>

      <Section title="Clients late with documents" hint="Open requests past their due date, or two or more completed late in the last 12 months." rows={r.lateDocuments.length} empty="No client is late with documents.">
        <thead><tr><th style={th}>Client</th><th style={th}>Overdue now</th><th style={th}>Oldest due</th><th style={th}>Completed late (12 months)</th></tr></thead>
        <tbody>{r.lateDocuments.map((l: any) => (
          <tr key={l.clientId}>
            <td style={td}>{open(l.clientName, l.clientId, "clients")}</td><td style={td}>{l.openOverdue}</td><td style={td}>{l.oldestDue ?? "—"}</td>
            <td style={td}>{l.completedLate} of {l.completedLast12Months}{l.lateRatePercent != null ? ` (${l.lateRatePercent}%)` : ""}</td>
          </tr>))}</tbody>
      </Section>

      <Section title="Risk rating may be too low" hint="A suggested rating from what the practice holds (FICA documents, ownership documents, missing details, overdue deadlines). It is only a suggestion and cannot see things the system does not record, such as politically exposed persons or the nature of the business. Edit the client to change its rating." rows={(r.riskReview ?? []).length} empty="No client's rating looks lower than the data suggests.">
        <thead><tr><th style={th}>Client</th><th style={th}>Set to</th><th style={th}>Suggested</th><th style={th}>Why</th></tr></thead>
        <tbody>{(r.riskReview ?? []).map((v: any) => (
          <tr key={v.clientId}>
            <td style={td}>{open(v.clientName, v.clientId, "clients")}</td><td style={td}>{v.currentRating}</td>
            <td style={{ ...td, fontWeight: 600 }}>{v.suggestedRating}</td><td style={td}>{v.reasons.join("; ")}</td>
          </tr>))}</tbody>
      </Section>

      <Section title="FICA gaps" hint="FICA not complete, or a document on file has expired." rows={r.ficaGaps.length} empty="No FICA gaps.">
        <thead><tr><th style={th}>Client</th><th style={th}>FICA</th><th style={th}>Expired documents</th><th style={th}>Not verified</th></tr></thead>
        <tbody>{r.ficaGaps.map((f: any) => (
          <tr key={f.clientId}>
            <td style={td}>{open(f.clientName, f.clientId, "clients")}</td><td style={td}>{f.ficaCompleted ? "Complete" : "Not complete"}</td>
            <td style={td}>{f.documentsExpired}</td><td style={td}>{f.documentsUnverified}</td>
          </tr>))}</tbody>
      </Section>

      <Section title="People with too much on" hint="Three or more overdue deadlines, 25 or more deadlines and runs in 30 days, or 190 or more hours in 30 days." rows={r.overloadedStaff.length} empty="Nobody is over the limits.">
        <thead><tr><th style={th}>Person</th><th style={th}>Why</th></tr></thead>
        <tbody>{r.overloadedStaff.map((s: any) => <tr key={s.userId}><td style={td}>{s.name}</td><td style={td}>{s.reasons.join("; ")}</td></tr>)}</tbody>
      </Section>

      <Section title="Unbilled work over 60 days old" hint={`Total ${fmtR(r.wipOver60Value)}.`} rows={r.wipOver60.length} empty="No unbilled work over 60 days old.">
        <thead><tr><th style={th}>Client</th><th style={th}>61–90 days</th><th style={th}>Over 90 days</th><th style={th}>Oldest entry</th></tr></thead>
        <tbody>{r.wipOver60.map((w: any) => (
          <tr key={w.clientId}>
            <td style={td}>{open(w.clientName, w.clientId, "time")}</td><td style={td}>{fmtR(w.days61to90)}</td><td style={td}>{fmtR(w.over90)}</td><td style={td}>{w.oldest ?? "—"}</td>
          </tr>))}</tbody>
      </Section>

      <Section title="Billing well below time spent" hint={`${r.profitFrom} to ${r.profitTo}. Billed under 70% of standard value, on clients with at least R1 000 of time.`} rows={r.lowRealisation.length} empty="No client is billed well below time spent.">
        <thead><tr><th style={th}>Client</th><th style={th}>Standard value</th><th style={th}>Billed</th><th style={th}>Billed as % of value</th></tr></thead>
        <tbody>{r.lowRealisation.map((c: any) => (
          <tr key={c.clientId}>
            <td style={td}>{open(c.clientName, c.clientId, "billing")}</td><td style={td}>{fmtR(c.standardValue)}</td><td style={td}>{fmtR(c.billed)}</td><td style={td}>{c.realisationPercent}%</td>
          </tr>))}</tbody>
      </Section>
    </div>
  )
}
