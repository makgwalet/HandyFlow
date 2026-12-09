// Risk register and control library: risks per audit area, the controls that cover them, and risks with no active control.

import { useState } from "react"
import { useQuery, useMutation, useQueryClient } from "@tanstack/react-query"
import { apiClient } from "../../api/client"
import { usePermissions } from "../../hooks/usePermission"
import { Plus, AlertTriangle } from "lucide-react"
import { type UniverseEntry, type UserOption, type RiskRow, type ControlRow, type ControlTestRow, lbl, inp, cancelBtn, submitBtn, modalOverlay, modalBox } from "./auditShared"
import { RiskBadge } from "./RiskBadge"
import { RiskAcceptances } from "./RiskAcceptances"
import {
  RISK_CATEGORIES, CONTROL_TYPES, CONTROL_NATURES, CONTROL_FREQUENCIES, SCALE, SCALE_LABELS, labelOf, ratingOf, riskPayload, coverLabel,
  TEST_TYPES, TEST_RESULTS, testStatusLabel, testProblem, testPayload,
  acceptanceProblem, acceptanceBody, acceptedLabel, statusChoices, latestAcceptDate,
} from "./riskRegister.logic"

const emptyRisk = { universeEntryId: "", title: "", description: "", category: "OPERATIONAL", ownerId: "", likelihood: 3, impact: 3, residualLikelihood: "", residualImpact: "", status: "OPEN" }
const emptyControl = { title: "", description: "", controlType: "PREVENTIVE", nature: "MANUAL", frequency: "MONTHLY", ownerId: "", status: "ACTIVE" }
const todayIso = () => new Date().toISOString().slice(0, 10)
const emptyTest = () => ({ testType: "OPERATING", result: "EFFECTIVE", testedOn: todayIso(), sampleSize: "", exceptionsFound: "", notes: "" })
const tabBtn = (on: boolean): React.CSSProperties => ({ padding: "7px 16px", borderRadius: 8, border: "1px solid var(--hf-border)", fontSize: 13, fontWeight: 600, cursor: "pointer",
  background: on ? "var(--hf-primary)" : "var(--hf-surface)", color: on ? "var(--hf-text-on-solid)" : "var(--hf-text-muted)" })

export function RisksSection({ universe, users }: { universe: UniverseEntry[]; users: UserOption[] }) {
  const qc = useQueryClient()
  const canManage = usePermissions(["AUDIT_MANAGE", "AUDIT_RISK_REGISTER_MANAGE"])
  const [tab, setTab] = useState<"risks" | "controls">("risks")
  const [error, setError] = useState("")
  const [areaFilter, setAreaFilter] = useState("")
  const [riskForm, setRiskForm] = useState<RiskRow | "new" | null>(null)
  const [rf, setRf] = useState(emptyRisk)
  const [controlForm, setControlForm] = useState<ControlRow | "new" | null>(null)
  const [cf, setCf] = useState(emptyControl)
  const [expanded, setExpanded] = useState<string | null>(null)
  const [pick, setPick] = useState("")
  const [accepting, setAccepting] = useState<RiskRow | null>(null)
  const [af, setAf] = useState({ reason: "", until: "" })
  const acceptProblem = accepting ? acceptanceProblem(accepting.status, af.reason, af.until, todayIso()) : null
  const requestAcceptance = useMutation({
    mutationFn: () => apiClient.post(`/api/v1/internal-audit/risks/${accepting!.id}/acceptances`, acceptanceBody(af)),
    onSuccess: () => { qc.invalidateQueries({ queryKey: ["ia-risk-acceptances-pending"] }); setAccepting(null); setAf({ reason: "", until: "" }); setError("") }, onError: (e: any) => fail(e),
  })
  const [testing, setTesting] = useState<ControlRow | null>(null)
  const [tf, setTf] = useState(emptyTest())
  const testsQ = useQuery<ControlTestRow[]>({
    queryKey: ["ia-control-tests", testing?.id], enabled: !!testing,
    queryFn: async () => (await apiClient.get(`/api/v1/internal-audit/controls/${testing!.id}/tests`)).data,
  })
  const testProblemText = testProblem(tf, todayIso())
  const recordTest = useMutation({
    mutationFn: () => apiClient.post(`/api/v1/internal-audit/controls/${testing!.id}/tests`, testPayload(tf)),
    onSuccess: () => { refresh(); qc.invalidateQueries({ queryKey: ["ia-control-tests", testing?.id] }); setTf(emptyTest()); setError("") }, onError: (e: any) => fail(e),
  })

  const risksQ = useQuery<RiskRow[]>({ queryKey: ["ia-risks"], queryFn: async () => (await apiClient.get("/api/v1/internal-audit/risks")).data })
  const controlsQ = useQuery<ControlRow[]>({ queryKey: ["ia-controls"], queryFn: async () => (await apiClient.get("/api/v1/internal-audit/controls")).data })
  const risks = (risksQ.data ?? []).filter(r => !areaFilter || r.universeEntryId === areaFilter)
  const controls = controlsQ.data ?? []
  const unmitigated = (risksQ.data ?? []).filter(r => r.unmitigated).length
  const areaName = (id?: string | null) => universe.find(u => u.id === id)?.name ?? ""
  const userName = (id?: string | null) => { const u = users.find(x => x.id === id); return u ? `${u.firstName} ${u.lastName}` : "" }
  const fail = (e: any) => setError(e.response?.data?.message ?? "Failed to save")
  const refresh = () => { qc.invalidateQueries({ queryKey: ["ia-risks"] }); qc.invalidateQueries({ queryKey: ["ia-controls"] }) }

  const saveRisk = useMutation({
    mutationFn: () => riskForm === "new" ? apiClient.post("/api/v1/internal-audit/risks", riskPayload(rf)) : apiClient.put(`/api/v1/internal-audit/risks/${(riskForm as RiskRow).id}`, riskPayload(rf)),
    onSuccess: () => { refresh(); setRiskForm(null); setError("") }, onError: fail,
  })
  const saveControl = useMutation({
    mutationFn: () => {
      const body = { ...cf, description: cf.description || null, ownerId: cf.ownerId || null }
      return controlForm === "new" ? apiClient.post("/api/v1/internal-audit/controls", body) : apiClient.put(`/api/v1/internal-audit/controls/${(controlForm as ControlRow).id}`, body)
    },
    onSuccess: () => { refresh(); setControlForm(null); setError("") }, onError: fail,
  })
  const link = useMutation({
    mutationFn: (v: { riskId: string; controlId: string; coverage: string }) => apiClient.put(`/api/v1/internal-audit/risks/${v.riskId}/controls/${v.controlId}`, { coverage: v.coverage }),
    onSuccess: () => { refresh(); setPick(""); setError("") }, onError: fail,
  })
  const unlink = useMutation({
    mutationFn: (v: { riskId: string; controlId: string }) => apiClient.delete(`/api/v1/internal-audit/risks/${v.riskId}/controls/${v.controlId}`),
    onSuccess: () => { refresh(); setError("") }, onError: fail,
  })

  const openRisk = (r: RiskRow | "new") => {
    setRf(r === "new" ? emptyRisk : { universeEntryId: r.universeEntryId ?? "", title: r.title, description: r.description ?? "", category: r.category, ownerId: r.ownerId ?? "", likelihood: r.likelihood, impact: r.impact,
      residualLikelihood: r.residualLikelihood ? String(r.residualLikelihood) : "", residualImpact: r.residualImpact ? String(r.residualImpact) : "", status: r.status })
    setRiskForm(r); setError("")
  }
  const openControl = (c: ControlRow | "new") => {
    setCf(c === "new" ? emptyControl : { title: c.title, description: c.description ?? "", controlType: c.controlType, nature: c.nature, frequency: c.frequency, ownerId: c.ownerId ?? "", status: c.status })
    setControlForm(c); setError("")
  }
  const ownerSelect = (id: string, value: string, set: (v: string) => void) => (
    <select id={id} value={value} onChange={e => set(e.target.value)} style={inp}>
      <option value="">Not set</option>
      {users.map(u => <option key={u.id} value={u.id}>{u.firstName} {u.lastName}</option>)}
    </select>
  )

  return (
    <div>
      <div style={{ display: "flex", justifyContent: "space-between", alignItems: "center", gap: 10, marginBottom: 12, flexWrap: "wrap" }}>
        <div style={{ display: "flex", gap: 8 }}>
          <button style={tabBtn(tab === "risks")} onClick={() => setTab("risks")}>Risks ({risksQ.data?.length ?? 0})</button>
          <button style={tabBtn(tab === "controls")} onClick={() => setTab("controls")}>Controls ({controls.length})</button>
        </div>
        {canManage && (
          <button onClick={() => tab === "risks" ? openRisk("new") : openControl("new")} style={{ display: "flex", alignItems: "center", gap: 6, padding: "8px 16px", background: "var(--hf-primary)", color: "var(--hf-text-on-solid)", border: "none", borderRadius: 8, fontSize: 13, fontWeight: 600, cursor: "pointer" }}>
            <Plus size={14} /> {tab === "risks" ? "New risk" : "New control"}
          </button>
        )}
      </div>
      {error && <div role="alert" style={{ padding: "10px 14px", background: "var(--hf-danger-soft)", border: "1px solid var(--hf-danger-border)", borderRadius: 8, color: "var(--hf-danger-text)", fontSize: 13, marginBottom: 14 }}>{error}</div>}

      {tab === "risks" && (
        <>
          <RiskAcceptances />
          {unmitigated > 0 && (
            <div style={{ display: "flex", alignItems: "center", gap: 8, padding: "10px 14px", background: "var(--hf-warning-soft)", borderRadius: 8, color: "var(--hf-warning-text-strong)", fontSize: 13, marginBottom: 12 }}>
              <AlertTriangle size={15} /> {unmitigated === 1 ? "1 open risk rated high or critical has no active control." : `${unmitigated} open risks rated high or critical have no active control.`}
            </div>
          )}
          <div style={{ marginBottom: 12, maxWidth: 320 }}>
            <label htmlFor="ia-risk-area" style={lbl}>Audit area</label>
            <select id="ia-risk-area" value={areaFilter} onChange={e => setAreaFilter(e.target.value)} style={inp}>
              <option value="">All areas</option>
              {universe.map(u => <option key={u.id} value={u.id}>{u.name}</option>)}
            </select>
          </div>
          {risksQ.isError ? <div role="alert" style={{ color: "var(--hf-danger-text)", fontSize: 13 }}>The risk register could not be loaded. Refresh the page.</div>
            : risksQ.isLoading ? <div style={{ padding: 30, textAlign: "center", color: "var(--hf-text-faint)" }}>Loading…</div>
            : risks.length === 0 ? <div style={{ padding: "40px 20px", textAlign: "center", color: "var(--hf-text-faint)", background: "var(--hf-surface)", border: "1px solid var(--hf-border)", borderRadius: 12 }}>No risks recorded yet.</div>
            : (
              <div style={{ display: "flex", flexDirection: "column", gap: 8 }}>
                {risks.map(r => (
                  <div key={r.id} style={{ background: "var(--hf-surface)", border: "1px solid var(--hf-border)", borderRadius: 10, padding: "12px 16px", opacity: r.status === "CLOSED" ? 0.6 : 1 }}>
                    <div style={{ display: "flex", justifyContent: "space-between", alignItems: "center", gap: 10 }}>
                      <div style={{ minWidth: 0 }}>
                        <div style={{ fontWeight: 700, fontSize: 14, color: "var(--hf-text)" }}>{r.title}</div>
                        <div style={{ fontSize: 12, color: "var(--hf-text-faint)" }}>
                          {labelOf(RISK_CATEGORIES, r.category)}{areaName(r.universeEntryId) ? ` · ${areaName(r.universeEntryId)}` : ""}{userName(r.ownerId) ? ` · Owner: ${userName(r.ownerId)}` : ""} · {r.status.charAt(0) + r.status.slice(1).toLowerCase()}
                        </div>
                        {acceptedLabel(r.status, r.acceptedUntil) && <div style={{ fontSize: 12, color: "var(--hf-warning-text-strong)" }}>{acceptedLabel(r.status, r.acceptedUntil)}</div>}
                      </div>
                      <div style={{ display: "flex", alignItems: "center", gap: 8, flexShrink: 0 }}>
                        <span style={{ fontSize: 11, color: "var(--hf-text-faint)" }}>Inherent</span><RiskBadge level={r.inherentRating} />
                        <span style={{ fontSize: 11, color: "var(--hf-text-faint)" }}>Residual</span><RiskBadge level={r.residualRating} />
                        <button onClick={() => setExpanded(expanded === r.id ? null : r.id)} style={{ padding: "5px 10px", borderRadius: 7, border: `1px solid ${r.unmitigated ? "var(--hf-warning-text-strong)" : "var(--hf-border)"}`, background: "var(--hf-surface)", color: r.unmitigated ? "var(--hf-warning-text-strong)" : "var(--hf-text-muted)", fontSize: 12, fontWeight: 600, cursor: "pointer" }}>
                          {coverLabel(r.activeControlCount, r.unmitigated)}
                        </button>
                        {canManage && r.status === "OPEN" && <button onClick={() => { setAccepting(r); setAf({ reason: "", until: "" }); setError("") }} style={{ padding: "5px 10px", borderRadius: 7, border: "1px solid var(--hf-border)", background: "var(--hf-surface)", color: "var(--hf-text-muted)", fontSize: 12, fontWeight: 600, cursor: "pointer" }}>Accept risk</button>}
                        {canManage && <button onClick={() => openRisk(r)} style={{ padding: "5px 10px", borderRadius: 7, border: "1px solid var(--hf-border)", background: "var(--hf-surface)", color: "var(--hf-text-muted)", fontSize: 12, fontWeight: 600, cursor: "pointer" }}>Edit</button>}
                      </div>
                    </div>
                    {expanded === r.id && (
                      <div style={{ marginTop: 12, paddingTop: 12, borderTop: "1px solid var(--hf-border-subtle)" }}>
                        {r.description && <p style={{ fontSize: 13, color: "var(--hf-text-muted)", margin: "0 0 10px" }}>{r.description}</p>}
                        {r.controlsUnproven && <p role="note" style={{ fontSize: 12, fontWeight: 600, color: "var(--hf-warning-text-strong)", margin: "0 0 10px" }}>None of the linked controls has been shown to work. Test them on the Controls tab.</p>}
                        {r.controls.length === 0 ? <p style={{ fontSize: 12, color: "var(--hf-text-faint)" }}>No controls linked.</p> : r.controls.map(c => (
                          <div key={c.controlId} style={{ display: "flex", justifyContent: "space-between", alignItems: "center", padding: "6px 0", fontSize: 13 }}>
                            <span>{c.title} <span style={{ color: "var(--hf-text-faint)" }}>· {c.coverage === "FULL" ? "Full cover" : "Partial cover"}{c.status === "RETIRED" ? " · Retired" : ""}{c.lastTestResult ? ` · Last test: ${labelOf(TEST_RESULTS, c.lastTestResult).toLowerCase()}` : ""}</span></span>
                            {canManage && <button onClick={() => unlink.mutate({ riskId: r.id, controlId: c.controlId })} style={{ ...cancelBtn, padding: "4px 10px", fontSize: 12 }}>Unlink</button>}
                          </div>
                        ))}
                        {canManage && (
                          <div style={{ display: "flex", gap: 8, marginTop: 8 }}>
                            <select aria-label="Control to link" value={pick} onChange={e => setPick(e.target.value)} style={{ ...inp, flex: 1 }}>
                              <option value="">Link a control…</option>
                              {controls.filter(c => c.status === "ACTIVE" && !r.controls.some(l => l.controlId === c.id)).map(c => <option key={c.id} value={c.id}>{c.title}</option>)}
                            </select>
                            <button disabled={!pick || link.isPending} onClick={() => link.mutate({ riskId: r.id, controlId: pick, coverage: "FULL" })} style={submitBtn}>Link</button>
                          </div>
                        )}
                      </div>
                    )}
                  </div>
                ))}
              </div>
            )}
        </>
      )}

      {tab === "controls" && (
        controlsQ.isError ? <div role="alert" style={{ color: "var(--hf-danger-text)", fontSize: 13 }}>The control library could not be loaded. Refresh the page.</div>
          : controls.length === 0 ? <div style={{ padding: "40px 20px", textAlign: "center", color: "var(--hf-text-faint)", background: "var(--hf-surface)", border: "1px solid var(--hf-border)", borderRadius: 12 }}>No controls recorded yet.</div>
          : (
            <div style={{ display: "flex", flexDirection: "column", gap: 8 }}>
              {controls.map(c => (
                <div key={c.id} style={{ display: "flex", justifyContent: "space-between", alignItems: "center", background: "var(--hf-surface)", border: "1px solid var(--hf-border)", borderRadius: 10, padding: "12px 16px", opacity: c.status === "RETIRED" ? 0.6 : 1 }}>
                  <div>
                    <div style={{ fontWeight: 700, fontSize: 14, color: "var(--hf-text)" }}>{c.title}{c.status === "RETIRED" ? " (retired)" : ""}</div>
                    <div style={{ fontSize: 12, color: "var(--hf-text-faint)" }}>
                      {labelOf(CONTROL_TYPES, c.controlType)} · {labelOf(CONTROL_NATURES, c.nature)} · {labelOf(CONTROL_FREQUENCIES, c.frequency)}{userName(c.ownerId) ? ` · Owner: ${userName(c.ownerId)}` : ""} · {c.riskCount === 1 ? "covers 1 risk" : `covers ${c.riskCount} risks`}
                    </div>
                    <div style={{ fontSize: 12, color: c.testStatus === "INEFFECTIVE" || c.lastTestResult === "INEFFECTIVE" ? "var(--hf-danger-text)" : c.testStatus === "CURRENT" ? "var(--hf-text-muted)" : "var(--hf-warning-text-strong)" }}>
                      {testStatusLabel(c.testStatus, c.lastTestedOn, c.lastTestResult)}
                    </div>
                  </div>
                  <div style={{ display: "flex", gap: 6 }}>
                    <button onClick={() => { setTesting(c); setTf(emptyTest()); setError("") }} style={{ padding: "5px 10px", borderRadius: 7, border: "1px solid var(--hf-border)", background: "var(--hf-surface)", color: "var(--hf-text-muted)", fontSize: 12, fontWeight: 600, cursor: "pointer" }}>Tests{c.testCount ? ` (${c.testCount})` : ""}</button>
                  {canManage && <button onClick={() => openControl(c)} style={{ padding: "5px 10px", borderRadius: 7, border: "1px solid var(--hf-border)", background: "var(--hf-surface)", color: "var(--hf-text-muted)", fontSize: 12, fontWeight: 600, cursor: "pointer" }}>Edit</button>}
                  </div>
                </div>
              ))}
            </div>
          )
      )}

      {accepting && (
        <div style={modalOverlay}>
          <div role="dialog" aria-modal="true" aria-label={`Accept the risk ${accepting.title}`} style={modalBox}>
            <h3 style={{ margin: "0 0 6px", fontSize: 16, fontWeight: 700, color: "var(--hf-text)" }}>Accept the risk: {accepting.title}</h3>
            <div style={{ fontSize: 12, color: "var(--hf-text-faint)", marginBottom: 14 }}>The risk stays open until a different approver, who is not the risk owner, accepts it. When the end date passes it returns to open.</div>
            <div style={{ marginBottom: 12 }}><label htmlFor="ia-ac-d" style={lbl}>Accepted until *</label>
              <input id="ia-ac-d" type="date" min={todayIso()} max={latestAcceptDate(todayIso())} value={af.until} onChange={e => setAf(f => ({ ...f, until: e.target.value }))} style={inp} /></div>
            <div style={{ marginBottom: 8 }}><label htmlFor="ia-ac-r" style={lbl}>Why is accepting it reasonable? *</label>
              <textarea id="ia-ac-r" rows={4} maxLength={500} value={af.reason} onChange={e => setAf(f => ({ ...f, reason: e.target.value }))} style={{ ...inp, resize: "vertical" as const }} placeholder="20 to 500 characters" /></div>
            {acceptProblem && af.reason.length > 0 && <div style={{ fontSize: 12, color: "var(--hf-text-faint)", marginBottom: 8 }}>{acceptProblem}</div>}
            {error && <div role="alert" style={{ color: "var(--hf-danger-text)", fontSize: 13, marginBottom: 10 }}>{error}</div>}
            <div style={{ display: "flex", justifyContent: "flex-end", gap: 10 }}>
              <button onClick={() => setAccepting(null)} style={cancelBtn}>Cancel</button>
              <button disabled={!!acceptProblem || requestAcceptance.isPending} onClick={() => requestAcceptance.mutate()} style={submitBtn}>Ask for approval</button>
            </div>
          </div>
        </div>
      )}

      {testing && (
        <div style={modalOverlay}>
          <div role="dialog" aria-modal="true" aria-label={`Tests of ${testing.title}`} style={{ ...modalBox, width: 560 }}>
            <h3 style={{ margin: "0 0 4px", fontSize: 16, fontWeight: 700, color: "var(--hf-text)" }}>Tests of {testing.title}</h3>
            <div style={{ fontSize: 12, color: "var(--hf-text-faint)", marginBottom: 14 }}>Tests are a permanent record: they can be added to, not changed or removed.</div>
            {testsQ.isError ? <div role="alert" style={{ color: "var(--hf-danger-text)", fontSize: 13 }}>The test history could not be loaded.</div>
              : testsQ.isLoading ? <div style={{ color: "var(--hf-text-faint)", fontSize: 13 }}>Loading…</div>
              : (testsQ.data ?? []).length === 0 ? <div style={{ color: "var(--hf-text-faint)", fontSize: 13, marginBottom: 6 }}>Never tested.</div>
              : (testsQ.data ?? []).map(t => (
                <div key={t.id} style={{ padding: "8px 0", borderBottom: "1px solid var(--hf-border-subtle)", fontSize: 13 }}>
                  <div><strong>{labelOf(TEST_RESULTS, t.result)}</strong> · {labelOf(TEST_TYPES, t.testType)} test · {t.testedOn}{t.sampleSize != null ? ` · ${t.exceptionsFound ?? 0} exception(s) in ${t.sampleSize}` : ""}{userName(t.testedBy) ? ` · ${userName(t.testedBy)}` : ""}</div>
                  {t.notes && <div style={{ color: "var(--hf-text-muted)", fontSize: 12 }}>{t.notes}</div>}
                </div>
              ))}
            {canManage && testing.status === "ACTIVE" && (
              <div style={{ marginTop: 16 }}>
                <div style={{ display: "flex", gap: 12, marginBottom: 12 }}>
                  <div style={{ flex: 1 }}><label htmlFor="ia-tt-y" style={lbl}>Type of test</label>
                    <select id="ia-tt-y" value={tf.testType} onChange={e => setTf(f => ({ ...f, testType: e.target.value }))} style={inp}>{TEST_TYPES.map(t => <option key={t.value} value={t.value}>{t.label}</option>)}</select></div>
                  <div style={{ flex: 1 }}><label htmlFor="ia-tt-r" style={lbl}>Result</label>
                    <select id="ia-tt-r" value={tf.result} onChange={e => setTf(f => ({ ...f, result: e.target.value }))} style={inp}>{TEST_RESULTS.map(t => <option key={t.value} value={t.value}>{t.label}</option>)}</select></div>
                  <div style={{ flex: 1 }}><label htmlFor="ia-tt-d" style={lbl}>Date tested</label>
                    <input id="ia-tt-d" type="date" max={todayIso()} value={tf.testedOn} onChange={e => setTf(f => ({ ...f, testedOn: e.target.value }))} style={inp} /></div>
                </div>
                <div style={{ display: "flex", gap: 12, marginBottom: 12 }}>
                  <div style={{ flex: 1 }}><label htmlFor="ia-tt-s" style={lbl}>Sample size</label>
                    <input id="ia-tt-s" type="number" min={0} value={tf.sampleSize} onChange={e => setTf(f => ({ ...f, sampleSize: e.target.value }))} style={inp} /></div>
                  <div style={{ flex: 1 }}><label htmlFor="ia-tt-x" style={lbl}>Exceptions found</label>
                    <input id="ia-tt-x" type="number" min={0} value={tf.exceptionsFound} onChange={e => setTf(f => ({ ...f, exceptionsFound: e.target.value }))} style={inp} /></div>
                </div>
                <div style={{ marginBottom: 8 }}><label htmlFor="ia-tt-n" style={lbl}>Notes{tf.result !== "EFFECTIVE" ? " *" : ""}</label>
                  <textarea id="ia-tt-n" rows={3} value={tf.notes} onChange={e => setTf(f => ({ ...f, notes: e.target.value }))} style={{ ...inp, resize: "vertical" as const }} /></div>
                {testProblemText && <div style={{ fontSize: 12, color: "var(--hf-text-faint)", marginBottom: 8 }}>{testProblemText}</div>}
              </div>
            )}
            {error && <div role="alert" style={{ color: "var(--hf-danger-text)", fontSize: 13, marginBottom: 10 }}>{error}</div>}
            <div style={{ display: "flex", justifyContent: "flex-end", gap: 10 }}>
              <button onClick={() => setTesting(null)} style={cancelBtn}>Close</button>
              {canManage && testing.status === "ACTIVE" && <button disabled={!!testProblemText || recordTest.isPending} onClick={() => recordTest.mutate()} style={submitBtn}>Record test</button>}
            </div>
          </div>
        </div>
      )}

      {riskForm && (
        <div style={modalOverlay}>
          <div role="dialog" aria-modal="true" style={modalBox}>
            <h3 style={{ margin: "0 0 18px", fontSize: 16, fontWeight: 700, color: "var(--hf-text)" }}>{riskForm === "new" ? "New risk" : "Edit risk"}</h3>
            <div style={{ marginBottom: 14 }}><label htmlFor="ia-rk-t" style={lbl}>Title *</label><input id="ia-rk-t" value={rf.title} onChange={e => setRf(f => ({ ...f, title: e.target.value }))} style={inp} /></div>
            <div style={{ marginBottom: 14 }}><label htmlFor="ia-rk-d" style={lbl}>Description</label><textarea id="ia-rk-d" value={rf.description} onChange={e => setRf(f => ({ ...f, description: e.target.value }))} rows={3} style={{ ...inp, resize: "vertical" as const }} /></div>
            <div style={{ display: "flex", gap: 12, marginBottom: 14 }}>
              <div style={{ flex: 1 }}><label htmlFor="ia-rk-a" style={lbl}>Audit area</label>
                <select id="ia-rk-a" value={rf.universeEntryId} onChange={e => setRf(f => ({ ...f, universeEntryId: e.target.value }))} style={inp}>
                  <option value="">Not tied to an area</option>{universe.map(u => <option key={u.id} value={u.id}>{u.name}</option>)}
                </select></div>
              <div style={{ flex: 1 }}><label htmlFor="ia-rk-c" style={lbl}>Category</label>
                <select id="ia-rk-c" value={rf.category} onChange={e => setRf(f => ({ ...f, category: e.target.value }))} style={inp}>{RISK_CATEGORIES.map(c => <option key={c.value} value={c.value}>{c.label}</option>)}</select></div>
            </div>
            <div style={{ display: "flex", gap: 12, marginBottom: 14 }}>
              <div style={{ flex: 1 }}><label htmlFor="ia-rk-o" style={lbl}>Risk owner</label>{ownerSelect("ia-rk-o", rf.ownerId, v => setRf(f => ({ ...f, ownerId: v })))}</div>
              {riskForm !== "new" && <div style={{ flex: 1 }}><label htmlFor="ia-rk-s" style={lbl}>Status</label>
                <select id="ia-rk-s" value={rf.status} onChange={e => setRf(f => ({ ...f, status: e.target.value }))} style={inp}>{statusChoices((riskForm as RiskRow).status).map(s => <option key={s} value={s}>{s.charAt(0) + s.slice(1).toLowerCase()}</option>)}</select></div>}
            </div>
            <div style={{ display: "flex", gap: 12, marginBottom: 6 }}>
              <div style={{ flex: 1 }}><label htmlFor="ia-rk-l" style={lbl}>Likelihood</label>
                <select id="ia-rk-l" value={rf.likelihood} onChange={e => setRf(f => ({ ...f, likelihood: Number(e.target.value) }))} style={inp}>{SCALE.map(n => <option key={n} value={n}>{SCALE_LABELS[n]}</option>)}</select></div>
              <div style={{ flex: 1 }}><label htmlFor="ia-rk-i" style={lbl}>Impact</label>
                <select id="ia-rk-i" value={rf.impact} onChange={e => setRf(f => ({ ...f, impact: Number(e.target.value) }))} style={inp}>{SCALE.map(n => <option key={n} value={n}>{SCALE_LABELS[n]}</option>)}</select></div>
            </div>
            <div style={{ fontSize: 12, color: "var(--hf-text-faint)", marginBottom: 14 }}>Inherent rating: <strong>{ratingOf(rf.likelihood, rf.impact)}</strong> (score {rf.likelihood * rf.impact})</div>
            <div style={{ display: "flex", gap: 12, marginBottom: 14 }}>
              <div style={{ flex: 1 }}><label htmlFor="ia-rk-rl" style={lbl}>Residual likelihood</label>
                <select id="ia-rk-rl" value={rf.residualLikelihood} onChange={e => setRf(f => ({ ...f, residualLikelihood: e.target.value }))} style={inp}><option value="">Not assessed</option>{SCALE.map(n => <option key={n} value={n}>{SCALE_LABELS[n]}</option>)}</select></div>
              <div style={{ flex: 1 }}><label htmlFor="ia-rk-ri" style={lbl}>Residual impact</label>
                <select id="ia-rk-ri" value={rf.residualImpact} onChange={e => setRf(f => ({ ...f, residualImpact: e.target.value }))} style={inp}><option value="">Not assessed</option>{SCALE.map(n => <option key={n} value={n}>{SCALE_LABELS[n]}</option>)}</select></div>
            </div>
            {error && <div role="alert" style={{ color: "var(--hf-danger-text)", fontSize: 13, marginBottom: 10 }}>{error}</div>}
            <div style={{ display: "flex", justifyContent: "flex-end", gap: 10 }}>
              <button onClick={() => setRiskForm(null)} style={cancelBtn}>Cancel</button>
              <button disabled={!rf.title.trim() || saveRisk.isPending} onClick={() => saveRisk.mutate()} style={submitBtn}>Save</button>
            </div>
          </div>
        </div>
      )}

      {controlForm && (
        <div style={modalOverlay}>
          <div role="dialog" aria-modal="true" style={modalBox}>
            <h3 style={{ margin: "0 0 18px", fontSize: 16, fontWeight: 700, color: "var(--hf-text)" }}>{controlForm === "new" ? "New control" : "Edit control"}</h3>
            <div style={{ marginBottom: 14 }}><label htmlFor="ia-ct-t" style={lbl}>Title *</label><input id="ia-ct-t" value={cf.title} onChange={e => setCf(f => ({ ...f, title: e.target.value }))} style={inp} /></div>
            <div style={{ marginBottom: 14 }}><label htmlFor="ia-ct-d" style={lbl}>Description</label><textarea id="ia-ct-d" value={cf.description} onChange={e => setCf(f => ({ ...f, description: e.target.value }))} rows={3} style={{ ...inp, resize: "vertical" as const }} /></div>
            <div style={{ display: "flex", gap: 12, marginBottom: 14 }}>
              <div style={{ flex: 1 }}><label htmlFor="ia-ct-y" style={lbl}>Type</label>
                <select id="ia-ct-y" value={cf.controlType} onChange={e => setCf(f => ({ ...f, controlType: e.target.value }))} style={inp}>{CONTROL_TYPES.map(t => <option key={t.value} value={t.value}>{t.label}</option>)}</select></div>
              <div style={{ flex: 1 }}><label htmlFor="ia-ct-n" style={lbl}>Nature</label>
                <select id="ia-ct-n" value={cf.nature} onChange={e => setCf(f => ({ ...f, nature: e.target.value }))} style={inp}>{CONTROL_NATURES.map(t => <option key={t.value} value={t.value}>{t.label}</option>)}</select></div>
              <div style={{ flex: 1 }}><label htmlFor="ia-ct-f" style={lbl}>Frequency</label>
                <select id="ia-ct-f" value={cf.frequency} onChange={e => setCf(f => ({ ...f, frequency: e.target.value }))} style={inp}>{CONTROL_FREQUENCIES.map(t => <option key={t.value} value={t.value}>{t.label}</option>)}</select></div>
            </div>
            <div style={{ display: "flex", gap: 12, marginBottom: 14 }}>
              <div style={{ flex: 1 }}><label htmlFor="ia-ct-o" style={lbl}>Control owner</label>{ownerSelect("ia-ct-o", cf.ownerId, v => setCf(f => ({ ...f, ownerId: v })))}</div>
              {controlForm !== "new" && <div style={{ flex: 1 }}><label htmlFor="ia-ct-s" style={lbl}>Status</label>
                <select id="ia-ct-s" value={cf.status} onChange={e => setCf(f => ({ ...f, status: e.target.value }))} style={inp}><option value="ACTIVE">Active</option><option value="RETIRED">Retired</option></select></div>}
            </div>
            {error && <div role="alert" style={{ color: "var(--hf-danger-text)", fontSize: 13, marginBottom: 10 }}>{error}</div>}
            <div style={{ display: "flex", justifyContent: "flex-end", gap: 10 }}>
              <button onClick={() => setControlForm(null)} style={cancelBtn}>Cancel</button>
              <button disabled={!cf.title.trim() || saveControl.isPending} onClick={() => saveControl.mutate()} style={submitBtn}>Save</button>
            </div>
          </div>
        </div>
      )}
    </div>
  )
}
