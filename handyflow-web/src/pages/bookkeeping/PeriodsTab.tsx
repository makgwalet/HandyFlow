// A client's months: open or closed, with the trial balance for each.
import { Fragment, useState } from "react"
import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query"
import { apiClient } from "../../api/client"
import { usePermissions } from "../../hooks/usePermission"
import { errorOf, monthName, rowsOf, unwrap, type Period } from "./bookkeeping.logic"
import ClientScope from "./ClientScope"
import { clientEventText, closeBody, closeNoteProblem, closeWarning, eventText, eventWhen, hasBlockers, reopenReasonProblem, type ClientPeriodEvent, type CloseCheck, type PeriodEvent } from "./period.logic"
import { btn, card, danger, field, muted, primary, td, th } from "./ui"

export default function PeriodsTab() {
  return <ClientScope>{clientId => <Periods clientId={clientId} />}</ClientScope>
}

function Periods({ clientId }: { clientId: string }) {
  const qc = useQueryClient()
  const canManage = usePermissions(["BOOKKEEPING_PERIOD_CLOSE", "BOOKKEEPING_ADMIN"])
  const canReopen = usePermissions(["BOOKKEEPING_PERIOD_REOPEN", "BOOKKEEPING_ADMIN"])
  const [error, setError] = useState<string | null>(null)
  const { data: periods = [] } = useQuery<Period[]>({
    queryKey: ["bk-periods", clientId],
    queryFn: async () => rowsOf<Period>(await apiClient.get(`/api/v1/bookkeeping/clients/${clientId}/periods?size=60&sort=periodYear,desc&sort=periodMonth,desc`)),
  })
  const done = () => { setError(null); qc.invalidateQueries({ queryKey: ["bk-periods"] }) }
  const [panel, setPanel] = useState<{ kind: "close" | "reopen"; period: Period; check?: CloseCheck } | null>(null)
  const [note, setNote] = useState("")
  const [history, setHistory] = useState<string | null>(null)
  const { data: events = [], isLoading: loadingEvents } = useQuery<PeriodEvent[]>({
    queryKey: ["bk-period-events", history], enabled: history != null,
    queryFn: async () => rowsOf<PeriodEvent>(await apiClient.get(`/api/v1/bookkeeping/periods/${history}/events`)),
  })
  const [showAll, setShowAll] = useState(false)
  const { data: allEvents = [], isLoading: loadingAll, isError: allError } = useQuery<ClientPeriodEvent[]>({
    queryKey: ["bk-client-period-events", clientId], enabled: showAll, retry: false,
    queryFn: async () => rowsOf<ClientPeriodEvent>(await apiClient.get(`/api/v1/bookkeeping/clients/${clientId}/period-events`)),
  })
  const act = useMutation({
    mutationFn: (v: { id: string; what: "close" | "reopen"; body?: object }) => apiClient.post(`/api/v1/bookkeeping/periods/${v.id}/${v.what}`, v.body ?? {}),
    onSuccess: () => { setPanel(null); setNote(""); done() },
    onError: e => setError(errorOf(e)),
  })
  // Ask the server what is still open before offering to close; a clean month closes straight away.
  const startClose = async (p: Period) => {
    try {
      const check = unwrap(await apiClient.get(`/api/v1/bookkeeping/periods/${p.id}/close-check`)) as CloseCheck
      if (hasBlockers(check)) { setError(null); setNote(""); setPanel({ kind: "close", period: p, check }) }
      else act.mutate({ id: p.id, what: "close", body: closeBody(check, "") })
    } catch (e) { setError(errorOf(e)) }
  }
  const startReopen = (p: Period) => { setError(null); setNote(""); setPanel({ kind: "reopen", period: p }) }
  const problem = panel?.kind === "close" ? closeNoteProblem(note) : panel ? reopenReasonProblem(note) : null
  const submit = () => {
    if (!panel || problem) return
    act.mutate(panel.kind === "close"
      ? { id: panel.period.id, what: "close", body: closeBody(panel.check!, note) }
      : { id: panel.period.id, what: "reopen", body: { reason: note.trim() } })
  }
  const trialBalance = async (p: Period) => {
    try {
      const r = await apiClient.get(`/api/v1/bookkeeping/clients/${clientId}/periods/${p.id}/trial-balance.pdf`, { responseType: "blob" })
      const url = URL.createObjectURL(new Blob([r.data], { type: "application/pdf" }))
      window.open(url, "_blank")
      setTimeout(() => URL.revokeObjectURL(url), 60000)
    } catch (e) { setError(errorOf(e)) }
  }
  return (
    <div style={card}>
      {error && <div role="alert" style={{ ...danger, marginBottom: 8 }}>{error}</div>}
      {panel && (
        <div role="group" aria-label={panel.kind === "close" ? "Close month" : "Reopen month"} style={{ border: "1px solid var(--hf-border)", borderRadius: 8, padding: 12, marginBottom: 10 }}>
          <strong style={{ fontSize: 13 }}>{panel.kind === "close" ? "Close" : "Reopen"} {monthName(panel.period.periodYear, panel.period.periodMonth)}</strong>
          <p style={{ ...muted, margin: "6px 0" }}>
            {panel.kind === "close"
              ? `${closeWarning(panel.check!)} You can still close the month; the reason is kept with who closed it.`
              : "A closed month is protected. Reopening is recorded with your name and this reason."}
          </p>
          <textarea aria-label={panel.kind === "close" ? "Why close with items open" : "Why reopen"} value={note} onChange={e => setNote(e.target.value)} rows={2}
            style={{ ...field, width: "100%", boxSizing: "border-box" }} placeholder={panel.kind === "close" ? "Why is it closing with items open?" : "Why does it need to reopen?"} />
          <div style={{ marginTop: 8, display: "flex", gap: 8 }}>
            <button style={primary} disabled={!!problem || act.isPending} onClick={submit}>{panel.kind === "close" ? "Close anyway" : "Reopen month"}</button>
            <button style={btn} onClick={() => { setPanel(null); setNote("") }}>Cancel</button>
          </div>
          {note.length > 0 && problem && <div style={{ ...danger, marginTop: 6 }}>{problem}</div>}
        </div>
      )}
      {periods.length > 0 && <div style={{ marginBottom: 8 }}><button style={btn} onClick={() => setShowAll(v => !v)}>{showAll ? "Hide all history" : "All history"}</button></div>}
      {showAll && (
        <div style={{ border: "1px solid var(--hf-border)", borderRadius: 8, padding: 12, marginBottom: 10 }}>
          <strong style={{ fontSize: 13 }}>Every close and reopen, newest first</strong>
          {loadingAll && <p style={muted}>Loading…</p>}
          {allError && <p role="alert" style={danger}>The history could not be loaded.</p>}
          {!loadingAll && !allError && allEvents.length === 0 && <p style={muted}>No month has been closed or reopened for this client yet.</p>}
          {allEvents.length > 0 && <ul aria-label="All history" style={{ margin: "6px 0 0", paddingLeft: 18, fontSize: 12 }}>{allEvents.map(e => (
            <li key={e.id}>{clientEventText(e, monthName)} <span style={muted}>· {eventWhen(e.doneAt)}</span>{e.note ? <div style={muted}>“{e.note}”</div> : null}</li>))}</ul>}
          {allEvents.length >= 200 && <p style={muted}>Showing the latest 200.</p>}
        </div>
      )}
      {periods.length === 0 && <p style={muted}>No months yet. They appear once the client has journals.</p>}
      {periods.length > 0 && (
        <table style={{ width: "100%", borderCollapse: "collapse", fontSize: 12 }}>
          <thead><tr><th style={th}>Month</th><th style={th}>Status</th><th /></tr></thead>
          <tbody>{periods.map(p => (
            <Fragment key={p.id}><tr style={{ borderTop: "1px solid var(--hf-border)" }}>
              <td style={td}>{monthName(p.periodYear, p.periodMonth)}</td><td style={td}>{p.status === "CLOSED" ? "Closed" : "Open"}</td>
              <td style={{ ...td, textAlign: "right", whiteSpace: "nowrap" }}>
                <button style={btn} onClick={() => setHistory(history === p.id ? null : p.id)}>{history === p.id ? "Hide history" : "History"}</button>{" "}
                <button style={btn} onClick={() => trialBalance(p)}>Trial balance (PDF)</button>{" "}
                {canManage && p.status !== "CLOSED" && <button style={btn} onClick={() => startClose(p)}>Close month</button>}
                {canReopen && p.status === "CLOSED" && <button style={btn} onClick={() => startReopen(p)}>Reopen</button>}
              </td>
            </tr>
            {history === p.id && (
              <tr><td colSpan={3} style={td}>
                {loadingEvents && <span style={muted}>Loading…</span>}
                {!loadingEvents && events.length === 0 && <span style={muted}>Nothing has been closed or reopened for this month yet.</span>}
                {events.length > 0 && <ul style={{ margin: 0, paddingLeft: 18 }}>{events.map(e => (
                  <li key={e.id}>{eventText(e)} <span style={muted}>· {eventWhen(e.doneAt)}</span>{e.note ? <div style={muted}>“{e.note}”</div> : null}</li>))}</ul>}
              </td></tr>
            )}</Fragment>))}</tbody>
        </table>
      )}
    </div>
  )
}
