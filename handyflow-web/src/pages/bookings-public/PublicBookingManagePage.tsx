// src/pages/bookings-public/PublicBookingManagePage.tsx  (route: /booking/:token, no login)
//
// What a customer sees from the private link in their booking email: their booking, and a cancel button while the business's cut-off allows.
import { useState } from "react"
import { useParams } from "react-router-dom"
import { useQuery, useQueryClient } from "@tanstack/react-query"
import axios from "axios"
import { fmtR } from "../invoicing/billing.logic"
import { failureText, hm, longDate, showPrice, statusText } from "./publicBooking.logic"

const BASE = import.meta.env.VITE_API_URL || "http://localhost:8080"
const api = axios.create({ baseURL: BASE, headers: { "Content-Type": "application/json" } })

interface Manage {
  business?: string; bookingNumber: string; status: string; service: string; withWhom?: string | null; date: string; startTime: string; endTime?: string | null
  price?: number | null; canCancel: boolean; cancelNote: string; policyText?: string | null; phone?: string | null; email?: string | null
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

  const { data: b, isLoading, isError } = useQuery<Manage>({
    queryKey: key, enabled: !!token, retry: false,
    queryFn: async () => { const r = await api.get(`/api/v1/public/booking-manage/${token}`); return r.data?.data ?? r.data },
  })

  const cancel = async () => {
    setBusy(true); setError("")
    try {
      const r = await api.post(`/api/v1/public/booking-manage/${token}/cancel`, { reason: reason || null })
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
                {b.canCancel && !confirming && <button type="button" onClick={() => setConfirming(true)} style={{ padding: "10px 16px", borderRadius: 8, border: "1px solid var(--hf-border)", background: "var(--hf-surface)", color: ink, cursor: "pointer" }}>Cancel this booking</button>}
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
