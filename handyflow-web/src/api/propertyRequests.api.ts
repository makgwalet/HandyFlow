// Tenant requests to renew or end a lease (PR-19): the tenant side (portal) and the staff side.
import { apiClient } from "./client"

const d = <T,>(r: { data?: unknown }): T => ((r.data as { data?: T })?.data ?? r.data) as T

export interface LeaseRequest {
  id: string; leaseId: string; lessee: string; unit: string; kind: "RENEWAL" | "TERMINATION"; wantedDate: string; note: string | null
  status: "PENDING" | "ACCEPTED" | "DECLINED" | "WITHDRAWN"; requestedAt: string; decidedAt: string | null; decisionNote: string | null
}

export const KIND: Record<string, string> = { RENEWAL: "Renew the lease", TERMINATION: "End the lease" }
export const STATE: Record<string, string> = { PENDING: "Waiting for an answer", ACCEPTED: "Accepted", DECLINED: "Not accepted", WITHDRAWN: "Withdrawn" }

export const portalRequests = {
  list: async (leaseId: string) => d<LeaseRequest[]>(await apiClient.get(`/api/v1/property/portal/leases/${leaseId}/requests`)),
  create: async (leaseId: string, kind: string, wantedDate: string, note: string) =>
    d<LeaseRequest>(await apiClient.post(`/api/v1/property/portal/leases/${leaseId}/requests`, { kind, wantedDate, note: note.trim() || undefined })),
  withdraw: async (leaseId: string, id: string) => apiClient.delete(`/api/v1/property/portal/leases/${leaseId}/requests/${id}`),
}

export const staffRequests = {
  list: async (leaseId: string) => d<LeaseRequest[]>(await apiClient.get(`/api/v1/property/lease-requests`, { params: { leaseId } })),
  decide: async (id: string, accept: boolean, note: string) => d<LeaseRequest>(await apiClient.post(`/api/v1/property/lease-requests/${id}/decision`, { accept, note: note.trim() || undefined })),
}
