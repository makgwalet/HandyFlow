// src/pages/recruitment-agency-portal/RecruitmentAgencyPortalHomePage.tsx — the clients that this person may open. With one client, that client opens at once.
import { useQuery } from "@tanstack/react-query"
import { Navigate } from "react-router-dom"
import { recruitmentAgencyPortalApi } from "../../api/recruitmentAgencyPortal.api"
import type { PortalClientSummary } from "../../types/recruitmentAgencyPortal.types"
import { PortalFrame, PortalPicker } from "../portal/PortalFrame"

export function RecruitmentAgencyPortalHomePage() {
  const q = useQuery<PortalClientSummary[]>({ queryKey: ["recruitment-portal-clients"], queryFn: recruitmentAgencyPortalApi.getMyClients })
  const list = q.data ?? []
  if (list.length === 1) return <Navigate to={`/recruitment-agency/portal/clients/${list[0].clientId}`} replace />
  return (
    <PortalFrame>
      <PortalPicker text="Choose a company to see its vacancies." rows={list.map(c => ({ id: c.clientId, name: c.tradingName, note: "Requisitions, candidates and invoices" }))}
        loading={q.isLoading} error={q.error} onRetry={() => void q.refetch()} to={id => `/recruitment-agency/portal/clients/${id}`}
        emptyTitle="Nothing to show yet" emptyText="Ask your recruitment agency to give this email address access." />
    </PortalFrame>
  )
}
