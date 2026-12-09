// Moving workpaper files into the Documents service, step by step, and (separately) releasing the old database copy. Hidden if it cannot be loaded.

import { useState } from "react"
import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query"
import { apiClient } from "../../api/client"
import { usePermission } from "../../hooks/usePermission"
import { Panel } from "./auditUi"
import { GATES, GATE_LABEL, STATUS_ORDER, engagementRows, gateState, labelOf, nextStep, noteProblem, percentText, pilotText, resultText, scopeBody, type Step } from "./documentMigration.logic"

const unwrap = <T,>(r: { data: { data?: T } & T }) => (r.data?.data ?? r.data) as T
const errorOf = (e: any, fallback: string) => e?.response?.data?.message ?? fallback
const base = "/api/v1/internal-audit/document-migration"
const btn: React.CSSProperties = { padding: "4px 10px", borderRadius: 6, border: "1px solid var(--hf-border)", background: "var(--hf-surface)", fontSize: 12, fontWeight: 600, cursor: "pointer", color: "var(--hf-text)" }
const primary: React.CSSProperties = { ...btn, background: "var(--hf-primary)", borderColor: "var(--hf-primary)", color: "var(--hf-primary-text, #fff)" }
const muted: React.CSSProperties = { color: "var(--hf-text-muted)" }

interface Item { id: string; fileName: string; versionNumber: number; status: string; reason?: string | null }
interface Overview { byStatus: Record<string, number>; total: number; percentDone: number; needsAttention: number; fallbacksLast7Days: number; attention: Item[]; note: string }
interface Readiness { ready: boolean; blockers: string[]; gates: Record<string, { at: string; by: string; note?: string }>; cutOver: number; eligibleNow: number; inRollbackPeriod: number; released: number; rollbackDays: number; note: string }

export function DocumentMigrationPanel() {
  const qc = useQueryClient()
  const canMove = usePermission("AUDIT_DOCUMENT_MIGRATE")
  const [message, setMessage] = useState("")
  const [error, setError] = useState("")
  const [excluding, setExcluding] = useState<string | null>(null)
  const [reason, setReason] = useState("")
  const [confirm, setConfirm] = useState<"rollback" | "release" | null>(null)
  const [note, setNote] = useState<Record<string, string>>({})
  const [pilot, setPilot] = useState("")

  const q = useQuery<Overview>({ queryKey: ["ia-doc-migration"], retry: false, queryFn: async () => unwrap(await apiClient.get(base)) })
  const engQ = useQuery<{ id: string; name: string }[]>({ queryKey: ["ia-doc-migration-engagements"], retry: false, queryFn: async () => engagementRows((await apiClient.get("/api/v1/internal-audit/engagements")).data) })
  const c = useQuery<Readiness>({ queryKey: ["ia-doc-cleanup"], retry: false, queryFn: async () => unwrap(await apiClient.get(`${base}/cleanup`)) })
  const refresh = () => { qc.invalidateQueries({ queryKey: ["ia-doc-migration"] }); qc.invalidateQueries({ queryKey: ["ia-doc-cleanup"] }) }

  const run = useMutation({
    mutationFn: async (a: { kind: "discover" | "copy" | "verify" | "cutover" | "rollback" | "release" | "recover"; path: string; body?: object }) => ({ kind: a.kind, r: unwrap<Record<string, any>>(await apiClient.post(`${base}${a.path}`, a.body ?? {})) }),
    onSuccess: ({ kind, r }) => { setError(""); setConfirm(null); setMessage(resultText(kind, r)); refresh() },
    onError: e => { setConfirm(null); setMessage(""); setError(errorOf(e, "That did not work. Try again; if it keeps failing, contact support.")) },
  })
  const item = useMutation({
    mutationFn: (a: { id: string; what: "retry" | "exclude"; body?: object }) => apiClient.post(`${base}/items/${a.id}/${a.what}`, a.body ?? {}).then(r => unwrap(r)),
    onSuccess: () => { setError(""); setExcluding(null); setReason(""); refresh() },
    onError: e => setError(errorOf(e, "That did not work.")),
  })
  const test = useMutation({
    mutationFn: async () => unwrap<{ tested: number; failed: number; recorded: boolean; problems: string[] }>(await apiClient.post(`${base}/cleanup/retrieval-test`, {})),
    onSuccess: r => { setError(""); setMessage(r.recorded ? `Read ${r.tested} file(s) back from Documents: all matched. Recorded.` : `Not recorded. ${r.problems.slice(0, 3).join(" ")}`); refresh() },
    onError: e => setError(errorOf(e, "The test could not run.")),
  })
  const confirmGate = useMutation({
    mutationFn: (a: { gate: string; note: string }) => apiClient.post(`${base}/cleanup/confirm`, a).then(r => unwrap(r)),
    onSuccess: (_d, a) => { setError(""); setMessage(`${GATE_LABEL[a.gate]} recorded.`); setNote(n => ({ ...n, [a.gate]: "" })); refresh() },
    onError: e => setError(errorOf(e, "That could not be recorded.")),
  })

  if (q.isError || !q.data) return null
  const o = q.data
  const next = nextStep(o.byStatus)
  const busy = run.isPending || item.isPending
  const go = (step: Exclude<Step, null>) => run.mutate({ kind: step, path: `/${step}`, body: step === "discover" ? { limit: 500 } : step === "cutover" ? scopeBody(25, pilot) : { limit: 25 } })
  const stepLabel: Record<Exclude<Step, null>, string> = { discover: "Look for stored files", copy: "Copy next batch", verify: "Check copies", cutover: "Cut over next batch" }
  const cl = c.data

  return (
    <Panel title="Moving workpaper files to the document store">
      <div style={{ display: "grid", gap: 10, fontSize: 13 }}>
        <p style={{ margin: 0, ...muted }}>{o.note}</p>
        {error && <p role="alert" style={{ margin: 0, color: "var(--hf-danger-text)" }}>{error}</p>}
        {message && <p role="status" style={{ margin: 0 }}>{message}</p>}
        {o.fallbacksLast7Days > 0 && <p role="alert" style={{ margin: 0, color: "var(--hf-danger-text)" }}>Documents could not give back the right bytes {o.fallbacksLast7Days} time(s) in the last 7 days. The database copy was used. Find out why before going further.</p>}

        <div aria-label="Progress"><strong>{percentText(o.percentDone)}</strong> <span style={muted}>of {o.total} stored file version(s)</span></div>
        <ul style={{ margin: 0, padding: 0, listStyle: "none", display: "flex", gap: 6, flexWrap: "wrap" }}>
          {STATUS_ORDER.filter(s => (o.byStatus[s] ?? 0) > 0).map(s => <li key={s} style={{ border: "1px solid var(--hf-border)", borderRadius: 999, padding: "2px 10px" }}>{labelOf(s)}: {o.byStatus[s]}</li>)}
        </ul>

        <p style={{ margin: 0 }}>{next.text}</p>
        {canMove && (engQ.data ?? []).length > 0 && (o.byStatus.VERIFIED ?? 0) + (o.byStatus.CUTOVER ?? 0) > 0 && (
          <label style={{ display: "flex", gap: 8, alignItems: "center", flexWrap: "wrap" }}>
            <span>Cut over and roll back for:</span>
            <select aria-label="Engagement to pilot on" value={pilot} onChange={e => setPilot(e.target.value)} style={{ fontSize: 12, padding: "3px 6px" }}>
              <option value="">All engagements</option>
              {(engQ.data ?? []).map(e => <option key={e.id} value={e.id}>{e.name}</option>)}
            </select>
            <span style={muted}>{pilotText((engQ.data ?? []).find(e => e.id === pilot)?.name ?? null)}</span>
          </label>
        )}
        {canMove && (
          <div style={{ display: "flex", gap: 8, flexWrap: "wrap" }}>
            {next.step && <button type="button" style={primary} disabled={busy} onClick={() => go(next.step!)}>{stepLabel[next.step]}</button>}
            {next.step !== "discover" && <button type="button" style={btn} disabled={busy} onClick={() => go("discover")}>{stepLabel.discover}</button>}
            <button type="button" style={btn} disabled={busy} onClick={() => run.mutate({ kind: "recover", path: "/recover" })} title="Put back files stuck in copying for over fifteen minutes">Recover stuck copies</button>
            {(o.byStatus.CUTOVER ?? 0) > 0 && (confirm === "rollback"
              ? <span style={{ display: "inline-flex", gap: 6, alignItems: "center" }}>{pilot ? "Serve this engagement's files from the database again?" : "Serve every file from the database again?"} <button type="button" style={btn} disabled={busy} onClick={() => run.mutate({ kind: "rollback", path: "/rollback", body: scopeBody(null, pilot) })}>Yes, roll back</button><button type="button" style={btn} onClick={() => setConfirm(null)}>No</button></span>
              : <button type="button" style={btn} disabled={busy} onClick={() => setConfirm("rollback")}>Roll back to the database</button>)}
          </div>
        )}

        {o.attention.length > 0 && (
          <div>
            <h4 style={{ margin: "4px 0", fontSize: 12 }}>Needs attention ({o.needsAttention})</h4>
            <ul style={{ margin: 0, paddingLeft: 18, display: "grid", gap: 6 }}>
              {o.attention.map(i => (
                <li key={i.id}>
                  <strong>{i.fileName}</strong> (version {i.versionNumber}) <span style={muted}>{labelOf(i.status)}{i.reason ? `: ${i.reason}` : ""}</span>
                  {canMove && excluding !== i.id && (
                    <span style={{ marginLeft: 8, display: "inline-flex", gap: 6 }}>
                      <button type="button" style={btn} disabled={busy} onClick={() => item.mutate({ id: i.id, what: "retry" })}>Try again</button>
                      <button type="button" style={btn} disabled={busy} onClick={() => { setExcluding(i.id); setReason("") }}>Leave out</button>
                    </span>
                  )}
                  {excluding === i.id && (
                    <span style={{ marginLeft: 8, display: "inline-flex", gap: 6 }}>
                      <input aria-label="Why leave this file out" value={reason} onChange={e => setReason(e.target.value)} placeholder="Why (required)" style={{ padding: "3px 6px", fontSize: 12 }} />
                      <button type="button" style={btn} disabled={busy || reason.trim() === ""} onClick={() => item.mutate({ id: i.id, what: "exclude", body: { reason: reason.trim() } })}>Leave out</button>
                      <button type="button" style={btn} onClick={() => setExcluding(null)}>Cancel</button>
                    </span>
                  )}
                </li>
              ))}
            </ul>
          </div>
        )}

        {cl && (
          <div style={{ borderTop: "1px solid var(--hf-border)", paddingTop: 10, display: "grid", gap: 8 }}>
            <h4 style={{ margin: 0, fontSize: 12 }}>Releasing the old database copy</h4>
            <p style={{ margin: 0, ...muted }}>{cl.note}</p>
            <p style={{ margin: 0 }}>{cl.cutOver} file(s) served from Documents; {cl.eligibleNow} past the {cl.rollbackDays}-day rollback period, {cl.inRollbackPeriod} still inside it, {cl.released} already released.</p>
            <ul style={{ margin: 0, paddingLeft: 18, display: "grid", gap: 6 }}>
              {GATES.map(g => {
                const st = gateState(cl.gates[g]?.at)
                return (
                  <li key={g}>
                    <strong>{GATE_LABEL[g]}</strong>: {st === "missing" ? "not confirmed" : st === "stale" ? "confirmed too long ago, confirm again" : "confirmed"}{cl.gates[g]?.at ? ` (${new Date(cl.gates[g].at).toLocaleDateString()})` : ""}{cl.gates[g]?.note ? <span style={muted}> {cl.gates[g].note}</span> : null}
                    {g === "RETRIEVAL_TESTED"
                      ? <button type="button" style={{ ...btn, marginLeft: 8 }} disabled={test.isPending} onClick={() => test.mutate()}>Run the test</button>
                      : (
                        <span style={{ marginLeft: 8, display: "inline-flex", gap: 6 }}>
                          <input aria-label={`${GATE_LABEL[g]} note`} value={note[g] ?? ""} onChange={e => setNote(n => ({ ...n, [g]: e.target.value }))} placeholder={g === "BACKUPS_VERIFIED" ? "Which backup, and how it was tested" : "Who approved, and on what basis"} style={{ padding: "3px 6px", fontSize: 12, minWidth: 220 }} />
                          <button type="button" style={btn} disabled={confirmGate.isPending || noteProblem(note[g] ?? "") !== null} onClick={() => confirmGate.mutate({ gate: g, note: (note[g] ?? "").trim() })}>Confirm</button>
                        </span>
                      )}
                  </li>
                )
              })}
            </ul>
            {cl.blockers.length > 0 && <ul aria-label="What is stopping a release" style={{ margin: 0, paddingLeft: 18, color: "var(--hf-danger-text)" }}>{cl.blockers.map((b, i) => <li key={i}>{b}</li>)}</ul>}
            <div>
              {confirm === "release"
                ? <span style={{ display: "inline-flex", gap: 6, alignItems: "center" }}>This blanks the database copy of up to 25 files and cannot be rolled back (restoring from Documents is possible). <button type="button" style={btn} disabled={busy} onClick={() => run.mutate({ kind: "release", path: "/cleanup/release", body: { limit: 25 } })}>Yes, release</button><button type="button" style={btn} onClick={() => setConfirm(null)}>No</button></span>
                : <button type="button" style={btn} disabled={busy || !cl.ready || cl.eligibleNow === 0} onClick={() => setConfirm("release")}>Release next batch</button>}
            </div>
          </div>
        )}
      </div>
    </Panel>
  )
}
