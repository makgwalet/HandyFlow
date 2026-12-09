// A creditor client's mandate: dates, settlement limits and scope.
import { useEffect, useState } from "react"
import { useQuery, useMutation, useQueryClient } from "@tanstack/react-query"
import { apiClient } from "../../api/client"
import { usePermission } from "../../hooks/usePermission"
import { EMPTY_MANDATE, STATUS_LABEL, fromMandate, mandateProblem, toPayload, type MandateForm } from "./mandate.logic"

const inputStyle: React.CSSProperties = { width: "100%", padding: "9px 12px", border: "1px solid var(--hf-border)", borderRadius: 8, fontSize: 13, boxSizing: "border-box", fontFamily: "inherit" }
const labelStyle: React.CSSProperties = { fontSize: 12, fontWeight: 600, color: "var(--hf-text-secondary)", marginBottom: 5, display: "block" }
const unwrap = (r: any) => r.data?.data ?? r.data

export default function CollAgencyMandateTab({ clientId }: { clientId: string }) {
  const qc = useQueryClient()
  const canAdmin = usePermission("COLLECTIONSAGENCY_ADMIN")
  const base = `/api/v1/collections-agency/clients/${clientId}/mandate`
  const [form, setForm] = useState<MandateForm>({ ...EMPTY_MANDATE })
  const [error, setError] = useState<string | null>(null)

  const current = useQuery<any>({ queryKey: ["ca-mandate", clientId], queryFn: async () => unwrap(await apiClient.get(base)) ?? null })
  const history = useQuery<any[]>({ queryKey: ["ca-mandate-history", clientId], queryFn: async () => unwrap(await apiClient.get(`${base}/history`)) ?? [] })
  useEffect(() => { if (current.data?.mandate) setForm(fromMandate(current.data.mandate)) }, [current.data])

  const problem = mandateProblem(form)
  const save = useMutation({
    mutationFn: () => apiClient.put(base, toPayload(form)),
    onSuccess: () => { setError(null); qc.invalidateQueries({ queryKey: ["ca-mandate", clientId] }); qc.invalidateQueries({ queryKey: ["ca-mandate-history", clientId] }) },
    onError: (e: any) => setError(e?.response?.data?.message ?? "Could not save the mandate. Please try again."),
  })
  const set = (k: keyof MandateForm) => (e: any) => setForm(f => ({ ...f, [k]: e.target.value }))
  const status = current.data?.status as string | undefined

  return (
    <div style={{ maxWidth: 720 }}>
      <h3 style={{ fontSize: 15, fontWeight: 700, margin: "0 0 4px" }}>Mandate</h3>
      {current.isSuccess && !current.data && <p style={{ fontSize: 13, color: "var(--hf-text-muted)", margin: "0 0 14px" }}>No mandate is recorded for this client. Nothing is checked.</p>}
      {status && <p style={{ fontSize: 13, fontWeight: 600, margin: "0 0 14px", color: status === "EXPIRED" ? "var(--hf-danger-text)" : status === "EXPIRING_SOON" ? "var(--hf-warning-text-deep)" : "var(--hf-text)" }}>{STATUS_LABEL[status] ?? status}</p>}
      {status === "EXPIRED" && form.enforced && <p style={{ fontSize: 12, color: "var(--hf-danger-text)", margin: "0 0 12px" }}>New placements and payment plans are refused until a new mandate is recorded.</p>}

      <div style={{ border: "1px solid var(--hf-border)", borderRadius: 12, padding: 18, marginBottom: 20 }}>
        <div style={{ display: "grid", gridTemplateColumns: "1fr 1fr", gap: 12, marginBottom: 12 }}>
          <div><label style={labelStyle} htmlFor="md-start">Starts</label><input id="md-start" type="date" style={inputStyle} disabled={!canAdmin} value={form.startDate} onChange={set("startDate")} /></div>
          <div><label style={labelStyle} htmlFor="md-end">Ends (leave empty if open-ended)</label><input id="md-end" type="date" style={inputStyle} disabled={!canAdmin} value={form.endDate} onChange={set("endDate")} /></div>
          <div><label style={labelStyle} htmlFor="md-pct">Lowest settlement the client accepts, % of the balance</label><input id="md-pct" type="number" style={inputStyle} disabled={!canAdmin} value={form.minSettlementPct} onChange={set("minSettlementPct")} /></div>
          <div><label style={labelStyle} htmlFor="md-months">Longest payment plan, in months</label><input id="md-months" type="number" style={inputStyle} disabled={!canAdmin} value={form.maxPlanMonths} onChange={set("maxPlanMonths")} /></div>
        </div>
        <label style={labelStyle} htmlFor="md-scope">What the mandate covers</label>
        <textarea id="md-scope" rows={2} style={{ ...inputStyle, marginBottom: 12 }} disabled={!canAdmin} value={form.scopeNote} onChange={set("scopeNote")} />
        <label style={labelStyle} htmlFor="md-ref">Reference of the signed mandate</label>
        <input id="md-ref" style={{ ...inputStyle, marginBottom: 12 }} disabled={!canAdmin} value={form.documentReference} onChange={set("documentReference")} />
        <label style={{ display: "flex", gap: 8, alignItems: "center", fontSize: 13, marginBottom: 12 }}>
          <input type="checkbox" disabled={!canAdmin} checked={form.enforced} onChange={e => setForm(f => ({ ...f, enforced: e.target.checked }))} />
          Refuse placements and payment plans that fall outside this mandate
        </label>
        {problem && canAdmin && <p style={{ fontSize: 12, color: "var(--hf-danger-text)", margin: "0 0 10px" }}>{problem}</p>}
        {error && <p style={{ fontSize: 12, color: "var(--hf-danger-text)", margin: "0 0 10px" }}>{error}</p>}
        {canAdmin
          ? <button disabled={!!problem || save.isPending} onClick={() => save.mutate()} style={{ padding: "9px 18px", borderRadius: 8, border: "none", background: "var(--hf-accent, #2563eb)", color: "#fff", fontWeight: 600, fontSize: 13, opacity: problem ? 0.5 : 1, cursor: problem ? "not-allowed" : "pointer" }}>{save.isPending ? "Saving…" : "Save mandate"}</button>
          : <p style={{ fontSize: 12, color: "var(--hf-text-faint)", margin: 0 }}>Only an administrator can change the mandate.</p>}
        <p style={{ fontSize: 11.5, color: "var(--hf-text-faint)", margin: "10px 0 0" }}>Saving records a new mandate and ends the previous one, so the history is kept.</p>
      </div>

      {(history.data ?? []).length > 1 && (
        <div>
          <p style={{ fontSize: 13, fontWeight: 700, margin: "0 0 8px" }}>Earlier mandates</p>
          <div style={{ border: "1px solid var(--hf-border)", borderRadius: 12, overflow: "hidden" }}>
            {(history.data ?? []).slice(1).map((h, i) => (
              <div key={h.id} style={{ padding: "9px 16px", borderTop: i === 0 ? "none" : "1px solid var(--hf-border-subtle)", fontSize: 12.5 }}>
                {h.mandate.startDate} to {h.mandate.endDate ?? "open"}{h.mandate.documentReference ? ` · ${h.mandate.documentReference}` : ""}
              </div>
            ))}
          </div>
        </div>
      )}
    </div>
  )
}
