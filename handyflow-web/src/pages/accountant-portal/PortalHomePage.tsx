// src/pages/accountant-portal/PortalHomePage.tsx — the clients that this person may open. With one client, that client opens at once.
import { useQuery } from "@tanstack/react-query"
import { Navigate } from "react-router-dom"
import { portalApi } from "../../api/portal.api"
import type { PortalClientSummary } from "../../types/portal.types"
import { PortalFrame, PortalPicker } from "../portal/PortalFrame"
import Chip from "../../components/ui/Chip"

const rand = (n: number) => `R ${Number(n ?? 0).toLocaleString("en-ZA", { minimumFractionDigits: 2 })}`
const some = (n: number, one: string, many = `${one}s`) => `${n} ${n === 1 ? one : many}`

export function PortalHomePage() {
  const q = useQuery<PortalClientSummary[]>({ queryKey: ["accountant-portal-clients"], queryFn: portalApi.getMyClients })
  const list = q.data ?? []
  if (list.length === 1) return <Navigate to={`/accountant/portal/clients/${list[0].clientId}`} replace />
  const note = (c: PortalClientSummary) => [c.outstandingBalance > 0 && `${rand(c.outstandingBalance)} owing`, c.upcomingDeadlineCount > 0 && `${some(c.upcomingDeadlineCount, "deadline")} in 30 days`].filter(Boolean).join(" · ") || "Nothing is waiting"
  return (
    <PortalFrame>
      <PortalPicker text="Choose a company to see its fee notes, documents and deadlines." to={id => `/accountant/portal/clients/${id}`}
        rows={list.map(c => ({ id: c.clientId, name: c.tradingName, note: note(c), badge: c.openRequestCount > 0 ? <Chip tone="warn">{some(c.openRequestCount, "request")} for you</Chip> : undefined }))}
        loading={q.isLoading} error={q.error} onRetry={() => void q.refetch()} emptyTitle="Nothing to show yet" emptyText="Ask your accountant to give this email address access." />
    </PortalFrame>
  )
}
