// src/pages/invoicing/EscalationPanel.tsx
//
// The yearly price increase on a recurring schedule: what is set, what the next invoice will cost, the increases already applied,
// and a small form to set, change or turn it off. Invoices already made are never changed.
import { useState } from "react"
import { useMutation, useQuery } from "@tanstack/react-query"
import { apiClient } from "../../api/client"
import { fmtDate, fmtR } from "./billing.logic"
import type { RecurringSchedule } from "./billing.logic"
import { escalationError, todaySA, toPayload, totalsAt, type EscalationHistoryRow } from "./escalation.logic"
import { apiMessage } from "./queries"
import { Btn, Field, Notice, fieldStyle, panel, sectionTitle, td } from "./ui"

export default function EscalationPanel({ schedule, canEdit, onChanged }: { schedule: RecurringSchedule; canEdit: boolean; onChanged: () => void }) {
  const set = schedule.escalationPercent != null && schedule.nextEscalationOn != null
  const live = schedule.status === "ACTIVE" || schedule.status === "PAUSED"
  const [editing, setEditing] = useState(false)
  const [percent, setPercent] = useState(set ? String(schedule.escalationPercent) : "")
  const [firstOn, setFirstOn] = useState(set ? String(schedule.nextEscalationOn).slice(0, 10) : "")
  const [err, setErr] = useState("")

  const { data: history } = useQuery<EscalationHistoryRow[]>({
    queryKey: ["recurring-escalations", schedule.id],
    queryFn: async () => { const r = await apiClient.get(`/api/v1/invoicing/recurring-schedules/${schedule.id}/escalations`); return r.data?.data ?? r.data ?? [] },
  })
  const save = useMutation({
    mutationFn: (p: { percent: number | null; firstOn: string | null }) => apiClient.put(`/api/v1/invoicing/recurring-schedules/${schedule.id}/escalation`, p),
    onSuccess: () => { setEditing(false); setErr(""); onChanged() },
    onError: (e: unknown) => setErr(apiMessage(e, "The yearly increase could not be saved.")),
  })
  const submit = () => {
    const m = escalationError(percent, firstOn, todaySA())
    if (m) setErr(m); else { setErr(""); save.mutate(toPayload(percent, firstOn)) }
  }
  const turnOff = () => { setPercent(""); setFirstOn(""); setErr(""); save.mutate({ percent: null, firstOn: null }) }

  if (schedule.variableHours) return null
  const after = set ? totalsAt(schedule.lineItems, Number(schedule.escalationPercent)) : null

  return (
    <section style={{ ...panel, padding: 18 }} aria-label="Yearly price increase">
      <p style={sectionTitle}>Yearly price increase</p>
      {!editing && (set ? (
        <div style={{ fontSize: 13.5, color: "var(--hf-text-secondary)", display: "grid", gap: 4 }}>
          <div><strong>{Number(schedule.escalationPercent)}%</strong> on {fmtDate(schedule.nextEscalationOn)}, then every year after.</div>
          {after && <div>Each invoice goes from {fmtR(schedule.total)} to about {fmtR(after.total)} including VAT.</div>}
        </div>
      ) : <div style={{ fontSize: 13, color: "var(--hf-text-faint)" }}>No yearly increase. Prices stay the same until you change them.</div>)}

      {editing && (
        <div>
          <div style={{ display: "grid", gridTemplateColumns: "1fr 1fr", gap: 12 }}>
            <Field label="Increase (%)" hint="Enter this year's figure, for example 7.5.">{id => <input id={id} inputMode="decimal" value={percent} onChange={e => setPercent(e.target.value)} style={fieldStyle} />}</Field>
            <Field label="First increase on">{id => <input id={id} type="date" value={firstOn} onChange={e => setFirstOn(e.target.value)} style={fieldStyle} />}</Field>
          </div>
          <div style={{ fontSize: 12, color: "var(--hf-text-muted)", marginBottom: 10 }}>Applied to every line's unit price on the first invoice on or after that date. You are told when it happens. Invoices already made are not changed.</div>
          {err && <div style={{ marginBottom: 10 }}><Notice tone="bad">{err}</Notice></div>}
          <div style={{ display: "flex", gap: 8 }}>
            <Btn variant="primary" onClick={submit} disabled={save.isPending}>{save.isPending ? "Saving..." : "Save"}</Btn>
            <Btn onClick={() => { setEditing(false); setErr("") }}>Cancel</Btn>
          </div>
        </div>
      )}
      {!editing && err && <div style={{ marginTop: 10 }}><Notice tone="bad">{err}</Notice></div>}
      {!editing && canEdit && live && (
        <div style={{ display: "flex", gap: 8, marginTop: 12 }}>
          <Btn small onClick={() => setEditing(true)}>{set ? "Change" : "Set a yearly increase"}</Btn>
          {set && <Btn small onClick={turnOff} disabled={save.isPending}>Turn off</Btn>}
        </div>
      )}

      {history && history.length > 0 && (
        <div style={{ marginTop: 16, overflowX: "auto" }}>
          <table style={{ width: "100%", borderCollapse: "collapse" }} aria-label="Increases applied">
            <thead><tr>{["Applied on", "Increase", "Was", "Now"].map((h, i) => <th key={h} style={{ textAlign: i === 0 ? "left" : "right", padding: "6px 10px", fontSize: 11, fontWeight: 700, color: "var(--hf-text-faint)", textTransform: "uppercase" }}>{h}</th>)}</tr></thead>
            <tbody>{history.map(h => (
              <tr key={h.appliedOn} style={{ borderTop: "1px solid var(--hf-border-subtle)" }}>
                <td style={td}>{fmtDate(h.appliedOn)}</td><td style={{ ...td, textAlign: "right" }}>{Number(h.percent)}%</td>
                <td style={{ ...td, textAlign: "right" }}>{fmtR(h.totalBefore)}</td><td style={{ ...td, textAlign: "right", fontWeight: 700 }}>{fmtR(h.totalAfter)}</td>
              </tr>))}</tbody>
          </table>
        </div>
      )}
    </section>
  )
}
