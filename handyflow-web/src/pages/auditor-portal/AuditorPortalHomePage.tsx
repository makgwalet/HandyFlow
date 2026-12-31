// src/pages/auditor-portal/AuditorPortalHomePage.tsx — the businesses that this auditor may review. With one, it opens at once.
import { useQuery } from "@tanstack/react-query"
import { Navigate } from "react-router-dom"
import { auditorPortalApi, type AuditorTenantAccess } from "../../api/auditorPortal.api"
import { PortalFrame, PortalPicker } from "../portal/PortalFrame"

const day = (d: string) => new Date(d).toLocaleDateString("en-ZA", { day: "numeric", month: "short", year: "numeric" })

export function AuditorPortalHomePage() {
  const q = useQuery<AuditorTenantAccess[]>({ queryKey: ["auditor-portal-businesses"], queryFn: auditorPortalApi.getMyTenants })
  const list = q.data ?? []
  if (list.length === 1) return <Navigate to={`/auditor/portal/tenants/${list[0].tenantId}`} replace />
  return (
    <PortalFrame>
      <PortalPicker title="Businesses you can review" text="Choose one to see the records you were given access to."
        rows={list.map(t => ({ id: t.tenantId, name: t.businessName ?? `Business ${t.tenantId.slice(0, 8)}`, note: `Access since ${day(t.acceptedAt)}` }))}
        loading={q.isLoading} error={q.error} onRetry={() => void q.refetch()} to={id => `/auditor/portal/tenants/${id}`}
        emptyTitle="No business gave you access yet" emptyText="Ask the business you audit to invite this email address." />
    </PortalFrame>
  )
}
