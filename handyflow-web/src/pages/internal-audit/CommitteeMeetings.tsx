// Committee meetings: the committee's own view of meetings, the reports in each pack and the decisions taken.
// Committee members read; the head of internal audit prepares meetings, builds the pack and records decisions.

import { useState } from "react"
import { useQuery, useMutation, useQueryClient } from "@tanstack/react-query"
import { apiClient } from "../../api/client"
import { auditReportsApi } from "../../api/auditReports.api"
import { usePermissions } from "../../hooks/usePermission"
import { Panel } from "./auditUi"
import { CommitteeResponses } from "./CommitteeResponses"
import { CommitteeMinutes } from "./CommitteeMinutes"
import {
  type MeetingRow, type MeetingView, type PackReportView, canChangeMeeting, canDecide, decisionProblem, doneProblem, meetingProblem, meetingStatusLabel, openDecisionsText, orderMeetings, reportLabel,
} from "./committeeMeetings.logic"

const unwrap = <T,>(r: { data: { data?: T } & T }) => (r.data?.data ?? r.data) as T
const base = "/api/v1/internal-audit/committee/meetings"
const MUTED = "var(--hf-text-muted)"
const btn: React.CSSProperties = { padding: "4px 10px", borderRadius: 6, border: "1px solid var(--hf-border)", background: "var(--hf-surface)", fontSize: 12, fontWeight: 600, cursor: "pointer", color: MUTED }
const field: React.CSSProperties = { padding: "4px 8px", fontSize: 12, borderRadius: 6, border: "1px solid var(--hf-border)", background: "var(--hf-surface)", color: "var(--hf-text)" }
const today = () => new Date().toISOString().slice(0, 10)

export function CommitteeMeetings() {
  const qc = useQueryClient()
  const isHead = usePermissions(["AUDIT_ADMIN", "AUDIT_HEAD_APPROVE"])
  const [openId, setOpenId] = useState<string | null>(null)
  const [readId, setReadId] = useState<string | null>(null)
  const [error, setError] = useState("")
  const [nm, setNm] = useState({ title: "", date: "", agenda: "" })
  const [dec, setDec] = useState({ text: "", owner: "", due: "" })
  const [done, setDone] = useState<Record<string, string>>({})
  const [pick, setPick] = useState("")

  const list = useQuery<MeetingRow[]>({ queryKey: ["ia-committee-meetings"], queryFn: async () => unwrap<MeetingRow[]>(await apiClient.get(base)) })
  const meeting = useQuery<MeetingView>({ queryKey: ["ia-committee-meeting", openId], queryFn: async () => unwrap<MeetingView>(await apiClient.get(`${base}/${openId}`)), enabled: !!openId })
  const report = useQuery<PackReportView>({ queryKey: ["ia-committee-report", openId, readId], queryFn: async () => unwrap<PackReportView>(await apiClient.get(`${base}/${openId}/reports/${readId}`)), enabled: !!openId && !!readId })
  const issued = useQuery({ queryKey: ["ia-issued-reports"], queryFn: async () => (await auditReportsApi.list()).filter(r => r.status === "ISSUED"), enabled: isHead && !!meeting.data && canChangeMeeting(meeting.data) })

  const apply = (v: MeetingView) => { qc.setQueryData(["ia-committee-meeting", v.id], v); qc.invalidateQueries({ queryKey: ["ia-committee-meetings"] }); qc.invalidateQueries({ queryKey: ["ia-committee-minutes"] }); setError("") }
  const fail = (e: any) => setError(e?.response?.data?.message ?? "Could not save")
  const create = useMutation({ mutationFn: () => apiClient.post(base, { title: nm.title.trim(), meetingDate: nm.date, agenda: nm.agenda.trim() || null }).then(r => unwrap<MeetingView>(r)), onSuccess: v => { apply(v); setOpenId(v.id); setNm({ title: "", date: "", agenda: "" }) }, onError: fail })
  const post = useMutation({ mutationFn: (p: { path: string; body?: object }) => apiClient.post(`${base}/${openId}${p.path}`, p.body ?? {}).then(r => unwrap<MeetingView>(r)), onSuccess: v => { apply(v); setPick(""); setDec({ text: "", owner: "", due: "" }); setDone({}) }, onError: fail })
  const removeReport = useMutation({ mutationFn: (id: string) => apiClient.delete(`${base}/${openId}/reports/${id}`).then(r => unwrap<MeetingView>(r)), onSuccess: apply, onError: fail })

  if (list.isLoading) return <div style={{ color: MUTED, fontSize: 13 }}>Loading…</div>
  if (list.isError || !list.data) return <div role="alert" style={{ color: "var(--hf-danger-text)", fontSize: 13 }}>Committee meetings could not be loaded.</div>
  const m = meeting.data
  const nmProblem = meetingProblem(nm.title, nm.date)

  return (
    <div style={{ display: "grid", gap: 14 }}>
      {error && <p role="alert" style={{ margin: 0, fontSize: 12, color: "var(--hf-danger-text)" }}>{error}</p>}
      <Panel title="Committee meetings">
        <div style={{ display: "grid", gap: 8, fontSize: 13 }}>
          {list.data.length === 0 && <span style={{ color: MUTED }}>No meetings yet.</span>}
          {orderMeetings(list.data, today()).map(r => (
            <div key={r.id} style={{ display: "flex", justifyContent: "space-between", gap: 8, alignItems: "center" }}>
              <span><strong>{r.title}</strong> <span style={{ color: MUTED }}>{r.meetingDate}, {meetingStatusLabel(r.status).toLowerCase()}, {r.reports} report{r.reports === 1 ? "" : "s"}{openDecisionsText(r) ? `, ${openDecisionsText(r)}` : ""}</span></span>
              <button style={btn} aria-expanded={openId === r.id} onClick={() => { setOpenId(openId === r.id ? null : r.id); setReadId(null) }}>{openId === r.id ? "Close" : "Open"}</button>
            </div>
          ))}
          {isHead && (
            <div style={{ display: "flex", gap: 6, flexWrap: "wrap", alignItems: "center", marginTop: 6 }}>
              <input aria-label="Meeting title" placeholder="Title" style={{ ...field, flex: 1, minWidth: 160 }} value={nm.title} onChange={e => setNm({ ...nm, title: e.target.value })} />
              <input aria-label="Meeting date" type="date" style={field} value={nm.date} onChange={e => setNm({ ...nm, date: e.target.value })} />
              <input aria-label="Agenda" placeholder="Agenda (optional)" style={{ ...field, flex: 2, minWidth: 180 }} value={nm.agenda} onChange={e => setNm({ ...nm, agenda: e.target.value })} />
              <button style={btn} disabled={!!nmProblem || create.isPending} title={nmProblem ?? undefined} onClick={() => create.mutate()}>New meeting</button>
            </div>
          )}
        </div>
      </Panel>

      {openId && m && (
        <Panel title={`${m.title}, ${m.meetingDate} (${meetingStatusLabel(m.status).toLowerCase()})`}>
          <div style={{ display: "grid", gap: 12, fontSize: 13 }}>
            {m.agenda && <div style={{ whiteSpace: "pre-wrap" }}>{m.agenda}</div>}
            <div>
              <div style={{ fontSize: 11, fontWeight: 700, textTransform: "uppercase", color: "var(--hf-text-faint)", marginBottom: 4 }}>Reports in the pack</div>
              {m.pack.length === 0 && <span style={{ color: MUTED }}>No reports in the pack.</span>}
              {m.pack.map(p => (
                <div key={p.reportId} style={{ display: "flex", justifyContent: "space-between", gap: 8, padding: "2px 0" }}>
                  <span>{reportLabel(p)}{p.status === "SUPERSEDED" ? <span style={{ color: MUTED }}> (since replaced by a newer version)</span> : null}</span>
                  <span style={{ display: "flex", gap: 6 }}>
                    <button style={btn} onClick={() => setReadId(readId === p.reportId ? null : p.reportId)}>{readId === p.reportId ? "Hide" : "Read"}</button>
                    {isHead && canChangeMeeting(m) && <button style={btn} aria-label={`Remove ${p.title} from the pack`} onClick={() => removeReport.mutate(p.reportId)}>Remove</button>}
                  </span>
                </div>
              ))}
              {readId && report.isLoading && <span style={{ color: MUTED }}>Loading the report…</span>}
              {readId && report.isError && <span role="alert" style={{ color: "var(--hf-danger-text)" }}>The report could not be opened.</span>}
              {readId && report.data && (
                <div style={{ border: "1px solid var(--hf-border)", borderRadius: 8, padding: 10, marginTop: 6, display: "grid", gap: 8 }}>
                  {report.data.sections.map(s => <div key={s.position}><strong>{s.title}</strong><div style={{ whiteSpace: "pre-wrap" }}>{s.body || "No text."}</div></div>)}
                  <span style={{ fontSize: 11, color: "var(--hf-text-faint)" }}>Opening a report is recorded.</span>
                </div>
              )}
              {isHead && canChangeMeeting(m) && (
                <div style={{ display: "flex", gap: 6, marginTop: 6 }}>
                  <select aria-label="Add an issued report" style={{ ...field, maxWidth: 360 }} value={pick} onChange={e => setPick(e.target.value)}>
                    <option value="">Add an issued report…</option>
                    {(issued.data ?? []).filter(r => !m.pack.some(p => p.reportId === r.id)).map(r => <option key={r.id} value={r.id}>{reportLabel(r)}</option>)}
                  </select>
                  <button style={btn} disabled={!pick || post.isPending} onClick={() => post.mutate({ path: "/reports", body: { reportId: pick } })}>Add</button>
                </div>
              )}
            </div>

            <CommitteeResponses meetingId={m.id} meetingStatus={m.status} pack={m.pack} />

            <div>
              <div style={{ fontSize: 11, fontWeight: 700, textTransform: "uppercase", color: "var(--hf-text-faint)", marginBottom: 4 }}>Decisions</div>
              {m.decisions.length === 0 && <span style={{ color: MUTED }}>{canDecide(m) ? "No decisions recorded." : "Decisions are recorded after the meeting is held."}</span>}
              {m.decisions.map(d => (
                <div key={d.id} style={{ padding: "4px 0", borderBottom: "1px solid var(--hf-border-subtle)" }}>
                  <div>{d.decision}</div>
                  <div style={{ fontSize: 12, color: d.overdue ? "var(--hf-warning-text-strong)" : MUTED, fontWeight: d.overdue ? 700 : 400 }}>
                    {d.ownerName ? `${d.ownerName}. ` : ""}{d.dueDate ? `Due ${d.dueDate}. ` : ""}{d.status === "DONE" ? `Done: ${d.doneNote}` : d.overdue ? "Overdue" : "Open"}
                  </div>
                  {isHead && d.status === "OPEN" && (
                    <div style={{ display: "flex", gap: 6, marginTop: 4 }}>
                      <input aria-label="How it was done" placeholder="How it was done" style={{ ...field, flex: 1 }} value={done[d.id] ?? ""} onChange={e => setDone({ ...done, [d.id]: e.target.value })} />
                      <button style={btn} disabled={!!doneProblem(done[d.id] ?? "") || post.isPending} onClick={() => post.mutate({ path: `/decisions/${d.id}/done`, body: { note: (done[d.id] ?? "").trim() } })}>Mark done</button>
                    </div>
                  )}
                </div>
              ))}
              {isHead && canDecide(m) && (
                <div style={{ display: "flex", gap: 6, flexWrap: "wrap", marginTop: 6 }}>
                  <input aria-label="Decision" placeholder="Decision" style={{ ...field, flex: 2, minWidth: 220 }} value={dec.text} onChange={e => setDec({ ...dec, text: e.target.value })} />
                  <input aria-label="Owner" placeholder="Owner" style={{ ...field, width: 120 }} value={dec.owner} onChange={e => setDec({ ...dec, owner: e.target.value })} />
                  <input aria-label="Due date" type="date" style={field} value={dec.due} onChange={e => setDec({ ...dec, due: e.target.value })} />
                  <button style={btn} disabled={!!decisionProblem(dec.text) || post.isPending} onClick={() => post.mutate({ path: "/decisions", body: { decision: dec.text.trim(), ownerName: dec.owner.trim() || null, dueDate: dec.due || null } })}>Record decision</button>
                </div>
              )}
            </div>

            <CommitteeMinutes meetingId={m.id} />

            {isHead && canChangeMeeting(m) && (
              <div style={{ display: "flex", gap: 6 }}>
                <button style={btn} disabled={post.isPending} onClick={() => { if (window.confirm("Mark this meeting as held? The pack is then fixed.")) post.mutate({ path: "/hold" }) }}>Mark as held</button>
                <button style={btn} disabled={post.isPending} onClick={() => { if (window.confirm("Cancel this meeting?")) post.mutate({ path: "/cancel" }) }}>Cancel meeting</button>
              </div>
            )}
          </div>
        </Panel>
      )}
    </div>
  )
}
