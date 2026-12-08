// The multi-year audit strategy, on the Plans page: pick or start a strategy, say which areas are to be covered in which year, and see the annual plans checked against it.

import { useState } from "react"
import { useQuery, useMutation, useQueryClient } from "@tanstack/react-query"
import { apiClient } from "../../api/client"
import { usePermissions } from "../../hooks/usePermission"
import { Panel } from "./auditUi"
import { type StrategyDetail, type StrategyRow, cellState, createProblem, flagText, isDraft, orderAreas, statusLabel, summaryText, yearsOf } from "./strategy.logic"

const unwrap = <T,>(r: { data: { data?: T } & T }) => (r.data?.data ?? r.data) as T
const errorOf = (e: any, fallback: string) => e?.response?.data?.message ?? fallback
const base = "/api/v1/internal-audit/strategy"
const btn: React.CSSProperties = { padding: "3px 10px", borderRadius: 6, border: "1px solid var(--hf-border)", background: "var(--hf-surface)", fontSize: 12, fontWeight: 600, cursor: "pointer", color: "var(--hf-text-muted)" }
const field: React.CSSProperties = { padding: "4px 8px", fontSize: 12, borderRadius: 6, border: "1px solid var(--hf-border)", background: "var(--hf-surface)", color: "var(--hf-text)" }
const cell: React.CSSProperties = { padding: "4px 8px", fontSize: 12, borderBottom: "1px solid var(--hf-border-subtle)", textAlign: "left", verticalAlign: "top" }

export function StrategyPanel() {
  const qc = useQueryClient()
  const canEdit = usePermissions(["AUDIT_MANAGE", "AUDIT_ADMIN", "AUDIT_HEAD_APPROVE"])
  const canApprove = usePermissions(["AUDIT_ADMIN", "AUDIT_HEAD_APPROVE"])
  const thisYear = new Date().getFullYear()
  const [openId, setOpenId] = useState("")
  const [error, setError] = useState("")
  const [form, setForm] = useState({ name: "", start: String(thisYear), end: String(thisYear + 2), objectives: "" })
  const list = useQuery<StrategyRow[]>({ queryKey: ["ia-strategies"], queryFn: async () => unwrap<StrategyRow[]>(await apiClient.get(base)), retry: false })
  const detail = useQuery<StrategyDetail>({ queryKey: ["ia-strategy", openId], enabled: !!openId, queryFn: async () => unwrap<StrategyDetail>(await apiClient.get(`${base}/${openId}`)) })
  const done = (d: StrategyDetail) => { qc.setQueryData(["ia-strategy", d.strategy.id], d); qc.invalidateQueries({ queryKey: ["ia-strategies"] }); setOpenId(d.strategy.id); setError("") }
  const fail = (fallback: string) => (e: any) => setError(errorOf(e, fallback))
  const create = useMutation({ mutationFn: () => apiClient.post(base, { name: form.name.trim(), startYear: Number(form.start), endYear: Number(form.end), objectives: form.objectives.trim() || null }).then(r => unwrap<StrategyDetail>(r)), onSuccess: d => { done(d); setForm({ ...form, name: "", objectives: "" }) }, onError: fail("Could not start the strategy") })
  const toggle = useMutation({
    mutationFn: (p: { areaId: string; year: number; on: boolean }) => (p.on
      ? apiClient.delete(`${base}/${openId}/coverage/${p.areaId}/${p.year}`)
      : apiClient.put(`${base}/${openId}/coverage/${p.areaId}/${p.year}`, {})).then(r => unwrap<StrategyDetail>(r)),
    onSuccess: done, onError: fail("Could not change the strategy"),
  })
  const approve = useMutation({ mutationFn: () => apiClient.post(`${base}/${openId}/approve`, {}).then(r => unwrap<StrategyDetail>(r)), onSuccess: done, onError: fail("Could not approve the strategy") })

  // Extras stay out of the way when they cannot be loaded.
  if (list.isLoading || list.isError || !list.data) return null
  const d = detail.data
  const problem = createProblem(form.name, Number(form.start), Number(form.end))
  return (
    <Panel title="Multi-year strategy">
      {error && <p role="alert" style={{ margin: "0 0 6px", fontSize: 12, color: "var(--hf-danger-text)" }}>{error}</p>}
      <div style={{ display: "flex", gap: 6, alignItems: "center", flexWrap: "wrap", marginBottom: 8 }}>
        <select aria-label="Strategy" style={field} value={openId} onChange={e => { setOpenId(e.target.value); setError("") }}>
          <option value="">{list.data.length === 0 ? "No strategy yet" : "Choose a strategy…"}</option>
          {list.data.map(s => <option key={s.id} value={s.id}>{s.name} ({s.startYear} to {s.endYear}, {statusLabel(s.status).toLowerCase()})</option>)}
        </select>
      </div>
      {canEdit && (
        <div style={{ display: "flex", gap: 6, flexWrap: "wrap", alignItems: "center", marginBottom: 8 }}>
          <input aria-label="Strategy name" placeholder="New strategy name" style={{ ...field, minWidth: 200 }} value={form.name} onChange={e => setForm({ ...form, name: e.target.value })} />
          <input aria-label="First year" inputMode="numeric" style={{ ...field, width: 70 }} value={form.start} onChange={e => setForm({ ...form, start: e.target.value })} />
          <input aria-label="Last year" inputMode="numeric" style={{ ...field, width: 70 }} value={form.end} onChange={e => setForm({ ...form, end: e.target.value })} />
          <input aria-label="Objectives" placeholder="Objectives (optional)" maxLength={2000} style={{ ...field, flex: 1, minWidth: 180 }} value={form.objectives} onChange={e => setForm({ ...form, objectives: e.target.value })} />
          <button style={btn} disabled={!!problem || create.isPending} title={problem ?? undefined} onClick={() => create.mutate()}>Start a strategy</button>
        </div>
      )}
      {openId && detail.isLoading && <p style={{ fontSize: 12 }}>Loading…</p>}
      {openId && detail.isError && <p role="alert" style={{ fontSize: 12, color: "var(--hf-danger-text)" }}>The strategy could not be loaded.</p>}
      {d && (
        <div style={{ display: "grid", gap: 8 }}>
          <div style={{ fontSize: 12 }}>
            <strong>{d.strategy.name}</strong> · {d.strategy.startYear} to {d.strategy.endYear} · {statusLabel(d.strategy.status)}{d.strategy.approvedBy ? ` by ${d.strategy.approvedBy}` : ""}
            {d.strategy.objectives && <div style={{ color: "var(--hf-text-muted)" }}>{d.strategy.objectives}</div>}
          </div>
          <p role="status" style={{ margin: 0, fontSize: 12, color: d.summary.highRiskNotInStrategy + d.summary.missedYears > 0 ? "var(--hf-warning-text-strong)" : "var(--hf-text-muted)" }}>{summaryText(d)}</p>
          <div style={{ overflowX: "auto" }}>
            <table style={{ borderCollapse: "collapse", width: "100%" }}>
              <thead><tr><th style={cell}>Audit area</th><th style={cell}>Risk</th>{yearsOf(d.strategy).map(y => <th key={y} style={cell}>{y}</th>)}<th style={cell}>To look at</th></tr></thead>
              <tbody>
                {orderAreas(d.areas).map(a => (
                  <tr key={a.universeEntryId}>
                    <td style={cell}>{a.name}</td>
                    <td style={cell}>{a.risk ? a.risk.toLowerCase() : "unrated"}</td>
                    {yearsOf(d.strategy).map(y => {
                      const c = cellState(a, y)
                      const label = `${c.inStrategy ? "In strategy" : "Not in strategy"}${c.planned ? ", in the annual plan" : ""}`
                      return (
                        <td key={y} style={cell}>
                          {canEdit && isDraft(d.strategy)
                            ? <button style={{ ...btn, padding: "1px 8px" }} aria-label={`${a.name} ${y}: ${label}`} aria-pressed={c.inStrategy} disabled={toggle.isPending} onClick={() => toggle.mutate({ areaId: a.universeEntryId, year: y, on: c.inStrategy })}>{c.inStrategy ? "Yes" : "–"}{c.planned ? " ·P" : ""}</button>
                            : <span title={label}>{c.inStrategy ? "Yes" : "–"}{c.planned ? " ·P" : ""}</span>}
                        </td>
                      )
                    })}
                    <td style={cell}>{a.flags.map(flagText).join("; ")}</td>
                  </tr>
                ))}
              </tbody>
            </table>
          </div>
          <p style={{ margin: 0, fontSize: 11, color: "var(--hf-text-faint)" }}>Yes means the strategy intends to cover the area that year. P means the annual plan has an entry for it. {d.notice}</p>
          {canApprove && isDraft(d.strategy) && <div><button style={btn} disabled={approve.isPending} onClick={() => { if (window.confirm("Approve this strategy? It cannot be changed afterwards.")) approve.mutate() }}>Approve strategy</button></div>}
        </div>
      )}
    </Panel>
  )
}
