// The company's own monitoring rules: plain conditions over journals or bank payments. A rule never runs code; matches become alerts for a person to look at.

import { useEffect, useState } from "react"
import { apiClient } from "../../api/client"
import { usePermissions } from "../../hooks/usePermission"
import { type CustomRule, type RuleForm, MAX_RULES, SEVERITY_LABEL, emptyForm, formProblem, limitText, previewText, ruleSummary, toForm, toRequest, type PreviewResult } from "./customRules.logic"

const MUTED = "var(--hf-text-muted)"
const base = "/api/v1/internal-audit/monitoring/custom-rules"
const unwrap = <T,>(r: { data: { data?: T } & T }) => (r.data?.data ?? r.data) as T
const field: React.CSSProperties = { padding: "4px 8px", fontSize: 12, borderRadius: 6, border: "1px solid var(--hf-border)", background: "var(--hf-surface)", color: "var(--hf-text)" }
const btn: React.CSSProperties = { padding: "4px 10px", borderRadius: 6, border: "1px solid var(--hf-border)", background: "var(--hf-surface)", fontSize: 12, fontWeight: 700, cursor: "pointer" }

export function CustomRulesPanel() {
  const canEdit = usePermissions(["AUDIT_MANAGE", "AUDIT_ADMIN", "AUDIT_MONITORING_MANAGE"])
  const [rules, setRules] = useState<CustomRule[] | null>(null)
  const [open, setOpen] = useState(false)
  const [form, setForm] = useState<RuleForm | null>(null)
  const [editing, setEditing] = useState<string | null>(null)
  const [error, setError] = useState("")
  const [busy, setBusy] = useState(false)
  const [preview, setPreview] = useState<PreviewResult | null>(null)
  useEffect(() => {
    if (!open || rules) return
    apiClient.get(base).then(r => setRules(unwrap<CustomRule[]>(r))).catch(() => setError("The rules could not be loaded."))
  }, [open, rules])

  const run = async (call: () => Promise<{ data: unknown }>, after?: () => void) => {
    setBusy(true); setError("")
    try { setRules(unwrap<CustomRule[]>(await call() as { data: { data?: CustomRule[] } & CustomRule[] })); after?.() }
    catch (e: any) { setError(e?.response?.data?.message ?? "Could not save") } finally { setBusy(false) }
  }
  const close = () => { setForm(null); setEditing(null); setPreview(null) }
  const check = async () => {
    if (!form) return
    setBusy(true); setError("")
    try { setPreview(unwrap<PreviewResult>(await apiClient.post(`${base}/preview`, toRequest(form)))) }
    catch (e: any) { setError(e?.response?.data?.message ?? "Could not check the rule") } finally { setBusy(false) }
  }
  const problem = form ? formProblem(form) : null
  const atLimit = (rules?.length ?? 0) >= MAX_RULES
  const set = (patch: Partial<RuleForm>) => { if (form) { setForm({ ...form, ...patch }); setPreview(null) } }

  return (
    <div style={{ marginBottom: 12 }}>
      <button style={btn} aria-expanded={open} onClick={() => setOpen(!open)}>{open ? "Hide" : "Show"} rules of your own</button>
      {open && error && <p role="alert" style={{ fontSize: 12, color: "var(--hf-danger-text)" }}>{error}</p>}
      {open && rules && (
        <div style={{ marginTop: 8, display: "grid", gap: 8, fontSize: 13 }}>
          <div style={{ fontSize: 12, color: MUTED }}>Describe a pattern in plain conditions. It runs in every scan and raises alerts for someone to look at. It does not run code, and it does not decide anything is wrong. {limitText(rules.length)}</div>
          {rules.length === 0 && <span style={{ color: MUTED }}>No rules of your own yet.</span>}
          {rules.map(r => (
            <div key={r.id} style={{ display: "flex", justifyContent: "space-between", gap: 8, alignItems: "flex-start", padding: "4px 0", borderBottom: "1px solid var(--hf-border-subtle)", opacity: r.enabled ? 1 : 0.6 }}>
              <span><strong>{r.name}</strong> <span style={{ color: MUTED }}>({SEVERITY_LABEL[r.severity]}{r.enabled ? "" : ", switched off"})</span><div style={{ fontSize: 12, color: MUTED }}>{ruleSummary(r)}</div></span>
              {canEdit && (
                <span style={{ display: "flex", gap: 6, flexShrink: 0 }}>
                  <button style={btn} disabled={busy} onClick={() => run(() => apiClient.put(`${base}/${r.id}`, toRequest(toForm(r), !r.enabled)))}>{r.enabled ? "Switch off" : "Switch on"}</button>
                  <button style={btn} disabled={busy} onClick={() => { setEditing(r.id); setForm(toForm(r)) }}>Edit</button>
                  <button style={btn} disabled={busy} aria-label={`Remove ${r.name}`} onClick={() => { if (window.confirm("Remove this rule? Alerts it already raised are kept.")) run(() => apiClient.delete(`${base}/${r.id}`)) }}>Remove</button>
                </span>
              )}
            </div>
          ))}
          {canEdit && !form && <div><button style={btn} disabled={atLimit || busy} onClick={() => { setEditing(null); setForm(emptyForm()) }}>Add a rule</button></div>}
          {canEdit && form && (
            <div style={{ border: "1px solid var(--hf-border)", borderRadius: 8, padding: 10, display: "grid", gap: 8 }}>
              <div style={{ display: "flex", gap: 8, flexWrap: "wrap" }}>
                <label style={{ display: "grid", gap: 2, flex: 2, minWidth: 200 }}>Name<input style={field} value={form.name} onChange={e => set({ name: e.target.value })} /></label>
                <label style={{ display: "grid", gap: 2 }}>Look at
                  <select style={field} value={form.source} onChange={e => set({ source: e.target.value as RuleForm["source"], manualOnly: false })}><option value="JOURNAL">Journals</option><option value="BANK_PAYMENT">Bank payments</option></select></label>
                <label style={{ display: "grid", gap: 2 }}>Severity
                  <select style={field} value={form.severity} onChange={e => set({ severity: e.target.value as RuleForm["severity"] })}><option value="HIGH">High</option><option value="MEDIUM">Medium</option><option value="LOW">Low</option></select></label>
              </div>
              <div style={{ display: "flex", gap: 8, flexWrap: "wrap" }}>
                <label style={{ display: "grid", gap: 2 }}>Amount of at least (R)<input style={{ ...field, width: 120 }} inputMode="decimal" value={form.minAmount} onChange={e => set({ minAmount: e.target.value })} /></label>
                <label style={{ display: "grid", gap: 2 }}>and at most (R)<input style={{ ...field, width: 120 }} inputMode="decimal" value={form.maxAmount} onChange={e => set({ maxAmount: e.target.value })} /></label>
                <label style={{ display: "grid", gap: 2, flex: 1, minWidth: 160 }}>Description or reference contains<input style={field} value={form.textContains} onChange={e => set({ textContains: e.target.value })} /></label>
              </div>
              <div style={{ display: "flex", gap: 16, flexWrap: "wrap" }}>
                <label style={{ display: "flex", gap: 6 }}><input type="checkbox" checked={form.weekendOnly} onChange={e => set({ weekendOnly: e.target.checked })} />Only at a weekend</label>
                {form.source === "JOURNAL" && <label style={{ display: "flex", gap: 6 }}><input type="checkbox" checked={form.manualOnly} onChange={e => set({ manualOnly: e.target.checked })} />Manual journals only</label>}
              </div>
              <div style={{ display: "flex", gap: 8, alignItems: "center", flexWrap: "wrap" }}>
                <button style={btn} disabled={!!problem || busy} title={problem ?? undefined}
                  onClick={() => run(() => editing ? apiClient.put(`${base}/${editing}`, toRequest(form, rules.find(x => x.id === editing)?.enabled ?? true)) : apiClient.post(base, toRequest(form)), close)}>{editing ? "Save rule" : "Add rule"}</button>
                <button style={btn} disabled={!!problem || busy} title={problem ?? undefined} onClick={check}>See what it would find</button>
                <button style={btn} onClick={close}>Cancel</button>
                {problem && <span style={{ fontSize: 12, color: MUTED }}>{problem}</span>}
              </div>
              {preview && (
                <div role="status" style={{ fontSize: 12 }}>
                  <div style={{ fontWeight: 600 }}>{previewText(preview)} Nothing has been saved or filed.</div>
                  {preview.samples.map((x, i) => <div key={i} style={{ color: MUTED }}>{x.summary}</div>)}
                  {preview.matches > preview.samples.length && <div style={{ color: MUTED }}>and {preview.matches - preview.samples.length} more.</div>}
                </div>
              )}
            </div>
          )}
        </div>
      )}
    </div>
  )
}
