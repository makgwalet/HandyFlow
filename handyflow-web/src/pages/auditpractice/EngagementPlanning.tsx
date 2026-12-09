// Materiality and risk register sections of the engagement screen.
import { useState } from "react"
import { useQuery, useMutation, useQueryClient } from "@tanstack/react-query"
import { apiClient } from "../../api/client"
import { ASSERTIONS, BENCHMARKS, LEVEL_LABEL, assertionLabel, benchmarkLabel, computeMateriality, materialityProblem, money, riskProblem, suggestedLevel } from "./auditPractice.logic"

const BASE = "/api/v1/audit-practice/engagements"
const unwrap = (r: any) => r.data?.data ?? r.data
const inp: React.CSSProperties = { padding: "7px 10px", border: "1.5px solid var(--hf-border)", borderRadius: 7, fontSize: 13, background: "var(--hf-surface)", color: "var(--hf-text)" }
const btn: React.CSSProperties = { padding: "6px 12px", border: "1px solid var(--hf-border)", borderRadius: 7, background: "var(--hf-surface)", fontSize: 12, fontWeight: 600, cursor: "pointer" }
const h3: React.CSSProperties = { fontSize: 14, margin: "20px 0 6px" }
const OPEN = ["PLANNING", "FIELDWORK", "REVIEW"]

interface Mat { id: string; version: number; benchmark: string; benchmarkAmount: number; benchmarkPct: number; overall: number; performancePct: number; performance: number; trivialPct: number; trivial: number; rationale: string; approvedBy: string | null }
interface Risk { id: string; area: string; assertion: string | null; inherentRisk: string; controlRisk: string; suggestedLevel: string; finalLevel: string; overrideReason: string | null; significant: boolean; fraudRisk: boolean; response: string | null }

export function MaterialitySection({ id, status, manage }: { id: string; status: string; manage: boolean }) {
  const qc = useQueryClient()
  const [error, setError] = useState<string | null>(null)
  const [f, setF] = useState({ benchmark: "REVENUE", amount: "", bench: "", perf: "", trivial: "", rationale: "" })
  const q = useQuery<Mat[]>({ queryKey: ["ap-materiality", id], queryFn: async () => unwrap(await apiClient.get(`${BASE}/${id}/materiality`)) ?? [] })
  const done = () => { setError(null); qc.invalidateQueries({ queryKey: ["ap-materiality", id] }) }
  const fail = (e: any) => setError(e?.response?.data?.message ?? "Could not save. Please try again.")
  const save = useMutation({ mutationFn: () => apiClient.post(`${BASE}/${id}/materiality`, { benchmark: f.benchmark, benchmarkAmount: Number(f.amount), benchmarkPct: Number(f.bench), performancePct: Number(f.perf), trivialPct: Number(f.trivial), rationale: f.rationale.trim() }), onSuccess: () => { setF({ ...f, rationale: "" }); done() }, onError: fail })
  const approve = useMutation({ mutationFn: (vid: string) => apiClient.post(`${BASE}/${id}/materiality/${vid}/approve`, {}), onSuccess: done, onError: fail })
  const rows = q.data ?? []
  const open = OPEN.includes(status)
  const problem = materialityProblem(Number(f.amount), Number(f.bench), Number(f.perf), Number(f.trivial), f.rationale)
  const preview = !problem ? computeMateriality(Number(f.amount), Number(f.bench), Number(f.perf), Number(f.trivial)) : null
  return (
    <section>
      <h3 style={h3}>Materiality</h3>
      {error && <p role="alert" style={{ fontSize: 13, color: "var(--hf-danger-text)" }}>{error}</p>}
      {q.isError && <p role="alert" style={{ fontSize: 13, color: "var(--hf-danger-text)" }}>Could not load materiality. Please try again.</p>}
      {q.data && rows.length === 0 && <p style={{ fontSize: 13, color: "var(--hf-text-muted)" }}>No materiality recorded yet.</p>}
      {rows.map((m, i) => (
        <div key={m.id} style={{ padding: "8px 0", borderTop: "1px solid var(--hf-border-subtle)", fontSize: 13 }}>
          <strong>Version {m.version}{i === 0 ? " (in force)" : ""}</strong> · {benchmarkLabel(m.benchmark)} {money(m.benchmarkAmount)} at {m.benchmarkPct}%
          <div>Overall {money(m.overall)} · Performance {money(m.performance)} ({m.performancePct}%) · Clearly trivial {money(m.trivial)} ({m.trivialPct}%)</div>
          <div style={{ color: "var(--hf-text-secondary)" }}>{m.rationale}</div>
          <div style={{ color: "var(--hf-text-muted)" }}>{m.approvedBy ? "Approved" : "Not approved yet"}
            {manage && open && !m.approvedBy && <> <button style={btn} disabled={approve.isPending} onClick={() => approve.mutate(m.id)}>Approve (a second person)</button></>}
          </div>
        </div>
      ))}
      {manage && open && (
        <div style={{ marginTop: 8, display: "flex", gap: 6, flexWrap: "wrap", alignItems: "center" }}>
          <select aria-label="Benchmark" style={inp} value={f.benchmark} onChange={e => setF({ ...f, benchmark: e.target.value })}>{BENCHMARKS.map(b => <option key={b.value} value={b.value}>{b.label}</option>)}</select>
          <input aria-label="Benchmark amount" style={{ ...inp, width: 150 }} inputMode="decimal" placeholder="Benchmark amount" value={f.amount} onChange={e => setF({ ...f, amount: e.target.value })} />
          <input aria-label="Benchmark percentage" style={{ ...inp, width: 90 }} inputMode="decimal" placeholder="Benchmark %" value={f.bench} onChange={e => setF({ ...f, bench: e.target.value })} />
          <input aria-label="Performance percentage" style={{ ...inp, width: 110 }} inputMode="decimal" placeholder="Performance %" value={f.perf} onChange={e => setF({ ...f, perf: e.target.value })} />
          <input aria-label="Clearly trivial percentage" style={{ ...inp, width: 110 }} inputMode="decimal" placeholder="Trivial %" value={f.trivial} onChange={e => setF({ ...f, trivial: e.target.value })} />
          <input aria-label="Rationale" style={{ ...inp, minWidth: 260 }} placeholder="Why these choices" value={f.rationale} onChange={e => setF({ ...f, rationale: e.target.value })} />
          <button style={btn} disabled={!!problem || save.isPending} onClick={() => save.mutate()}>{rows.length ? "Record a new version" : "Record materiality"}</button>
          {preview && <span style={{ fontSize: 12, color: "var(--hf-text-muted)" }}>Overall {money(preview.overall)} · performance {money(preview.performance)} · trivial {money(preview.trivial)}</span>}
        </div>
      )}
      <p style={{ fontSize: 12, color: "var(--hf-text-muted)" }}>You choose the percentages; nothing is suggested. A recorded version is never edited: a change is a new version.</p>
    </section>
  )
}

const blankRisk = { area: "", assertion: "", inherent: "MEDIUM", control: "MEDIUM", finalLevel: "", reason: "", significant: false, fraud: false, response: "" }

export function RiskSection({ id, status, manage }: { id: string; status: string; manage: boolean }) {
  const qc = useQueryClient()
  const [error, setError] = useState<string | null>(null)
  const [f, setF] = useState(blankRisk)
  const [editing, setEditing] = useState<string | null>(null)
  const q = useQuery<Risk[]>({ queryKey: ["ap-risks", id], queryFn: async () => unwrap(await apiClient.get(`${BASE}/${id}/risks`)) ?? [] })
  const done = () => { setError(null); setF(blankRisk); setEditing(null); qc.invalidateQueries({ queryKey: ["ap-risks", id] }) }
  const fail = (e: any) => setError(e?.response?.data?.message ?? "Could not save. Please try again.")
  const body = () => ({ area: f.area.trim(), assertion: f.assertion || null, inherentRisk: f.inherent, controlRisk: f.control, finalLevel: f.finalLevel || null, overrideReason: f.reason.trim() || null, significant: f.significant, fraudRisk: f.fraud, response: f.response.trim() || null })
  const save = useMutation({ mutationFn: () => editing ? apiClient.put(`${BASE}/${id}/risks/${editing}`, body()) : apiClient.post(`${BASE}/${id}/risks`, body()), onSuccess: done, onError: fail })
  const drop = useMutation({ mutationFn: (rid: string) => apiClient.delete(`${BASE}/${id}/risks/${rid}`), onSuccess: done, onError: fail })
  const rows = q.data ?? []
  const open = OPEN.includes(status)
  const suggested = suggestedLevel(f.inherent, f.control)
  const problem = riskProblem(f.area, f.inherent, f.control, f.finalLevel, f.reason)
  const differs = !!f.finalLevel && f.finalLevel !== suggested
  const edit = (r: Risk) => { setEditing(r.id); setF({ area: r.area, assertion: r.assertion ?? "", inherent: r.inherentRisk, control: r.controlRisk, finalLevel: r.finalLevel, reason: r.overrideReason ?? "", significant: r.significant, fraud: r.fraudRisk, response: r.response ?? "" }) }
  return (
    <section>
      <h3 style={h3}>Risk assessment</h3>
      {error && <p role="alert" style={{ fontSize: 13, color: "var(--hf-danger-text)" }}>{error}</p>}
      {q.isError && <p role="alert" style={{ fontSize: 13, color: "var(--hf-danger-text)" }}>Could not load the risks. Please try again.</p>}
      {q.data && rows.length === 0 && <p style={{ fontSize: 13, color: "var(--hf-text-muted)" }}>No risks recorded yet.</p>}
      {rows.map(r => (
        <div key={r.id} style={{ display: "flex", justifyContent: "space-between", gap: 12, padding: "8px 0", borderTop: "1px solid var(--hf-border-subtle)", fontSize: 13 }}>
          <span>
            <strong>{r.area}</strong>{r.assertion ? ` · ${assertionLabel(r.assertion)}` : ""} · Inherent {LEVEL_LABEL[r.inherentRisk]} · Control {LEVEL_LABEL[r.controlRisk]} · <strong>{LEVEL_LABEL[r.finalLevel]}</strong>
            {r.significant ? " · Significant risk" : ""}{r.fraudRisk ? " · Fraud risk" : ""}
            {r.finalLevel !== r.suggestedLevel && <div style={{ color: "var(--hf-text-secondary)" }}>Suggested {LEVEL_LABEL[r.suggestedLevel]}; changed because: {r.overrideReason}</div>}
            {r.response && <div style={{ color: "var(--hf-text-secondary)" }}>Planned response: {r.response}</div>}
          </span>
          {manage && open && <span style={{ display: "flex", gap: 6 }}><button style={btn} onClick={() => edit(r)}>Change</button><button style={btn} onClick={() => drop.mutate(r.id)}>Remove</button></span>}
        </div>
      ))}
      {manage && open && (
        <div style={{ marginTop: 8, display: "flex", gap: 6, flexWrap: "wrap", alignItems: "center" }}>
          <input aria-label="Risk area" style={{ ...inp, minWidth: 200 }} placeholder="Area or account" value={f.area} onChange={e => setF({ ...f, area: e.target.value })} />
          <select aria-label="Risk assertion" style={inp} value={f.assertion} onChange={e => setF({ ...f, assertion: e.target.value })}><option value="">Assertion</option>{ASSERTIONS.map(a => <option key={a.value} value={a.value}>{a.label}</option>)}</select>
          <select aria-label="Inherent risk" style={inp} value={f.inherent} onChange={e => setF({ ...f, inherent: e.target.value })}>{Object.entries(LEVEL_LABEL).map(([k, l]) => <option key={k} value={k}>Inherent {l}</option>)}</select>
          <select aria-label="Control risk" style={inp} value={f.control} onChange={e => setF({ ...f, control: e.target.value })}>{Object.entries(LEVEL_LABEL).map(([k, l]) => <option key={k} value={k}>Control {l}</option>)}</select>
          <select aria-label="Final rating" style={inp} value={f.finalLevel} onChange={e => setF({ ...f, finalLevel: e.target.value })}><option value="">Final: as suggested ({LEVEL_LABEL[suggested]})</option>{Object.entries(LEVEL_LABEL).map(([k, l]) => <option key={k} value={k}>Final {l}</option>)}</select>
          {differs && <input aria-label="Reason for the different rating" style={{ ...inp, minWidth: 260 }} placeholder="Why the rating differs" value={f.reason} onChange={e => setF({ ...f, reason: e.target.value })} />}
          <label style={{ fontSize: 12 }}><input type="checkbox" checked={f.significant} onChange={e => setF({ ...f, significant: e.target.checked })} /> Significant risk</label>
          <label style={{ fontSize: 12 }}><input type="checkbox" checked={f.fraud} onChange={e => setF({ ...f, fraud: e.target.checked })} /> Fraud risk</label>
          <input aria-label="Planned response" style={{ ...inp, minWidth: 220 }} placeholder="Planned response (optional)" value={f.response} onChange={e => setF({ ...f, response: e.target.value })} />
          <button style={btn} disabled={!!problem || save.isPending} onClick={() => save.mutate()}>{editing ? "Save change" : "Add risk"}</button>
          {editing && <button style={btn} onClick={() => { setEditing(null); setF(blankRisk) }}>Cancel</button>}
        </div>
      )}
      <p style={{ fontSize: 12, color: "var(--hf-text-muted)" }}>The suggested rating is the higher of inherent and control risk. A different final rating needs a recorded reason, and every change is kept in the history.</p>
    </section>
  )
}
