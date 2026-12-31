// src/pages/warehousing-portal/WhsePortalHomePage.tsx — the accounts that this person may open.
import { useQuery } from "@tanstack/react-query"
import { Navigate } from "react-router-dom"
import { whseClients } from "../../api/warehousingPortal.client"
import { PortalFrame, PortalPicker } from "../portal/PortalFrame"

export function WhsePortalHomePage() {
  const q = useQuery(whseClients)
  const list = q.data ?? []
  if (list.length === 1) return <Navigate to={`/warehousing/portal/clients/${list[0].clientId}`} replace />
  return (
    <PortalFrame>
      <PortalPicker text="Choose an account to see its stock, shipments and charges." rows={list.map(c => ({ id: c.clientId, name: c.tradingName, note: "Stock, shipments and charges" }))}
        loading={q.isLoading} error={q.error} onRetry={() => void q.refetch()} to={id => `/warehousing/portal/clients/${id}`}
        emptyTitle="No account to show yet" emptyText="Ask your warehouse to give this email address access." />
    </PortalFrame>
  )
}
