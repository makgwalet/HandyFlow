// src/pages/bookings/DayView.tsx
//
// One day with a column per person. Click an empty stretch of a column to start a booking for that person at that time (the Bookings
// screen opens with the date, person and time filled in); click a booking to open that day's list. All layout rules are in dayview.logic.ts.
import { useMemo, useState } from "react"
import { useQuery } from "@tanstack/react-query"
import { useNavigate } from "react-router-dom"
import { apiClient } from "../../api/client"
import { useBookingsAccess } from "./access"
import { dayLabel } from "./hours.logic"
import {
  NO_PERSON, PX_PER_MINUTE, box, columnOf, columns, fromMinutes, lanes, live, newBookingLink, range, timeAtY, type DayBooking,
} from "./dayview.logic"

const STATUS_COLOR: Record<string, string> = {
  PENDING: "var(--hf-warning-text)", CONFIRMED: "var(--hf-info-text)", IN_PROGRESS: "var(--hf-violet-text)",
  COMPLETED: "var(--hf-success-text-strong)",
}

export default function DayView({ date }: { date: string }) {
  const navigate = useNavigate()
  const { canManage } = useBookingsAccess()
  const [printing, setPrinting] = useState(false)
  const [printError, setPrintError] = useState("")

  // Downloads the printable day sheet (everyone's bookings, from the server so it matches what the front desk would print).
  const printSheet = async () => {
    setPrinting(true); setPrintError("")
    try {
      const res = await apiClient.get(`/api/v1/bookings/day-sheet.pdf?date=${date}`, { responseType: "blob" })
      const url = URL.createObjectURL(new Blob([res.data], { type: "application/pdf" }))
      const a = document.createElement("a"); a.href = url; a.download = `Day sheet ${date}.pdf`
      document.body.appendChild(a); a.click(); document.body.removeChild(a); URL.revokeObjectURL(url)
    } catch { setPrintError("Could not make the day sheet. Please try again.") }
    finally { setPrinting(false) }
  }

  const { data: staff = [] } = useQuery<any[]>({
    queryKey: ["booking-staff"],
    queryFn: async () => (await apiClient.get("/api/v1/bookings/staff")).data ?? [],
  })
  const { data: all = [], isLoading, isError } = useQuery<any[]>({
    queryKey: ["bookings-day", date],
    queryFn: async () => {
      const res = await apiClient.get(`/api/v1/bookings?date=${date}&size=300`)
      const payload = res.data?.data ?? res.data
      return (payload?.content ?? payload ?? []) as any[]
    },
    staleTime: 15_000,
  })

  const people = useMemo(() => staff.filter((s: any) => s.active !== false).map((s: any) => ({ id: s.id as string, name: s.name as string })), [staff])
  const bookings = useMemo(() => live(all as (DayBooking & Record<string, any>)[]), [all])
  const cols = useMemo(() => columns(people, bookings), [people, bookings])
  const { start, end } = useMemo(() => range(bookings), [bookings])
  const height = (end - start) * PX_PER_MINUTE
  const hours = Array.from({ length: (end - start) / 60 }, (_, i) => start + i * 60)

  if (isLoading) return <div style={{ color: "var(--hf-text-faint)", fontSize: 13 }}>Loading the day…</div>
  if (isError) return <div role="alert" style={{ color: "var(--hf-danger-text)", fontSize: 13 }}>Could not load this day's bookings.</div>

  return (
    <div>
      <div style={{ fontSize: 13, color: "var(--hf-text-faint)", marginBottom: 10, display: "flex", alignItems: "center", gap: 12, flexWrap: "wrap" }}>
        <span>
          {bookings.length === 0 ? "Nothing booked on this day." : `${bookings.length} booking${bookings.length === 1 ? "" : "s"}.`}
          {canManage && " Click an empty time to book it."}
        </span>
        <button onClick={printSheet} disabled={printing} title="Download a printable sheet of this day"
          style={{ marginLeft: "auto", padding: "6px 12px", borderRadius: 8, fontSize: 12, cursor: printing ? "default" : "pointer", border: "1px solid var(--hf-border)", background: "var(--hf-surface-muted)", color: "var(--hf-text-secondary)" }}>
          {printing ? "Preparing…" : "Print day sheet"}
        </button>
        {printError && <span role="alert" style={{ color: "var(--hf-danger-text)" }}>{printError}</span>}
      </div>
      <div style={{ overflowX: "auto", border: "1px solid var(--hf-border)", borderRadius: 12 }}>
        <div style={{ display: "grid", gridTemplateColumns: `52px repeat(${cols.length}, minmax(160px, 1fr))`, minWidth: 52 + cols.length * 160 }}>
          <div style={{ background: "var(--hf-surface-muted)", borderBottom: "1px solid var(--hf-border)", height: 40 }} />
          {cols.map(c => (
            <div key={c.key} style={{ background: "var(--hf-surface-muted)", borderBottom: "1px solid var(--hf-border)", borderLeft: "1px solid var(--hf-border)", padding: "10px 8px", height: 40, boxSizing: "border-box", textAlign: "center", fontSize: 13, fontWeight: 700, color: "var(--hf-text)", whiteSpace: "nowrap", overflow: "hidden", textOverflow: "ellipsis" }}>
              {c.title}
            </div>
          ))}

          <div style={{ position: "relative", height }}>
            {hours.map(h => (
              <div key={h} style={{ position: "absolute", top: (h - start) * PX_PER_MINUTE - 7, right: 6, fontSize: 11, color: "var(--hf-text-faint)" }}>
                {fromMinutes(h)}
              </div>
            ))}
          </div>

          {cols.map(c => {
            const mine = bookings.filter(b => columnOf(b, cols) === c.key)
            const lane = lanes(mine)
            return (
              <div key={c.key} role={canManage ? "button" : undefined} aria-label={canManage ? `Book ${c.title} on ${dayLabel(date)}` : undefined} tabIndex={canManage ? 0 : undefined}
                style={{ position: "relative", height, borderLeft: "1px solid var(--hf-border)", cursor: canManage ? "cell" : "default",
                  backgroundImage: "linear-gradient(var(--hf-border) 1px, transparent 1px)", backgroundSize: `100% ${60 * PX_PER_MINUTE}px` }}
                onClick={e => {
                  if (!canManage) return
                  const y = e.clientY - e.currentTarget.getBoundingClientRect().top
                  navigate(newBookingLink(date, c.staffId, timeAtY(y, start, end)))
                }}
                onKeyDown={e => { if (canManage && (e.key === "Enter" || e.key === " ")) { e.preventDefault(); navigate(newBookingLink(date, c.staffId, fromMinutes(start))) } }}>
                {c.key === NO_PERSON && mine.length === 0 ? null : mine.map((b: any) => {
                  const { top, height: h } = box(b, start, end)
                  const l = lane.get(b.id) ?? { lane: 0, of: 1 }
                  const color = STATUS_COLOR[b.status] ?? "var(--hf-primary-text)"
                  const width = 100 / l.of
                  return (
                    <div key={b.id} role="link" tabIndex={0}
                      title={`${b.clientName} — ${b.serviceName} (${b.startTime?.substring(0, 5)}–${b.endTime?.substring(0, 5) === "00:00" ? "24:00" : b.endTime?.substring(0, 5)})`}
                      onClick={e => { e.stopPropagation(); navigate(`/bookings/bookings?date=${date}`) }}
                      onKeyDown={e => { if (e.key === "Enter") { e.stopPropagation(); navigate(`/bookings/bookings?date=${date}`) } }}
                      style={{ position: "absolute", top, height: h, left: `calc(${l.lane * width}% + 2px)`, width: `calc(${width}% - 4px)`, boxSizing: "border-box",
                        background: `color-mix(in srgb, ${color} 10%, var(--hf-surface))`, border: `1px solid color-mix(in srgb, ${color} 25%, transparent)`,
                        borderLeft: `3px solid ${color}`, borderRadius: 5, padding: "2px 6px", overflow: "hidden", cursor: "pointer", zIndex: 1 }}>
                      <div style={{ fontSize: 11, fontWeight: 700, color, whiteSpace: "nowrap", overflow: "hidden", textOverflow: "ellipsis" }}>
                        {b.startTime?.substring(0, 5)} {b.clientName}
                      </div>
                      {h >= 40 && <div style={{ fontSize: 11, color: "var(--hf-text-muted)", whiteSpace: "nowrap", overflow: "hidden", textOverflow: "ellipsis" }}>{b.serviceName}</div>}
                    </div>
                  )
                })}
              </div>
            )
          })}
        </div>
      </div>
      <div style={{ fontSize: 12, color: "var(--hf-text-faint)", marginTop: 8 }}>Shown from {fromMinutes(start)} to {end >= 1440 ? "24:00" : fromMinutes(end)}. Cancelled and no-show bookings are in the Bookings list.</div>
    </div>
  )
}
