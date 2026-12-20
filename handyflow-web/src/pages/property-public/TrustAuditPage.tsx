// The auditor's read-only page, opened from the emailed link (PR-31). No sign-in. Shows only what the link allows.
import { useParams } from "react-router-dom"
import { useQuery } from "@tanstack/react-query"
import { agencyApi, MANDATE_KIND } from "../../api/propertyAgency.api"
import { errorMessage } from "../../store/toast.store"
import { money, day } from "../property/format"

const cell: React.CSSProperties = { padding: "4px 8px", borderBottom: "1px solid #ddd", textAlign: "left", fontSize: 13 }

export default function TrustAuditPage() {
  const { token = "" } = useParams()
  const q = useQuery({ queryKey: ["trust-audit", token], queryFn: () => agencyApi.auditorView(token), retry: false })
  if (q.isLoading) return <p style={{ padding: 24 }}>Loading…</p>
  if (q.isError || !q.data) return <p style={{ padding: 24 }}>{errorMessage(q.error, "This link is not valid or has expired.")}</p>
  const p = q.data
  return (
    <div style={{ maxWidth: 960, margin: "24px auto", padding: 16 }}>
      <h2>Trust account records</h2>
      <p>Period {day(p.from)} to {day(p.to)}. Read only. Your visit is logged.</p>
      <h3>Exceptions ({p.exceptions.length})</h3>
      {p.exceptions.length === 0 ? <p>None found.</p> : <ul>{p.exceptions.map((e, i) => <li key={i}>{e}</li>)}</ul>}
      <h3>Trust reconciliations</h3>
      <table style={{ width: "100%", borderCollapse: "collapse" }}><thead><tr><th style={cell}>As at</th><th style={cell}>Bank (adjusted)</th><th style={cell}>Must be held</th><th style={cell}>Difference</th><th style={cell}>Status</th></tr></thead>
        <tbody>{p.reconciliations.map(r => <tr key={r.id}><td style={cell}>{day(r.asOf)}</td><td style={cell}>{money(r.adjustedBank)}</td><td style={cell}>{money(r.ledgerTotal)}</td><td style={cell}>{money(r.bankDifference)}</td><td style={cell}>{r.status === "SIGNED_OFF" ? "Signed off" : "Draft"}</td></tr>)}</tbody></table>
      <h3>Mandates</h3>
      <table style={{ width: "100%", borderCollapse: "collapse" }}><thead><tr><th style={cell}>Owner</th><th style={cell}>Type</th><th style={cell}>From</th><th style={cell}>To</th><th style={cell}>State</th></tr></thead>
        <tbody>{p.mandates.map(m => <tr key={m.id}><td style={cell}>{m.owner}</td><td style={cell}>{MANDATE_KIND[m.kind]}</td><td style={cell}>{day(m.start)}</td><td style={cell}>{m.end ? day(m.end) : "open"}</td><td style={cell}>{m.state}</td></tr>)}</tbody></table>
      <h3>Owner statements ({p.statements.length})</h3>
      <table style={{ width: "100%", borderCollapse: "collapse" }}><thead><tr><th style={cell}>Owner</th><th style={cell}>Month</th><th style={cell}>Collected</th><th style={cell}>Commission</th><th style={cell}>Payout</th><th style={cell}>Status</th></tr></thead>
        <tbody>{p.statements.map((s, i) => <tr key={i}><td style={cell}>{String(s.owner)}</td><td style={cell}>{String(s.year)}-{String(s.month).padStart(2, "0")}</td><td style={cell}>{money(Number(s.collected))}</td><td style={cell}>{money(Number(s.commission))}</td><td style={cell}>{money(Number(s.payout))}</td><td style={cell}>{String(s.status)}</td></tr>)}</tbody></table>
      <h3>Deposits held ({p.deposits.length})</h3>
      <table style={{ width: "100%", borderCollapse: "collapse" }}><thead><tr><th style={cell}>Tenant</th><th style={cell}>Unit</th><th style={cell}>Held</th><th style={cell}>Interest</th><th style={cell}>Status</th></tr></thead>
        <tbody>{p.deposits.map((d, i) => <tr key={i}><td style={cell}>{String(d.lessee)}</td><td style={cell}>{String(d.unit)}</td><td style={cell}>{money(Number(d.held))}</td><td style={cell}>{money(Number(d.interest))}</td><td style={cell}>{String(d.status)}</td></tr>)}</tbody></table>
    </div>
  )
}
