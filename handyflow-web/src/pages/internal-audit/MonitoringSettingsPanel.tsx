// Settings for continuous monitoring: the company's thresholds and which rules run. Empty boxes use the built-in values.

import { useEffect, useState } from "react"
import { apiClient } from "../../api/client"
import { usePermissions } from "../../hooks/usePermission"
import { type Form, type SettingsView, formProblem, rulesOffText, sameAsSaved, toForm, toRequest, toggleRule } from "./monitoringSettings.logic"

const MUTED = "var(--hf-text-muted)"
const base = "/api/v1/internal-audit/monitoring/settings"
const unwrap = <T,>(r: { data: { data?: T } & T }) => (r.data?.data ?? r.data) as T
const field: React.CSSProperties = { width: 110, padding: "4px 8px", fontSize: 12, borderRadius: 6, border: "1px solid var(--hf-border)", background: "var(--hf-surface)", color: "var(--hf-text)" }
const btn: React.CSSProperties = { padding: "5px 12px", borderRadius: 6, border: "1px solid var(--hf-border)", background: "var(--hf-surface)", fontSize: 12, fontWeight: 700, cursor: "pointer" }

export function MonitoringSettingsPanel() {
  const canEdit = usePermissions(["AUDIT_MANAGE", "AUDIT_ADMIN", "AUDIT_MONITORING_MANAGE"])
  const [view, setView] = useState<SettingsView | null>(null)
  const [form, setForm] = useState<Form | null>(null)
  const [open, setOpen] = useState(false)
  const [msg, setMsg] = useState("")
  const [error, setError] = useState("")
  const [busy, setBusy] = useState(false)
  useEffect(() => {
    if (!open || view) return
    apiClient.get(base).then(r => { const v = unwrap<SettingsView>(r); setView(v); setForm(toForm(v)) }).catch(() => setError("The settings could not be loaded."))
  }, [open, view])

  const save = async () => {
    if (!form) return
    setBusy(true); setError(""); setMsg("")
    try { const v = unwrap<SettingsView>(await apiClient.put(base, toRequest(form))); setView(v); setForm(toForm(v)); setMsg("Saved. The next scan uses these settings.") }
    catch (e: any) { setError(e?.response?.data?.message ?? "Could not save") } finally { setBusy(false) }
  }

  const problem = form ? formProblem(form) : null
  return (
    <div style={{ marginBottom: 12 }}>
      <button style={btn} aria-expanded={open} onClick={() => setOpen(!open)}>{open ? "Hide" : "Show"} monitoring settings</button>
      {open && error && <p role="alert" style={{ fontSize: 12, color: "var(--hf-danger-text)" }}>{error}</p>}
      {open && view && form && (
        <div style={{ marginTop: 8, display: "grid", gap: 10, fontSize: 13 }}>
          <div style={{ fontSize: 12, color: MUTED }}>Leave a box empty to use the built-in value. These apply to the nightly scan and to scans you start.</div>
          <div style={{ display: "flex", gap: 12, flexWrap: "wrap" }}>
            <label style={{ display: "grid", gap: 2 }}>Amount threshold (R)<input style={field} inputMode="decimal" placeholder={String(view.builtInThreshold)} value={form.threshold} disabled={!canEdit} onChange={e => setForm({ ...form, threshold: e.target.value })} /></label>
            <label style={{ display: "grid", gap: 2 }}>Backdated after (days)<input style={field} inputMode="numeric" placeholder={String(view.builtInBackdatedDays)} value={form.backdatedDays} disabled={!canEdit} onChange={e => setForm({ ...form, backdatedDays: e.target.value })} /></label>
            <label style={{ display: "grid", gap: 2 }}>Duplicate window (days)<input style={field} inputMode="numeric" placeholder={String(view.builtInDuplicateWindowDays)} value={form.duplicateWindowDays} disabled={!canEdit} onChange={e => setForm({ ...form, duplicateWindowDays: e.target.value })} /></label>
            <label style={{ display: "grid", gap: 2 }}>Look-back (days)<input style={field} inputMode="numeric" placeholder={String(view.builtInLookbackDays)} value={form.lookbackDays} disabled={!canEdit} onChange={e => setForm({ ...form, lookbackDays: e.target.value })} /></label>
          </div>
          <fieldset style={{ border: "1px solid var(--hf-border)", borderRadius: 8, padding: "6px 12px" }}>
            <legend style={{ fontSize: 12, fontWeight: 700, padding: "0 4px" }}>Rules that run</legend>
            {view.rules.map(r => (
              <label key={r.code} style={{ display: "flex", gap: 8, alignItems: "flex-start", padding: "2px 0" }}>
                <input type="checkbox" checked={!form.off.includes(r.code)} disabled={!canEdit} onChange={e => setForm(toggleRule(form, r.code, e.target.checked))} />
                <span>{r.description}</span>
              </label>
            ))}
            <div style={{ fontSize: 12, color: MUTED, marginTop: 4 }}>{rulesOffText(form)}</div>
          </fieldset>
          {canEdit && <div style={{ display: "flex", gap: 8, alignItems: "center" }}>
            <button style={btn} disabled={!!problem || busy || sameAsSaved(form, view)} title={problem ?? undefined} onClick={save}>Save settings</button>
            {problem && <span role="alert" style={{ fontSize: 12, color: "var(--hf-danger-text)" }}>{problem}</span>}
            {msg && <span role="status" style={{ fontSize: 12 }}>{msg}</span>}
          </div>}
        </div>
      )}
    </div>
  )
}
