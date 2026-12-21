// src/pages/complianceservices/BillingPage.tsx
//
// The billing worklist across clients: bills ready to raise, upcoming ones, and what has been invoiced. Raising a bill
// makes a draft invoice in Invoicing, where someone reviews and issues it.
import { useState } from "react"
import { useQuery, useQueryClient, useMutation } from "@tanstack/react-query"
import { apiClient } from "../../api/client"
import { usePermissions } from "../../hooks/usePermission"
import BillingEventRow, { type BillingEvent } from "./BillingEventRow"
import { FILTERS, byUrgency } from "./billingRules"
import { formatMoney } from "./pricingRules"
import { raiseSummary, runSummary, type RaiseResult, type RunResult } from "./renewalRules"

const unwrap = <T,>(r: { data: unknown }): T => ((r.data as { data?: T })?.data ?? r.data) as T
const errText = (e: unknown): string => {
  const x = e as { response?: { data?: { message?: string } }; message?: string }
  return x?.response?.data?.message ?? x?.message ?? "Something went wrong"
}
const ghost: React.CSSProperties = { padding: "6px 12px", border: "1px solid var(--hf-border)", borderRadius: 8, background: "transparent", color: "var(--hf-text-muted)", fontSize: 12, cursor: "pointer" }
const solid: React.CSSProperties = { padding: "6px 12px", border: "none", borderRadius: 8, background: "var(--hf-success-solid-strong)", color: "#fff", fontSize: 12, fontWeight: 600, cursor: "pointer" }
const chip = (on: boolean): React.CSSProperties => ({ padding: "5px 12px", borderRadius: 999, border: "1px solid var(--hf-border)", background: on ? "var(--hf-success-solid-strong)" : "transparent", color: on ? "#fff" : "var(--hf-text-muted)", fontSize: 12, cursor: "pointer" })

export default function BillingPage() {
  const qc = useQueryClient()
  const canManage = usePermissions(["COMPLIANCE_SERVICES_MANAGE", "COMPLIANCE_SERVICES_BILLING_MANAGE", "COMPLIANCE_SERVICES_ADMIN"])
  const [filter, setFilter] = useState("DUE")
  const { data = [], isLoading } = useQuery<BillingEvent[]>({
    queryKey: ["cs-billing-all", filter],
    queryFn: async () => unwrap<BillingEvent[]>(await apiClient.get("/api/v1/compliance-services/billing-events", { params: filter ? { filter } : {} })),
  })
  const [confirming, setConfirming] = useState(false)
  const [message, setMessage] = useState("")
  const [problems, setProblems] = useState<RaiseResult["problems"]>([])
  const [error, setError] = useState("")
  const base = "/api/v1/compliance-services/billing"
  const runNow = useMutation({
    mutationFn: async () => unwrap<RunResult>(await apiClient.post(`${base}/run`, {})),
    onSuccess: r => { setError(""); setProblems([]); setMessage(runSummary(r)); changed() },
    onError: (e: unknown) => setError(errText(e)),
  })
  const raiseAll = useMutation({
    mutationFn: async () => unwrap<RaiseResult>(await apiClient.post(`${base}/raise-due`, {})),
    onSuccess: r => { setError(""); setConfirming(false); setMessage(raiseSummary(r)); setProblems(r.problems ?? []); changed() },
    onError: (e: unknown) => { setConfirming(false); setError(errText(e)) },
  })
  const busy = runNow.isPending || raiseAll.isPending
  const rows = byUrgency(data)
  const raisable = rows.filter(e => e.status === "SCHEDULED" && e.actions.includes("raise")).length
  const total = rows.reduce((n, e) => n + (e.amount ?? 0), 0)
  const changed = () => { qc.invalidateQueries({ queryKey: ["cs-billing-all"] }); qc.invalidateQueries({ queryKey: ["cs-billing"] }) }

  return (
    <div style={{ display: "grid", gap: 12 }}>
      <div style={{ fontSize: 13, color: "var(--hf-text-muted)" }}>
        Scheduled bills from active agreements. Raising one makes a draft invoice in Invoicing; nobody is billed until someone reviews and issues it there. Make a bill list for an agreement from its Agreements tab.
      </div>
      {canManage && (
        <div style={{ display: "flex", gap: 8, flexWrap: "wrap", alignItems: "center" }}>
          <button style={ghost} disabled={busy} onClick={() => runNow.mutate()}>{runNow.isPending ? "Working..." : "Renew agreements and make bills"}</button>
          {!confirming && <button style={{ ...solid, opacity: busy ? 0.5 : 1 }} disabled={busy} onClick={() => { setMessage(""); setProblems([]); setConfirming(true) }}>Raise all due bills</button>}
          {confirming && (
            <>
              <span style={{ fontSize: 12, color: "var(--hf-text)" }}>Raise {raisable} draft invoice{raisable === 1 ? "" : "s"} now? Nothing is issued until someone reviews it in Invoicing.</span>
              <button style={solid} disabled={raiseAll.isPending} onClick={() => raiseAll.mutate()}>{raiseAll.isPending ? "Raising..." : "Yes, raise them"}</button>
              <button style={ghost} disabled={raiseAll.isPending} onClick={() => setConfirming(false)}>Cancel</button>
            </>
          )}
        </div>
      )}
      {message && <div role="status" style={{ fontSize: 13, color: "var(--hf-text)" }}>{message}</div>}
      {problems.length > 0 && (
        <div style={{ display: "grid", gap: 2 }}>
          {problems.map(p => <div key={p.eventId} style={{ fontSize: 12, color: "var(--hf-warning-text, #8a5a00)" }}>{p.client ?? "Unknown client"}{p.agreement ? ` · ${p.agreement}` : ""}: {p.message}</div>)}
        </div>
      )}
      {error && <div role="alert" style={{ fontSize: 12, color: "var(--hf-danger-text, #c0392b)" }}>{error}</div>}
      <div style={{ display: "flex", gap: 6, flexWrap: "wrap" }}>
        {FILTERS.map(f => <button key={f[0]} style={chip(filter === f[0])} onClick={() => setFilter(f[0])}>{f[1]}</button>)}
      </div>
      {isLoading && <div style={{ fontSize: 13, color: "var(--hf-text-faint)" }}>Loading...</div>}
      {!isLoading && rows.length === 0 && <div style={{ fontSize: 13, color: "var(--hf-text-faint)" }}>Nothing here.</div>}
      {rows.map(e => <BillingEventRow key={e.id} event={e} canManage={canManage} showClient onChanged={changed} />)}
      {rows.length > 0 && <div style={{ fontSize: 12, color: "var(--hf-text-faint)" }}>{rows.length} bill{rows.length === 1 ? "" : "s"} · {formatMoney(total)} before VAT</div>}
    </div>
  )
}
