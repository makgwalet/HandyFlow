// src/pages/settings/ReminderSettingsSection.tsx
//
// How the company chases overdue invoices: on or off, how many days after the due date each reminder goes, and when in the day. Customers
// can be left out one by one from their invoice. Staff are alerted when an invoice goes overdue whatever is chosen here.
import { useEffect, useState } from "react"
import { useQuery, useMutation, useQueryClient } from "@tanstack/react-query"
import { apiClient } from "../../api/client"
import { HOURS, daysError, formatDays, hourLabel, parseDays, summary, type ReminderSettings } from "../invoicing/reminders.logic"

const URL = "/api/v1/invoicing/reminder-settings"
const apiMsg = (e: unknown, fallback: string) => (e as { response?: { data?: { message?: string } } })?.response?.data?.message ?? fallback
const field: React.CSSProperties = { padding: "8px 10px", border: "1px solid var(--hf-border)", borderRadius: 8, fontSize: 14, color: "var(--hf-text)", background: "var(--hf-surface)" }
const btn: React.CSSProperties = { padding: "7px 14px", borderRadius: 8, fontSize: 13, fontWeight: 600, cursor: "pointer", border: "none", background: "var(--hf-primary)", color: "var(--hf-text-on-solid)" }

export default function ReminderSettingsSection() {
  const qc = useQueryClient()
  const [enabled, setEnabled] = useState(true)
  const [days, setDays] = useState("")
  const [hour, setHour] = useState(8)
  const [weekdays, setWeekdays] = useState(true)
  const [err, setErr] = useState("")
  const [done, setDone] = useState("")

  const { data } = useQuery<ReminderSettings>({
    queryKey: ["reminder-settings"], staleTime: 15_000,
    queryFn: async () => { const r = await apiClient.get(URL); return (r.data?.data ?? r.data) as ReminderSettings },
  })
  useEffect(() => {
    if (!data) return
    setEnabled(data.enabled); setDays(formatDays(data.ladder)); setHour(data.sendHour); setWeekdays(data.weekdaysOnly)
  }, [data])

  const parsed = parseDays(days)
  const problem = enabled ? daysError(parsed) : null
  const save = useMutation({
    mutationFn: async () => {
      // When reminders are off the days are not edited, so the stored ones are kept.
      const ladder = enabled ? parsed : (data?.ladder ?? [1, 3, 7, 14, 30])
      const r = await apiClient.put(URL, { enabled, ladder, sendHour: hour, weekdaysOnly: weekdays })
      return (r.data?.data ?? r.data) as ReminderSettings
    },
    onSuccess: o => { qc.setQueryData(["reminder-settings"], o); setErr(""); setDone("Reminder settings saved.") },
    onError: e => { setDone(""); setErr(apiMsg(e, "Could not save the reminder settings")) },
  })

  if (!data) return <div style={{ color: "var(--hf-text-muted)", fontSize: 13 }}>Loading…</div>
  const shown = { enabled, ladder: problem ? data.ladder : (enabled ? parsed : data.ladder), sendHour: hour, weekdaysOnly: weekdays }
  return (
    <div>
      <div style={{ fontSize: 13, color: "var(--hf-text-secondary)", marginBottom: 12 }}>{summary(shown)}</div>
      <label style={{ display: "flex", alignItems: "center", gap: 8, fontSize: 14, marginBottom: 12 }}>
        <input type="checkbox" aria-label="Send overdue reminders" checked={enabled} onChange={e => setEnabled(e.target.checked)} />
        Email customers when an invoice is overdue
      </label>
      {enabled && (
        <div style={{ display: "flex", gap: 14, alignItems: "flex-end", flexWrap: "wrap", marginBottom: 8 }}>
          <label style={{ fontSize: 13 }}>Days after the due date<br />
            <input aria-label="Reminder days" value={days} onChange={e => setDays(e.target.value)} placeholder="1, 3, 7, 14, 30" style={{ ...field, width: 200 }} /></label>
          <label style={{ fontSize: 13 }}>Send from<br />
            <select aria-label="Send from" value={hour} onChange={e => setHour(Number(e.target.value))} style={field}>
              {HOURS.map(h => <option key={h} value={h}>{hourLabel(h)}</option>)}</select></label>
          <label style={{ display: "flex", alignItems: "center", gap: 8, fontSize: 13 }}>
            <input type="checkbox" aria-label="Weekdays only" checked={weekdays} onChange={e => setWeekdays(e.target.checked)} /> Weekdays only</label>
        </div>
      )}
      {problem && <div role="status" style={{ fontSize: 12, color: "var(--hf-danger-text)", marginBottom: 8 }}>{problem}</div>}
      <div style={{ fontSize: 12, color: "var(--hf-text-muted)", marginBottom: 10 }}>
        Reminders go out between the chosen hour and 17:00. The last one is worded as a final notice. To leave one customer out, use "Stop reminders" on their invoice.
      </div>
      <button style={btn} disabled={save.isPending || !!problem} onClick={() => save.mutate()}>Save reminder settings</button>
      {err && <div role="alert" style={{ fontSize: 13, color: "var(--hf-danger-text)", marginTop: 8 }}>{err}</div>}
      {done && <div role="status" style={{ fontSize: 13, color: "var(--hf-accent-text)", marginTop: 8 }}>{done}</div>}
    </div>
  )
}
