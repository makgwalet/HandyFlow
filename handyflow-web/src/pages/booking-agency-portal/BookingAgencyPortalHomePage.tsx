// src/pages/booking-agency-portal/BookingAgencyPortalHomePage.tsx
import { useEffect, useState } from "react"
import { useNavigate } from "react-router-dom"
import { bookingAgencyPortalApi } from "../../api/bookingAgencyPortal.api"
import { usePortalAuthStore } from "../../store/portalAuth.store"
import type { PortalClientSummary } from "../../types/bookingAgencyPortal.types"
import { PortalShell } from "../accountant-portal/PortalShell"
import { color, radius, shadow, space } from "../accountant-portal/portal-theme"

export function BookingAgencyPortalHomePage() {
  const navigate = useNavigate()
  const user = usePortalAuthStore(s => s.user)
  const [clients, setClients] = useState<PortalClientSummary[]>([])
  const [loading, setLoading] = useState(true)

  useEffect(() => {
     bookingAgencyPortalApi.getMyClients().then(res => {
       if (res.length === 1) {
         navigate(`/booking-agency/portal/clients/${res[0].clientId}`, { replace: true })
         return
       }
       setClients(res)
     }).finally(() => setLoading(false))
   }, [navigate])

  const firstName = user?.fullName?.split(" ")[0]

  return (
    <PortalShell>
      <div style={{ maxWidth: 680, margin: "0 auto", padding: `${space(10)} ${space(5)} ${space(12)}` }}>
        <h1 style={{ fontSize: 24, fontWeight: 800, color: color.ink, marginBottom: space(1) }}>Welcome back{firstName ? `, ${firstName}` : ""}</h1>
        <p style={{ fontSize: 14, color: color.muted, marginBottom: space(8) }}>
          {loading ? "Loading your client access…" : `You have access to ${clients.length} client${clients.length !== 1 ? "s" : ""}.`}
        </p>
        {loading ? (
          <div style={{ display: "flex", flexDirection: "column", gap: space(3) }}>
            {[0, 1].map(i => <div key={i} style={{ height: 76, background: color.surface, border: `1px solid ${color.border}`, borderRadius: radius.md, opacity: 0.5 }} />)}
          </div>
        ) : clients.length === 0 ? (
          <div style={{ textAlign: "center" as const, padding: `${space(14)} ${space(6)}`, background: color.surface, border: `1px dashed ${color.border}`, borderRadius: radius.lg }}>
            <div style={{ fontSize: 32, marginBottom: space(3) }}>📂</div>
            <div style={{ fontSize: 15, fontWeight: 700, color: color.ink, marginBottom: space(1) }}>No client access yet</div>
            <div style={{ fontSize: 13.5, color: color.muted, maxWidth: 320, margin: "0 auto" }}>Once your booking agency grants you access, it will appear here.</div>
          </div>
        ) : (
          <div style={{ display: "flex", flexDirection: "column", gap: space(3) }}>
            {clients.map(c => (
              <button key={c.clientId} onClick={() => navigate(`/booking-agency/portal/clients/${c.clientId}`)}
                style={{ textAlign: "left" as const, width: "100%", padding: `${space(5)} ${space(6)}`, background: color.surface, border: `1px solid ${color.border}`, borderRadius: radius.md, cursor: "pointer", boxShadow: shadow.card }}>
                <span style={{ fontSize: 15.5, fontWeight: 700, color: color.ink }}>{c.tradingName}</span>
                {!!c.pendingApprovals && <span style={{ marginLeft: space(3), background: color.navy, color: "#fff", padding: "2px 9px", borderRadius: radius.pill, fontSize: 11, fontWeight: 700 }}>{c.pendingApprovals} waiting for you</span>}
                <div style={{ fontSize: 12.5, color: color.faint, fontWeight: 500, marginTop: space(3) }}>Open diary, invoices and report →</div>
              </button>
            ))}
          </div>
        )}
      </div>
    </PortalShell>
  )
}
