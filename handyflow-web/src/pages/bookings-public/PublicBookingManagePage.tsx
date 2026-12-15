// src/pages/bookings-public/PublicBookingManagePage.tsx  (route: /booking/:token, no login)
//
// What a customer sees from the private link in their booking email: their booking, and a cancel button while the business's cut-off allows.
// The same page serves two modules. A link key is looked up in Bookings first; when that answers "not found" it is looked up in Booking Agency
// (the two use the same answers, so everything after the first look-up is the same). The keys are random, so a key belongs to one of them only.
import { useMemo, useRef, useState } from "react"
import { useParams } from "react-router-dom"
import { useQuery, useQueryClient } from "@tanstack/react-query"
import axios from "axios"
import { fmtR } from "../invoicing/billing.logic"
import { failureText, hm, longDate, showPrice, statusText, upcomingDays } from "./publicBooking.logic"

const BASE = import.meta.env.VITE_API_URL || "http://localhost:8080"
const api = axios.create({ baseURL: BASE, headers: { "Content-Type": "application/json" } })

const BOOKINGS = "/api/v1/public/booking-manage"
const AGENCY = "/api/v1/public/booking-manage/agency"

const statusOf = (e: unknown): number | undefined => (e as { response?: { status?: number } })?.response?.status

interface Manage {
  business?: string; bookingNumber: string; status: string; service: string; withWhom?: string | null; date: string; startTime: string; endTime?: string | null
  price?: number | null; canCancel: boolean; canChange?: boolean; cancelNote: string; policyText?: string | null; phone?: string | null; email?: string | null
}

const ink = "var(--hf-text-primary)"
const muted = "var(--hf-text-secondary)"
const card = { background: "var(--hf-surface)", border: "1px solid var(--hf-border)", borderRadius: 12, padding: 20 } as const

export function PublicBookingManagePage() {
  const { token } = useParams<{ token: string }>()
  const qc = useQueryClient()
  const key = ["public-booking-manage", token]
  const [confirming, setConfirming] = useState(false)
  const [reason, setReason] = useState("")
  const [busy, setBusy] = useState(false)
  const [error, setError] = useState("")
  const [moving, setMoving] = useState(false)
  const days = useMemo(() => upcomingDays(new Date(), 21), [])
  const [day, setDay] = useState(days[0].iso)
  const [picked, setPicked] = useState("")
  const base = useRef(BOOKINGS)

  const { data: b, isLoading, isError } = useQuery<Manage>({
    queryKey: key, enabled: !!token, retry: false,
    queryFn: async () => {
      try { const r = await api.get(`${BOOKINGS}/${token}`); base.current = BOOKINGS; return r.data?.data ?? r.data }
      catch (e) {
        if (statusOf(e) !== 404) throw e
        const r = await api.get(`${AGENCY}/${token}`); base.current = AGENCY; return r.data?.data ?? r.data
      }
    },
  })

  const slots = useQuery<{ startTime: string; endTime: string; label: string }[]>({
    queryKey: ["public-booking-manage-slots", token, day], enabled: !!token && moving, retry: false,
    queryFn: async () => { const r = await api.get(`${base.current}/${token}/slots`, { params: { date: day } }); const d = r.data?.data ?? r.data; return Array.isArray(d) ? d : [] },
  })

  const move = async () => {
    if (!picked) return
    setBusy(true); setError("")
    try {
      const r = await api.post(`${base.current}/${token}/move`, { date: day, startTime: picked })
      qc.setQueryData(key, r.data?.data ?? r.data)
      setMoving(false); setPicked("")
    } catch (e) { setError(failureText(e, "We could not move this booking. Please choose another time or contact the business.")) }
    finally { setBusy(false) }
  }

  const cancel = async () => {
    setBusy(true); setError("")
    try {
      const r = await api.post(`${base.current}/${token}/cancel`, { reason: reason || null })
      qc.setQueryData(key, r.data?.data ?? r.data)
      setConfirming(false)
    } catch (e) { setError(failureText(e, "We could not cancel this booking. Please contact the business.")) }
    finally { setBusy(false) }
  }

  return (
    <div style={{ minHeight: "100vh", background: "var(--hf-bg, #F6F7F9)", padding: "24px 12px" }}>
      <div style={{ maxWidth: 520, margin: "0 auto" }}>
        {isLoading && <div style={{ color: muted }}>Loading…</div>}
        {(isError || (!isLoading && !b)) && <div style={card}><h1 style={{ fontSize: 20, margin: 0, color: ink }}>We could not find this booking</h1><p style={{ color: muted }}>Please check the link in your email, or contact the business.</p></div>}
        {b && (
          <div style={card}>
            {b.business && <div style={{ color: muted, fontSize: 14 }}>{b.business}</div>}
            <h1 style={{ fontSize: 22, margin: "2px 0 12px", color: ink }}>{statusText(b.status)}</h1>
            <div style={{ color: ink, lineHeight: 1.7 }}>
              <b>{b.service}</b>{b.withWhom ? ` with ${b.withWhom}` : ""}<br />
              {longDate(b.date)}, {hm(b.startTime)}{b.endTime ? ` to ${hm(b.endTime)}` : ""}<br />
              {showPrice(b.price) && <>Price {fmtR(b.price as number)}<br /></>}
              <span style={{ color: muted, fontSize: 14 }}>Reference {b.bookingNumber}</span>
            </div>
            {b.policyText && <p style={{ fontSize: 13, color: muted, whiteSpace: "pre-wrap" }}>{b.policyText}</p>}
            {b.status === "CANCELLED" ? <p style={{ color: muted }}>This booking has been cancelled.</p> : (
              <>
                <p style={{ fontSize: 13, color: muted }}>{b.cancelNote}</p>
                {b.canChange && !moving && !confirming && <button type="button" onClick={() => { setMoving(true); setError("") }} style={{ padding: "10px 16px", borderRadius: 8, border: "1px solid var(--hf-border)", background: "var(--hf-surface)", color: ink, cursor: "pointer", marginRight: 8 }}>Move to another time</button>}
                {moving && (
                  <div style={{ display: "grid", gap: 10, marginBottom: 12 }}>
                    <b style={{ color: ink }}>Pick a new day and time</b>
                    <div style={{ display: "flex", gap: 6, overflowX: "auto", paddingBottom: 4 }}>
                      {days.map(d => (
                        <button key={d.iso} type="button" aria-pressed={d.iso === day} onClick={() => { setDay(d.iso); setPicked("") }}
                          style={{ padding: "6px 10px", borderRadius: 8, border: "1px solid var(--hf-border)", background: d.iso === day ? "var(--hf-primary)" : "var(--hf-surface)", color: d.iso === day ? "#fff" : ink, cursor: "pointer", whiteSpace: "nowrap" }}>
                          {d.weekday}<br />{d.label}
                        </button>
                      ))}
                    </div>
                    {slots.isLoading && <div style={{ color: muted }}>Looking for free times…</div>}
                    {slots.isError && <div role="alert" style={{ color: "#B3261E", fontSize: 14 }}>We could not load the free times.</div>}
                    {slots.data && slots.data.length === 0 && <div style={{ color: muted }}>No free times on {longDate(day)}. Please try another day.</div>}
                    <div style={{ display: "flex", gap: 6, flexWrap: "wrap" }}>
                      {(slots.data ?? []).map(sl => (
                        <button key={sl.startTime} type="button" aria-pressed={picked === sl.startTime} onClick={() => setPicked(sl.startTime)}
                          style={{ padding: "6px 12px", borderRadius: 8, border: "1px solid var(--hf-border)", background: picked === sl.startTime ? "var(--hf-primary)" : "var(--hf-surface)", color: picked === sl.startTime ? "#fff" : ink, cursor: "pointer" }}>
                          {hm(sl.startTime)}
                        </button>
                      ))}
                    </div>
                    <div style={{ display: "flex", gap: 8 }}>
                      <button type="button" disabled={busy || !picked} onClick={move} style={{ padding: "10px 16px", borderRadius: 8, border: "none", background: "var(--hf-primary)", color: "#fff", cursor: picked ? "pointer" : "default", opacity: picked ? 1 : 0.5 }}>{busy ? "Moving…" : "Move my booking"}</button>
                      <button type="button" disabled={busy} onClick={() => { setMoving(false); setPicked("") }} style={{ padding: "10px 16px", borderRadius: 8, border: "1px solid var(--hf-border)", background: "var(--hf-surface)", color: ink, cursor: "pointer" }}>Keep my time</button>
                    </div>
                  </div>
                )}
                {b.canCancel && !confirming && !moving && <button type="button" onClick={() => setConfirming(true)} style={{ padding: "10px 16px", borderRadius: 8, border: "1px solid var(--hf-border)", background: "var(--hf-surface)", color: ink, cursor: "pointer" }}>Cancel this booking</button>}
                {b.canCancel && confirming && (
                  <div style={{ display: "grid", gap: 8 }}>
                    <textarea placeholder="Reason (optional)" value={reason} onChange={e => setReason(e.target.value)} maxLength={300} style={{ padding: 10, borderRadius: 8, border: "1px solid var(--hf-border)", minHeight: 60, background: "var(--hf-surface)", color: ink }} />
                    <div style={{ display: "flex", gap: 8 }}>
                      <button type="button" disabled={busy} onClick={cancel} style={{ padding: "10px 16px", borderRadius: 8, border: "none", background: "#B3261E", color: "#fff", cursor: "pointer" }}>{busy ? "Cancelling…" : "Yes, cancel it"}</button>
                      <button type="button" disabled={busy} onClick={() => setConfirming(false)} style={{ padding: "10px 16px", borderRadius: 8, border: "1px solid var(--hf-border)", background: "var(--hf-surface)", color: ink, cursor: "pointer" }}>Keep it</button>
                    </div>
                  </div>
                )}
                {!b.canCancel && (b.phone || b.email) && <p style={{ fontSize: 14, color: ink }}>To change or cancel, contact {b.business ?? "the business"}: {[b.phone, b.email].filter(Boolean).join(" · ")}</p>}
                {error && <div role="alert" style={{ color: "#B3261E", marginTop: 8, fontSize: 14 }}>{error}</div>}
              </>
            )}
          </div>
        )}
      </div>
    </div>
  )
}
