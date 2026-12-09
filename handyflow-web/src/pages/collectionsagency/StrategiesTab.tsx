// Agency strategies: an administrator writes them; collectors see the next step for each open account and mark it done.
// A strategy never sends anything to a debtor and never changes an account. Days are counted from the placement date.
import { useState } from "react"
import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query"
import { apiClient } from "../../api/client"
import { usePermission } from "../../hooks/usePermission"
import { ACTION_LABEL, DECISION_LABEL, emptyStrategy, formFromStrategy, segmentText, strategyProblem, strategyRequest, toDo, type StrategyForm, type Suggestion } from "./strategies.logic"

const BASE = "/api/v1/collections-agency/strategies"
const unwrap = (r: any) => r.data?.data ?? r.data
const errorOf = (e: any) => e?.response?.data?.message ?? "Something went wrong. Please try again."
const fmtR = (n: number) => `R ${Number(n).toLocaleString("en-ZA", { minimumFractionDigits: 2, maximumFractionDigits: 2 })}`
const card: React.CSSProperties = { background: "var(--hf-surface)", border: "1px solid var(--hf-border)", borderRadius: 12, padding: 16, marginBottom: 14 }
const btn: React.CSSProperties = { padding: "6px 12px", border: "1px solid var(--hf-border)", borderRadius: 7, background: "var(--hf-surface)", fontSize: 12, fontWeight: 600, cursor: "pointer" }
const inp: React.CSSProperties = { padding: "6px 8px", border: "1.5px solid var(--hf-border)", borderRadius: 8, fontSize: 12, background: "var(--hf-surface)", color: "var(--hf-text)", boxSizing: "border-box" }

export default function CollAgencyStrategiesTab() {
  const qc = useQueryClient()
  const isAdmin = usePermission("COLLECTIONSAGENCY_ADMIN")
  const canManage = usePermission("COLLECTIONSAGENCY_MANAGE") || isAdmin
  const [form, setForm] = useState<StrategyForm | null>(null)
  const [editing, setEditing] = useState<string | null>(null)
  const [mine, setMine] = useState(false)
  const [showAll, setShowAll] = useState(false)
  const [error, setError] = useState<string | null>(null)

  const { data: list = [] } = useQuery<any[]>({ queryKey: ["ca-strategies"], queryFn: async () => unwrap(await apiClient.get(BASE)) ?? [] })
  const sug = useQuery<{ rows: Suggestion[]; total: number; truncated: boolean; hasCollectorProfile: boolean }>({
    queryKey: ["ca-strategy-suggestions", mine, list.map(s => `${s.id}${s.active}`).join()],
    queryFn: async () => unwrap(await apiClient.get(`${BASE}/suggestions`, { params: { mine } })),
    enabled: list.some(s => s.active),
  })
  const refresh = () => { qc.invalidateQueries({ queryKey: ["ca-strategies"] }); qc.invalidateQueries({ queryKey: ["ca-strategy-suggestions"] }) }
  const fail = (e: any) => setError(errorOf(e))
  const save = useMutation({ mutationFn: () => editing ? apiClient.put(`${BASE}/${editing}`, strategyRequest(form!)) : apiClient.post(BASE, strategyRequest(form!)), onSuccess: () => { setError(null); setForm(null); setEditing(null); refresh() }, onError: fail })
  const toggle = useMutation({ mutationFn: (v: { id: string; active: boolean }) => apiClient.post(`${BASE}/${v.id}/active`, { active: v.active }), onSuccess: () => { setError(null); refresh() }, onError: fail })
  const done = useMutation({ mutationFn: (s: Suggestion) => apiClient.post(`${BASE}/accounts/${s.accountId}/steps/${s.stepId}/done`), onSuccess: () => { setError(null); refresh() }, onError: e => { fail(e); refresh() } })
  const problem = form ? strategyProblem(form) : null
  const set = (p: Partial<StrategyForm>) => setForm(f => ({ ...f!, ...p }))
  const setStep = (i: number, p: any) => setForm(f => ({ ...f!, steps: f!.steps.map((s, k) => k === i ? { ...s, ...p } : s) }))
  const rows = sug.data?.rows ?? []
  const shown = showAll ? rows : toDo(rows)

  return (
    <div>
      <h2 style={{ marginTop: 0 }}>Strategies</h2>
      <p style={{ fontSize: 13, color: "var(--hf-text-secondary)", marginTop: 0 }}>
        A strategy suggests what to do and when, by balance and days since the account was placed. Collectors see the next step for each account and mark it done. A strategy never sends anything to a debtor and never changes an account, and it leaves alone accounts that are disputed, have an open promise to pay, or were contacted recently.
      </p>
      {error && <div role="alert" style={{ ...card, fontSize: 13, color: "var(--hf-danger-text, #b91c1c)" }}>{error}</div>}

      {list.some(s => s.active) && (
        <div style={card}>
          <div style={{ display: "flex", justifyContent: "space-between", alignItems: "center", gap: 8, flexWrap: "wrap" }}>
            <h3 style={{ margin: 0 }}>Next steps</h3>
            <span style={{ fontSize: 12 }}>
              <label><input type="checkbox" checked={mine} onChange={e => setMine(e.target.checked)} /> Only my accounts</label>{" "}
              <label style={{ marginLeft: 10 }}><input type="checkbox" checked={showAll} onChange={e => setShowAll(e.target.checked)} /> Show accounts with nothing to do</label>
            </span>
          </div>
          {sug.isLoading && <p style={{ fontSize: 13 }}>Working it out…</p>}
          {sug.data && mine && !sug.data.hasCollectorProfile && <p style={{ fontSize: 13 }}>Your user is not linked to a collector, so no accounts are yours. Link it on the Collectors tab.</p>}
          {sug.data && shown.length === 0 && <p style={{ fontSize: 13 }}>No step is due.</p>}
          {shown.length > 0 && (
            <table style={{ width: "100%", borderCollapse: "collapse", fontSize: 12, marginTop: 8 }}>
              <thead><tr style={{ textAlign: "left", color: "var(--hf-text-secondary)" }}><th>Account</th><th>Balance</th><th>Days</th><th>Strategy</th><th>Result</th><th /></tr></thead>
              <tbody>{shown.map(r => (
                <tr key={r.accountId} style={{ borderTop: "1px solid var(--hf-border)", verticalAlign: "top" }}>
                  <td style={{ padding: "5px 6px 5px 0" }}>{r.debtorName}{r.accountReference ? ` (${r.accountReference})` : ""}</td><td>{fmtR(r.balance)}</td><td>{r.daysSincePlaced}</td><td>{r.strategyName ?? "–"}</td>
                  <td><b>{DECISION_LABEL[r.decision]}</b>{r.title ? `: ${r.title}` : ""}{r.reason ? <div style={{ color: "var(--hf-text-secondary)" }}>{r.reason}</div> : null}</td>
                  <td>{r.decision === "SUGGEST" && canManage && <button style={btn} disabled={done.isPending} onClick={() => done.mutate(r)}>Done</button>}</td></tr>))}</tbody>
            </table>
          )}
          {sug.data?.truncated && <p style={{ fontSize: 12, color: "var(--hf-text-secondary)" }}>Showing the first {rows.length} of {sug.data.total} accounts.</p>}
        </div>
      )}

      <h3>Strategy definitions</h3>
      {list.length === 0 && <div style={card}>No strategies yet. Nothing is suggested until an administrator adds one.</div>}
      {list.map(s => (
        <div key={s.id} style={{ ...card, opacity: s.active ? 1 : 0.6 }}>
          <div style={{ display: "flex", justifyContent: "space-between", gap: 8, flexWrap: "wrap" }}>
            <span><b>{s.name}</b> <span style={{ fontSize: 12, color: "var(--hf-text-secondary)" }}>order {s.priority} · {segmentText(s)}{s.active ? "" : " · switched off"}</span></span>
            {isAdmin && <span>
              <button style={btn} onClick={() => { setForm(formFromStrategy(s)); setEditing(s.id) }}>Edit</button>
              <button style={{ ...btn, marginLeft: 6 }} onClick={() => toggle.mutate({ id: s.id, active: !s.active })}>{s.active ? "Switch off" : "Switch on"}</button>
            </span>}
          </div>
          {s.description && <div style={{ fontSize: 12, margin: "4px 0" }}>{s.description}</div>}
          <ol style={{ margin: "6px 0 0", paddingLeft: 20, fontSize: 13 }}>
            {s.steps.map((x: any) => <li key={x.id}>Day {x.afterDays}: {ACTION_LABEL[x.action]}{x.instruction ? `, ${x.instruction}` : ""}</li>)}
          </ol>
        </div>
      ))}

      {isAdmin && !form && <button style={btn} onClick={() => { setForm(emptyStrategy()); setEditing(null) }}>New strategy</button>}
      {form && (
        <div style={card}>
          <div style={{ display: "flex", gap: 10, flexWrap: "wrap", alignItems: "flex-end" }}>
            <label style={{ fontSize: 11 }}>Name<br /><input aria-label="Strategy name" value={form.name} onChange={e => set({ name: e.target.value })} style={{ ...inp, width: 220 }} /></label>
            <label style={{ fontSize: 11 }}>Order (1 is first)<br /><input aria-label="Order" value={form.priority} onChange={e => set({ priority: e.target.value })} style={{ ...inp, width: 70 }} /></label>
            <label style={{ fontSize: 11 }}>Balance from (R)<br /><input aria-label="Balance from" value={form.minBalance} onChange={e => set({ minBalance: e.target.value })} style={{ ...inp, width: 100 }} /></label>
            <label style={{ fontSize: 11 }}>Balance up to (R)<br /><input aria-label="Balance up to" value={form.maxBalance} onChange={e => set({ maxBalance: e.target.value })} style={{ ...inp, width: 100 }} /></label>
            <label style={{ fontSize: 11 }}>Days since placement from<br /><input aria-label="Days from" value={form.minDays} onChange={e => set({ minDays: e.target.value })} style={{ ...inp, width: 80 }} /></label>
            <label style={{ fontSize: 11 }}>Days since placement up to<br /><input aria-label="Days up to" value={form.maxDays} onChange={e => set({ maxDays: e.target.value })} style={{ ...inp, width: 80 }} /></label>
            <label style={{ fontSize: 11 }}>Wait after contact (days)<br /><input aria-label="Wait days" value={form.quietDays} onChange={e => set({ quietDays: e.target.value })} style={{ ...inp, width: 70 }} /></label>
          </div>
          <label style={{ fontSize: 11, display: "block", marginTop: 8 }}>Note (optional)<br /><input aria-label="Strategy note" value={form.description} onChange={e => set({ description: e.target.value })} style={{ ...inp, width: 420 }} /></label>
          <h4 style={{ margin: "12px 0 6px" }}>Steps</h4>
          {form.steps.map((s, i) => (
            <div key={i} style={{ display: "flex", gap: 6, flexWrap: "wrap", marginBottom: 6, alignItems: "center" }}>
              <span style={{ fontSize: 12 }}>After</span>
              <input aria-label={`Step ${i + 1} day`} value={s.afterDays} onChange={e => setStep(i, { afterDays: e.target.value })} style={{ ...inp, width: 60 }} />
              <span style={{ fontSize: 12 }}>days since placement:</span>
              <select aria-label={`Step ${i + 1} action`} value={s.action} onChange={e => setStep(i, { action: e.target.value })} style={inp}>
                {Object.entries(ACTION_LABEL).map(([k, v]) => <option key={k} value={k}>{v}</option>)}</select>
              <input aria-label={`Step ${i + 1} instruction`} placeholder="What to say or do (optional)" value={s.instruction} onChange={e => setStep(i, { instruction: e.target.value })} style={{ ...inp, width: 260 }} />
              <button style={btn} onClick={() => set({ steps: form.steps.filter((_, k) => k !== i) })}>Remove</button>
            </div>
          ))}
          <button style={btn} onClick={() => set({ steps: [...form.steps, { afterDays: "", action: "CALL", instruction: "" }] })}>Add a step</button>
          {problem && <div style={{ fontSize: 12, color: "var(--hf-danger-text, #b91c1c)", marginTop: 8 }}>{problem}</div>}
          <div style={{ display: "flex", gap: 6, marginTop: 10 }}>
            <button style={btn} disabled={!!problem || save.isPending} onClick={() => save.mutate()}>Save</button>
            <button style={btn} onClick={() => { setForm(null); setEditing(null) }}>Cancel</button>
          </div>
        </div>
      )}
    </div>
  )
}
