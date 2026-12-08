// The Time tab of an engagement: who logged how many hours, and a form to log your own.

import { useState } from "react"
import { useQuery, useMutation, useQueryClient } from "@tanstack/react-query"
import { apiClient } from "../../api/client"
import { usePermissions } from "../../hooks/usePermission"
import { type Worked, entryProblem, isoDate, workedText } from "./time.logic"

const unwrap = <T,>(r: { data: { data?: T } & T }) => (r.data?.data ?? r.data) as T
const errorOf = (e: any, fallback: string) => e?.response?.data?.message ?? fallback
const btn: React.CSSProperties = { padding: "4px 10px", borderRadius: 6, border: "1px solid var(--hf-border)", background: "var(--hf-surface)", fontSize: 12, fontWeight: 600, cursor: "pointer", color: "var(--hf-text-muted)" }
const field: React.CSSProperties = { padding: "4px 8px", fontSize: 12, borderRadius: 6, border: "1px solid var(--hf-border)", background: "var(--hf-surface)", color: "var(--hf-text)" }

export function EngagementTime({ engagementId }: { engagementId: string }) {
  const qc = useQueryClient()
  const canLog = usePermissions(["AUDIT_MANAGE", "AUDIT_WORKPAPER_MANAGE"])
  const base = `/api/v1/internal-audit/time/engagements/${engagementId}`
  const key = ["ia-eng-time", engagementId]
  const today = isoDate(new Date())
  const [date, setDate] = useState(today)
  const [hours, setHours] = useState("")
  const [note, setNote] = useState("")
  const [error, setError] = useState("")
  const q = useQuery<Worked>({ queryKey: key, queryFn: async () => unwrap<Worked>(await apiClient.get(base)) })
  const done = (w: Worked) => { qc.setQueryData(key, w); qc.invalidateQueries({ queryKey: ["ia-time-year"] }); setError(""); setHours(""); setNote("") }
  const log = useMutation({ mutationFn: () => apiClient.post(base, { workDate: date, hours: Number(hours), note: note.trim() || null }).then(r => unwrap<Worked>(r)), onSuccess: done, onError: (e: any) => setError(errorOf(e, "Could not log the time")) })
  const remove = useMutation({ mutationFn: (id: string) => apiClient.delete(`${base}/entries/${id}`).then(r => unwrap<Worked>(r)), onSuccess: done, onError: (e: any) => setError(errorOf(e, "Could not remove the entry")) })

  if (q.isLoading) return <p style={{ fontSize: 12 }}>Loading…</p>
  if (q.isError || !q.data) return <p role="alert" style={{ fontSize: 12, color: "var(--hf-danger-text)" }}>Time could not be loaded.</p>
  const w = q.data
  const problem = entryProblem(hours, date, today)
  return (
    <div style={{ display: "grid", gap: 8 }}>
      <p style={{ margin: 0, fontSize: 12, color: "var(--hf-text-muted)" }}>{workedText(w)}</p>
      {error && <p role="alert" style={{ margin: 0, fontSize: 12, color: "var(--hf-danger-text)" }}>{error}</p>}
      {canLog && (
        <div style={{ display: "flex", gap: 6, flexWrap: "wrap", alignItems: "center" }}>
          <input aria-label="Date worked" type="date" max={today} style={field} value={date} onChange={e => setDate(e.target.value)} />
          <input aria-label="Hours worked" inputMode="decimal" placeholder="Hours" style={{ ...field, width: 70 }} value={hours} onChange={e => setHours(e.target.value)} />
          <input aria-label="What was done" placeholder="What was done (optional)" maxLength={300} style={{ ...field, flex: 1, minWidth: 180 }} value={note} onChange={e => setNote(e.target.value)} />
          <button style={btn} disabled={!!problem || log.isPending} title={problem ?? undefined} onClick={() => log.mutate()}>Log time</button>
        </div>
      )}
      {w.entries.length > 0 && (
        <ul style={{ listStyle: "none", margin: 0, padding: 0, display: "grid", gap: 3 }}>
          {w.entries.map(x => (
            <li key={x.id} style={{ fontSize: 12 }}>
              {x.workDate} · <strong>{x.name}</strong> · {x.hours} h{x.note ? <span style={{ color: "var(--hf-text-faint)" }}> · {x.note}</span> : null}
              {canLog && <button aria-label={`Remove time on ${x.workDate} by ${x.name}`} style={{ ...btn, padding: "1px 6px", marginLeft: 6, fontSize: 11 }} disabled={remove.isPending} onClick={() => remove.mutate(x.id)}>Remove</button>}
            </li>
          ))}
        </ul>
      )}
      <p style={{ margin: 0, fontSize: 11, color: "var(--hf-text-faint)" }}>You can remove only your own entries, for 90 days, while the engagement is open.</p>
    </div>
  )
}
