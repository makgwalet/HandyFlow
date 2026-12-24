// src/pages/warehousing/WhseLabourTab.tsx
//
// Labour: a worker starts and stops a timer for a task type; supervisors see everyone's hours and add corrections. Hours only: no pay, rates or targets.
// A finished timer is never edited. A correction adds or takes off minutes for a day and says why.
import { useEffect, useState } from "react"
import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query"
import { apiClient } from "../../api/client"
import { usePermissions } from "../../hooks/usePermission"
import { WHSE_LABOUR_MANAGE, WHSE_LABOUR_WORK } from "./whsePermissions"
import { btnGhost, btnPrimary, card, ErrorLine, inputStyle, labelStyle, Modal, today } from "./whseUi"
import { correctionProblem, defaultRange, elapsedMinutes, fmtMinutes, LABOUR_TASKS, parseMinutes, rangeProblem, REASON_MAX, taskLabel, totalsByWorker, type HoursRow } from "./labour.logic"

interface Warehouse { id: string; code: string; name: string; active: boolean }
export interface Timer { id: string; userId: string; userName: string | null; warehouseId: string; warehouseCode: string; taskType: string; startedAt: string; endedAt: string | null }
export interface Report { from: string; to: string; zone: string; rows: HoursRow[]; running: Timer[] }

const L = "/api/v1/warehousing/labour"
const clock = (s: string) => new Date(s).toLocaleTimeString("en-ZA", { hour: "2-digit", minute: "2-digit" })

function useWarehouseList() {
  const { data = [] } = useQuery<Warehouse[]>({ queryKey: ["whse-warehouses"], queryFn: async () => (await apiClient.get("/api/v1/warehousing/warehouses")).data })
  return data.filter(w => w.active)
}

function useNow() {
  const [now, setNow] = useState(() => Date.now())
  useEffect(() => { const id = setInterval(() => setNow(Date.now()), 30000); return () => clearInterval(id) }, [])
  return now
}

function MyTime() {
  const qc = useQueryClient()
  const now = useNow()
  const warehouses = useWarehouseList()
  const [wh, setWh] = useState("")
  const [task, setTask] = useState("PICK")
  const range = defaultRange(today(), 7)
  const { data: mine } = useQuery<Timer | null>({ queryKey: ["whse-labour-mine"], queryFn: async () => (await apiClient.get(`${L}/mine`)).data ?? null })
  const { data: report } = useQuery<Report>({ queryKey: ["whse-labour-my-report", range.from, range.to], queryFn: async () => (await apiClient.get(`${L}/report/mine?from=${range.from}&to=${range.to}`)).data })
  const chosen = wh || (warehouses.length === 1 ? warehouses[0].id : "")
  const refresh = () => { qc.invalidateQueries({ queryKey: ["whse-labour-mine"] }); qc.invalidateQueries({ queryKey: ["whse-labour-my-report"] }); qc.invalidateQueries({ queryKey: ["whse-labour-report"] }) }
  const start = useMutation({ mutationFn: async () => apiClient.post(`${L}/start`, { warehouseId: chosen, taskType: task }), onSuccess: refresh })
  const stop = useMutation({ mutationFn: async (id: string) => apiClient.post(`${L}/${id}/stop`, {}), onSuccess: refresh })
  const rows = report?.rows ?? []
  return (
    <div>
      {mine ? (
        <div style={{ ...card, padding: 14, marginBottom: 14 }}>
          <p style={{ margin: 0, fontSize: 13, color: "var(--hf-text-muted)" }}>Timer running</p>
          <p style={{ margin: "4px 0 10px", fontSize: 18, fontWeight: 800 }}>{taskLabel(mine.taskType)} · {mine.warehouseCode} · {fmtMinutes(elapsedMinutes(mine.startedAt, now))}</p>
          <p style={{ margin: "0 0 10px", fontSize: 12.5, color: "var(--hf-text-muted)" }}>Started at {clock(mine.startedAt)}</p>
          <button style={btnPrimary} disabled={stop.isPending} onClick={() => stop.mutate(mine.id)}>{stop.isPending ? "Stopping…" : "Stop timer"}</button>
          <ErrorLine error={stop.error} fallback="Could not stop the timer" />
        </div>
      ) : (
        <div style={{ ...card, padding: 14, marginBottom: 14 }}>
          <p style={{ fontSize: 13, fontWeight: 700, margin: "0 0 8px" }}>Start a timer</p>
          <div style={{ display: "flex", gap: 10, flexWrap: "wrap", alignItems: "flex-end" }}>
            <div><label style={labelStyle} htmlFor="lt-wh">Warehouse</label>
              <select id="lt-wh" style={inputStyle} value={chosen} onChange={e => setWh(e.target.value)}>
                <option value="">Choose…</option>{warehouses.map(w => <option key={w.id} value={w.id}>{w.code} · {w.name}</option>)}</select></div>
            <div><label style={labelStyle} htmlFor="lt-task">Task</label>
              <select id="lt-task" style={inputStyle} value={task} onChange={e => setTask(e.target.value)}>
                {LABOUR_TASKS.map(([c, label]) => <option key={c} value={c}>{label}</option>)}</select></div>
            <button style={btnPrimary} disabled={!chosen || start.isPending} title={!chosen ? "Choose a warehouse." : undefined} onClick={() => start.mutate()}>{start.isPending ? "Starting…" : "Start timer"}</button>
          </div>
          <ErrorLine error={start.error} fallback="Could not start the timer" />
        </div>
      )}
      <p style={{ fontSize: 13, fontWeight: 700, margin: "0 0 8px" }}>My hours, last 7 days</p>
      {rows.length === 0 ? <p style={{ fontSize: 13, color: "var(--hf-text-faint)" }}>No time recorded yet.</p> : (
        <div style={{ ...card, overflowX: "auto" }}>
          <table style={{ width: "100%", borderCollapse: "collapse", fontSize: 12.5 }}>
            <thead><tr style={{ textAlign: "left", color: "var(--hf-text-faint)" }}>{["Day", "Task", "Time"].map(h => <th key={h} style={{ padding: "8px 12px", fontWeight: 600 }}>{h}</th>)}</tr></thead>
            <tbody>{[...rows].reverse().map(r => (
              <tr key={`${r.date}${r.taskType}`} style={{ borderTop: "1px solid var(--hf-border-subtle)" }}>
                <td style={{ padding: "6px 12px" }}>{r.date}</td><td style={{ padding: "6px 12px" }}>{taskLabel(r.taskType)}</td>
                <td style={{ padding: "6px 12px", fontWeight: 600 }}>{fmtMinutes(r.totalMinutes)}</td>
              </tr>))}</tbody>
          </table>
        </div>)}
    </div>
  )
}

function CorrectionModal({ start, warehouses, onClose, onDone }: { start: { userId: string; userName: string; date: string; taskType: string }; warehouses: Warehouse[]; onClose: () => void; onDone: () => void }) {
  const choosing = !start.userId
  const { data: workers = [], isError: workersError } = useQuery<{ id: string; name: string }[]>({ queryKey: ["whse-labour-workers"], enabled: choosing, retry: false, queryFn: async () => (await apiClient.get(`${L}/workers`)).data ?? [] })
  const [f, setF] = useState({ warehouseId: warehouses.length === 1 ? warehouses[0].id : "", userId: start.userId, date: start.date, taskType: start.taskType, minutes: "", reason: "" })
  const problem = correctionProblem(f, today())
  const save = useMutation({
    mutationFn: async () => apiClient.post(`${L}/corrections`, { warehouseId: f.warehouseId, userId: f.userId, date: f.date, taskType: f.taskType, minutes: parseMinutes(f.minutes), reason: f.reason.trim() }),
    onSuccess: onDone,
  })
  return (
    <Modal title={choosing ? "Correct a worker's time" : `Correct time for ${start.userName}`} onClose={onClose}>
      <p style={{ fontSize: 12.5, color: "var(--hf-text-muted)", margin: "0 0 12px" }}>This adds or takes off minutes and keeps the reason. The timers themselves are never changed.</p>
      <div style={{ display: "grid", gap: 10 }}>
        {choosing && (
          <div><label style={labelStyle} htmlFor="lc-user">Worker</label>
            <select id="lc-user" style={{ ...inputStyle, width: "100%" }} value={f.userId} onChange={e => setF({ ...f, userId: e.target.value })}>
              <option value="">Choose…</option>{workers.map(w => <option key={w.id} value={w.id}>{w.name}</option>)}</select>
            {workersError && <p role="alert" style={{ fontSize: 12, color: "var(--hf-danger-text)", margin: "4px 0 0" }}>The list of workers could not be loaded.</p>}</div>)}
        <div><label style={labelStyle} htmlFor="lc-wh">Warehouse</label>
          <select id="lc-wh" style={{ ...inputStyle, width: "100%" }} value={f.warehouseId} onChange={e => setF({ ...f, warehouseId: e.target.value })}>
            <option value="">Choose…</option>{warehouses.map(w => <option key={w.id} value={w.id}>{w.code} · {w.name}</option>)}</select></div>
        <div><label style={labelStyle} htmlFor="lc-date">Day</label><input id="lc-date" type="date" style={{ ...inputStyle, width: "100%" }} value={f.date} onChange={e => setF({ ...f, date: e.target.value })} /></div>
        <div><label style={labelStyle} htmlFor="lc-task">Task</label>
          <select id="lc-task" style={{ ...inputStyle, width: "100%" }} value={f.taskType} onChange={e => setF({ ...f, taskType: e.target.value })}>
            {LABOUR_TASKS.map(([c, label]) => <option key={c} value={c}>{label}</option>)}</select></div>
        <div><label style={labelStyle} htmlFor="lc-min">Minutes to add (or take off with a minus)</label><input id="lc-min" inputMode="numeric" style={{ ...inputStyle, width: "100%" }} value={f.minutes} onChange={e => setF({ ...f, minutes: e.target.value })} /></div>
        <div><label style={labelStyle} htmlFor="lc-reason">Reason *</label><textarea id="lc-reason" style={{ ...inputStyle, width: "100%", minHeight: 60 }} maxLength={REASON_MAX} value={f.reason} onChange={e => setF({ ...f, reason: e.target.value })} /></div>
      </div>
      <ErrorLine error={save.error} fallback="Could not save the correction" />
      <div style={{ display: "flex", gap: 8, marginTop: 14 }}>
        <button style={{ ...btnGhost, flex: 1, justifyContent: "center" }} onClick={onClose}>Back</button>
        <button style={{ ...btnPrimary, flex: 1, justifyContent: "center", opacity: problem ? 0.5 : 1 }} disabled={problem != null || save.isPending} title={problem ?? undefined} onClick={() => save.mutate()}>{save.isPending ? "Saving…" : "Save correction"}</button>
      </div>
    </Modal>
  )
}

function TeamHours() {
  const qc = useQueryClient()
  const now = useNow()
  const warehouses = useWarehouseList()
  const def = defaultRange(today(), 7)
  const [from, setFrom] = useState(def.from)
  const [to, setTo] = useState(def.to)
  const [wh, setWh] = useState("")
  const [fixing, setFixing] = useState<{ userId: string; userName: string; date: string; taskType: string } | null>(null)
  const problem = rangeProblem(from, to)
  const qs = `from=${from}&to=${to}${wh ? `&warehouseId=${wh}` : ""}`
  const { data: report, isLoading } = useQuery<Report>({ queryKey: ["whse-labour-report", from, to, wh], enabled: problem == null, queryFn: async () => (await apiClient.get(`${L}/report?${qs}`)).data })
  const refresh = () => { qc.invalidateQueries({ queryKey: ["whse-labour-report"] }); qc.invalidateQueries({ queryKey: ["whse-labour-mine"] }) }
  const stop = useMutation({ mutationFn: async (id: string) => apiClient.post(`${L}/${id}/stop`, {}), onSuccess: refresh })
  const rows = report?.rows ?? []
  const totals = totalsByWorker(rows)
  return (
    <div>
      <div style={{ display: "flex", gap: 10, flexWrap: "wrap", alignItems: "flex-end", marginBottom: 14 }}>
        <div><label style={labelStyle} htmlFor="lh-from">From</label><input id="lh-from" type="date" style={inputStyle} value={from} onChange={e => setFrom(e.target.value)} /></div>
        <div><label style={labelStyle} htmlFor="lh-to">To</label><input id="lh-to" type="date" style={inputStyle} value={to} onChange={e => setTo(e.target.value)} /></div>
        <div><label style={labelStyle} htmlFor="lh-wh">Warehouse</label>
          <select id="lh-wh" style={inputStyle} value={wh} onChange={e => setWh(e.target.value)}>
            <option value="">All</option>{warehouses.map(w => <option key={w.id} value={w.id}>{w.code} · {w.name}</option>)}</select></div>
        <button style={btnGhost} onClick={() => setFixing({ userId: "", userName: "", date: today(), taskType: LABOUR_TASKS[0][0] })}>Correct someone's time</button>
      </div>
      {problem && <p role="alert" style={{ color: "var(--hf-danger-text)", fontSize: 12.5 }}>{problem}</p>}
      <ErrorLine error={stop.error} fallback="Could not stop the timer" />
      {(report?.running.length ?? 0) > 0 && (
        <div style={{ ...card, padding: 12, marginBottom: 14 }}>
          <p style={{ fontSize: 13, fontWeight: 700, margin: "0 0 8px" }}>Timers running now</p>
          {report!.running.map(t => (
            <div key={t.id} style={{ display: "flex", gap: 12, alignItems: "center", padding: "4px 0", fontSize: 12.5 }}>
              <span style={{ fontWeight: 600, minWidth: 150 }}>{t.userName?.trim() || "Unnamed user"}</span>
              <span>{taskLabel(t.taskType)} · {t.warehouseCode}</span>
              <span style={{ color: "var(--hf-text-muted)" }}>since {t.startedAt.slice(0, 10)} {clock(t.startedAt)} ({fmtMinutes(elapsedMinutes(t.startedAt, now))})</span>
              <button style={{ ...btnGhost, padding: "4px 10px" }} disabled={stop.isPending} onClick={() => stop.mutate(t.id)}>Stop</button>
            </div>))}
        </div>)}
      {totals.length > 0 && (
        <p style={{ fontSize: 12.5, margin: "0 0 10px" }}>{totals.map(t => `${t.userName}: ${fmtMinutes(t.minutes)}`).join(" · ")}</p>)}
      {problem ? null : isLoading ? <p style={{ fontSize: 13, color: "var(--hf-text-faint)" }}>Loading…</p> : rows.length === 0
        ? <p style={{ fontSize: 13, color: "var(--hf-text-faint)" }}>No time recorded in these days.</p> : (
          <div style={{ ...card, overflowX: "auto" }}>
            <table style={{ width: "100%", borderCollapse: "collapse", fontSize: 12.5 }}>
              <thead><tr style={{ textAlign: "left", color: "var(--hf-text-faint)" }}>{["Day", "Worker", "Task", "Timers", "Corrections", "Total", ""].map(h => <th key={h} style={{ padding: "8px 12px", fontWeight: 600 }}>{h}</th>)}</tr></thead>
              <tbody>{rows.map(r => (
                <tr key={`${r.date}${r.userId}${r.taskType}`} style={{ borderTop: "1px solid var(--hf-border-subtle)" }}>
                  <td style={{ padding: "6px 12px" }}>{r.date}</td>
                  <td style={{ padding: "6px 12px", fontWeight: 600 }}>{r.userName?.trim() || "Unnamed user"}</td>
                  <td style={{ padding: "6px 12px" }}>{taskLabel(r.taskType)}</td>
                  <td style={{ padding: "6px 12px" }}>{fmtMinutes(r.timerMinutes)}</td>
                  <td style={{ padding: "6px 12px" }}>{r.correctionMinutes === 0 ? "–" : fmtMinutes(r.correctionMinutes)}</td>
                  <td style={{ padding: "6px 12px", fontWeight: 600 }}>{fmtMinutes(r.totalMinutes)}</td>
                  <td style={{ padding: "6px 12px" }}><button style={{ ...btnGhost, padding: "4px 10px" }} onClick={() => setFixing({ userId: r.userId, userName: r.userName?.trim() || "Unnamed user", date: r.date, taskType: r.taskType })}>Correct</button></td>
                </tr>))}</tbody>
            </table>
          </div>)}
      {fixing && <CorrectionModal start={fixing} warehouses={warehouses} onClose={() => setFixing(null)} onDone={() => { setFixing(null); refresh() }} />}
    </div>
  )
}

export default function WhseLabourTab() {
  const canWork = usePermissions(WHSE_LABOUR_WORK)
  const canManage = usePermissions(WHSE_LABOUR_MANAGE)
  const views = [...(canWork ? [["mine", "My time"] as const] : []), ...(canManage ? [["team", "Team hours"] as const] : [])]
  const [view, setView] = useState<"mine" | "team">("mine")
  const shown = views.some(([k]) => k === view) ? view : views[0]?.[0]
  if (!shown) return <p style={{ fontSize: 13, color: "var(--hf-text-faint)" }}>You do not have access to labour time.</p>
  return (
    <div>
      <div role="tablist" style={{ display: "flex", gap: 8, marginBottom: 14 }}>
        {views.map(([k, label]) => <button key={k} role="tab" aria-selected={shown === k} style={shown === k ? btnPrimary : btnGhost} onClick={() => setView(k)}>{label}</button>)}
      </div>
      {shown === "mine" ? <MyTime /> : <TeamHours />}
    </div>
  )
}
