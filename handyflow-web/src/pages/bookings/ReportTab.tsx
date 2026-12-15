// src/pages/bookings/ReportTab.tsx
// How the business is doing: no-shows, cancellations, revenue, busiest times, and results by service, person and booking source.
// Managers and owners only (the server checks; the sidebar hides the section for everyone else).
import { useMemo, useState } from "react"
import { useQuery } from "@tanstack/react-query"
import { apiClient } from "../../api/client"
import { barPercent, headline, hourLabel, pct, presets, rand, rangeError, sourceLabel, weekdayName, type BookingReport, type ReportRow } from "./report.logic"

const card = { border: "1px solid var(--hf-border)", borderRadius: 12, padding: 16, background: "var(--hf-surface)" } as const
const input = { padding: "8px 10px", border: "1px solid var(--hf-border)", borderRadius: 8, fontSize: 14, background: "var(--hf-surface)", color: "var(--hf-text)" } as const
const th = { textAlign: "left", fontSize: 12, color: "var(--hf-text-muted)", fontWeight: 600, padding: "6px 8px" } as const
const td = { padding: "8px", borderTop: "1px solid var(--hf-border)", fontSize: 14 } as const

export default function ReportTab() {
  const quick = useMemo(() => presets(new Date()), [])
  const [from, setFrom] = useState(quick[0].from)
  const [to, setTo] = useState(quick[0].to)
  const problem = rangeError(from, to)

  const q = useQuery<BookingReport>({
    queryKey: ["bookings-report", from, to], enabled: problem === null,
    queryFn: async () => { const r = await apiClient.get("/api/v1/bookings/report", { params: { from, to } }); return r.data?.data ?? r.data },
  })
  const r = q.data
  const sentence = r ? headline(r) : ""

  return (
    <div style={{ maxWidth: 980, display: "flex", flexDirection: "column", gap: 16 }}>
      <div>
        <h2 style={{ margin: 0, fontSize: 20 }}>Reports</h2>
        <p style={{ margin: "4px 0 0", color: "var(--hf-text-muted)", fontSize: 14 }}>By the day of the appointment. Revenue is the price of completed appointments.</p>
      </div>

      <div style={{ display: "flex", gap: 8, flexWrap: "wrap", alignItems: "center" }}>
        {quick.map(p => (
          <button key={p.id} onClick={() => { setFrom(p.from); setTo(p.to) }} aria-pressed={from === p.from && to === p.to}
            style={{ ...input, cursor: "pointer", fontWeight: from === p.from && to === p.to ? 700 : 500 }}>{p.label}</button>
        ))}
        <label style={{ fontSize: 13 }}>From <input type="date" style={input} value={from} onChange={e => setFrom(e.target.value)} aria-label="From" /></label>
        <label style={{ fontSize: 13 }}>To <input type="date" style={input} value={to} onChange={e => setTo(e.target.value)} aria-label="To" /></label>
      </div>
      {problem && <div role="alert" style={{ color: "var(--hf-danger-text)", fontSize: 14 }}>{problem}</div>}
      {q.isError && <div role="alert" style={{ color: "var(--hf-danger-text)", fontSize: 14 }}>{(q.error as { response?: { data?: { message?: string } } })?.response?.data?.message ?? "Could not load the report."}</div>}
      {q.isLoading && <div style={{ ...card, height: 90, opacity: 0.5 }} />}

      {r && r.totals.total === 0 && <div style={{ ...card, color: "var(--hf-text-muted)" }}>No appointments in these days.</div>}
      {r && r.totals.total > 0 && (
        <>
          {sentence && <div style={{ ...card, fontSize: 15 }}>{sentence}</div>}
          <div style={{ display: "grid", gridTemplateColumns: "repeat(auto-fit, minmax(160px, 1fr))", gap: 12 }}>
            <Stat label="Revenue" value={rand(r.totals.revenue)} note={`${r.totals.completed} completed`} />
            <Stat label="Average sale" value={rand(r.totals.averageSale)} />
            <Stat label="No-show rate" value={pct(r.totals.noShowPercent)} note={`${r.totals.noShow} no-show${r.totals.noShow === 1 ? "" : "s"}`} />
            <Stat label="Lost to no-shows" value={rand(r.totals.lostToNoShows)} />
            <Stat label="Cancelled" value={pct(r.totals.cancelledPercent)} note={`${r.totals.cancelled} of ${r.totals.total}`} />
            <Stat label="Still to come" value={String(r.totals.pending + r.totals.confirmed + r.totals.inProgress)} note={`${r.totals.pending} waiting for confirmation`} />
          </div>

          <RowTable title="By service" label="Service" rows={r.byService} />
          <RowTable title="By person" label="Person" rows={r.byPerson} />

          <div style={{ display: "grid", gridTemplateColumns: "repeat(auto-fit, minmax(300px, 1fr))", gap: 12 }}>
            <Bars title="Busiest days" items={r.byWeekday.map(d => ({ label: weekdayName(d.key), count: d.count }))} />
            <Bars title="Busiest hours" items={r.byHour.filter(h => h.key >= 6 && h.key <= 20 || h.count > 0).map(h => ({ label: hourLabel(h.key), count: h.count }))} />
          </div>

          <div style={card}>
            <div style={{ fontWeight: 700, marginBottom: 6 }}>Where bookings come from</div>
            <table style={{ width: "100%", borderCollapse: "collapse" }}>
              <thead><tr><th style={th}>Source</th><th style={th}>Bookings</th><th style={th}>Cancelled</th></tr></thead>
              <tbody>{r.bySource.map(s => <tr key={s.source}><td style={td}>{sourceLabel(s.source)}</td><td style={td}>{s.total}</td><td style={td}>{s.cancelled}</td></tr>)}</tbody>
            </table>
          </div>
        </>
      )}
    </div>
  )
}

function Stat({ label, value, note }: { label: string; value: string; note?: string }) {
  return (
    <div style={card}>
      <div style={{ fontSize: 12, color: "var(--hf-text-muted)", fontWeight: 600 }}>{label}</div>
      <div style={{ fontSize: 22, fontWeight: 800, margin: "2px 0" }}>{value}</div>
      {note && <div style={{ fontSize: 12, color: "var(--hf-text-muted)" }}>{note}</div>}
    </div>
  )
}

function RowTable({ title, label, rows }: { title: string; label: string; rows: ReportRow[] }) {
  return (
    <div style={{ ...card, overflowX: "auto" }}>
      <div style={{ fontWeight: 700, marginBottom: 6 }}>{title}</div>
      <table style={{ width: "100%", borderCollapse: "collapse", minWidth: 560 }} aria-label={title}>
        <thead><tr><th style={th}>{label}</th><th style={th}>Booked</th><th style={th}>Done</th><th style={th}>No-shows</th><th style={th}>Hours booked</th><th style={th}>Revenue</th><th style={th}>Per hour</th></tr></thead>
        <tbody>
          {rows.map(x => (
            <tr key={x.name}>
              <td style={td}>{x.name}</td><td style={td}>{x.booked}</td><td style={td}>{x.completed}</td>
              <td style={td}>{x.noShow}{x.noShowPercent != null ? ` (${pct(x.noShowPercent)})` : ""}</td>
              <td style={td}>{x.bookedHours}</td><td style={td}>{rand(x.revenue)}</td><td style={td}>{rand(x.revenuePerHour)}</td>
            </tr>
          ))}
        </tbody>
      </table>
    </div>
  )
}

function Bars({ title, items }: { title: string; items: { label: string; count: number }[] }) {
  const max = Math.max(0, ...items.map(i => i.count))
  return (
    <div style={card}>
      <div style={{ fontWeight: 700, marginBottom: 8 }}>{title}</div>
      {items.map(i => (
        <div key={i.label} style={{ display: "flex", alignItems: "center", gap: 8, marginBottom: 4, fontSize: 13 }}>
          <span style={{ width: 84 }}>{i.label}</span>
          <div style={{ flex: 1, background: "var(--hf-surface-alt, #f3f4f6)", borderRadius: 4, height: 12 }}>
            <div style={{ width: `${barPercent(i.count, max)}%`, height: 12, borderRadius: 4, background: "var(--hf-primary)" }} />
          </div>
          <span style={{ width: 28, textAlign: "right" }}>{i.count}</span>
        </div>
      ))}
    </div>
  )
}
