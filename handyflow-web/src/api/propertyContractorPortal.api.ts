// The contractor's job link and staff-side claims (PR-30).
import { apiClient } from "./client"

const d = <T,>(r: { data?: unknown }): T => ((r.data as { data?: T })?.data ?? r.data) as T

export interface ContractorView { contractor: string; property: string; unit: string; title: string; description: string | null; urgent: boolean; status: string; quoteExcl: number | null; quoteVat: number | null
  claimExcl: number | null; claimVat: number | null; claimInvoiceRef: string | null; claimedAt: string | null; canQuote: boolean; canDecline: boolean; canClaim: boolean; note: string | null }
export interface JobClaim { jobId: string; amountExcl: number; vat: number; invoiceRef: string; note: string | null; claimedAt: string }

const P = (t: string) => `/api/v1/sign/property-job/${t}`

export const contractorPortalApi = {
  open: async (t: string) => d<ContractorView>(await apiClient.get(P(t))),
  quote: async (t: string, v: { amountExcl: number; vat: number; note: string }) => d<ContractorView>(await apiClient.post(`${P(t)}/quote`, v)),
  decline: async (t: string, reason: string) => d<ContractorView>(await apiClient.post(`${P(t)}/decline`, { reason })),
  claim: async (t: string, v: { amountExcl: number; vat: number; invoiceRef: string; note: string }) => d<ContractorView>(await apiClient.post(`${P(t)}/claim`, v)),
  // staff
  sendLink: async (requestId: string, jobId: string) => d<{ sent: boolean }>(await apiClient.post(`/api/v1/property/maintenance/${requestId}/jobs/${jobId}/link`, {})),
  claims: async (requestId: string) => d<JobClaim[]>(await apiClient.get(`/api/v1/property/maintenance/${requestId}/job-claims`)),
}
