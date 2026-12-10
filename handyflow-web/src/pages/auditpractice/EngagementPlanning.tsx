// Materiality and risk register sections of the engagement screen.
import { useState } from "react"
import { useQuery, useMutation, useQueryClient } from "@tanstack/react-query"
import { apiClient } from "../../api/client"
import { BridgeReview, SendToClient, useBridgeRows } from "./FirmClientRequest"
import { EvidenceFileList, useEvidenceFiles } from "./EvidenceFiles"
import { ASSERTIONS, BENCHMARKS, LEVEL_LABEL, STEP_STATUS, assertionLabel, benchmarkLabel, computeMateriality, materialityProblem, money, EVIDENCE_SOURCE, PBC_ACTION, PBC_NEXT, PBC_STATUS, accountProblem, evidenceProblem, importNote, pbcMoveProblem, pbcOpen, progressLabel, riskProblem, stepProblem, suggestedLevel } from "./auditPractice.logic"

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

interface RiskEvent { riskId: string; action: string; area: string; suggestedLevel: string; finalLevel: string; overrideReason: string | null; significant: boolean; fraudRisk: boolean; at: string }
const RISK_ACTION: Record<string, string> = { ADDED: "Added", CHANGED: "Changed", REMOVED: "Removed" }

/** Every add, change and removal of a risk, newest first. Removed risks stay here with their last state. */
function RiskHistory({ id }: { id: string }) {
  const [on, setOn] = useState(false)
  const q = useQuery<RiskEvent[]>({ queryKey: ["ap-risk-history", id], enabled: on, queryFn: async () => unwrap(await apiClient.get(`${BASE}/${id}/risks/history`)) })
  const rows = Array.isArray(q.data) ? q.data : []
  return (
    <div style={{ marginTop: 8 }}>
      <button style={btn} aria-expanded={on} onClick={() => setOn(!on)}>{on ? "Hide risk history" : "Show risk history"}</button>
      {on && q.isError && <p role="alert" style={{ fontSize: 13, color: "var(--hf-danger-text)" }}>Could not load the history. Please try again.</p>}
      {on && q.data && rows.length === 0 && <p style={{ fontSize: 13, color: "var(--hf-text-muted)" }}>No changes recorded yet.</p>}
      {on && rows.map((e, i) => (
        <div key={i} style={{ padding: "4px 0", borderTop: "1px solid var(--hf-border-subtle)", fontSize: 12.5 }}>
          <strong>{RISK_ACTION[e.action] ?? e.action}</strong> {new Date(e.at).toLocaleString("en-ZA")} · {e.area} · Final {LEVEL_LABEL[e.finalLevel] ?? e.finalLevel}
          {e.finalLevel !== e.suggestedLevel && ` (suggested ${LEVEL_LABEL[e.suggestedLevel] ?? e.suggestedLevel}${e.overrideReason ? `; ${e.overrideReason}` : ""})`}
          {e.significant ? " · Significant risk" : ""}{e.fraudRisk ? " · Fraud risk" : ""}
        </div>
      ))}
    </div>
  )
}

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
      <RiskHistory id={id} />
      <p style={{ fontSize: 12, color: "var(--hf-text-muted)" }}>The suggested rating is the higher of inherent and control risk. A different final rating needs a recorded reason, and every change is kept in the history.</p>
    </section>
  )
}

interface Step { id: string; seq: number; title: string; objective: string | null; assertion: string | null; testType: string | null; riskId: string | null; riskArea: string | null; status: string; conclusion: string | null; naReason: string | null }
interface Programme { id: string; name: string; version: number; steps: Step[] }
interface Overview { programmes: Programme[]; uncoveredRisks: { riskId: string; area: string; finalLevel: string; significant: boolean }[] }

export function ProgrammeSection({ id, status, manage }: { id: string; status: string; manage: boolean }) {
  const qc = useQueryClient()
  const [error, setError] = useState<string | null>(null)
  const [pick, setPick] = useState("")
  const [edit, setEdit] = useState<{ id: string; status: string; conclusion: string; naReason: string; riskId: string } | null>(null)
  const q = useQuery<Overview>({ queryKey: ["ap-programmes", id], queryFn: async () => unwrap(await apiClient.get(`${BASE}/${id}/programmes`)) })
  const methods = useQuery<{ id: string; kind: string; name: string; publishedVersion: number | null }[]>({ queryKey: ["ap-methods"], queryFn: async () => unwrap(await apiClient.get("/api/v1/audit-practice/methodology")) ?? [] })
  const risks = useQuery<Risk[]>({ queryKey: ["ap-risks", id], queryFn: async () => unwrap(await apiClient.get(`${BASE}/${id}/risks`)) ?? [] })
  const done = () => { setError(null); setEdit(null); setPick(""); qc.invalidateQueries({ queryKey: ["ap-programmes", id] }) }
  const fail = (e: any) => setError(e?.response?.data?.message ?? "Could not save. Please try again.")
  const add = useMutation({ mutationFn: () => apiClient.post(`${BASE}/${id}/programmes`, { templateId: pick }), onSuccess: done, onError: fail })
  const drop = useMutation({ mutationFn: (pid: string) => apiClient.delete(`${BASE}/${id}/programmes/${pid}`), onSuccess: done, onError: fail })
  const save = useMutation({ mutationFn: () => apiClient.put(`${BASE}/${id}/programmes/steps/${edit!.id}`, { status: edit!.status, conclusion: edit!.conclusion.trim() || null, naReason: edit!.naReason.trim() || null, riskId: edit!.riskId || null }), onSuccess: done, onError: fail })
  const open = OPEN.includes(status)
  const available = (methods.data ?? []).filter(m => m.kind === "PROGRAMME" && m.publishedVersion)
  const o = q.data
  const problem = edit ? stepProblem(edit.status, edit.conclusion, edit.naReason) : null
  return (
    <section>
      <h3 style={h3}>Audit programme</h3>
      {error && <p role="alert" style={{ fontSize: 13, color: "var(--hf-danger-text)" }}>{error}</p>}
      {q.isError && <p role="alert" style={{ fontSize: 13, color: "var(--hf-danger-text)" }}>Could not load the programme. Please try again.</p>}
      {o && (o.programmes ?? []).length === 0 && <p style={{ fontSize: 13, color: "var(--hf-text-muted)" }}>No programme added yet.</p>}
      {o && (o.uncoveredRisks ?? []).length > 0 && (
        <p role="status" style={{ fontSize: 13 }}>High or significant risks with no programme step: {o.uncoveredRisks.map(u => u.area).join(", ")}.</p>
      )}
      {(o?.programmes ?? []).map(p => (
        <div key={p.id} style={{ marginTop: 10, fontSize: 13 }}>
          <strong>{p.name}</strong> · version {p.version} · {progressLabel(p.steps)}
          {manage && open && <> <button style={btn} onClick={() => drop.mutate(p.id)}>Remove programme</button></>}
          {p.steps.map(s => (
            <div key={s.id} style={{ padding: "6px 0", borderTop: "1px solid var(--hf-border-subtle)" }}>
              <div style={{ display: "flex", justifyContent: "space-between", gap: 12 }}>
                <span>{s.seq}. {s.title}{s.assertion ? ` · ${assertionLabel(s.assertion)}` : ""} · {STEP_STATUS[s.status]}{s.riskArea ? ` · Risk: ${s.riskArea}` : ""}
                  {s.conclusion && <div style={{ color: "var(--hf-text-secondary)" }}>Conclusion: {s.conclusion}</div>}
                  {s.naReason && <div style={{ color: "var(--hf-text-secondary)" }}>Not applicable because: {s.naReason}</div>}
                </span>
                {manage && open && <button style={btn} onClick={() => setEdit({ id: s.id, status: s.status, conclusion: s.conclusion ?? "", naReason: s.naReason ?? "", riskId: s.riskId ?? "" })}>Update step {s.seq}</button>}
              </div>
              {edit?.id === s.id && (
                <div style={{ display: "flex", gap: 6, flexWrap: "wrap", marginTop: 6, alignItems: "center" }}>
                  <select aria-label="Step status" style={inp} value={edit.status} onChange={e => setEdit({ ...edit, status: e.target.value })}>{Object.entries(STEP_STATUS).map(([k, l]) => <option key={k} value={k}>{l}</option>)}</select>
                  <select aria-label="Linked risk" style={inp} value={edit.riskId} onChange={e => setEdit({ ...edit, riskId: e.target.value })}><option value="">No linked risk</option>{(risks.data ?? []).map(r => <option key={r.id} value={r.id}>{r.area}</option>)}</select>
                  <input aria-label="Conclusion" style={{ ...inp, minWidth: 260 }} placeholder="Conclusion" value={edit.conclusion} onChange={e => setEdit({ ...edit, conclusion: e.target.value })} />
                  {edit.status === "NOT_APPLICABLE" && <input aria-label="Reason not applicable" style={{ ...inp, minWidth: 220 }} placeholder="Why it does not apply" value={edit.naReason} onChange={e => setEdit({ ...edit, naReason: e.target.value })} />}
                  <button style={btn} disabled={!!problem || save.isPending} onClick={() => save.mutate()}>Save step</button>
                  <button style={btn} onClick={() => setEdit(null)}>Cancel</button>
                </div>
              )}
            </div>
          ))}
        </div>
      ))}
      {manage && open && (
        <div style={{ marginTop: 10, display: "flex", gap: 6, flexWrap: "wrap" }}>
          <select aria-label="Programme to add" style={inp} value={pick} onChange={e => setPick(e.target.value)}><option value="">Add a published programme</option>{available.map(m => <option key={m.id} value={m.id}>{m.name} (version {m.publishedVersion})</option>)}</select>
          <button style={btn} disabled={!pick || add.isPending} onClick={() => add.mutate()}>Add programme</button>
        </div>
      )}
      <p style={{ fontSize: 12, color: "var(--hf-text-muted)" }}>A programme is copied in as it is now; later versions of the template do not change it.</p>
    </section>
  )
}

interface Account { id: string; accountCode: string; accountName: string; fsCaption: string; inScope: boolean; scopeReason: string | null; riskId: string | null; riskArea: string | null }
interface MapOverview { accounts: Account[]; captions: { caption: string; accounts: number; inScope: number }[] }

export function AccountMapSection({ id, status, manage }: { id: string; status: string; manage: boolean }) {
  const qc = useQueryClient()
  const [error, setError] = useState<string | null>(null)
  const [note, setNote] = useState<string | null>(null)
  const [paste, setPaste] = useState("")
  const [edit, setEdit] = useState<{ id: string; accountCode: string; accountName: string; fsCaption: string; inScope: boolean; scopeReason: string; riskId: string } | null>(null)
  const q = useQuery<MapOverview>({ queryKey: ["ap-accounts", id], queryFn: async () => unwrap(await apiClient.get(`${BASE}/${id}/accounts`)) })
  const risks = useQuery<Risk[]>({ queryKey: ["ap-risks", id], queryFn: async () => unwrap(await apiClient.get(`${BASE}/${id}/risks`)) ?? [] })
  const done = () => { setError(null); setEdit(null); qc.invalidateQueries({ queryKey: ["ap-accounts", id] }) }
  const fail = (e: any) => { setNote(null); setError(e?.response?.data?.message ?? "Could not save. Please try again.") }
  const imp = useMutation({ mutationFn: async () => unwrap(await apiClient.post(`${BASE}/${id}/accounts/import`, { text: paste })),
    onSuccess: (r: any) => { setPaste(""); setNote(importNote(r)); done() }, onError: fail })
  const save = useMutation({ mutationFn: () => apiClient.put(`${BASE}/${id}/accounts/${edit!.id}`, { accountCode: edit!.accountCode.trim(), accountName: edit!.accountName.trim(), fsCaption: edit!.fsCaption.trim(), inScope: edit!.inScope, scopeReason: edit!.inScope ? null : edit!.scopeReason.trim(), riskId: edit!.riskId || null }), onSuccess: done, onError: fail })
  const drop = useMutation({ mutationFn: (aid: string) => apiClient.delete(`${BASE}/${id}/accounts/${aid}`), onSuccess: done, onError: fail })
  const open = OPEN.includes(status)
  const o = q.data
  const accounts = o?.accounts ?? []
  const problem = edit ? accountProblem(edit.accountCode, edit.accountName, edit.fsCaption, edit.inScope, edit.scopeReason) : null
  return (
    <section>
      <h3 style={h3}>Accounts and statement lines</h3>
      {error && <p role="alert" style={{ fontSize: 13, color: "var(--hf-danger-text)" }}>{error}</p>}
      {note && <p role="status" style={{ fontSize: 13 }}>{note}</p>}
      {q.isError && <p role="alert" style={{ fontSize: 13, color: "var(--hf-danger-text)" }}>Could not load the accounts. Please try again.</p>}
      {o && accounts.length === 0 && <p style={{ fontSize: 13, color: "var(--hf-text-muted)" }}>No accounts mapped yet.</p>}
      {(o?.captions ?? []).map(c => (
        <div key={c.caption} style={{ marginTop: 8, fontSize: 13 }}>
          <strong>{c.caption}</strong> · {c.accounts} account{c.accounts === 1 ? "" : "s"}, {c.inScope} in scope
          {accounts.filter(a => a.fsCaption === c.caption).map(a => (
            <div key={a.id} style={{ display: "flex", justifyContent: "space-between", gap: 12, padding: "4px 0", borderTop: "1px solid var(--hf-border-subtle)" }}>
              <span>{a.accountCode} · {a.accountName}{a.riskArea ? ` · Risk: ${a.riskArea}` : ""}{!a.inScope ? ` · Out of scope: ${a.scopeReason}` : ""}</span>
              {manage && open && <span style={{ display: "flex", gap: 6 }}>
                <button style={btn} onClick={() => setEdit({ id: a.id, accountCode: a.accountCode, accountName: a.accountName, fsCaption: a.fsCaption, inScope: a.inScope, scopeReason: a.scopeReason ?? "", riskId: a.riskId ?? "" })}>Change {a.accountCode}</button>
                <button style={btn} onClick={() => drop.mutate(a.id)}>Remove {a.accountCode}</button>
              </span>}
            </div>
          ))}
        </div>
      ))}
      {edit && (
        <div style={{ display: "flex", gap: 6, flexWrap: "wrap", marginTop: 8, alignItems: "center" }}>
          <input aria-label="Account code" style={{ ...inp, width: 110 }} value={edit.accountCode} onChange={e => setEdit({ ...edit, accountCode: e.target.value })} />
          <input aria-label="Account name" style={{ ...inp, minWidth: 200 }} value={edit.accountName} onChange={e => setEdit({ ...edit, accountName: e.target.value })} />
          <input aria-label="Statement line" style={{ ...inp, minWidth: 200 }} value={edit.fsCaption} onChange={e => setEdit({ ...edit, fsCaption: e.target.value })} />
          <label style={{ fontSize: 12 }}><input type="checkbox" checked={edit.inScope} onChange={e => setEdit({ ...edit, inScope: e.target.checked })} /> In scope</label>
          {!edit.inScope && <input aria-label="Why out of scope" style={{ ...inp, minWidth: 220 }} placeholder="Why out of scope" value={edit.scopeReason} onChange={e => setEdit({ ...edit, scopeReason: e.target.value })} />}
          <select aria-label="Account risk" style={inp} value={edit.riskId} onChange={e => setEdit({ ...edit, riskId: e.target.value })}><option value="">No linked risk</option>{(risks.data ?? []).map(r => <option key={r.id} value={r.id}>{r.area}</option>)}</select>
          <button style={btn} disabled={!!problem || save.isPending} onClick={() => save.mutate()}>Save account</button>
          <button style={btn} onClick={() => setEdit(null)}>Cancel</button>
        </div>
      )}
      {manage && open && (
        <div style={{ marginTop: 10 }}>
          <textarea aria-label="Paste accounts" style={{ ...inp, width: "100%", minHeight: 80 }} placeholder={"Paste one account per line: code, name, statement line\n1000, Bank, Cash and cash equivalents"} value={paste} onChange={e => setPaste(e.target.value)} />
          <button style={btn} disabled={!paste.trim() || imp.isPending} onClick={() => imp.mutate()}>Add pasted accounts</button>
        </div>
      )}
      <p style={{ fontSize: 12, color: "var(--hf-text-muted)" }}>Codes already on the engagement are skipped, and lines that cannot be read are listed rather than guessed. Balances are not held here.</p>
    </section>
  )
}

interface Ev { id: string; pbcId: string | null; title: string; description: string | null; source: string; fileName: string | null; fileRef: string | null; receivedOn: string }
interface PbcItem { id: string; ref: string; title: string; description: string | null; fsCaption: string | null; requestedFrom: string | null; dueDate: string | null; status: string; overdue: boolean; lastNote: string | null; evidence: Ev[] }
interface PbcOverview { items: PbcItem[]; otherEvidence: Ev[]; open: number; overdue: number }

export function PbcSection({ id, status, manage }: { id: string; status: string; manage: boolean }) {
  const qc = useQueryClient()
  const [error, setError] = useState<string | null>(null)
  const [f, setF] = useState({ title: "", requestedFrom: "", dueDate: "" })
  const [move, setMove] = useState<{ itemId: string; to: string; note: string } | null>(null)
  const [ev, setEv] = useState<{ pbcId: string | null; title: string; source: string; fileName: string; fileRef: string; description: string; receivedOn: string } | null>(null)
  const q = useQuery<PbcOverview>({ queryKey: ["ap-pbc", id], queryFn: async () => unwrap(await apiClient.get(`${BASE}/${id}/pbc`)) })
  const done = () => { setError(null); setMove(null); setEv(null); qc.invalidateQueries({ queryKey: ["ap-pbc", id] }) }
  const fail = (e: any) => setError(e?.response?.data?.message ?? "Could not save. Please try again.")
  const add = useMutation({ mutationFn: () => apiClient.post(`${BASE}/${id}/pbc/items`, { title: f.title.trim(), requestedFrom: f.requestedFrom.trim() || null, dueDate: f.dueDate || null }), onSuccess: () => { setF({ title: "", requestedFrom: "", dueDate: "" }); done() }, onError: fail })
  const go = useMutation({ mutationFn: () => apiClient.post(`${BASE}/${id}/pbc/items/${move!.itemId}/status`, { status: move!.to, note: move!.note.trim() || null }), onSuccess: done, onError: fail })
  const addEv = useMutation({ mutationFn: () => apiClient.post(`${BASE}/${id}/pbc/evidence`, { pbcId: ev!.pbcId, title: ev!.title.trim(), source: ev!.source, fileName: ev!.fileName.trim() || null, fileRef: ev!.fileRef.trim() || null, description: ev!.description.trim() || null, receivedOn: ev!.receivedOn }), onSuccess: done, onError: fail })
  const rmEv = useMutation({ mutationFn: (eid: string) => apiClient.delete(`${BASE}/${id}/pbc/evidence/${eid}`), onSuccess: done, onError: fail })
  const bridge = useBridgeRows(id)
  const stored = useEvidenceFiles(id)
  const storedFiles = stored.data ?? []
  const sent = new Map((bridge.data ?? []).map(b => [b.pbcItemId, b]))
  const o = q.data
  const items = o?.items ?? []
  const open = pbcOpen(status)
  const moveItem = move ? items.find(i => i.id === move.itemId) : undefined
  const moveProblem = move ? pbcMoveProblem(move.to, move.note, moveItem?.evidence.length ?? 0) : null
  const evProblem = ev ? evidenceProblem(ev.title, ev.fileName, ev.fileRef, ev.description, ev.receivedOn) : null
  const evRow = (e: Ev) => (
    <div key={e.id}>
      <div style={{ display: "flex", justifyContent: "space-between", gap: 12, color: "var(--hf-text-secondary)" }}>
        <span>{e.title} · {EVIDENCE_SOURCE[e.source]} · {e.receivedOn}{e.fileName ? ` · ${e.fileName}` : ""}{e.fileRef ? ` · ${e.fileRef}` : ""}{e.description ? ` · ${e.description}` : ""}</span>
        {manage && open && !storedFiles.some(f => f.evidenceId === e.id) && <button style={btn} onClick={() => rmEv.mutate(e.id)}>Remove evidence {e.title}</button>}
      </div>
      <EvidenceFileList engagementId={id} evidenceId={e.id} files={storedFiles} canAttach={manage && open} />
    </div>
  )
  return (
    <section>
      <h3 style={h3}>Client requests and evidence</h3>
      {error && <p role="alert" style={{ fontSize: 13, color: "var(--hf-danger-text)" }}>{error}</p>}
      {q.isError && <p role="alert" style={{ fontSize: 13, color: "var(--hf-danger-text)" }}>Could not load the requests. Please try again.</p>}
      {o && items.length === 0 && <p style={{ fontSize: 13, color: "var(--hf-text-muted)" }}>No requests yet.</p>}
      {o && items.length > 0 && <p style={{ fontSize: 13 }}>{o.open} open, {o.overdue} overdue.</p>}
      {items.map(i => (
        <div key={i.id} style={{ padding: "8px 0", borderTop: "1px solid var(--hf-border-subtle)", fontSize: 13 }}>
          <strong>{i.ref}</strong> · {i.title} · {PBC_STATUS[i.status]}{i.overdue ? " · Overdue" : ""}{i.dueDate ? ` · due ${i.dueDate}` : ""}{i.requestedFrom ? ` · from ${i.requestedFrom}` : ""}
          {i.lastNote && <div style={{ color: "var(--hf-text-secondary)" }}>Note: {i.lastNote}</div>}
          {i.evidence.map(evRow)}
          {manage && open && (
            <div style={{ display: "flex", gap: 6, flexWrap: "wrap", marginTop: 4 }}>
              {(PBC_NEXT[i.status] ?? []).map(to => <button key={to} style={btn} onClick={() => setMove({ itemId: i.id, to, note: "" })}>{PBC_ACTION[to]} {i.ref}</button>)}
              {i.status === "REQUESTED" && !sent.has(i.id) && <SendToClient engagementId={id} itemId={i.id} reference={i.ref} />}
              <button style={btn} onClick={() => setEv({ pbcId: i.id, title: "", source: "CLIENT", fileName: "", fileRef: "", description: "", receivedOn: "" })}>Record evidence for {i.ref}</button>
            </div>
          )}
          {sent.get(i.id) && <BridgeReview engagementId={id} row={sent.get(i.id)!} manage={manage} />}
          {move?.itemId === i.id && (
            <div style={{ display: "flex", gap: 6, flexWrap: "wrap", marginTop: 4, alignItems: "center" }}>
              <input aria-label="Note" style={{ ...inp, minWidth: 260 }} placeholder="Note (needed to return or mark not available)" value={move.note} onChange={e => setMove({ ...move, note: e.target.value })} />
              <button style={btn} disabled={!!moveProblem || go.isPending} onClick={() => go.mutate()}>Confirm: {PBC_ACTION[move.to]}</button>
              <button style={btn} onClick={() => setMove(null)}>Cancel</button>
              {moveProblem && <span style={{ fontSize: 12, color: "var(--hf-text-muted)" }}>{moveProblem}</span>}
            </div>
          )}
        </div>
      ))}
      {(o?.otherEvidence ?? []).length > 0 && (
        <div style={{ marginTop: 8, fontSize: 13 }}><strong>Other evidence</strong>{o!.otherEvidence.map(evRow)}</div>
      )}
      {ev && (
        <div style={{ display: "flex", gap: 6, flexWrap: "wrap", marginTop: 8, alignItems: "center" }}>
          <input aria-label="Evidence title" style={{ ...inp, minWidth: 200 }} placeholder="Evidence" value={ev.title} onChange={e => setEv({ ...ev, title: e.target.value })} />
          <select aria-label="Evidence source" style={inp} value={ev.source} onChange={e => setEv({ ...ev, source: e.target.value })}>{Object.entries(EVIDENCE_SOURCE).map(([k, l]) => <option key={k} value={k}>{l}</option>)}</select>
          <input aria-label="File name" style={inp} placeholder="File name" value={ev.fileName} onChange={e => setEv({ ...ev, fileName: e.target.value })} />
          <input aria-label="Where it is kept" style={inp} placeholder="Where it is kept" value={ev.fileRef} onChange={e => setEv({ ...ev, fileRef: e.target.value })} />
          <input aria-label="Evidence description" style={inp} placeholder="Description" value={ev.description} onChange={e => setEv({ ...ev, description: e.target.value })} />
          <input aria-label="Date received" type="date" style={inp} value={ev.receivedOn} onChange={e => setEv({ ...ev, receivedOn: e.target.value })} />
          <button style={btn} disabled={!!evProblem || addEv.isPending} onClick={() => addEv.mutate()}>Save evidence</button>
          <button style={btn} onClick={() => setEv(null)}>Cancel</button>
        </div>
      )}
      {manage && open && (
        <div style={{ marginTop: 10, display: "flex", gap: 6, flexWrap: "wrap" }}>
          <input aria-label="Request" style={{ ...inp, minWidth: 260 }} placeholder="What do you need from the client?" value={f.title} onChange={e => setF({ ...f, title: e.target.value })} />
          <input aria-label="Requested from" style={inp} placeholder="From (name)" value={f.requestedFrom} onChange={e => setF({ ...f, requestedFrom: e.target.value })} />
          <input aria-label="Due date" type="date" style={inp} value={f.dueDate} onChange={e => setF({ ...f, dueDate: e.target.value })} />
          <button style={btn} disabled={!f.title.trim() || add.isPending} onClick={() => add.mutate()}>Add request</button>
          {!ev && <button style={btn} onClick={() => setEv({ pbcId: null, title: "", source: "FIRM", fileName: "", fileRef: "", description: "", receivedOn: "" })}>Record other evidence</button>}
        </div>
      )}
      <p style={{ fontSize: 12, color: "var(--hf-text-muted)" }}>The index records what was received. A file can be attached to an evidence item here, and each upload is kept as a new version with a SHA-256 fingerprint; evidence with a stored file cannot be removed. Files kept elsewhere are still recorded by where they are kept. A request is accepted only once evidence is recorded, and every move is kept in its history.</p>
    </section>
  )
}
