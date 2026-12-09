// Contact-hours rule for the agency, and the logged contacts that broke it.
import { useEffect, useState } from "react"
import { useQuery, useMutation, useQueryClient } from "@tanstack/react-query"
import { apiClient } from "../../api/client"
import { usePermission } from "../../hooks/usePermission"
import { DEFAULT_RULE, ruleProblem, ruleSummary, timeLabel, type ContactRule } from "./contacthours.logic"

const BASE = "/api/v1/collections-agency/contact-rules"
const inputStyle: React.CSSProperties = { width: "100%", padding: "9px 12px", border: "1px solid var(--hf-border)", borderRadius: 8, fontSize: 13, boxSizing: "border-box", fontFamily: "inherit" }
const labelStyle: React.CSSProperties = { fontSize: 12, fontWeight: 600, color: "var(--hf-text-secondary)", marginBottom: 5, display: "block" }

interface OutOfHours { id: string; debtorAccountId: string; contactDate: string; contactTime: string; contactMethod: string; recordedByUserName: string | null; reason: string }
const unwrap = (r: any) => r.data?.data ?? r.data

export default function CollAgencyContactHoursTab() {
  const qc = useQueryClient()
  const canAdmin = usePermission("COLLECTIONSAGENCY_ADMIN")
  const [form, setForm] = useState<ContactRule>({ ...DEFAULT_RULE })
  const [error, setError] = useState<string | null>(null)

  const rule = useQuery<ContactRule>({ queryKey: ["ca-contact-rule"], queryFn: async () => unwrap(await apiClient.get(BASE)) ?? DEFAULT_RULE })
  const flagged = useQuery<OutOfHours[]>({ queryKey: ["ca-out-of-hours"], queryFn: async () => unwrap(await apiClient.get(`${BASE}/out-of-hours`)) ?? [] })
  useEffect(() => { if (rule.data) setForm({ ...DEFAULT_RULE, ...rule.data }) }, [rule.data])

  const problem = ruleProblem(form)
  const save = useMutation({
    mutationFn: () => apiClient.put(BASE, { ...form, sourceNote: form.sourceNote?.trim() || null }),
    onSuccess: () => { setError(null); qc.invalidateQueries({ queryKey: ["ca-contact-rule"] }); qc.invalidateQueries({ queryKey: ["ca-out-of-hours"] }) },
    onError: (e: any) => setError(e?.response?.data?.message ?? "Could not save the rule. Please try again."),
  })
  const num = (k: "earliestHour" | "latestHour") => (e: any) => setForm(f => ({ ...f, [k]: e.target.value === "" ? NaN : Number(e.target.value) }))

  return (
    <div style={{ maxWidth: 760 }}>
      <h2 style={{ fontSize: 16, fontWeight: 700, margin: "0 0 4px" }}>Contact hours</h2>
      <p style={{ fontSize: 13, color: "var(--hf-text-muted)", margin: "0 0 16px" }}>{ruleSummary(rule.data ?? DEFAULT_RULE)}</p>

      <div style={{ border: "1px solid var(--hf-border)", borderRadius: 12, padding: 18, marginBottom: 24 }}>
        <label style={{ display: "flex", gap: 8, alignItems: "center", fontSize: 13, marginBottom: 14 }}>
          <input type="checkbox" disabled={!canAdmin} checked={form.enabled} onChange={e => setForm(f => ({ ...f, enabled: e.target.checked }))} />
          Check contacts against these hours
        </label>
        <div style={{ display: "grid", gridTemplateColumns: "1fr 1fr 1fr", gap: 12, marginBottom: 12 }}>
          <div><label style={labelStyle} htmlFor="ch-earliest">Earliest hour (0 to 23)</label>
            <input id="ch-earliest" type="number" style={inputStyle} disabled={!canAdmin} value={Number.isNaN(form.earliestHour) ? "" : form.earliestHour} onChange={num("earliestHour")} /></div>
          <div><label style={labelStyle} htmlFor="ch-latest">Latest hour (1 to 24)</label>
            <input id="ch-latest" type="number" style={inputStyle} disabled={!canAdmin} value={Number.isNaN(form.latestHour) ? "" : form.latestHour} onChange={num("latestHour")} /></div>
          <div><label style={labelStyle} htmlFor="ch-zone">Time zone</label>
            <input id="ch-zone" style={inputStyle} disabled={!canAdmin} value={form.zone} onChange={e => setForm(f => ({ ...f, zone: e.target.value }))} /></div>
        </div>
        <label style={{ display: "flex", gap: 8, alignItems: "center", fontSize: 13, marginBottom: 12 }}>
          <input type="checkbox" disabled={!canAdmin} checked={form.allowSunday} onChange={e => setForm(f => ({ ...f, allowSunday: e.target.checked }))} />
          Allow contact on Sundays
        </label>
        <label style={labelStyle} htmlFor="ch-source">Where these hours come from</label>
        <textarea id="ch-source" rows={2} style={{ ...inputStyle, marginBottom: 12 }} disabled={!canAdmin} value={form.sourceNote ?? ""} onChange={e => setForm(f => ({ ...f, sourceNote: e.target.value }))} />
        <label style={{ display: "flex", gap: 8, alignItems: "center", fontSize: 13, marginBottom: 14 }}>
          <input type="checkbox" disabled={!canAdmin} checked={form.verifiedByCounsel} onChange={e => setForm(f => ({ ...f, verifiedByCounsel: e.target.checked }))} />
          Confirmed by our lawyer
        </label>
        {!form.verifiedByCounsel && <p style={{ fontSize: 12, color: "var(--hf-warning-text-deep)", margin: "0 0 12px" }}>These values have not been confirmed by a lawyer. Check them before relying on them.</p>}
        {problem && canAdmin && <p style={{ fontSize: 12, color: "var(--hf-danger-text)", margin: "0 0 10px" }}>{problem}</p>}
        {error && <p style={{ fontSize: 12, color: "var(--hf-danger-text)", margin: "0 0 10px" }}>{error}</p>}
        {canAdmin
          ? <button disabled={!!problem || save.isPending} onClick={() => save.mutate()} style={{ padding: "9px 18px", borderRadius: 8, border: "none", background: "var(--hf-accent, #2563eb)", color: "#fff", fontWeight: 600, fontSize: 13, cursor: problem ? "not-allowed" : "pointer", opacity: problem ? 0.5 : 1 }}>{save.isPending ? "Saving…" : "Save rule"}</button>
          : <p style={{ fontSize: 12, color: "var(--hf-text-faint)", margin: 0 }}>Only an administrator can change this rule.</p>}
      </div>

      <h3 style={{ fontSize: 14, fontWeight: 700, margin: "0 0 8px" }}>Contacts outside the hours (last 30 days)</h3>
      {!(rule.data?.enabled) ? (
        <p style={{ fontSize: 12.5, color: "var(--hf-text-faint)" }}>Switch the rule on to see contacts that fall outside it.</p>
      ) : (flagged.data ?? []).length === 0 ? (
        <p style={{ fontSize: 12.5, color: "var(--hf-text-faint)" }}>No contact with a recorded time falls outside the hours.</p>
      ) : (
        <div style={{ border: "1px solid var(--hf-border)", borderRadius: 12, overflow: "hidden" }}>
          {(flagged.data ?? []).map((c, i) => (
            <div key={c.id} style={{ padding: "10px 16px", borderTop: i === 0 ? "none" : "1px solid var(--hf-border-subtle)", fontSize: 12.5 }}>
              <strong>{c.contactDate} {timeLabel(c.contactTime)}</strong> · {c.contactMethod.replace(/_/g, " ")}{c.recordedByUserName ? ` · ${c.recordedByUserName}` : ""}
              <div style={{ color: "var(--hf-danger-text)", marginTop: 2 }}>{c.reason}</div>
            </div>
          ))}
        </div>
      )}
      <p style={{ fontSize: 11.5, color: "var(--hf-text-faint)", marginTop: 10 }}>Only contacts logged with a time can be checked. Older contacts, and contacts logged with a date only, are not listed.</p>
    </div>
  )
}
