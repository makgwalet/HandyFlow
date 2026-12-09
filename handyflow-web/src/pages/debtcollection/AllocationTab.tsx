// src/pages/debtcollection/AllocationTab.tsx
// Allocation setup: the automatic-allocation switch, collectors and their limits, routing rules, and a
// preview-then-apply run. Changing anything is supervisor-only (DEBTCOLLECTION_ADMIN); managers can look.
import { useState } from "react"
import { useQuery, useMutation, useQueryClient } from "@tanstack/react-query"
import { apiClient } from "../../api/client"
import { usePermission } from "../../hooks/usePermission"
import { card, inp, lbl, primaryBtn, ghostBtn } from "./ui"
import {
  STRATEGY_LABEL, TIER_LABEL, SCOPE_LABEL, parseSkills, collectorProblem, EMPTY_COLLECTOR, ruleProblem, EMPTY_RULE,
  scopeProblem, ruleToForm, canApply, planSummary, utilisationText, type PlanLike,
} from "./allocation.logic"

const BASE = "/api/v1/debtcollection/allocation"
const unwrap = (r: any) => r.data?.data ?? r.data ?? []
const fmtR = (n: any) => n != null ? `R ${Number(n).toLocaleString("en-ZA", { minimumFractionDigits: 2 })}` : "—"
const h: React.CSSProperties = { fontSize: 11, color: "var(--hf-text-faint)", fontWeight: 700, textTransform: "uppercase", letterSpacing: "0.06em", margin: "18px 0 8px" }

function useCompanyUsers() {
  const { data } = useQuery<any>({ queryKey: ["dc-company-users"], queryFn: async () => (await apiClient.get("/api/v1/identity/users?size=200")).data })
  return (Array.isArray(data) ? data : data?.content ?? []) as { id: string; firstName: string; lastName: string }[]
}

export default function AllocationTab() {
  const qc = useQueryClient()
  const canAdmin = usePermission("DEBTCOLLECTION_ADMIN")
  const users = useCompanyUsers()
  const [error, setError] = useState<string | null>(null)
  const [addingCollector, setAddingCollector] = useState(false)
  const [cf, setCf] = useState({ ...EMPTY_COLLECTOR })
  const [addingRule, setAddingRule] = useState(false)
  const [rf, setRf] = useState({ ...EMPTY_RULE })
  const [editingRule, setEditingRule] = useState<{ id: string; statuses: string[] } | null>(null)
  const [scope, setScope] = useState("UNASSIGNED")
  const [from, setFrom] = useState("")
  const [plan, setPlan] = useState<PlanLike | null>(null)
  const [previewedFor, setPreviewedFor] = useState<{ scope: string; from: string } | null>(null)
  const [result, setResult] = useState<any>(null)

  const settings = useQuery<any>({ queryKey: ["dc-alloc-settings"], queryFn: async () => (await apiClient.get(`${BASE}/settings`)).data?.data })
  const collectors = useQuery<any[]>({ queryKey: ["dc-collectors"], queryFn: async () => unwrap(await apiClient.get(`${BASE}/collectors`)) })
  const rules = useQuery<any[]>({ queryKey: ["dc-alloc-rules"], queryFn: async () => unwrap(await apiClient.get(`${BASE}/rules`)) })

  const fail = (e: any) => setError(e?.response?.data?.message ?? "Something went wrong. Please try again.")
  const refresh = (k: string) => { setError(null); qc.invalidateQueries({ queryKey: [k] }) }

  const saveSettings = useMutation({
    mutationFn: (s: { enabled: boolean; defaultStrategy: string; reallocateUnavailable: boolean }) => apiClient.put(`${BASE}/settings`, s),
    onSuccess: () => refresh("dc-alloc-settings"), onError: fail,
  })
  const saveCollector = useMutation({
    mutationFn: () => apiClient.put(`${BASE}/collectors/${cf.userId}`, {
      userName: cf.userName.trim(), team: cf.team.trim() || null, tier: cf.tier, skills: parseSkills(cf.skills),
      maxOpenCases: cf.maxOpenCases === "" ? null : Number(cf.maxOpenCases),
      maxCaseValue: cf.maxCaseValue === "" ? null : Number(cf.maxCaseValue),
      maxPortfolioValue: cf.maxPortfolioValue === "" ? null : Number(cf.maxPortfolioValue), awayUntil: cf.awayUntil || null,
    }),
    onSuccess: () => { refresh("dc-collectors"); setAddingCollector(false); setCf({ ...EMPTY_COLLECTOR }) }, onError: fail,
  })
  const toggleCollector = useMutation({
    mutationFn: (c: any) => apiClient.post(`${BASE}/collectors/${c.userId}/${c.active ? "deactivate" : "activate"}`),
    onSuccess: () => refresh("dc-collectors"), onError: fail,
  })
  const saveRule = useMutation({
    mutationFn: () => (editingRule ? apiClient.put(`${BASE}/rules/${editingRule.id}`, ruleBody()) : apiClient.post(`${BASE}/rules`, ruleBody())),
    onSuccess: () => { refresh("dc-alloc-rules"); setAddingRule(false); setEditingRule(null); setRf({ ...EMPTY_RULE }) }, onError: fail,
  })
  const ruleBody = () => ({
      name: rf.name.trim(), ruleOrder: Number(rf.ruleOrder),
      minBalance: rf.minBalance === "" ? null : Number(rf.minBalance), maxBalance: rf.maxBalance === "" ? null : Number(rf.maxBalance),
      minAgeDays: rf.minAgeDays === "" ? null : Number(rf.minAgeDays), maxAgeDays: rf.maxAgeDays === "" ? null : Number(rf.maxAgeDays),
      requiredTeam: rf.requiredTeam.trim() || null, requiredSkill: rf.requiredSkill.trim() || null,
      minTier: rf.minTier || null, strategy: rf.strategy || null, statuses: editingRule ? editingRule.statuses : [],
  })
  const toggleRule = useMutation({
    mutationFn: (r: any) => apiClient.post(`${BASE}/rules/${r.id}/${r.active ? "deactivate" : "activate"}`),
    onSuccess: () => refresh("dc-alloc-rules"), onError: fail,
  })
  const preview = useMutation({
    mutationFn: async () => (await apiClient.get(`${BASE}/preview`, { params: { scope, fromUserId: scope === "FROM_USER" ? from : undefined } })).data?.data,
    onSuccess: (p: PlanLike) => { setError(null); setPlan(p); setPreviewedFor({ scope, from: scope === "FROM_USER" ? from : "" }); setResult(null) }, onError: fail,
  })
  const apply = useMutation({
    mutationFn: async () => (await apiClient.post(`${BASE}/apply`, { scope, fromUserId: scope === "FROM_USER" ? from : null })).data?.data,
    onSuccess: (r: any) => { setError(null); setResult(r); setPlan(null); setPreviewedFor(null); refresh("dc-collectors") }, onError: fail,
  })

  const s = settings.data
  const setCol = (k: keyof typeof cf) => (e: any) => setCf(f => ({ ...f, [k]: e.target.value }))
  const setRule = (k: keyof typeof rf) => (e: any) => setRf(f => ({ ...f, [k]: e.target.value }))
  const cProblem = collectorProblem(cf), rProblem = ruleProblem(rf), sProblem = scopeProblem(scope, from)
  const activeCollectors = (collectors.data ?? []).filter(c => c.active)

  return (
    <div>
      {error && <div role="alert" style={{ padding: "8px 12px", marginBottom: 10, borderRadius: 8, fontSize: 13, color: "var(--hf-danger-text)", background: "var(--hf-danger-soft)" }}>{error}</div>}

      <div style={h}>Automatic allocation</div>
      <div style={card}>
        {s ? (
          <>
            <label style={{ display: "flex", gap: 8, alignItems: "center", fontSize: 14 }}>
              <input type="checkbox" disabled={!canAdmin || saveSettings.isPending} checked={!!s.enabled}
                onChange={e => saveSettings.mutate({ enabled: e.target.checked, defaultStrategy: s.defaultStrategy, reallocateUnavailable: s.reallocateUnavailable })} />
              Assign new and unassigned cases automatically (every 15 minutes)
            </label>
            <div style={{ fontSize: 12, color: "var(--hf-text-muted)", margin: "6px 0 10px" }}>Off by default. Preview a run below and check it looks right before switching this on.</div>
            <label style={lbl} htmlFor="al-strategy">When no rule decides, choose the collector with</label>
            <select id="al-strategy" style={{ ...inp, maxWidth: 320 }} disabled={!canAdmin} value={s.defaultStrategy}
              onChange={e => saveSettings.mutate({ enabled: s.enabled, defaultStrategy: e.target.value, reallocateUnavailable: s.reallocateUnavailable })}>
              {Object.entries(STRATEGY_LABEL).map(([k, v]) => <option key={k} value={k}>{v}</option>)}
            </select>
            <label style={{ display: "flex", gap: 8, alignItems: "center", fontSize: 13, marginTop: 10 }}>
              <input type="checkbox" disabled={!canAdmin || saveSettings.isPending} checked={!!s.reallocateUnavailable}
                onChange={e => saveSettings.mutate({ enabled: s.enabled, defaultStrategy: s.defaultStrategy, reallocateUnavailable: e.target.checked })} />
              Move cases off collectors who are away or inactive
            </label>
          </>
        ) : <div style={{ color: "var(--hf-text-muted)" }}>Loading…</div>}
      </div>

      <div style={h}>Collectors</div>
      {canAdmin && <button style={{ ...ghostBtn, marginBottom: 8 }} onClick={() => setAddingCollector(a => !a)}>{addingCollector ? "Cancel" : "Add or update a collector"}</button>}
      {addingCollector && (
        <div style={{ ...card, marginBottom: 10 }}>
          <div style={{ display: "grid", gridTemplateColumns: "1fr 1fr 1fr", gap: 10, marginBottom: 10 }}>
            <div><label style={lbl} htmlFor="co-user">User</label>
              <select id="co-user" style={inp} value={cf.userId} onChange={e => { const u = users.find(x => x.id === e.target.value); setCf(f => ({ ...f, userId: e.target.value, userName: u ? `${u.firstName} ${u.lastName}`.trim() : "" })) }}>
                <option value="">Choose a user…</option>
                {users.map(u => <option key={u.id} value={u.id}>{u.firstName} {u.lastName}</option>)}
              </select></div>
            <div><label style={lbl} htmlFor="co-team">Team</label><input id="co-team" style={inp} value={cf.team} onChange={setCol("team")} /></div>
            <div><label style={lbl} htmlFor="co-tier">Level</label>
              <select id="co-tier" style={inp} value={cf.tier} onChange={setCol("tier")}>{Object.entries(TIER_LABEL).map(([k, v]) => <option key={k} value={k}>{v}</option>)}</select></div>
          </div>
          <div style={{ display: "grid", gridTemplateColumns: "repeat(4, 1fr)", gap: 10, marginBottom: 10 }}>
            <div><label style={lbl} htmlFor="co-skills">Skills (comma separated)</label><input id="co-skills" style={inp} value={cf.skills} onChange={setCol("skills")} /></div>
            <div><label style={lbl} htmlFor="co-open">Most open cases</label><input id="co-open" type="number" style={inp} value={cf.maxOpenCases} onChange={setCol("maxOpenCases")} /></div>
            <div><label style={lbl} htmlFor="co-case">Largest single case (R)</label><input id="co-case" type="number" style={inp} value={cf.maxCaseValue} onChange={setCol("maxCaseValue")} /></div>
            <div><label style={lbl} htmlFor="co-port">Portfolio limit (R)</label><input id="co-port" type="number" style={inp} value={cf.maxPortfolioValue} onChange={setCol("maxPortfolioValue")} /></div>
          </div>
          <div style={{ marginBottom: 10 }}><label style={lbl} htmlFor="co-away">Away until (last day of leave)</label><input id="co-away" type="date" style={{ ...inp, maxWidth: 220 }} value={cf.awayUntil} onChange={setCol("awayUntil")} /></div>
          {cProblem && <div style={{ fontSize: 12, color: "var(--hf-text-muted)", marginBottom: 8 }}>{cProblem}</div>}
          <button style={primaryBtn(!!cProblem || saveCollector.isPending)} disabled={!!cProblem || saveCollector.isPending} onClick={() => saveCollector.mutate()}>Save collector</button>
        </div>
      )}
      {(collectors.data ?? []).length === 0 && !collectors.isLoading && <div style={{ ...card, color: "var(--hf-text-muted)", textAlign: "center" }}>No collectors yet. Add the people who work cases.</div>}
      <div style={{ display: "grid", gap: 8 }}>
        {(collectors.data ?? []).map(c => (
          <div key={c.userId} style={{ ...card, display: "flex", justifyContent: "space-between", gap: 12, opacity: c.active ? 1 : 0.6 }}>
            <div>
              <div style={{ fontWeight: 700 }}>{c.userName} <span style={{ fontWeight: 400, color: "var(--hf-text-muted)" }}>{TIER_LABEL[c.tier] ?? c.tier}{c.team ? ` · ${c.team}` : ""}{c.active ? "" : " · inactive"}</span></div>
              <div style={{ fontSize: 12, color: "var(--hf-text-muted)" }}>
                {utilisationText(c)}{c.portfolioValue != null ? ` · portfolio ${fmtR(c.portfolioValue)}` : ""}{c.overdueWorkItems ? ` · ${c.overdueWorkItems} overdue task${c.overdueWorkItems === 1 ? "" : "s"}` : ""}
                {c.awayUntil ? ` · away until ${c.awayUntil}` : ""}{c.skills?.length ? ` · skills: ${c.skills.join(", ")}` : ""}
              </div>
            </div>
            {canAdmin && <button style={ghostBtn} disabled={toggleCollector.isPending} onClick={() => toggleCollector.mutate(c)}>{c.active ? "Deactivate" : "Activate"}</button>}
          </div>
        ))}
      </div>

      <div style={h}>Routing rules</div>
      <div style={{ fontSize: 12, color: "var(--hf-text-muted)", marginBottom: 8 }}>Rules are tried from the lowest order number up; the first one that matches decides who gets the case.</div>
      {canAdmin && <button style={{ ...ghostBtn, marginBottom: 8 }} onClick={() => { setAddingRule(a => !a); setEditingRule(null); setRf({ ...EMPTY_RULE }) }}>{addingRule ? "Cancel" : "New rule"}</button>}
      {addingRule && (
        <div style={{ ...card, marginBottom: 10 }}>
          <div style={{ display: "grid", gridTemplateColumns: "2fr 1fr 1fr 1fr", gap: 10, marginBottom: 10 }}>
            <div><label style={lbl} htmlFor="ru-name">Rule name</label><input id="ru-name" style={inp} value={rf.name} onChange={setRule("name")} /></div>
            <div><label style={lbl} htmlFor="ru-order">Order</label><input id="ru-order" type="number" style={inp} value={rf.ruleOrder} onChange={setRule("ruleOrder")} /></div>
            <div><label style={lbl} htmlFor="ru-minb">Smallest balance (R)</label><input id="ru-minb" type="number" style={inp} value={rf.minBalance} onChange={setRule("minBalance")} /></div>
            <div><label style={lbl} htmlFor="ru-maxb">Largest balance (R)</label><input id="ru-maxb" type="number" style={inp} value={rf.maxBalance} onChange={setRule("maxBalance")} /></div>
          </div>
          <div style={{ display: "grid", gridTemplateColumns: "repeat(6, 1fr)", gap: 10, marginBottom: 10 }}>
            <div><label style={lbl} htmlFor="ru-mina">Youngest (days)</label><input id="ru-mina" type="number" style={inp} value={rf.minAgeDays} onChange={setRule("minAgeDays")} /></div>
            <div><label style={lbl} htmlFor="ru-maxa">Oldest (days)</label><input id="ru-maxa" type="number" style={inp} value={rf.maxAgeDays} onChange={setRule("maxAgeDays")} /></div>
            <div><label style={lbl} htmlFor="ru-team">Needs team</label><input id="ru-team" style={inp} value={rf.requiredTeam} onChange={setRule("requiredTeam")} /></div>
            <div><label style={lbl} htmlFor="ru-skill">Needs skill</label><input id="ru-skill" style={inp} value={rf.requiredSkill} onChange={setRule("requiredSkill")} /></div>
            <div><label style={lbl} htmlFor="ru-tier">At least level</label>
              <select id="ru-tier" style={inp} value={rf.minTier} onChange={setRule("minTier")}><option value="">Any</option>{Object.entries(TIER_LABEL).map(([k, v]) => <option key={k} value={k}>{v}</option>)}</select></div>
            <div><label style={lbl} htmlFor="ru-strat">Pick by</label>
              <select id="ru-strat" style={inp} value={rf.strategy} onChange={setRule("strategy")}><option value="">Default</option>{Object.entries(STRATEGY_LABEL).map(([k, v]) => <option key={k} value={k}>{v}</option>)}</select></div>
          </div>
          {rProblem && <div style={{ fontSize: 12, color: "var(--hf-text-muted)", marginBottom: 8 }}>{rProblem}</div>}
          <button style={primaryBtn(!!rProblem || saveRule.isPending)} disabled={!!rProblem || saveRule.isPending} onClick={() => saveRule.mutate()}>{editingRule ? "Save changes" : "Save rule"}</button>
        </div>
      )}
      {(rules.data ?? []).length === 0 && !rules.isLoading && <div style={{ ...card, color: "var(--hf-text-muted)", textAlign: "center" }}>No rules. Every case is placed using the default choice above.</div>}
      <div style={{ display: "grid", gap: 8 }}>
        {(rules.data ?? []).map(r => (
          <div key={r.id} style={{ ...card, display: "flex", justifyContent: "space-between", gap: 12, opacity: r.active ? 1 : 0.6 }}>
            <div>
              <div style={{ fontWeight: 700 }}>{r.ruleOrder}. {r.name}{r.active ? "" : " (off)"}</div>
              <div style={{ fontSize: 12, color: "var(--hf-text-muted)" }}>
                {[r.minBalance != null || r.maxBalance != null ? `balance ${r.minBalance != null ? fmtR(r.minBalance) : "any"} to ${r.maxBalance != null ? fmtR(r.maxBalance) : "any"}` : null,
                  r.minAgeDays != null || r.maxAgeDays != null ? `age ${r.minAgeDays ?? 0} to ${r.maxAgeDays ?? "any"} days` : null,
                  r.requiredTeam ? `team ${r.requiredTeam}` : null, r.requiredSkill ? `skill ${r.requiredSkill}` : null,
                  r.minTier ? `${TIER_LABEL[r.minTier] ?? r.minTier} or above` : null, r.strategy ? STRATEGY_LABEL[r.strategy] : null].filter(Boolean).join(" · ") || "matches every case"}
              </div>
            </div>
            {canAdmin && <div style={{ display: "flex", gap: 6, alignItems: "flex-start" }}>
              <button style={ghostBtn} onClick={() => { setRf(ruleToForm(r)); setEditingRule({ id: r.id, statuses: Array.isArray(r.statuses) ? r.statuses : [] }); setAddingRule(true) }}>Edit</button>
              <button style={ghostBtn} disabled={toggleRule.isPending} onClick={() => toggleRule.mutate(r)}>{r.active ? "Switch off" : "Switch on"}</button>
            </div>}
          </div>
        ))}
      </div>

      <div style={h}>Run an allocation</div>
      <div style={card}>
        <div style={{ display: "grid", gridTemplateColumns: "2fr 1fr", gap: 10, marginBottom: 10 }}>
          <div><label style={lbl} htmlFor="run-scope">Which cases</label>
            <select id="run-scope" style={inp} value={scope} onChange={e => { setScope(e.target.value); setResult(null) }}>{Object.entries(SCOPE_LABEL).map(([k, v]) => <option key={k} value={k}>{v}</option>)}</select></div>
          {scope === "FROM_USER" && (
            <div><label style={lbl} htmlFor="run-from">Move cases from</label>
              <select id="run-from" style={inp} value={from} onChange={e => setFrom(e.target.value)}>
                <option value="">Choose…</option>
                {(collectors.data ?? []).map(c => <option key={c.userId} value={c.userId}>{c.userName}</option>)}
              </select></div>
          )}
        </div>
        {sProblem && <div style={{ fontSize: 12, color: "var(--hf-text-muted)", marginBottom: 8 }}>{sProblem}</div>}
        {activeCollectors.length === 0 && <div style={{ fontSize: 12, color: "var(--hf-text-muted)", marginBottom: 8 }}>Add at least one active collector first.</div>}
        <div style={{ display: "flex", gap: 8 }}>
          <button style={ghostBtn} disabled={!!sProblem || preview.isPending} onClick={() => preview.mutate()}>Preview (changes nothing)</button>
          {canAdmin && <button style={primaryBtn(!canApply(plan, previewedFor, scope, from) || apply.isPending)} disabled={!canApply(plan, previewedFor, scope, from) || apply.isPending} onClick={() => apply.mutate()}>Apply this plan</button>}
        </div>

        {plan && (
          <div style={{ marginTop: 12, fontSize: 13 }}>
            <div style={{ fontWeight: 700, marginBottom: 6 }}>{planSummary(plan)}</div>
            {plan.assignments.map((a: any) => <div key={a.caseId}>{a.caseNumber} {a.debtorName ? `(${a.debtorName})` : ""} → <strong>{a.toUserName}</strong>{a.fromUserName ? `, from ${a.fromUserName}` : ""}{a.ruleName ? ` · ${a.ruleName}` : ""}</div>)}
            {plan.unallocated.map((u: any) => <div key={u.caseId} style={{ color: "var(--hf-danger-text)" }}>{u.caseNumber}: could not be placed — {u.reason}</div>)}
          </div>
        )}
        {result && (
          <div role="status" style={{ marginTop: 12, fontSize: 13 }}>
            <div style={{ fontWeight: 700 }}>{result.applied} assigned, {result.skipped} skipped, {result.failed} failed.</div>
            {(result.problems ?? []).map((p: string, i: number) => <div key={i} style={{ color: "var(--hf-danger-text)" }}>{p}</div>)}
          </div>
        )}
      </div>
    </div>
  )
}
