// src/pages/bookings-public/PublicBookingPage.tsx  (route: /book/:slug, no login)
//
// A business's own booking page: pick a service, a person (or anyone), a day, a time, give your details, done.
// The customer gets an email with a private link to see or cancel the booking. No account is needed.
import { useMemo, useState } from "react"
import { useParams } from "react-router-dom"
import { useQuery } from "@tanstack/react-query"
import axios from "axios"
import { CheckCircle } from "lucide-react"
import { fmtR } from "../invoicing/billing.logic"
import {
  ANYONE, detailsError, durationText, failureText, hm, localIso, longDate, showPrice, staffFor, upcomingDays,
  type PublicService, type PublicStaff,
} from "./publicBooking.logic"

// A visitor with no session: not the staff apiClient, whose interceptors redirect to login on 401/403.
const BASE = import.meta.env.VITE_API_URL || "http://localhost:8080"
const api = axios.create({ baseURL: BASE, headers: { "Content-Type": "application/json" } })

interface Business {
  name: string; phone?: string; email?: string; introText?: string | null; policyText?: string | null; requiresApproval: boolean; cancelNote: string
  services: PublicService[]; staff: PublicStaff[]
}
interface Slot { startTime: string; endTime: string; label: string }

const ink = "var(--hf-text-primary)"
const muted = "var(--hf-text-secondary)"
const card = { background: "var(--hf-surface)", border: "1px solid var(--hf-border)", borderRadius: 12, padding: 20, marginBottom: 16 } as const
const input = { width: "100%", padding: "10px 12px", border: "1px solid var(--hf-border)", borderRadius: 8, fontSize: 15, boxSizing: "border-box", background: "var(--hf-surface)", color: ink } as const
const chip = (on: boolean) => ({
  padding: "10px 14px", borderRadius: 8, fontSize: 14, cursor: "pointer", textAlign: "left",
  border: on ? "2px solid var(--hf-brand, #0F5E9C)" : "1px solid var(--hf-border)", background: on ? "var(--hf-surface-muted)" : "var(--hf-surface)", color: ink,
}) as const
const h2 = { fontSize: 16, fontWeight: 700, color: ink, margin: "0 0 12px" } as const

export function PublicBookingPage() {
  const { slug } = useParams<{ slug: string }>()
  const days = useMemo(() => upcomingDays(new Date(), 21), [])
  const [serviceId, setServiceId] = useState("")
  const [who, setWho] = useState(ANYONE)
  const [date, setDate] = useState(localIso(new Date()))
  const [slot, setSlot] = useState<Slot | null>(null)
  const [name, setName] = useState(""); const [email, setEmail] = useState(""); const [phone, setPhone] = useState("")
  const [notes, setNotes] = useState(""); const [consent, setConsent] = useState(false)
  const [website, setWebsite] = useState("")            // hidden box: only scripts fill it in
  const [busy, setBusy] = useState(false)
  const [error, setError] = useState("")
  const [done, setDone] = useState<{ number: string; status: string; token: string | null; message: string } | null>(null)

  const { data: biz, isLoading, isError } = useQuery<Business>({
    queryKey: ["public-booking", slug], enabled: !!slug, retry: false,
    queryFn: async () => { const r = await api.get(`/api/v1/public/online-booking/${slug}`); return r.data?.data ?? r.data },
  })
  const service = biz?.services.find(s => s.id === serviceId)
  const people = staffFor(service, biz?.staff ?? [])

  const { data: slots = [], isFetching: loadingSlots, isError: slotsFailed } = useQuery<Slot[]>({
    queryKey: ["public-booking-slots", slug, serviceId, who, date], enabled: !!serviceId && !!date, retry: false,
    queryFn: async () => {
      const q = new URLSearchParams({ serviceId, date }); if (who !== ANYONE) q.set("staffId", who)
      const r = await api.get(`/api/v1/public/online-booking/${slug}/slots?${q}`); return r.data?.data ?? r.data
    },
  })

  const submit = async () => {
    if (!service || !slot) return
    const problem = detailsError({ name, email, phone, consent })
    if (problem) { setError(problem); return }
    setBusy(true); setError("")
    try {
      const r = await api.post(`/api/v1/public/online-booking/${slug}/book`, {
        serviceId, staffId: who === ANYONE ? null : who, date, startTime: slot.startTime, name, email, phone: phone || null, notes: notes || null, consent, website,
      })
      const d = r.data?.data ?? r.data
      setDone({ number: d.bookingNumber, status: d.status, token: d.manageToken ?? null, message: d.message })
    } catch (e) {
      setError(failureText(e, "We could not make the booking. Please try again."))
      setSlot(null)   // the time may have just been taken; the list reloads below
    } finally { setBusy(false) }
  }

  if (isLoading) return <Shell><div style={{ color: muted }}>Loading…</div></Shell>
  if (isError || !biz) return <Shell><div style={card}><h1 style={{ fontSize: 20, color: ink, margin: 0 }}>This booking page is not available</h1><p style={{ color: muted }}>The link may be wrong, or the business is not taking online bookings right now.</p></div></Shell>

  if (done) return (
    <Shell name={biz.name}>
      <div style={card}>
        <div style={{ display: "flex", alignItems: "center", gap: 10, marginBottom: 8 }}><CheckCircle size={26} color="#1E8E3E" /><h1 style={{ fontSize: 20, margin: 0, color: ink }}>{done.status === "CONFIRMED" ? "You are booked" : "Request received"}</h1></div>
        <p style={{ color: ink }}>{done.message}</p>
        <p style={{ color: muted, fontSize: 14 }}>{service?.name} · {longDate(date)} · {slot ? hm(slot.startTime) : ""}<br />Reference <b>{done.number}</b></p>
        {done.token && <p style={{ fontSize: 14 }}><a href={`/booking/${done.token}`}>See or cancel your booking</a>. We have also emailed you this link.</p>}
      </div>
    </Shell>
  )

  return (
    <Shell name={biz.name} phone={biz.phone}>
      {biz.introText && <p style={{ color: muted, marginTop: 0 }}>{biz.introText}</p>}

      <div style={card}>
        <h2 style={h2}>1. What would you like?</h2>
        <div style={{ display: "grid", gap: 8 }}>
          {biz.services.length === 0 && <div style={{ color: muted }}>No services are available to book online yet.</div>}
          {biz.services.map(s => (
            <button key={s.id} type="button" style={chip(s.id === serviceId)} onClick={() => { setServiceId(s.id); setWho(ANYONE); setSlot(null) }}>
              <b>{s.name}</b> <span style={{ color: muted }}>· {durationText(s.durationMinutes)}{showPrice(s.price) ? ` · ${fmtR(s.price as number)}` : ""}</span>
              {s.description && <div style={{ color: muted, fontSize: 13, marginTop: 2 }}>{s.description}</div>}
            </button>
          ))}
        </div>
      </div>

      {service && (
        <div style={card}>
          <h2 style={h2}>2. Who with, and when?</h2>
          {people.length > 1 && (
            <div style={{ display: "flex", gap: 8, flexWrap: "wrap", marginBottom: 14 }}>
              <button type="button" style={chip(who === ANYONE)} onClick={() => { setWho(ANYONE); setSlot(null) }}>Anyone available</button>
              {people.map(p => <button key={p.id} type="button" style={chip(who === p.id)} onClick={() => { setWho(p.id); setSlot(null) }}>{p.name}</button>)}
            </div>
          )}
          <div style={{ display: "flex", gap: 6, overflowX: "auto", paddingBottom: 6 }}>
            {days.map(d => (
              <button key={d.iso} type="button" style={{ ...chip(d.iso === date), textAlign: "center", minWidth: 68 }} onClick={() => { setDate(d.iso); setSlot(null) }}>
                <div style={{ fontSize: 12, color: muted }}>{d.weekday}</div><div style={{ fontWeight: 600 }}>{d.label}</div>
              </button>
            ))}
          </div>
          <div style={{ marginTop: 14 }}>
            {loadingSlots ? <span style={{ color: muted }}>Looking for free times…</span>
              : slotsFailed ? <span style={{ color: "#B3261E" }}>We could not load the times. Please try again.</span>
              : slots.length === 0 ? <span style={{ color: muted }}>Nothing free on {longDate(date)}. Try another day.</span>
              : <div style={{ display: "flex", gap: 8, flexWrap: "wrap" }}>
                  {slots.map(s => <button key={s.startTime} type="button" style={chip(slot?.startTime === s.startTime)} onClick={() => setSlot(s)}>{hm(s.startTime)}</button>)}
                </div>}
          </div>
        </div>
      )}

      {service && slot && (
        <div style={card}>
          <h2 style={h2}>3. Your details</h2>
          <div style={{ display: "grid", gap: 10 }}>
            <input style={input} placeholder="Your name" value={name} onChange={e => setName(e.target.value)} autoComplete="name" maxLength={120} />
            <input style={input} placeholder="Email (we send your confirmation here)" type="email" value={email} onChange={e => setEmail(e.target.value)} autoComplete="email" maxLength={160} />
            <input style={input} placeholder="Phone (optional)" value={phone} onChange={e => setPhone(e.target.value)} autoComplete="tel" maxLength={20} />
            <textarea style={{ ...input, minHeight: 70 }} placeholder="Anything we should know? (optional)" value={notes} onChange={e => setNotes(e.target.value)} maxLength={1000} />
            {/* Hidden from people; scripts that fill every box give themselves away. */}
            <input aria-hidden="true" tabIndex={-1} autoComplete="off" value={website} onChange={e => setWebsite(e.target.value)}
              style={{ position: "absolute", left: "-9999px", width: 1, height: 1, opacity: 0 }} name="website" />
            <label style={{ display: "flex", gap: 8, fontSize: 13, color: muted, alignItems: "flex-start" }}>
              <input type="checkbox" checked={consent} onChange={e => setConsent(e.target.checked)} style={{ marginTop: 3 }} />
              <span>I agree that {biz.name} may keep and use my name, email and phone number to manage this booking and contact me about it.</span>
            </label>
            {biz.policyText && <div style={{ fontSize: 13, color: muted, whiteSpace: "pre-wrap" }}>{biz.policyText}</div>}
            <div style={{ fontSize: 13, color: muted }}>{biz.cancelNote}</div>
            {error && <div role="alert" style={{ color: "#B3261E", fontSize: 14 }}>{error}</div>}
            <button type="button" disabled={busy} onClick={submit}
              style={{ padding: "12px 18px", borderRadius: 8, border: "none", background: "var(--hf-brand, #0F5E9C)", color: "#fff", fontSize: 15, fontWeight: 600, cursor: busy ? "default" : "pointer" }}>
              {busy ? "Booking…" : biz.requiresApproval ? `Request ${longDate(date)} at ${hm(slot.startTime)}` : `Book ${longDate(date)} at ${hm(slot.startTime)}`}
            </button>
            {biz.requiresApproval && <div style={{ fontSize: 12, color: muted }}>{biz.name} will confirm your request by email.</div>}
          </div>
        </div>
      )}
      {error && !slot && <div role="alert" style={{ color: "#B3261E", fontSize: 14 }}>{error}</div>}
    </Shell>
  )
}

function Shell({ name, phone, children }: { name?: string; phone?: string; children: React.ReactNode }) {
  return (
    <div style={{ minHeight: "100vh", background: "var(--hf-bg, #F6F7F9)", padding: "24px 12px" }}>
      <div style={{ maxWidth: 640, margin: "0 auto" }}>
        {name && <h1 style={{ fontSize: 24, margin: "0 0 4px", color: ink }}>{name}</h1>}
        {name && <div style={{ color: muted, marginBottom: 16, fontSize: 14 }}>Book online{phone ? ` · or call ${phone}` : ""}</div>}
        {children}
      </div>
    </div>
  )
}
