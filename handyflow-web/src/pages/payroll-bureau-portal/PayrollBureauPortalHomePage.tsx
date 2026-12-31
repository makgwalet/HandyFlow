// src/pages/payroll-bureau-portal/PayrollBureauPortalHomePage.tsx — the clients that this person may open. With one client, that client opens at once.
import { useQuery } from "@tanstack/react-query"
import { Navigate } from "react-router-dom"
import { payrollBureauPortalApi } from "../../api/payrollBureauPortal.api"
import type { PortalClientSummary } from "../../types/payrollBureauPortal.types"
import { PortalFrame, PortalPicker } from "../portal/PortalFrame"

export function PayrollBureauPortalHomePage() {
  const q = useQuery<PortalClientSummary[]>({ queryKey: ["payroll-portal-clients"], queryFn: payrollBureauPortalApi.getMyClients })
  const list = q.data ?? []
  // Someone who is only an employee has no clients: they go to their own payslips.
  const mine = useQuery({ queryKey: ["payroll-portal-my-accesses"], queryFn: payrollBureauPortalApi.getMyAccesses, enabled: q.isSuccess && list.length === 0, retry: false })
  if (list.length === 1) return <Navigate to={`/payroll-bureau/portal/clients/${list[0].clientId}`} replace />
  if (mine.data?.length) return <Navigate to="/payroll-bureau/portal/employee" replace />
  return (
    <PortalFrame>
      <PortalPicker text="Choose a company to see its payroll." rows={list.map(c => ({ id: c.clientId, name: c.tradingName, note: "Pay runs, invoices and SARS deadlines" }))}
        loading={q.isLoading || mine.isLoading} error={q.error} onRetry={() => void q.refetch()} to={id => `/payroll-bureau/portal/clients/${id}`}
        emptyTitle="Nothing to show yet" emptyText="Ask your payroll bureau to give this email address access." />
    </PortalFrame>
  )
}
