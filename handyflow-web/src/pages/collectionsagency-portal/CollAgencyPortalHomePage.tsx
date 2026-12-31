// src/pages/collectionsagency-portal/CollAgencyPortalHomePage.tsx — the client accounts that this person may open.
import { useQuery } from "@tanstack/react-query"
import { Navigate } from "react-router-dom"
import { collectionsClients } from "../../api/collectionsPortal.client"
import { PortalFrame, PortalPicker } from "../portal/PortalFrame"

export function CollAgencyPortalHomePage() {
  const q = useQuery(collectionsClients)
  const list = q.data ?? []
  if (list.length === 1) return <Navigate to={`/collections-agency/portal/clients/${list[0].clientId}`} replace />
  return (
    <PortalFrame>
      <PortalPicker text="Choose an account to see its portfolio and trust statement." rows={list.map(c => ({ id: c.clientId, name: c.tradingName, note: "Placed accounts and trust statement" }))}
        loading={q.isLoading} error={q.error} onRetry={() => void q.refetch()} to={id => `/collections-agency/portal/clients/${id}`}
        emptyTitle="No account to show yet" emptyText="Ask your collections agency to give this email address access." />
    </PortalFrame>
  )
}
