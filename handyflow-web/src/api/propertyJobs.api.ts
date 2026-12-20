// Contractors, quotes, approvals and recharge for maintenance (PR-25).
import { apiClient } from "./client"

const B = "/api/v1/property"
const d = <T,>(r: { data?: unknown }): T => ((r.data as { data?: T })?.data ?? r.data) as T

export interface Contractor { id: string; name: string; trade: string | null; email: string | null; phone: string | null; vatNumber: string | null; active: boolean }
export interface Job {
  id: string; requestId: string; contractorId: string; contractor: string; status: "QUOTING" | "QUOTED" | "APPROVED" | "COMPLETED" | "CANCELLED"; note: string | null
  quoteExcl: number | null; quoteVat: number | null; finalExcl: number | null; finalVat: number | null; invoiceRef: string | null
  rechargeTo: "OWNER" | "TENANT" | null; rechargedAt: string | null; needsHigherApproval: boolean; ownerLimit: number | null
}
export const JOB_STATE: Record<string, string> = { QUOTING: "Waiting for a quote", QUOTED: "Quoted", APPROVED: "Approved", COMPLETED: "Finished", CANCELLED: "Cancelled" }

export const jobsApi = {
  contractors: async (activeOnly = true) => d<Contractor[]>(await apiClient.get(`${B}/contractors`, { params: { activeOnly } })),
  addContractor: async (v: { name: string; trade: string; email: string; phone: string; vatNumber: string }) => d<Contractor>(await apiClient.post(`${B}/contractors`, v)),
  jobs: async (requestId: string) => d<Job[]>(await apiClient.get(`${B}/maintenance/${requestId}/jobs`)),
  appoint: async (requestId: string, contractorId: string, note: string) => d<Job[]>(await apiClient.post(`${B}/maintenance/${requestId}/jobs`, { contractorId, note })),
  quote: async (requestId: string, jobId: string, v: { amountExcl: number; vat: number; note: string }) => d<Job[]>(await apiClient.post(`${B}/maintenance/${requestId}/jobs/${jobId}/quote`, v)),
  approve: async (requestId: string, jobId: string) => d<Job[]>(await apiClient.post(`${B}/maintenance/${requestId}/jobs/${jobId}/approve`, {})),
  cancel: async (requestId: string, jobId: string) => d<Job[]>(await apiClient.post(`${B}/maintenance/${requestId}/jobs/${jobId}/cancel`, {})),
  complete: async (requestId: string, jobId: string, v: { amountExcl: number; vat: number; invoiceRef: string }) => d<Job[]>(await apiClient.post(`${B}/maintenance/${requestId}/jobs/${jobId}/complete`, v)),
  recharge: async (requestId: string, jobId: string, to: "OWNER" | "TENANT") => d<Job[]>(await apiClient.post(`${B}/maintenance/${requestId}/jobs/${jobId}/recharge`, { to })),
  limit: async (ownerId: string) => d<{ limit: number | null }>(await apiClient.get(`${B}/owners/${ownerId}/spend-limit`)),
  saveLimit: async (ownerId: string, limit: number | null) => d<unknown>(await apiClient.put(`${B}/owners/${ownerId}/spend-limit`, { limit })),
}
