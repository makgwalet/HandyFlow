// The firm's engagements: create, acceptance (a second person decides), team, independence and the status steps.
import { useState } from "react"
import { useQuery, useMutation, useQueryClient } from "@tanstack/react-query"
import { apiClient } from "../../api/client"
import { usePermission } from "../../hooks/usePermission"
import { LettersSection, TimeSection } from "./EngagementExtras"
import { AccountMapSection, MaterialitySection, PbcSection, ProgrammeSection, RiskSection } from "./EngagementPlanning"
import { WorkpaperSection } from "./EngagementWorkpapers"
import { ConfirmationSection } from "./EngagementConfirmations"
import { JointAuditSection } from "./EngagementJointAudit"
import { SampleSection } from "./EngagementSamples"
import { MisstatementSection } from "./EngagementMisstatements"
import { TieOutSection } from "./EngagementTieOuts"
import { RepresentationSection } from "./EngagementRepresentations"
import { ChecklistSection } from "./EngagementChecklists"
import { QualityReviewSection } from "./EngagementQualityReview"
import { ReportSection } from "./EngagementReport"
import { FileAssemblySection } from "./EngagementFileAssembly"
import { AccessLogPanel } from "./AccessLogPanel"
import { EngagementExport } from "./EngagementExport"
import { EngagementProfilePanel } from "./ProfilePanels"
import { IrregularitySection } from "./EngagementIrregularities"
import { CommunicationSection } from "./EngagementCommunications"
import { ComponentSection } from "./EngagementComponents"
import { JournalSection } from "./EngagementJournals"
import { FluxSection } from "./EngagementFlux"
import { TrialBalanceSection, LeadScheduleSection } from "./EngagementTrialBalance"
import { StatementsSection } from "./EngagementStatements"
import { ReleaseSection } from "./EngagementReleases"
import { byText, canRollForward, dayAfterIso, nextName, nextYearIso, ENGAGEMENT_TYPES, TEAM_ROLES, independenceState, nameProblem, nextStatuses, periodProblem, roleLabel, statusLabel, teamRoleLabel, teamRolesFor } from "./auditPractice.logic"

const BASE = "/api/v1/audit-practice"
const unwrap = (r: any) => r.data?.data ?? r.data
const inp: React.CSSProperties = { padding: "7px 10px", border: "1.5px solid var(--hf-border)", borderRadius: 7, fontSize: 13, background: "var(--hf-surface)", color: "var(--hf-text)" }
const btn: React.CSSProperties = { padding: "6px 12px", border: "1px solid var(--hf-border)", borderRadius: 7, background: "var(--hf-surface)", fontSize: 12, fontWeight: 600, cursor: "pointer" }
const h3: React.CSSProperties = { fontSize: 14, margin: "20px 0 6px" }

interface Summary { id: string; reference: string; name: string; clientId: string; clientName: string; type: string; periodStart: string; periodEnd: string; status: string }
interface Acceptance { integrityOk: boolean; competenceOk: boolean; resourcesOk: boolean; conflictsOk: boolean; riskRating: string; notes: string | null; status: string; decisionNote: string | null }
interface TeamRow { id: string; memberId: string; userName: string; firmRole: string; teamRole: string; active: boolean; independence: string | null; threat: string | null; resolution: string | null }
interface HistoryRow { fromStatus: string | null; toStatus: string; note: string | null; changedAt: string; changedByName?: string | null }
interface Detail { engagement: Summary; acceptance: Acceptance | null; team: TeamRow[]; history: HistoryRow[]; startBlockers: string[] }
interface ClientRow { id: string; name: string }
interface Member { id: string; userName: string; role: string; active: boolean }

export default function EngagementsTab() {
  const qc = useQueryClient()
  const manage = usePermission("AUDITPRACTICE_MANAGE") || usePermission("AUDITPRACTICE_ADMIN")
  const [open, setOpen] = useState<string | null>(null)
  const [error, setError] = useState<string | null>(null)
  const [f, setF] = useState({ clientId: "", name: "", type: "AUDIT", periodStart: "", periodEnd: "" })
  const list = useQuery<Summary[]>({ queryKey: ["ap-engagements"], queryFn: async () => unwrap(await apiClient.get(`${BASE}/engagements`)) ?? [] })
  const clients = useQuery<ClientRow[]>({ queryKey: ["ap-clients"], queryFn: async () => unwrap(await apiClient.get(`${BASE}/clients`)) ?? [] })
  const create = useMutation({ mutationFn: () => apiClient.post(`${BASE}/engagements`, { ...f, name: f.name.trim() }),
    onSuccess: (r: any) => { setError(null); setF({ ...f, name: "" }); qc.invalidateQueries({ queryKey: ["ap-engagements"] }); setOpen(unwrap(r)?.engagement?.id ?? null) },
    onError: (e: any) => setError(e?.response?.data?.message ?? "Could not save. Please try again.") })
  const problem = !f.clientId ? "Choose a client." : nameProblem("engagement", f.name) ?? periodProblem(f.periodStart, f.periodEnd)

  if (open) return <EngagementView id={open} manage={manage} onOpen={setOpen} onBack={() => { setOpen(null); qc.invalidateQueries({ queryKey: ["ap-engagements"] }) }} />
  const rows = list.data ?? []
  return (
    <div style={{ maxWidth: 900 }}>
      <h2 style={{ fontSize: 16, fontWeight: 700, margin: "0 0 4px" }}>Engagements</h2>
      <p style={{ fontSize: 13, color: "var(--hf-text-muted)", margin: "0 0 14px" }}>Each engagement starts as a proposal, is accepted by a second person, gets a team with independence declarations, and then moves through planning to completion.</p>
      {list.isLoading && <p style={{ fontSize: 13 }}>Loading...</p>}
      {list.isError && <p role="alert" style={{ fontSize: 13, color: "var(--hf-danger-text)" }}>Could not load the engagements. Please try again.</p>}
      {error && <p role="alert" style={{ fontSize: 13, color: "var(--hf-danger-text)" }}>{error}</p>}
      {list.data && rows.length === 0 && <p style={{ fontSize: 13, color: "var(--hf-text-muted)" }}>No engagements yet.</p>}
      {rows.map(e => (
        <div key={e.id} style={{ display: "flex", justifyContent: "space-between", gap: 12, padding: "10px 0", borderTop: "1px solid var(--hf-border-subtle)", fontSize: 13 }}>
          <span><strong>{e.reference}</strong> · {e.clientName} · {e.name} · {statusLabel(e.status)}</span>
          <button style={btn} onClick={() => setOpen(e.id)}>Open</button>
        </div>
      ))}
      {manage && (
        <div style={{ marginTop: 14, display: "flex", gap: 6, flexWrap: "wrap", alignItems: "center" }}>
          <select aria-label="Client" style={inp} value={f.clientId} onChange={e => setF({ ...f, clientId: e.target.value })}>
            <option value="">Choose a client</option>{(clients.data ?? []).map(c => <option key={c.id} value={c.id}>{c.name}</option>)}
          </select>
          <input aria-label="Engagement name" style={{ ...inp, minWidth: 200 }} placeholder="Name, e.g. FY2026 audit" value={f.name} onChange={e => setF({ ...f, name: e.target.value })} />
          <select aria-label="Engagement type" style={inp} value={f.type} onChange={e => setF({ ...f, type: e.target.value })}>{ENGAGEMENT_TYPES.map(t => <option key={t.value} value={t.value}>{t.label}</option>)}</select>
          <input aria-label="Period start" type="date" style={inp} value={f.periodStart} onChange={e => setF({ ...f, periodStart: e.target.value })} />
          <input aria-label="Period end" type="date" style={inp} value={f.periodEnd} onChange={e => setF({ ...f, periodEnd: e.target.value })} />
          <button style={btn} disabled={!!problem || create.isPending} onClick={() => create.mutate()}>Add engagement</button>
        </div>
      )}
    </div>
  )
}

function EngagementView({ id, manage, onBack, onOpen }: { id: string; manage: boolean; onBack: () => void; onOpen: (id: string) => void }) {
  const qc = useQueryClient()
  const [error, setError] = useState<string | null>(null)
  const q = useQuery<Detail>({ queryKey: ["ap-engagement", id], queryFn: async () => unwrap(await apiClient.get(`${BASE}/engagements/${id}`)) })
  const members = useQuery<Member[]>({ queryKey: ["ap-members"], queryFn: async () => unwrap(await apiClient.get(`${BASE}/members`)) ?? [] })
  const done = () => { setError(null); qc.invalidateQueries({ queryKey: ["ap-engagement", id] }) }
  const fail = (e: any) => setError(e?.response?.data?.message ?? "Could not save. Please try again.")
  const post = (path: string) => (body: any) => apiClient.post(`${BASE}/engagements/${id}${path}`, body)
  const submit = useMutation({ mutationFn: post("/acceptance"), onSuccess: done, onError: fail })
  const decide = useMutation({ mutationFn: post("/acceptance/decision"), onSuccess: done, onError: fail })
  const addTeam = useMutation({ mutationFn: post("/team"), onSuccess: done, onError: fail })
  const removeTeam = useMutation({ mutationFn: (teamId: string) => apiClient.delete(`${BASE}/engagements/${id}/team/${teamId}`), onSuccess: done, onError: fail })
  const declare = useMutation({ mutationFn: post("/independence"), onSuccess: done, onError: fail })
  const resolve = useMutation({ mutationFn: (v: { teamId: string; body: any }) => post(`/team/${v.teamId}/independence-resolution`)(v.body), onSuccess: done, onError: fail })
  const move = useMutation({ mutationFn: post("/status"), onSuccess: done, onError: fail })
  const [roll, setRoll] = useState<{ name: string; periodStart: string; periodEnd: string } | null>(null)
  const [rolled, setRolled] = useState<{ id: string; copied: string[]; startedFresh: string[] } | null>(null)
  const rollFwd = useMutation({ mutationFn: (v: { name: string; periodStart: string; periodEnd: string }) => apiClient.post(`${BASE}/engagements/${id}/roll-forward`, v),
    onSuccess: (r: any) => { const x = unwrap(r); setError(null); setRolled({ id: x.engagement.engagement.id, copied: x.copied, startedFresh: x.startedFresh }); qc.invalidateQueries({ queryKey: ["ap-engagements"] }) }, onError: fail })

  const [acc, setAcc] = useState({ integrityOk: false, competenceOk: false, resourcesOk: false, conflictsOk: false, riskRating: "MEDIUM", notes: "" })
  const [note, setNote] = useState("")
  const [tm, setTm] = useState({ memberId: "", teamRole: "" })
  const [mine, setMine] = useState({ status: "INDEPENDENT", threatDescription: "" })
  const [safeguards, setSafeguards] = useState("")

  const d = q.data
  const e = d?.engagement
  const people = (members.data ?? []).filter(m => m.active)
  const chosen = people.find(m => m.id === tm.memberId)
  const questions: [keyof typeof acc, string][] = [["integrityOk", "The client's management has integrity"], ["competenceOk", "The firm is competent to do the work"],
    ["resourcesOk", "The firm has the time and people"], ["conflictsOk", "There are no conflicts of interest"]]

  return (
    <div style={{ maxWidth: 900 }}>
      <button style={btn} onClick={onBack}>Back to engagements</button>
      {q.isLoading && <p style={{ fontSize: 13 }}>Loading...</p>}
      {q.isError && <p role="alert" style={{ fontSize: 13, color: "var(--hf-danger-text)" }}>Could not load this engagement. Please try again.</p>}
      {error && <p role="alert" style={{ fontSize: 13, color: "var(--hf-danger-text)" }}>{error}</p>}
      {d && e && (<>
        <h2 style={{ fontSize: 16, fontWeight: 700, margin: "12px 0 2px" }}>{e.reference} · {e.name}</h2>
        <p style={{ fontSize: 13, color: "var(--hf-text-muted)", margin: 0 }}>{e.clientName} · {e.periodStart} to {e.periodEnd} · <strong>{statusLabel(e.status)}</strong></p>

        {manage && nextStatuses(e.status).length > 0 && (
          <div style={{ marginTop: 10, display: "flex", gap: 6, flexWrap: "wrap" }}>
            {nextStatuses(e.status).map(s => <button key={s} style={btn} disabled={move.isPending} onClick={() => move.mutate({ to: s })}>Move to {statusLabel(s)}</button>)}
          </div>
        )}
        {e.status === "ACCEPTED" && d.startBlockers.length > 0 && (
          <ul aria-label="Before planning can start" style={{ fontSize: 12, color: "var(--hf-text-muted)", margin: "8px 0 0", paddingLeft: 18 }}>{d.startBlockers.map(b => <li key={b}>{b}</li>)}</ul>
        )}

        {manage && canRollForward(e.status) && !rolled && (
          <div style={{ marginTop: 10 }}>
            {!roll
              ? <button style={btn} onClick={() => setRoll({ name: nextName(e.name), periodStart: dayAfterIso(e.periodEnd), periodEnd: nextYearIso(e.periodEnd) })}>Roll forward to next period</button>
              : (
                <div style={{ display: "flex", gap: 6, flexWrap: "wrap", alignItems: "center" }}>
                  <input aria-label="New engagement name" style={{ ...inp, minWidth: 220 }} value={roll.name} onChange={ev => setRoll({ ...roll, name: ev.target.value })} />
                  <input aria-label="New period start" type="date" style={inp} value={roll.periodStart} onChange={ev => setRoll({ ...roll, periodStart: ev.target.value })} />
                  <input aria-label="New period end" type="date" style={inp} value={roll.periodEnd} onChange={ev => setRoll({ ...roll, periodEnd: ev.target.value })} />
                  <button style={btn} disabled={!roll.name.trim() || rollFwd.isPending} onClick={() => rollFwd.mutate({ ...roll, name: roll.name.trim() })}>Start the new engagement</button>
                </div>
              )}
          </div>
        )}
        {rolled && (
          <div style={{ marginTop: 10, fontSize: 13 }}>
            <p style={{ margin: "0 0 4px" }}><strong>The new engagement has been started.</strong></p>
            <p style={{ margin: 0 }}>Carried over: {rolled.copied.length ? rolled.copied.join("; ") : "nothing besides the client details"}.</p>
            <p style={{ margin: "2px 0 6px" }}>Starts fresh: {rolled.startedFresh.join("; ")}.</p>
            <button style={btn} onClick={() => onOpen(rolled.id)}>Open the new engagement</button>
          </div>
        )}

        <EngagementProfilePanel id={id} manage={manage} />

        <h3 style={h3}>Acceptance</h3>
        {!d.acceptance && e.status === "PROPOSAL" && manage && (
          <div style={{ fontSize: 13 }}>
            {questions.map(([k, label]) => <label key={k} style={{ display: "block", margin: "3px 0" }}><input type="checkbox" checked={acc[k] as boolean} onChange={ev => setAcc({ ...acc, [k]: ev.target.checked })} /> {label}</label>)}
            <div style={{ display: "flex", gap: 6, marginTop: 6, flexWrap: "wrap" }}>
              <select aria-label="Risk rating" style={inp} value={acc.riskRating} onChange={ev => setAcc({ ...acc, riskRating: ev.target.value })}><option>LOW</option><option>MEDIUM</option><option>HIGH</option></select>
              <input aria-label="Acceptance notes" style={{ ...inp, minWidth: 260 }} placeholder="Notes (needed for high risk)" value={acc.notes} onChange={ev => setAcc({ ...acc, notes: ev.target.value })} />
              <button style={btn} disabled={submit.isPending} onClick={() => submit.mutate(acc)}>Send for a decision</button>
            </div>
          </div>
        )}
        {!d.acceptance && e.status !== "PROPOSAL" && <p style={{ fontSize: 13, color: "var(--hf-text-muted)" }}>No acceptance recorded.</p>}
        {d.acceptance && (
          <div style={{ fontSize: 13 }}>
            <p style={{ margin: "0 0 4px" }}>Risk {d.acceptance.riskRating.toLowerCase()} · {d.acceptance.status === "PENDING" ? "waiting for a decision" : d.acceptance.status.toLowerCase()}{d.acceptance.notes ? ` · ${d.acceptance.notes}` : ""}{d.acceptance.decisionNote ? ` · ${d.acceptance.decisionNote}` : ""}</p>
            {d.acceptance.status === "PENDING" && manage && (
              <div style={{ display: "flex", gap: 6, flexWrap: "wrap" }}>
                <input aria-label="Decision note" style={{ ...inp, minWidth: 240 }} placeholder="Note (needed to decline)" value={note} onChange={ev => setNote(ev.target.value)} />
                <button style={btn} disabled={decide.isPending} onClick={() => decide.mutate({ approve: true, note })}>Approve</button>
                <button style={btn} disabled={decide.isPending} onClick={() => decide.mutate({ approve: false, note })}>Decline</button>
              </div>
            )}
          </div>
        )}

        <h3 style={h3}>Team and independence</h3>
        {d.team.length === 0 && <p style={{ fontSize: 13, color: "var(--hf-text-muted)" }}>No team yet.</p>}
        {d.team.filter(r => r.active).map(r => {
          const st = independenceState(r.independence, r.resolution)
          return (
            <div key={r.id} style={{ padding: "8px 0", borderTop: "1px solid var(--hf-border-subtle)", fontSize: 13 }}>
              <div style={{ display: "flex", justifyContent: "space-between", gap: 12 }}>
                <span><strong>{r.userName || "Unknown user"}</strong> · {teamRoleLabel(r.teamRole)} ({roleLabel(r.firmRole)}) · {st === "CLEARED" ? "independence cleared" : st === "OPEN_THREAT" ? "independence threat open" : "independence not declared"}</span>
                {manage && <button style={btn} onClick={() => removeTeam.mutate(r.id)}>Remove</button>}
              </div>
              {r.threat && <p style={{ margin: "4px 0 0", color: "var(--hf-text-muted)" }}>Threat: {r.threat}</p>}
              {st === "OPEN_THREAT" && manage && (
                <div style={{ display: "flex", gap: 6, marginTop: 4, flexWrap: "wrap" }}>
                  <input aria-label={`Safeguards for ${r.userName}`} style={{ ...inp, minWidth: 220 }} placeholder="Safeguards" value={safeguards} onChange={ev => setSafeguards(ev.target.value)} />
                  <button style={btn} onClick={() => resolve.mutate({ teamId: r.id, body: { resolution: "ACCEPTED_WITH_SAFEGUARDS", safeguards } })}>Accept with safeguards</button>
                  <button style={btn} onClick={() => resolve.mutate({ teamId: r.id, body: { resolution: "REMOVE_FROM_TEAM" } })}>Remove from team</button>
                </div>
              )}
            </div>
          )
        })}
        {manage && (
          <div style={{ marginTop: 8, display: "flex", gap: 6, flexWrap: "wrap" }}>
            <select aria-label="Team member" style={inp} value={tm.memberId} onChange={ev => setTm({ memberId: ev.target.value, teamRole: "" })}>
              <option value="">Choose a person</option>{people.map(m => <option key={m.id} value={m.id}>{m.userName} ({roleLabel(m.role)})</option>)}
            </select>
            <select aria-label="Team role" style={inp} value={tm.teamRole} onChange={ev => setTm({ ...tm, teamRole: ev.target.value })}>
              <option value="">Place on the team</option>{(chosen ? teamRolesFor(chosen.role) : TEAM_ROLES).map(r => <option key={r.value} value={r.value}>{r.label}</option>)}
            </select>
            <button style={btn} disabled={!tm.memberId || !tm.teamRole || addTeam.isPending} onClick={() => addTeam.mutate(tm)}>Add to team</button>
          </div>
        )}
        <div style={{ marginTop: 12, fontSize: 13 }}>
          <strong>My independence</strong>
          <div style={{ display: "flex", gap: 6, marginTop: 4, flexWrap: "wrap" }}>
            <select aria-label="My independence" style={inp} value={mine.status} onChange={ev => setMine({ ...mine, status: ev.target.value })}>
              <option value="INDEPENDENT">I am independent of this client</option><option value="THREAT">I have a threat to independence</option>
            </select>
            {mine.status === "THREAT" && <input aria-label="Describe the threat" style={{ ...inp, minWidth: 240 }} placeholder="Describe the threat" value={mine.threatDescription} onChange={ev => setMine({ ...mine, threatDescription: ev.target.value })} />}
            <button style={btn} disabled={declare.isPending} onClick={() => declare.mutate(mine)}>Declare</button>
          </div>
        </div>

        <MaterialitySection id={id} status={e.status} manage={manage} />
        <RiskSection id={id} status={e.status} manage={manage} />
        <AccountMapSection id={id} status={e.status} manage={manage} />
        <TrialBalanceSection id={id} status={e.status} manage={manage} />
        <LeadScheduleSection id={id} />
        <StatementsSection id={id} status={e.status} manage={manage} />
        <FluxSection id={id} status={e.status} manage={manage} />
        <JournalSection id={id} status={e.status} manage={manage} />
        <ProgrammeSection id={id} status={e.status} manage={manage} />
        <PbcSection id={id} status={e.status} manage={manage} />
        <WorkpaperSection id={id} status={e.status} manage={manage} />
        <ConfirmationSection id={id} status={e.status} manage={manage} />
        <JointAuditSection id={id} status={e.status} manage={manage} />
        <SampleSection id={id} status={e.status} manage={manage} />
        <TieOutSection id={id} status={e.status} manage={manage} />
        <MisstatementSection id={id} status={e.status} manage={manage} />
        <RepresentationSection id={id} status={e.status} manage={manage} />
        <ChecklistSection id={id} status={e.status} manage={manage} />
        <QualityReviewSection id={id} status={e.status} manage={manage} />
        <ReportSection id={id} status={e.status} manage={manage} />
        <ReleaseSection id={id} status={e.status} manage={manage} />
        <ComponentSection id={id} status={e.status} manage={manage} />
        <FileAssemblySection id={id} status={e.status} manage={manage} />
        {manage && <EngagementExport id={id} reference={e.reference} />}
        {manage && <AccessLogPanel engagementId={id} />}
        <CommunicationSection id={id} manage={manage} />
        <IrregularitySection id={id} manage={manage} />
        <LettersSection id={id} status={e.status} manage={manage} />
        <TimeSection id={id} status={e.status} manage={manage} />

        <h3 style={h3}>History</h3>
        {d.history.map((h, i) => <div key={i} style={{ fontSize: 12, color: "var(--hf-text-muted)", padding: "2px 0" }}>{h.changedAt?.slice(0, 16).replace("T", " ")} · {h.fromStatus ? `${statusLabel(h.fromStatus)} to ` : "Created as "}{statusLabel(h.toStatus)}{byText(h.changedByName)}{h.note ? ` · ${h.note}` : ""}</div>)}
      </>)}
    </div>
  )
}
