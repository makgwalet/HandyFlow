// The combined assurance map, under the audit universe: who gives assurance over each area. It records what people say and does not judge it.

import { useState } from "react"
import { useQuery, useMutation, useQueryClient } from "@tanstack/react-query"
import { apiClient } from "../../api/client"
import { usePermissions } from "../../hooks/usePermission"
import { Panel } from "./auditUi"
import { type AssuranceMap, LINES, flagText, lineLabel, linesText, orderAreas, providerProblem, providerText, summaryText } from "./assurance.logic"

const unwrap = <T,>(r: { data: { data?: T } & T }) => (r.data?.data ?? r.data) as T
const errorOf = (e: any, fallback: string) => e?.response?.data?.message ?? fallback
const base = "/api/v1/internal-audit/assurance"
const btn: React.CSSProperties = { padding: "3px 10px", borderRadius: 6, border: "1px solid var(--hf-border)", background: "var(--hf-surface)", fontSize: 12, fontWeight: 600, cursor: "pointer", color: "var(--hf-text-muted)" }
const field: React.CSSProperties = { padding: "4px 8px", fontSize: 12, borderRadius: 6, border: "1px solid var(--hf-border)", background: "var(--hf-surface)", color: "var(--hf-text)" }
const today = () => { const d = new Date(); return `${d.getFullYear()}-${String(d.getMonth() + 1).padStart(2, "0")}-${String(d.getDate()).padStart(2, "0")}` }
const empty = { line: "FIRST", provider: "", activity: "", lastDone: "", every: "" }

export function AssurancePanel() {
  const qc = useQueryClient()
  const canEdit = usePermissions(["AUDIT_MANAGE", "AUDIT_UNIVERSE_MANAGE"])
  const [error, setError] = useState("")
  const [adding, setAdding] = useState<string | null>(null)
  const [form, setForm] = useState(empty)
  const q = useQuery<AssuranceMap>({ queryKey: ["ia-assurance"], queryFn: async () => unwrap<AssuranceMap>(await apiClient.get(base)), retry: false })
  const done = (m: AssuranceMap) => { qc.setQueryData(["ia-assurance"], m); setError(""); setAdding(null); setForm(empty) }
  const add = useMutation({
    mutationFn: (areaId: string) => apiClient.post(base, { universeEntryId: areaId, line: form.line, provider: form.provider.trim(), activity: form.activity.trim(), lastDone: form.lastDone || null, everyMonths: form.every.trim() ? Number(form.every) : null }).then(r => unwrap<AssuranceMap>(r)),
    onSuccess: done, onError: (e: any) => setError(errorOf(e, "Could not add the provider")),
  })
  const remove = useMutation({ mutationFn: (id: string) => apiClient.delete(`${base}/${id}`).then(r => unwrap<AssuranceMap>(r)), onSuccess: done, onError: (e: any) => setError(errorOf(e, "Could not remove the provider")) })

  // Extras stay out of the way when they cannot be loaded.
  if (q.isLoading || q.isError || !q.data || q.data.areas.length === 0) return null
  const m = q.data
  const problem = providerProblem(form.line, form.provider, form.activity, form.lastDone, form.every, today())
  return (
    <Panel title="Combined assurance">
      <p role="status" style={{ margin: "0 0 6px", fontSize: 12, color: summaryText(m) === "Nothing to look at." ? "var(--hf-text-muted)" : "var(--hf-warning-text-strong)" }}>{summaryText(m)}</p>
      {error && <p role="alert" style={{ margin: "0 0 6px", fontSize: 12, color: "var(--hf-danger-text)" }}>{error}</p>}
      <div style={{ display: "grid", gap: 8 }}>
        {orderAreas(m.areas).map(a => (
          <div key={a.universeEntryId} style={{ fontSize: 12, padding: "6px 0", borderBottom: "1px solid var(--hf-border-subtle)" }}>
            <div><strong>{a.name}</strong> <span style={{ color: "var(--hf-text-faint)" }}>({a.risk ? a.risk.toLowerCase() : "unrated"}) · lines: {linesText(a.lines)}</span>
              {a.flags.length > 0 && <span style={{ color: "var(--hf-warning-text-strong)" }}> · {a.flags.map(flagText).join("; ")}</span>}</div>
            {a.providers.map(p => (
              <div key={p.id} style={{ color: "var(--hf-text-muted)", marginLeft: 10 }}>
                {providerText(p)}
                {canEdit && <button aria-label={`Remove ${p.provider} from ${a.name}`} style={{ ...btn, padding: "1px 6px", marginLeft: 6, fontSize: 11 }} disabled={remove.isPending} onClick={() => remove.mutate(p.id)}>Remove</button>}
              </div>
            ))}
            {canEdit && adding !== a.universeEntryId && <button style={{ ...btn, marginTop: 4 }} onClick={() => { setAdding(a.universeEntryId); setForm(empty); setError("") }}>List a provider</button>}
            {canEdit && adding === a.universeEntryId && (
              <div style={{ display: "flex", gap: 6, flexWrap: "wrap", alignItems: "center", marginTop: 6 }}>
                <select aria-label="Line" style={field} value={form.line} onChange={e => setForm({ ...form, line: e.target.value })}>{LINES.map(l => <option key={l} value={l}>{lineLabel(l)}</option>)}</select>
                <input aria-label="Who gives the assurance" placeholder="Who" style={{ ...field, width: 150 }} value={form.provider} onChange={e => setForm({ ...form, provider: e.target.value })} />
                <input aria-label="What they do" placeholder="What they do" maxLength={300} style={{ ...field, flex: 1, minWidth: 180 }} value={form.activity} onChange={e => setForm({ ...form, activity: e.target.value })} />
                <input aria-label="Last done" type="date" max={today()} style={field} value={form.lastDone} onChange={e => setForm({ ...form, lastDone: e.target.value })} />
                <input aria-label="Every how many months" placeholder="Every (months)" inputMode="numeric" style={{ ...field, width: 110 }} value={form.every} onChange={e => setForm({ ...form, every: e.target.value })} />
                <button style={btn} disabled={!!problem || add.isPending} title={problem ?? undefined} onClick={() => add.mutate(a.universeEntryId)}>Add</button>
                <button style={btn} onClick={() => { setAdding(null); setForm(empty) }}>Cancel</button>
              </div>
            )}
          </div>
        ))}
      </div>
      <p style={{ margin: "8px 0 0", fontSize: 11, color: "var(--hf-text-faint)" }}>{m.notice}</p>
    </Panel>
  )
}
