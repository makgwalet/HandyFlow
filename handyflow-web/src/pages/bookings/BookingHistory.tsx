// src/pages/bookings/BookingHistory.tsx
// "Earlier bookings" for the client in the booking drawer: how often they came, no-showed or cancelled.
import { useQuery } from "@tanstack/react-query"
import { apiClient } from "../../api/client"
import { earlier, historyKey, summary, tally, type HistoryBooking } from "./history.logic"

const LABEL: Record<string, string> = { PENDING: "Pending", CONFIRMED: "Confirmed", IN_PROGRESS: "In progress", COMPLETED: "Completed", CANCELLED: "Cancelled", NO_SHOW: "No-show" }

export default function BookingHistory({ booking }: { booking: HistoryBooking }) {
  const key = historyKey(booking)
  const q = useQuery<HistoryBooking[]>({
    queryKey: ["bookings-history", key],
    enabled: !!key,
    queryFn: async () => {
      const r = await apiClient.get(`/api/v1/bookings?search=${encodeURIComponent(key!)}&size=100`)
      const p = r.data?.data ?? r.data
      return (p?.content ?? p ?? []) as HistoryBooking[]
    },
  })
  if (!key) return null
  const list = earlier(booking, q.data ?? [])
  return (
    <div style={{ marginTop: 14, padding: 12, border: "1px solid var(--hf-border)", borderRadius: 10, fontSize: 13, color: "var(--hf-text)" }}>
      <div style={{ fontWeight: 700, marginBottom: 4 }}>Earlier bookings</div>
      {q.isLoading && <div style={{ color: "var(--hf-text-faint)" }}>Looking…</div>}
      {q.isError && <div role="alert" style={{ color: "var(--hf-danger-text)" }}>Could not load this client's history.</div>}
      {!q.isLoading && !q.isError && (
        <>
          <div style={{ color: "var(--hf-text-muted)", marginBottom: list.length ? 6 : 0 }}>{summary(tally(list))}</div>
          {list.slice(0, 5).map(x => (
            <div key={x.id} style={{ display: "flex", justifyContent: "space-between", gap: 8, padding: "4px 0", borderTop: "1px solid var(--hf-border)" }}>
              <span>{x.bookingDate} {x.startTime?.substring(0, 5)} · {x.serviceName ?? "Appointment"}</span>
              <span style={{ color: "var(--hf-text-faint)" }}>{LABEL[x.status] ?? x.status}</span>
            </div>
          ))}
          {list.length > 5 && <div style={{ color: "var(--hf-text-faint)", marginTop: 4 }}>and {list.length - 5} more</div>}
        </>
      )}
    </div>
  )
}
