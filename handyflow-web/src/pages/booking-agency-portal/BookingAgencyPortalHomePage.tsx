// src/pages/booking-agency-portal/BookingAgencyPortalHomePage.tsx — the clients that this person may open. With one client, that client opens at once.
import { useQuery } from "@tanstack/react-query"
import { Navigate } from "react-router-dom"
import { bookingAgencyPortalApi } from "../../api/bookingAgencyPortal.api"
import type { PortalClientSummary } from "../../types/bookingAgencyPortal.types"
import { PortalFrame, PortalPicker } from "../portal/PortalFrame"
import Chip from "../../components/ui/Chip"

export function BookingAgencyPortalHomePage() {
  const q = useQuery<PortalClientSummary[]>({ queryKey: ["booking-portal-clients"], queryFn: bookingAgencyPortalApi.getMyClients })
  const list = q.data ?? []
  if (list.length === 1) return <Navigate to={`/booking-agency/portal/clients/${list[0].clientId}`} replace />
  return (
    <PortalFrame>
      <PortalPicker text="Choose whose diary to open." to={id => `/booking-agency/portal/clients/${id}`}
        rows={list.map(c => ({ id: c.clientId, name: c.tradingName, note: "Diary, invoices and report", badge: c.pendingApprovals ? <Chip tone="warn">{c.pendingApprovals} waiting for you</Chip> : undefined }))}
        loading={q.isLoading} error={q.error} onRetry={() => void q.refetch()} emptyTitle="Nothing to show yet" emptyText="Ask your booking agency to give this email address access." />
    </PortalFrame>
  )
}
