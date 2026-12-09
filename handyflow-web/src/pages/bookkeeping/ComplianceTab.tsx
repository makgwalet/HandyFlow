// The practice's deadlines for its clients: what is overdue, what is coming up, tick off, and add new ones.
import { useState } from "react"
import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query"
import { apiClient } from "../../api/client"
import { usePermissions } from "../../hooks/usePermission"
import { dateText, errorOf, rowsOf } from "./bookkeeping.logic"
import { deadlineBody, deadlineProblem, emptyDeadline, FREQUENCY_LABEL, MONTHS, overdueCount, STATE_LABEL, visibleEntries, type CalendarEntry, type Frequency } from "./compliance.logic"
import { useClients } from "./ClientScope"
import { btn, card, danger, field, muted, primary, td, th } from "./ui"

export default function ComplianceTab() {
  const qc = useQueryClient()
  const canManage = usePermissions(["BOOKKEEPING_MANAGE", "BOOKKEEPING_ADMIN"])
  const base = "/api/v1/bookkeeping"
  const { data: clients = [] } = useClients()
  const [showDone, setShowDone] = useState(false), [clientId, setClientId] = useState(""), [adding, setAdding] = useState(false)
  const [form, setForm] = useState(emptyDeadline()), [error, setError] = useState<string | null>(null)
  const { data = [], isLoading } = useQuery<CalendarEntry[]>({ queryKey: ["bk-compliance"], queryFn: async () => rowsOf<CalendarEntry>(await apiClient.get(`${base}/compliance/calendar?days=60`)) })
  const refresh = () => qc.invalidateQueries({ queryKey: ["bk-compliance"] })
  const done = useMutation({ mutationFn: (r: CalendarEntry) => apiClient.post(`${base}/clients/${r.clientId}/compliance/${r.itemId}/done`, { dueDate: r.dueDate }), onSuccess: () => { setError(null); refresh() }, onError: e => setError(errorOf(e)) })
  const remove = useMutation({ mutationFn: (r: CalendarEntry) => apiClient.delete(`${base}/clients/${r.clientId}/compliance/${r.itemId}`), onSuccess: () => { setError(null); refresh() }, onError: e => setError(errorOf(e)) })
  const add = useMutation({ mutationFn: () => apiClient.post(`${base}/clients/${form.clientId}/compliance`, deadlineBody(form)), onSuccess: () => { setError(null); setForm(emptyDeadline(form.clientId)); setAdding(false); refresh() }, onError: e => setError(errorOf(e)) })
  const rows = visibleEntries(data, showDone, clientId)
  const problem = deadlineProblem(form)
  const set = (k: string, v: string) => setForm(f => ({ ...f, [k]: v }))
  const colour = (s: CalendarEntry["state"]) => s === "OVERDUE" ? "var(--hf-danger-text, #b91c1c)" : s === "DONE" ? "var(--hf-muted, #6b7280)" : "inherit"
  return (
    <div>
      <p style={muted}>Deadlines the practice tracks for its clients. You enter the due day yourself; weekends and public holidays are not moved. The next 60 days and the last 90 are shown.</p>
      <div style={{ display: "flex", gap: 12, alignItems: "center", marginBottom: 10, flexWrap: "wrap" }}>
        <select aria-label="Filter by client" value={clientId} onChange={e => setClientId(e.target.value)} style={field}>
          <option value="">All clients</option>{clients.map(c => <option key={c.id} value={c.id}>{c.tradingName}</option>)}</select>
        <label style={muted}><input type="checkbox" aria-label="Show done" checked={showDone} onChange={e => setShowDone(e.target.checked)} /> Show done</label>
        {overdueCount(data) > 0 && <b style={{ color: "var(--hf-danger-text, #b91c1c)" }}>{overdueCount(data)} overdue</b>}
        {canManage && <button style={btn} onClick={() => setAdding(a => !a)}>{adding ? "Cancel" : "Add a deadline"}</button>}
      </div>
      {adding && (
        <div style={card}>
          <div style={{ display: "flex", gap: 8, flexWrap: "wrap", alignItems: "center" }}>
            <select aria-label="Deadline client" value={form.clientId} onChange={e => set("clientId", e.target.value)} style={field}>
              <option value="">Client…</option>{clients.filter(c => c.status === "ACTIVE").map(c => <option key={c.id} value={c.id}>{c.tradingName}</option>)}</select>
            <input aria-label="Deadline name" placeholder="Name, for example Monthly return" value={form.name} onChange={e => set("name", e.target.value)} style={{ ...field, width: 240 }} />
            <select aria-label="Deadline frequency" value={form.frequency} onChange={e => set("frequency", e.target.value as Frequency)} style={field}>
              {(Object.keys(FREQUENCY_LABEL) as Frequency[]).map(f => <option key={f} value={f}>{FREQUENCY_LABEL[f]}</option>)}</select>
            {form.frequency !== "ONCE" && <input aria-label="Due day of the month" placeholder="Day (1-31)" value={form.dueDay} onChange={e => set("dueDay", e.target.value)} style={{ ...field, width: 90 }} />}
            {(form.frequency === "QUARTERLY" || form.frequency === "ANNUAL") && (
              <select aria-label="Deadline month" value={form.anchorMonth} onChange={e => set("anchorMonth", e.target.value)} style={field}>
                <option value="">{form.frequency === "ANNUAL" ? "Month…" : "First month…"}</option>{MONTHS.map((m, i) => <option key={m} value={i + 1}>{m}</option>)}</select>)}
            {form.frequency === "ONCE" && <input aria-label="Deadline date" type="date" value={form.dueDate} onChange={e => set("dueDate", e.target.value)} style={field} />}
            <button style={primary} disabled={!!problem || add.isPending} title={problem ?? ""} onClick={() => add.mutate()}>Save deadline</button>
          </div>
        </div>
      )}
      {error && <div role="alert" style={{ ...danger, marginBottom: 8 }}>{error}</div>}
      <div style={card}>
        {isLoading && <p style={muted}>Loading…</p>}
        {!isLoading && rows.length === 0 && <p style={muted}>{data.length === 0 ? "No deadlines yet. Add the first one." : "Nothing is due."}</p>}
        {rows.length > 0 && (
          <table style={{ width: "100%", borderCollapse: "collapse", fontSize: 12 }}>
            <thead><tr><th style={th}>Due</th><th style={th}>Client</th><th style={th}>Deadline</th><th style={th}>Status</th><th /></tr></thead>
            <tbody>{rows.map(r => (
              <tr key={r.itemId + r.dueDate} style={{ borderTop: "1px solid var(--hf-border)", color: colour(r.state) }}>
                <td style={td}>{dateText(r.dueDate)}</td><td style={td}>{r.clientName}</td><td style={td}>{r.name}</td><td style={td}>{STATE_LABEL[r.state]}</td>
                <td style={{ ...td, textAlign: "right", whiteSpace: "nowrap" }}>
                  {canManage && r.state !== "DONE" && <button style={btn} disabled={done.isPending} onClick={() => done.mutate(r)}>Mark done</button>}{" "}
                  {canManage && <button style={btn} disabled={remove.isPending} title="Stop tracking this deadline for this client" onClick={() => remove.mutate(r)}>Remove</button>}
                </td>
              </tr>))}</tbody>
          </table>
        )}
      </div>
    </div>
  )
}
