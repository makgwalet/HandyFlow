// The Lifecycle tab of an engagement: what stops it starting, each person's independence declaration, the request to start, and the later moves.

import { useState } from "react"
import { useQuery, useMutation, useQueryClient } from "@tanstack/react-query"
import { apiClient } from "../../api/client"
import { useAuth } from "../../hooks/useAuth"
import { usePermissions } from "../../hooks/usePermission"
import {
  type LifecycleView, STEPS, statusLabel, declarationText, declarationProblem, waiting, canAskToStart, movesFrom, reasonProblem, CONFLICT_CODE, SEPARATION_CODE, type Move,
} from "./lifecycle.logic"

const base = (id: string) => `/api/v1/internal-audit/engagements/${id}/lifecycle`
const unwrap = <T,>(r: { data: { data?: T } & T }) => (r.data?.data ?? r.data) as T
const errorOf = (e: any, fallback: string) => e?.response?.data?.message ?? fallback
const codeOf = (e: any) => e?.response?.data?.errorCode ?? e?.response?.data?.code
const btn: React.CSSProperties = { padding: "4px 10px", borderRadius: 6, border: "1px solid var(--hf-border)", background: "var(--hf-surface)", fontSize: 12, fontWeight: 600, cursor: "pointer", color: "var(--hf-text-muted)" }
const primary: React.CSSProperties = { ...btn, background: "var(--hf-primary)", borderColor: "var(--hf-primary)", color: "var(--hf-on-primary, #fff)" }

export function EngagementLifecycle({ engagementId }: { engagementId: string }) {
  const qc = useQueryClient()
  const { user } = useAuth()
  const myId: string | null = (user as any)?.userId ?? (user as any)?.id ?? null
  const canManage = usePermissions(["AUDIT_MANAGE", "AUDIT_ENGAGEMENT_MANAGE"])
  const canApprove = usePermissions(["AUDIT_ADMIN", "AUDIT_HEAD_APPROVE", "AUDIT_PLAN_APPROVE"])
  const [error, setError] = useState("")
  const [conflict, setConflict] = useState(false)
  const [description, setDescription] = useState("")
  const [showDeclare, setShowDeclare] = useState(false)

  const key = ["ia-lifecycle", engagementId]
  const q = useQuery<LifecycleView>({ queryKey: key, queryFn: async () => unwrap<LifecycleView>(await apiClient.get(base(engagementId))) })
  const done = (v: LifecycleView) => { qc.setQueryData(key, v); qc.invalidateQueries({ queryKey: ["ia-engagements"] }); setError("") }
  const post = (path: string, body?: unknown) => apiClient.post(`${base(engagementId)}${path}`, body).then(r => unwrap<LifecycleView>(r))

  const declare = useMutation({
    mutationFn: () => post("/declaration", { hasConflict: conflict, description: description.trim() }),
    onSuccess: v => { done(v); setShowDeclare(false); setDescription(""); setConflict(false) },
    onError: (e: any) => setError(errorOf(e, "Could not record the declaration")),
  })
  const ask = useMutation({ mutationFn: (note?: string) => post("/start-requests", { note }), onSuccess: done, onError: (e: any) => setError(errorOf(e, "Could not ask to start")) })
  const decide = useMutation({
    mutationFn: ({ id, verb, note }: { id: string; verb: "approve" | "reject" | "withdraw"; note?: string }) => post(`/start-requests/${id}/${verb}`, verb === "withdraw" ? undefined : { note }),
    onSuccess: done,
    onError: (e: any, vars) => {
      const code = codeOf(e)
      if ((code === SEPARATION_CODE || code === CONFLICT_CODE) && vars.verb === "approve" && !vars.note) {
        const note = (window.prompt(`${errorOf(e, "A reason is needed.")}\n\nReason (10 to 500 characters):`) ?? "").trim()
        if (!reasonProblem(note)) { decide.mutate({ id: vars.id, verb: "approve", note }); return }
      }
      setError(errorOf(e, "Could not record the decision"))
    },
  })
  const move = useMutation({
    mutationFn: ({ to, reason }: { to: string; reason?: string }) => post("/move", { to, reason }),
    onSuccess: done, onError: (e: any) => setError(errorOf(e, "Could not move the engagement")),
  })

  if (q.isLoading) return <p style={{ fontSize: 12, color: "var(--hf-text-faint)" }}>Loading…</p>
  if (q.isError || !q.data) return <p role="alert" style={{ fontSize: 12, color: "var(--hf-danger-text)" }}>The lifecycle could not be loaded.</p>
  const v = q.data
  const pending = waiting(v)
  const me = v.team.find(t => t.userId === myId)
  const busy = ask.isPending || decide.isPending || move.isPending

  const reject = (id: string) => {
    const note = (window.prompt("Why is the start rejected? (10 to 500 characters)") ?? "").trim()
    if (!note) return
    const problem = reasonProblem(note)
    if (problem) setError(problem); else decide.mutate({ id, verb: "reject", note })
  }
  const doMove = (m: Move) => {
    let reason: string | undefined
    if (m.needsReason) {
      reason = (window.prompt(`${m.label}. Reason (10 to 500 characters):`) ?? "").trim()
      if (!reason) return
      const problem = reasonProblem(reason)
      if (problem) { setError(problem); return }
    }
    move.mutate({ to: m.to, reason })
  }

  return (
    <div style={{ display: "grid", gap: 12 }}>
      <ol aria-label="Engagement stages" style={{ listStyle: "none", margin: 0, padding: 0, display: "flex", gap: 6, flexWrap: "wrap" }}>
        {STEPS.map(s => (
          <li key={s} aria-current={s === v.status ? "step" : undefined}
            style={{ padding: "4px 10px", borderRadius: 999, fontSize: 12, fontWeight: s === v.status ? 700 : 500, border: "1px solid var(--hf-border)",
              background: s === v.status ? "var(--hf-info-soft)" : "transparent", color: s === v.status ? "var(--hf-primary-text)" : "var(--hf-text-faint)" }}>{statusLabel(s)}</li>
        ))}
      </ol>
      {error && <p role="alert" style={{ color: "var(--hf-danger-text)", fontSize: 12, margin: 0 }}>{error}</p>}

      {v.status === "PLANNING" && (
        <div>
          <div style={{ fontSize: 11, fontWeight: 700, color: "var(--hf-text-faint)", textTransform: "uppercase", marginBottom: 4 }}>Before fieldwork can start</div>
          {v.notReady.length === 0
            ? <p style={{ fontSize: 12, margin: 0, color: "var(--hf-success-text)" }}>Ready: objectives, scope, a lead and every declaration are in place.</p>
            : <ul style={{ margin: 0, paddingLeft: 18, fontSize: 12 }}>{v.notReady.map(p => <li key={p}>{p}</li>)}</ul>}
        </div>
      )}

      <div>
        <div style={{ fontSize: 11, fontWeight: 700, color: "var(--hf-text-faint)", textTransform: "uppercase", marginBottom: 4 }}>Independence declarations</div>
        {v.team.length === 0 ? <p style={{ fontSize: 12, margin: 0, color: "var(--hf-text-faint)" }}>No one is assigned yet. Add people on the Team tab.</p> : (
          <ul style={{ listStyle: "none", margin: 0, padding: 0, display: "grid", gap: 4 }}>
            {v.team.map(t => (
              <li key={t.userId} style={{ fontSize: 12, display: "flex", gap: 8 }}>
                <strong>{t.name}</strong><span style={{ color: "var(--hf-text-faint)" }}>{t.role.toLowerCase().replace(/_/g, " ")}</span>
                <span style={{ color: t.hasConflict ? "var(--hf-warning-text-strong)" : t.hasConflict === false ? "var(--hf-success-text)" : "var(--hf-text-faint)" }}>{declarationText(t)}</span>
              </li>
            ))}
          </ul>
        )}
        {me && !showDeclare && <button style={{ ...btn, marginTop: 6 }} onClick={() => setShowDeclare(true)}>{me.hasConflict === null ? "Make my declaration" : "Change my declaration"}</button>}
        {me && showDeclare && (
          <div style={{ marginTop: 8, display: "grid", gap: 6, maxWidth: 480 }}>
            <label style={{ fontSize: 12, display: "flex", gap: 6, alignItems: "center" }}>
              <input type="checkbox" checked={conflict} onChange={e => setConflict(e.target.checked)} /> I have a conflict of interest or an independence problem on this engagement
            </label>
            {conflict && <textarea aria-label="Describe the conflict" value={description} onChange={e => setDescription(e.target.value)} rows={3} maxLength={500} placeholder="Describe the conflict" style={{ fontSize: 12 }} />}
            {declarationProblem(conflict, description) && conflict && description.length > 0 && <span style={{ fontSize: 11, color: "var(--hf-danger-text)" }}>{declarationProblem(conflict, description)}</span>}
            <div style={{ display: "flex", gap: 6 }}>
              <button style={primary} disabled={declare.isPending || !!declarationProblem(conflict, description)} onClick={() => declare.mutate()}>{declare.isPending ? "Saving…" : "Save declaration"}</button>
              <button style={btn} onClick={() => setShowDeclare(false)}>Cancel</button>
            </div>
          </div>
        )}
      </div>

      {v.status === "PLANNING" && (
        <div>
          {pending ? (
            <div style={{ padding: 10, border: "1px solid var(--hf-border)", borderRadius: 8, background: "var(--hf-surface-muted)", fontSize: 12 }}>
              <div><strong>Waiting for approval to start fieldwork</strong>{pending.note ? `: ${pending.note}` : ""}</div>
              {v.conflicts > 0 && <div style={{ color: "var(--hf-warning-text-strong)" }}>{v.conflicts} declared conflict{v.conflicts === 1 ? "" : "s"}. Approving needs a recorded reason.</div>}
              <div style={{ display: "flex", gap: 6, marginTop: 6 }}>
                {canApprove && <>
                  <button style={btn} disabled={busy} onClick={() => decide.mutate({ id: pending.id, verb: "approve" })}>Approve</button>
                  <button style={btn} disabled={busy} onClick={() => reject(pending.id)}>Reject</button>
                </>}
                {pending.requestedBy === myId && <button style={btn} disabled={busy} onClick={() => decide.mutate({ id: pending.id, verb: "withdraw" })}>Withdraw</button>}
              </div>
            </div>
          ) : (
            <>
              {v.startRequest?.status === "REJECTED" && <p style={{ fontSize: 12, margin: "0 0 6px", color: "var(--hf-warning-text-strong)" }}>The last request was rejected{v.startRequest.decisionNote ? `: ${v.startRequest.decisionNote}` : ""}.</p>}
              {canManage && canAskToStart(v) && <button style={primary} disabled={busy || v.notReady.length > 0} onClick={() => ask.mutate(undefined)}>Ask to start fieldwork</button>}
            </>
          )}
        </div>
      )}

      {canManage && movesFrom(v).length > 0 && (
        <div style={{ display: "flex", gap: 6, flexWrap: "wrap" }}>
          {movesFrom(v).map(m => <button key={m.to} style={m.to === "CLOSED" ? primary : btn} disabled={busy} onClick={() => doMove(m)}>{m.label}</button>)}
          {v.status === "REPORTING" && !v.issuedReport && <span style={{ fontSize: 11, color: "var(--hf-text-faint)", alignSelf: "center" }}>No report has been issued; closing needs a reason.</span>}
        </div>
      )}
      {v.status === "CLOSED" && <p style={{ fontSize: 12, margin: 0, color: "var(--hf-text-faint)" }}>This engagement is closed.</p>}
    </div>
  )
}
