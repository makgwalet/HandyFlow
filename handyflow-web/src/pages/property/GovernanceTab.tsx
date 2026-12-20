// Approvals (second person signs off waivers, large refunds, rent changes), the rules that switch them on, and POPIA tools.
import { useState } from "react"
import { useQuery, useMutation, useQueryClient } from "@tanstack/react-query"
import { governanceApi, type Approval, type GovSettings } from "../../api/propertyLedger.api"
import { toast, errorMessage } from "../../store/toast.store"
import { usePermission } from "../../hooks/usePermission"
import { money, day, parseAmount } from "./format"
import { Btn, Pill, Banner, Empty, Field, Table, th, td, inp } from "./ui"

const KIND: Record<string, string> = { WAIVER: "Waiver", REFUND: "Deposit refund", RENT_CHANGE: "Rent change", RENEW: "Lease renewal", ESCALATE: "Rent increase" }
const STATUS: Record<string, string> = { PENDING: "Waiting", APPROVED: "Approved", REJECTED: "Rejected", FAILED: "Failed" }

export default function GovernanceTab({ part }: { part: "approvals" | "rules" | "privacy" }) {
  return part === "approvals" ? <Approvals /> : part === "rules" ? <Rules /> : <Privacy />
}

function Approvals() {
  const qc = useQueryClient()
  const canApprove = usePermission("PROPERTY_APPROVE")
  const [status, setStatus] = useState("PENDING")
  const q = useQuery<Approval[]>({ queryKey: ["property-approvals", status], queryFn: () => governanceApi.approvals(status || undefined) })
  const act = useMutation({
    mutationFn: ({ id, ok }: { id: string; ok: boolean }) => ok ? governanceApi.approve(id) : governanceApi.reject(id),
    onSuccess: (_r, v) => { toast.success(v.ok ? "Approved and done." : "Rejected."); qc.invalidateQueries({ queryKey: ["property-approvals"] }) },
    onError: e => toast.error(errorMessage(e, "Could not do that.")),
  })
  const rows = q.data ?? []
  return (
    <div>
      <select aria-label="Status" value={status} onChange={e => setStatus(e.target.value)} style={{ ...inp, width: 200, marginBottom: 12 }}>
        <option value="PENDING">Waiting</option><option value="">All</option><option value="APPROVED">Approved</option><option value="REJECTED">Rejected</option>
      </select>
      {q.isError && <Banner tone="bad">{errorMessage(q.error, "Could not load approvals.")}</Banner>}
      {rows.length === 0 ? <Empty>{q.isLoading ? "Loading…" : "Nothing here."}</Empty> : (
        <Table>
          <thead><tr><th style={th}>What</th><th style={th}>Tenant</th><th style={th}>Asked</th><th style={th}>Status</th><th style={th}></th></tr></thead>
          <tbody>{rows.map(r => (
            <tr key={r.id}>
              <td style={td}><strong>{KIND[r.kind] ?? r.kind}</strong><div style={{ fontSize: 12, color: "var(--hf-text-muted)" }}>{r.summary}</div></td>
              <td style={td}>{r.lessee ?? "—"}</td>
              <td style={td}>{day(r.requestedAt)}{r.amount != null && <div style={{ fontSize: 12 }}>{money(r.amount)}</div>}</td>
              <td style={td}><Pill tone={r.status === "APPROVED" ? "ok" : r.status === "PENDING" ? "warn" : "bad"}>{STATUS[r.status] ?? r.status}</Pill></td>
              <td style={td}>{canApprove && r.status === "PENDING" && (
                <span style={{ display: "inline-flex", gap: 6 }}>
                  <Btn disabled={act.isPending} onClick={() => act.mutate({ id: r.id, ok: true })}>Approve</Btn>
                  <Btn kind="ghost" disabled={act.isPending} onClick={() => act.mutate({ id: r.id, ok: false })}>Reject</Btn>
                </span>)}</td>
            </tr>))}</tbody>
        </Table>)}
      <p style={{ fontSize: 12, color: "var(--hf-text-muted)", marginTop: 10 }}>You cannot approve something you asked for yourself, unless nobody else can.</p>
    </div>
  )
}

function Rules() {
  const qc = useQueryClient()
  const admin = usePermission("PROPERTY_ADMIN")
  const q = useQuery<GovSettings>({ queryKey: ["property-governance"], queryFn: governanceApi.settings })
  const [w, setW] = useState<string | null>(null), [r, setR] = useState<string | null>(null), [rent, setRent] = useState<boolean | null>(null), [yrs, setYrs] = useState<string | null>(null)
  const s = q.data
  const save = useMutation({
    mutationFn: () => governanceApi.saveSettings({
      approveWaiverOver: (w ?? (s?.approveWaiverOver ?? "").toString()).trim() === "" ? null : parseAmount(w ?? String(s?.approveWaiverOver)) ?? null,
      approveRefundOver: (r ?? (s?.approveRefundOver ?? "").toString()).trim() === "" ? null : parseAmount(r ?? String(s?.approveRefundOver)) ?? null,
      approveRentChange: rent ?? s?.approveRentChange ?? false,
      retentionYears: Number(yrs ?? s?.retentionYears ?? 5),
    }),
    onSuccess: () => { toast.success("Saved."); qc.invalidateQueries({ queryKey: ["property-governance"] }); setW(null); setR(null); setRent(null); setYrs(null) },
    onError: e => toast.error(errorMessage(e, "Could not save.")),
  })
  if (!s) return <Empty>{q.isError ? "Could not load the rules." : "Loading…"}</Empty>
  return (
    <div style={{ maxWidth: 480 }}>
      <Banner tone="info">Leave a limit empty to switch that rule off.</Banner>
      <Field label="Waivers above (R) need a second person"><input style={inp} disabled={!admin} inputMode="decimal" value={w ?? (s.approveWaiverOver ?? "").toString()} onChange={e => setW(e.target.value)} /></Field>
      <Field label="Deposit refunds above (R) need a second person"><input style={inp} disabled={!admin} inputMode="decimal" value={r ?? (s.approveRefundOver ?? "").toString()} onChange={e => setR(e.target.value)} /></Field>
      <label style={{ display: "flex", gap: 8, alignItems: "center", fontSize: 14, margin: "6px 0 14px" }}>
        <input type="checkbox" disabled={!admin} checked={rent ?? s.approveRentChange} onChange={e => setRent(e.target.checked)} /> A change of rent needs a second person
      </label>
      <Field label="Keep tenant personal details for (years after the lease ends)"><input style={inp} disabled={!admin} inputMode="numeric" value={yrs ?? String(s.retentionYears)} onChange={e => setYrs(e.target.value)} /></Field>
      {admin ? <Btn disabled={save.isPending} onClick={() => save.mutate()}>Save</Btn> : <p style={{ fontSize: 12 }}>Only an administrator can change these.</p>}
    </div>
  )
}

function Privacy() {
  const qc = useQueryClient()
  const allowed = usePermission("PROPERTY_POPIA")
  const q = useQuery({ queryKey: ["property-export-log"], queryFn: governanceApi.exportLog, enabled: allowed })
  const run = useMutation({
    mutationFn: governanceApi.runRetention,
    onSuccess: x => { toast.success(x.anonymised === 0 ? "No tenants are past their retention period." : `${x.anonymised} tenant record(s) anonymised.`); qc.invalidateQueries({ queryKey: ["property-export-log"] }) },
    onError: e => toast.error(errorMessage(e, "Could not run retention.")),
  })
  if (!allowed) return <Banner tone="info">You need the POPIA permission to see this.</Banner>
  const rows = q.data ?? []
  return (
    <div>
      <Banner tone="info">Tenant personal details are removed when the retention period is over and nothing is owing. The money records stay. This also runs every night.</Banner>
      <div style={{ margin: "12px 0" }}><Btn disabled={run.isPending} onClick={() => run.mutate()}>Run retention now</Btn></div>
      <h3 style={{ fontSize: 14, margin: "18px 0 8px" }}>Personal data log</h3>
      {rows.length === 0 ? <Empty>{q.isLoading ? "Loading…" : "Nothing logged yet."}</Empty> : (
        <Table><thead><tr><th style={th}>When</th><th style={th}>What</th><th style={th}>Note</th></tr></thead>
          <tbody>{rows.map(x => <tr key={x.id}><td style={td}>{day(x.at)}</td><td style={td}>{x.kind.replace(/_/g, " ").toLowerCase()}</td><td style={td}>{x.note ?? ""}</td></tr>)}</tbody></Table>)}
    </div>
  )
}
