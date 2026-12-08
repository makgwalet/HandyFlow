// src/pages/accountant/RiskRulesTab.tsx
// Versions of the client-risk rules and who approved them. A new version is proposed, submitted, then approved by a
// different person once a compliance officer is named. Until one is approved the suggestions use the built-in defaults.
import { useState } from "react"
import { useQuery, useMutation, useQueryClient } from "@tanstack/react-query"
import { ShieldAlert } from "lucide-react"
import { apiClient } from "../../api/client"
import { usePermission } from "../../hooks/usePermission"
import Chip, { type ChipTone } from "../../components/ui/Chip"
import { EmptyState } from "../../components/ui/EmptyState"
import { FACTOR_LABEL, STATE_TEXT, STATUS_TEXT, type RuleDraft, draftProblem, changes } from "./riskRules.logic"
import { card, inp, btn, btnPrimary, btnDanger, th, thNum, td, tdNum, muted, Field, Notice, Loading, TableWrap, Actions } from "./ui"
import { todayIso } from "./localDate"

const unwrap = (r: any) => r.data?.data ?? r.data
const today = () => todayIso()
const STATUS_TONE: Record<string, ChipTone> = { DRAFT: "neutral", SUBMITTED: "warn", APPROVED: "ok", REJECTED: "bad" }
const base = "/api/v1/accountant/risk-rules"

export default function RiskRulesTab() {
  const qc = useQueryClient()
  const canManage = usePermission("ACCOUNTANT_RISK_RULES_MANAGE")
  const canApprove = usePermission("ACCOUNTANT_RISK_RULES_APPROVE")
  const [draft, setDraft] = useState<RuleDraft | null>(null)
  const [officer, setOfficer] = useState<{ name: string; ref: string } | null>(null)
  const [rejecting, setRejecting] = useState<{ id: string; reason: string } | null>(null)
  const [error, setError] = useState("")
  const { data, isLoading, isError } = useQuery<any>({ queryKey: ["acc-risk-rules"], queryFn: async () => unwrap(await apiClient.get(base)) })
  const done = () => { setError(""); setDraft(null); setOfficer(null); setRejecting(null); qc.invalidateQueries({ queryKey: ["acc-risk-rules"] }) }
  const fail = (e: any) => setError(e?.response?.data?.message ?? "That did not work. Try again.")
  const propose = useMutation({ mutationFn: (d: RuleDraft) => apiClient.post(base, { effectiveFrom: d.effectiveFrom, summary: d.summary, points: d.points, mediumFrom: d.mediumFrom, highFrom: d.highFrom, highRiskCountries: d.countries }), onSuccess: done, onError: fail })
  const submit = useMutation({ mutationFn: (id: string) => apiClient.post(`${base}/${id}/submit`), onSuccess: done, onError: fail })
  const approve = useMutation({ mutationFn: (id: string) => apiClient.post(`${base}/${id}/approve`, { approvedOn: today() }), onSuccess: done, onError: fail })
  const reject = useMutation({ mutationFn: (a: { id: string; reason: string }) => apiClient.post(`${base}/${a.id}/reject`, { reason: a.reason }), onSuccess: done, onError: fail })
  const name = useMutation({ mutationFn: (o: { name: string; ref: string }) => apiClient.put(`${base}/officer`, { name: o.name, appointmentRef: o.ref || null }), onSuccess: done, onError: fail })
  if (isError) return <Notice tone="bad">Risk rules could not be loaded. You need permission to see FICA risk profiles.</Notice>
  if (isLoading || !data) return <Loading what="risk rules" />
  const keys: string[] = data.factorKeys
  const inForce = data.sets.find((s: any) => s.inForce)
  const startFrom = inForce?.points ?? data.defaultPoints
  const problem = draft ? draftProblem(draft, keys) : ""
  const startDraft = () => setDraft({ effectiveFrom: today(), summary: "", points: { ...startFrom }, mediumFrom: inForce?.mediumFrom ?? data.defaultMediumFrom, highFrom: inForce?.highFrom ?? data.defaultHighFrom, countries: (inForce?.highRiskCountries ?? []).join(",") })
  const approved = data.state === "APPROVED"
  return (
    <div>
      <section style={card} aria-labelledby="rr-title">
        <div style={{ display: "flex", justifyContent: "space-between", alignItems: "center", gap: 12, flexWrap: "wrap" }}>
          <h3 className="hf-acc-h" id="rr-title" style={{ margin: 0, fontSize: 15 }}>Client risk rules</h3>
          <Chip tone={approved ? "ok" : "warn"}>{approved ? "Approved rules in force" : "Pending approval"}</Chip>
        </div>
        <p style={{ margin: "8px 0 0", fontSize: 13 }}>{STATE_TEXT[data.state]}.</p>
        <p style={{ ...muted, margin: "4px 0 0" }}>These rules only change the suggested rating. Staff still set the rating. Recorded assessments keep the rule version they used and are never rewritten.</p>
      </section>

      <section style={card} aria-labelledby="rr-officer">
        <h4 className="hf-acc-h" id="rr-officer" style={{ margin: "0 0 6px", fontSize: 14 }}>Compliance officer</h4>
        {data.canApprove
          ? <p style={{ fontSize: 13, margin: 0 }}>{data.officer.name}{data.officer.appointmentRef ? <span style={muted}> · {data.officer.appointmentRef}</span> : null}</p>
          : <Notice tone="warn">No compliance officer is named. Risk rules cannot be approved until one is.</Notice>}
        {canManage && !officer && <Actions><button style={data.canApprove ? btn : btnPrimary} onClick={() => setOfficer({ name: data.officer?.name ?? "", ref: data.officer?.appointmentRef ?? "" })}>{data.canApprove ? "Change" : "Name the compliance officer"}</button></Actions>}
        {officer && (
          <>
            <div className="hf-acc-grid" style={{ marginTop: 8 }}>
              <Field label="Full name"><input style={inp} value={officer.name} onChange={e => setOfficer({ ...officer, name: e.target.value })} /></Field>
              <Field label="Appointment reference (optional)"><input style={inp} value={officer.ref} onChange={e => setOfficer({ ...officer, ref: e.target.value })} /></Field>
            </div>
            <Actions><button style={btnPrimary} disabled={!officer.name.trim() || name.isPending} onClick={() => name.mutate(officer)}>Save officer</button><button style={btn} onClick={() => setOfficer(null)}>Cancel</button></Actions>
          </>
        )}
      </section>

      {error && <Notice tone="bad">{error}</Notice>}
      {canManage && !draft && <div style={{ marginBottom: 14 }}><button style={btnPrimary} onClick={startDraft}>Propose a new version</button></div>}

      {draft && (
        <section style={card} aria-labelledby="rr-new">
          <h4 className="hf-acc-h" id="rr-new" style={{ margin: "0 0 2px", fontSize: 14 }}>New version</h4>
          <p style={{ ...muted, margin: "0 0 10px" }}>Starts from {inForce ? `version ${inForce.version}` : "the built-in defaults"}. Nothing changes until it is submitted and approved.</p>
          <div className="hf-acc-grid">
            <Field label="Takes effect from"><input style={inp} type="date" value={draft.effectiveFrom} onChange={e => setDraft({ ...draft, effectiveFrom: e.target.value })} /></Field>
            <Field label="What changed, and why" span><input style={inp} maxLength={300} value={draft.summary} onChange={e => setDraft({ ...draft, summary: e.target.value })} /></Field>
          </div>
          <TableWrap>
            <table style={{ marginTop: 10 }}>
              <thead><tr><th scope="col" style={th}>Factor</th><th scope="col" style={{ ...thNum, width: 90 }}>Points (0–10)</th></tr></thead>
              <tbody>
                {keys.map(k => (
                  <tr key={k}>
                    <th scope="row" style={{ ...td, textAlign: "left", fontWeight: 400, verticalAlign: "middle" }}>{FACTOR_LABEL[k] ?? k}</th>
                    <td style={{ ...tdNum, verticalAlign: "middle" }}><input aria-label={`Points for ${FACTOR_LABEL[k] ?? k}`} aria-invalid={!Number.isInteger(draft.points[k]) || draft.points[k] < 0 || draft.points[k] > 10} style={{ ...inp, textAlign: "right" }} type="number" min={0} max={10} value={Number.isNaN(draft.points[k]) ? "" : draft.points[k]} onChange={e => setDraft({ ...draft, points: { ...draft.points, [k]: e.target.value === "" ? NaN : Number(e.target.value) } })} /></td>
                  </tr>
                ))}
              </tbody>
            </table>
          </TableWrap>
          <div className="hf-acc-grid" style={{ marginTop: 10 }}>
            <Field label="Medium starts at (points)"><input style={inp} type="number" min={1} value={draft.mediumFrom} onChange={e => setDraft({ ...draft, mediumFrom: Number(e.target.value) })} /></Field>
            <Field label="High starts at (points)"><input style={inp} type="number" min={2} value={draft.highFrom} onChange={e => setDraft({ ...draft, highFrom: Number(e.target.value) })} /></Field>
            <Field label="High-risk countries" hint="Two-letter codes, comma separated, for example IR,KP. The practice's compliance officer decides this list." span>
              <input style={inp} value={draft.countries} onChange={e => setDraft({ ...draft, countries: e.target.value })} />
            </Field>
          </div>
          {problem && <Notice tone="bad">{problem}</Notice>}
          <Actions><button style={btnPrimary} disabled={!!problem || propose.isPending} onClick={() => propose.mutate(draft)}>Save draft</button><button style={btn} onClick={() => setDraft(null)}>Cancel</button></Actions>
        </section>
      )}

      {data.sets.length === 0 && !draft && (
        <EmptyState icon={<ShieldAlert size={18} />} title="No versions yet" text="Suggestions are using the built-in default weights. Propose a version when the compliance officer has settled the weights and the country list." />
      )}

      {data.sets.map((s: any, i: number) => {
        const prev = data.sets[i + 1]
        const diff = changes(prev?.points ?? data.defaultPoints, s.points, keys)
        return (
          <section key={s.id} style={card} aria-label={`Version ${s.version}`}>
            <div style={{ display: "flex", justifyContent: "space-between", alignItems: "center", gap: 8, flexWrap: "wrap" }}>
              <strong style={{ fontSize: 14 }}>Version {s.version}</strong>
              <span style={{ display: "flex", gap: 6, alignItems: "center" }}>
                {s.inForce && <Chip tone="info">In force</Chip>}
                <Chip tone={STATUS_TONE[s.status] ?? "neutral"}>{STATUS_TEXT[s.status] ?? s.status}</Chip>
              </span>
            </div>
            <p style={{ fontSize: 13, margin: "6px 0 2px" }}>{s.summary}</p>
            <div style={muted}>From {s.effectiveFrom} · Medium from {s.mediumFrom}, High from {s.highFrom}{s.highRiskCountries.length ? ` · Countries: ${s.highRiskCountries.join(", ")}` : ""}</div>
            {diff.length > 0 && <><div style={{ ...muted, marginTop: 8, fontWeight: 600 }}>Changed from {prev ? `version ${prev.version}` : "the built-in defaults"}</div><ul className="hf-acc-list" style={{ fontSize: 12.5, margin: "2px 0 0", paddingLeft: 18 }}>{diff.map((d: string) => <li key={d}>{d}</li>)}</ul></>}
            {s.status === "APPROVED" && <div style={{ ...muted, marginTop: 6 }}>Approved {s.approvedOn} under compliance officer {s.officerName}.</div>}
            {s.status === "REJECTED" && <div style={{ ...muted, marginTop: 6 }}>Rejected: {s.rejectReason}</div>}
            {s.status === "DRAFT" && canManage && <Actions><button style={btnPrimary} disabled={submit.isPending} onClick={() => submit.mutate(s.id)}>Submit for approval</button></Actions>}
            {s.status === "SUBMITTED" && canApprove && rejecting?.id !== s.id && (
              <Actions><button style={btnPrimary} disabled={approve.isPending} onClick={() => approve.mutate(s.id)}>Approve</button><button style={btnDanger} onClick={() => setRejecting({ id: s.id, reason: "" })}>Reject</button></Actions>
            )}
            {rejecting && rejecting.id === s.id && (
              <>
                <div style={{ marginTop: 8 }}><Field label="Reason for rejecting"><input style={inp} value={rejecting.reason} onChange={e => setRejecting({ id: s.id, reason: e.target.value })} /></Field></div>
                <Actions><button style={btnDanger} disabled={!rejecting.reason.trim() || reject.isPending} onClick={() => reject.mutate(rejecting)}>Reject version</button><button style={btn} onClick={() => setRejecting(null)}>Cancel</button></Actions>
              </>
            )}
            <details style={{ fontSize: 12, marginTop: 8 }}><summary>History ({s.history.length})</summary>
              {s.history.map((h: any, j: number) => <div key={j} style={{ padding: "2px 0" }}>{String(h.actedAt).slice(0, 10)} · {h.action}{h.note ? ` · ${h.note}` : ""}</div>)}
            </details>
          </section>
        )
      })}
    </div>
  )
}
