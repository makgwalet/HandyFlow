// src/pages/invoicing/WriteOffApprovals.tsx
//
// Write-offs waiting for a second person, across all invoices, plus the company's write-off settings.
// Shown only to people who may approve credit notes, and only when something is waiting.
import { useState } from "react"
import { useNavigate } from "react-router-dom"
import { useQuery, useQueryClient } from "@tanstack/react-query"
import { apiClient } from "../../api/client"
import { usePermission } from "../../hooks/usePermission"
import { useAuthStore } from "../../store/auth.store"
import { fmtDate, fmtR } from "./billing.logic"
import { apiMessage } from "./queries"
import { canDecide, type WriteOff, type WriteOffSettings } from "./writeOff.logic"
import { Btn, Field, Notice, fieldStyle, panel, sectionTitle } from "./ui"

export function WriteOffApprovals() {
  const allowed = usePermission("CREDIT_NOTE_APPROVE")
  const me = useAuthStore(s => s.user?.userId)
  const navigate = useNavigate()
  const { data } = useQuery<WriteOff[]>({
    queryKey: ["write-offs", "REQUESTED"], enabled: allowed,
    queryFn: async () => (await apiClient.get("/api/v1/invoicing/write-offs?status=REQUESTED")).data?.data ?? [],
  })
  const rows = (Array.isArray(data) ? data : []).filter(w => canDecide(w, me))
  if (!allowed || rows.length === 0) return null
  return (
    <section aria-label="Write-offs waiting for approval" style={{ ...panel, padding: 16, marginBottom: 16 }}>
      <div style={{ ...sectionTitle, marginBottom: 10 }}>Write-offs waiting for approval</div>
      <div style={{ display: "grid", gap: 8 }}>
        {rows.map(w => (
          <div key={w.id} style={{ display: "flex", justifyContent: "space-between", alignItems: "center", gap: 12, flexWrap: "wrap", padding: "10px 12px", border: "1px solid var(--hf-border-subtle)", borderRadius: 8 }}>
            <div style={{ fontSize: 13, color: "var(--hf-text-secondary)" }}>
              <strong style={{ color: "var(--hf-text-primary)" }}>{fmtR(w.amount)}</strong> on {w.invoiceNumber ?? "an invoice"}
              <div style={{ fontSize: 12, color: "var(--hf-text-muted)" }}>Asked on {fmtDate(w.requestedAt)}: {w.reason}</div>
            </div>
            <Btn small onClick={() => navigate(`/invoices/${w.invoiceId}`)} aria-label={`Open ${w.invoiceNumber ?? "invoice"} to decide`}>Open invoice</Btn>
          </div>
        ))}
      </div>
    </section>
  )
}

export function WriteOffSettingsPanel() {
  const allowed = usePermission("SETTINGS_MANAGE")
  const qc = useQueryClient()
  const [years, setYears] = useState<string | null>(null)
  const [basis, setBasis] = useState<boolean | null>(null)
  const [msg, setMsg] = useState<{ tone: "ok" | "bad"; text: string } | null>(null)
  const { data } = useQuery<WriteOffSettings>({
    queryKey: ["write-off-settings"], enabled: allowed,
    queryFn: async () => (await apiClient.get("/api/v1/invoicing/write-offs/settings")).data?.data,
  })
  if (!allowed || !data) return null
  const y = years ?? String(data.reliefYears), b = basis ?? data.vatPaymentsBasis
  const save = async () => {
    try {
      await apiClient.put("/api/v1/invoicing/write-offs/settings", { vatPaymentsBasis: b, reliefYears: Number(y) })
      setMsg({ tone: "ok", text: "Saved." }); setYears(null); setBasis(null); qc.invalidateQueries({ queryKey: ["write-off-settings"] })
    } catch (e) { setMsg({ tone: "bad", text: apiMessage(e, "The settings could not be saved.") }) }
  }
  return (
    <section aria-label="Write-off settings" style={{ ...panel, padding: 16, marginTop: 16 }}>
      <div style={{ ...sectionTitle, marginBottom: 10 }}>Bad-debt VAT settings</div>
      <label style={{ display: "flex", gap: 8, fontSize: 13, marginBottom: 10 }}><input type="checkbox" checked={b} onChange={e => setBasis(e.target.checked)} />We account for VAT on the payments basis (no VAT relief is claimed on bad debts)</label>
      <Field label="Years allowed to claim VAT relief">{id => <input id={id} type="number" min="1" max="10" value={y} onChange={e => setYears(e.target.value)} style={{ ...fieldStyle, maxWidth: 120 }} />}</Field>
      <Notice tone="info">The time limit is set to 5 years until you have confirmed it with your tax adviser.</Notice>
      {msg && <div style={{ marginTop: 8 }}><Notice tone={msg.tone}>{msg.text}</Notice></div>}
      <div style={{ marginTop: 10 }}><Btn onClick={save}>Save settings</Btn></div>
    </section>
  )
}
