// Tie-outs: two figures from two sources, the difference, and the explanation of any difference. Plus the firm's own tick-mark legend.
import { useState } from "react"
import { useQuery, useMutation, useQueryClient } from "@tanstack/react-query"
import { apiClient } from "../../api/client"
import { TIE_STATE, tieOutProblem, tickProblem, money } from "./auditPractice.logic"

const BASE = "/api/v1/audit-practice"
const unwrap = (r: any) => r.data?.data ?? r.data
const inp: React.CSSProperties = { padding: "7px 10px", border: "1.5px solid var(--hf-border)", borderRadius: 7, fontSize: 13, background: "var(--hf-surface)", color: "var(--hf-text)" }
const btn: React.CSSProperties = { padding: "6px 12px", border: "1px solid var(--hf-border)", borderRadius: 7, background: "var(--hf-surface)", fontSize: 12, fontWeight: 600, cursor: "pointer" }
const h3: React.CSSProperties = { fontSize: 14, margin: "20px 0 6px" }

interface Row { id: string; ref: string; description: string; workpaperId: string | null; workpaperRef: string | null; labelA: string; amountA: number; labelB: string; amountB: number; difference: number; explanation: string | null; tickId: string | null; tickSymbol: string | null; state: string }
interface Overview { items: Row[]; summary: { agree: number; explained: number; unexplained: number } }
interface Tick { id: string; symbol: string; meaning: string; active: boolean }
const empty = { description: "", workpaperId: "", labelA: "", amountA: "", labelB: "", amountB: "", explanation: "", tickId: "" }

export function TieOutSection({ id, status, manage }: { id: string; status: string; manage: boolean }) {
  const qc = useQueryClient()
  const [error, setError] = useState<string | null>(null)
  const [f, setF] = useState(empty)
  const [editing, setEditing] = useState<string | null>(null)
  const [tk, setTk] = useState({ symbol: "", meaning: "" })
  const q = useQuery<Overview>({ queryKey: ["ap-tie", id], queryFn: async () => unwrap(await apiClient.get(`${BASE}/engagements/${id}/tieouts`)) })
  const ticks = useQuery<Tick[]>({ queryKey: ["ap-ticks"], queryFn: async () => unwrap(await apiClient.get(`${BASE}/tick-marks`)) })
  const wps = useQuery<{ id: string; ref: string; title: string }[]>({ queryKey: ["ap-wps", id], queryFn: async () => unwrap(await apiClient.get(`${BASE}/engagements/${id}/workpapers`)) ?? [] })
  const done = () => { setError(null); setEditing(null); setF(empty); qc.invalidateQueries({ queryKey: ["ap-tie", id] }) }
  const fail = (e: any) => setError(e?.response?.data?.message ?? "Could not save. Please try again.")
  const body = () => ({ description: f.description.trim(), workpaperId: f.workpaperId || null, labelA: f.labelA.trim(), amountA: Number(f.amountA), labelB: f.labelB.trim(), amountB: Number(f.amountB), explanation: f.explanation.trim() || null, tickId: f.tickId || null })
  const save = useMutation({ mutationFn: () => editing ? apiClient.put(`${BASE}/engagements/${id}/tieouts/${editing}`, body()) : apiClient.post(`${BASE}/engagements/${id}/tieouts`, body()), onSuccess: done, onError: fail })
  const remove = useMutation({ mutationFn: (tid: string) => apiClient.delete(`${BASE}/engagements/${id}/tieouts/${tid}`), onSuccess: done, onError: fail })
  const addTick = useMutation({ mutationFn: () => apiClient.post(`${BASE}/tick-marks`, { symbol: tk.symbol.trim(), meaning: tk.meaning.trim() }), onSuccess: () => { setTk({ symbol: "", meaning: "" }); setError(null); qc.invalidateQueries({ queryKey: ["ap-ticks"] }) }, onError: fail })
  const tickActive = useMutation({ mutationFn: (v: { id: string; active: boolean }) => apiClient.post(`${BASE}/tick-marks/${v.id}/active`, { active: v.active }), onSuccess: () => qc.invalidateQueries({ queryKey: ["ap-ticks"] }), onError: fail })
  const o = q.data
  const rows = o?.items ?? []
  const legend = Array.isArray(ticks.data) ? ticks.data : []
  const open = manage && ["PLANNING", "FIELDWORK", "REVIEW", "REPORTING"].includes(status)
  const problem = tieOutProblem(f.description, f.labelA, f.amountA, f.labelB, f.amountB)
  const diff = problem ? null : Number(f.amountA) - Number(f.amountB)
  const startEdit = (r: Row) => { setEditing(r.id); setF({ description: r.description, workpaperId: r.workpaperId ?? "", labelA: r.labelA, amountA: String(r.amountA), labelB: r.labelB, amountB: String(r.amountB), explanation: r.explanation ?? "", tickId: r.tickId ?? "" }) }
  return (
    <section>
      <h3 style={h3}>Tie-outs</h3>
      {error && <p role="alert" style={{ fontSize: 13, color: "var(--hf-danger-text)" }}>{error}</p>}
      {q.isError && <p role="alert" style={{ fontSize: 13, color: "var(--hf-danger-text)" }}>Could not load the tie-outs. Please try again.</p>}
      {o && rows.length === 0 && <p style={{ fontSize: 13, color: "var(--hf-text-muted)" }}>No tie-outs recorded.</p>}
      {o && rows.length > 0 && <div style={{ fontSize: 13, marginBottom: 6 }}>{o.summary.agree} agree, {o.summary.explained} with the difference explained, {o.summary.unexplained} with the difference not explained.</div>}
      {rows.map(r => (
        <div key={r.id} style={{ padding: "7px 0", borderTop: "1px solid var(--hf-border-subtle)", fontSize: 13 }}>
          <strong>{r.ref}</strong> · {TIE_STATE[r.state]}{r.workpaperRef ? ` · ${r.workpaperRef}` : ""}{r.tickSymbol ? ` · ${r.tickSymbol}` : ""}
          <div>{r.description}</div>
          <div style={{ color: "var(--hf-text-secondary)" }}>{r.labelA} {money(r.amountA)} against {r.labelB} {money(r.amountB)}: difference {money(r.difference)}</div>
          {r.explanation && <div style={{ color: "var(--hf-text-secondary)" }}>Explanation: {r.explanation}</div>}
          {open && <div style={{ display: "flex", gap: 6, marginTop: 3 }}><button style={btn} onClick={() => startEdit(r)}>Edit {r.ref}</button><button style={btn} onClick={() => remove.mutate(r.id)}>Remove {r.ref}</button></div>}
        </div>
      ))}
      {open && (
        <div style={{ marginTop: 10, display: "flex", gap: 6, flexWrap: "wrap" }}>
          <input aria-label="Tie-out description" style={{ ...inp, minWidth: 260 }} placeholder="What is being tied out" value={f.description} onChange={e => setF({ ...f, description: e.target.value })} />
          <input aria-label="First source" style={inp} placeholder="First source" value={f.labelA} onChange={e => setF({ ...f, labelA: e.target.value })} />
          <input aria-label="First amount" style={{ ...inp, width: 120 }} inputMode="decimal" placeholder="Amount" value={f.amountA} onChange={e => setF({ ...f, amountA: e.target.value })} />
          <input aria-label="Second source" style={inp} placeholder="Second source" value={f.labelB} onChange={e => setF({ ...f, labelB: e.target.value })} />
          <input aria-label="Second amount" style={{ ...inp, width: 120 }} inputMode="decimal" placeholder="Amount" value={f.amountB} onChange={e => setF({ ...f, amountB: e.target.value })} />
          <select aria-label="Workpaper" style={inp} value={f.workpaperId} onChange={e => setF({ ...f, workpaperId: e.target.value })}><option value="">No workpaper</option>{(wps.data ?? []).map(w => <option key={w.id} value={w.id}>{w.ref} {w.title}</option>)}</select>
          <select aria-label="Tick mark" style={inp} value={f.tickId} onChange={e => setF({ ...f, tickId: e.target.value })}><option value="">No tick mark</option>{legend.filter(t => t.active).map(t => <option key={t.id} value={t.id}>{t.symbol} {t.meaning}</option>)}</select>
          <input aria-label="Explanation of the difference" style={{ ...inp, minWidth: 300 }} placeholder="Explanation of any difference" value={f.explanation} onChange={e => setF({ ...f, explanation: e.target.value })} />
          <button style={btn} disabled={!!problem || save.isPending} onClick={() => save.mutate()}>{editing ? "Save changes" : "Add tie-out"}</button>
          {editing && <button style={btn} onClick={() => { setEditing(null); setF(empty) }}>Cancel entry</button>}
          {diff !== null && <span style={{ fontSize: 12, color: "var(--hf-text-muted)" }}>Difference {money(diff)}</span>}
          {problem && f.description.trim() && <span style={{ fontSize: 12, color: "var(--hf-text-muted)" }}>{problem}</span>}
        </div>
      )}
      <details style={{ marginTop: 10 }}>
        <summary style={{ fontSize: 13, cursor: "pointer" }}>Firm tick marks ({legend.filter(t => t.active).length})</summary>
        {legend.length === 0 && <p style={{ fontSize: 13, color: "var(--hf-text-muted)" }}>No tick marks yet. The firm writes its own legend.</p>}
        {legend.map(t => (
          <div key={t.id} style={{ fontSize: 13, padding: "3px 0", opacity: t.active ? 1 : 0.6 }}>
            <strong>{t.symbol}</strong> {t.meaning}{t.active ? "" : " (switched off)"}
            {manage && <button style={{ ...btn, marginLeft: 8 }} onClick={() => tickActive.mutate({ id: t.id, active: !t.active })}>{t.active ? `Switch off ${t.symbol}` : `Switch on ${t.symbol}`}</button>}
          </div>))}
        {manage && (
          <div style={{ display: "flex", gap: 6, marginTop: 6, flexWrap: "wrap" }}>
            <input aria-label="Tick symbol" style={{ ...inp, width: 80 }} placeholder="Symbol" value={tk.symbol} onChange={e => setTk({ ...tk, symbol: e.target.value })} />
            <input aria-label="Tick meaning" style={{ ...inp, minWidth: 300 }} placeholder="What it means" value={tk.meaning} onChange={e => setTk({ ...tk, meaning: e.target.value })} />
            <button style={btn} disabled={!!tickProblem(tk.symbol, tk.meaning) || addTick.isPending} onClick={() => addTick.mutate()}>Add tick mark</button>
          </div>)}
        <p style={{ fontSize: 12, color: "var(--hf-text-muted)" }}>A tick mark's symbol and meaning cannot be changed once added, because work may rely on it: switch it off and add a new one.</p>
      </details>
      <p style={{ fontSize: 12, color: "var(--hf-text-muted)" }}>A tie-out sets two figures side by side and keeps your explanation of any difference. It does not decide whether a difference matters. A tie-out on a locked workpaper cannot be changed.</p>
    </section>
  )
}
