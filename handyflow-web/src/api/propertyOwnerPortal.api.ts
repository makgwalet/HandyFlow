// The owner portal and the staff invite screen (PR-21).
import { apiClient } from "./client"
import { propPortalClient, portalData } from "./propertyPortal.client"

const P = "/api/v1/property/portal"

export interface OwnerRef { ownerId: string; name: string; agency: string }
export interface PropRow { name: string; units: number; occupied: number }
export interface ArrearsRow { property: string; unit: string; lessee: string; owing: number }
export interface OwnerSummary { ownerId: string; name: string; agency: string; properties: PropRow[]; arrearsTotal: number; arrears: ArrearsRow[]; reserveHeld: number }
export interface OwnerStatementRow { id: string; year: number; month: number; number: string | null; collected: number; commission: number; expenses: number; reserve: number; payout: number; carriedForward: number; status: string; paidOn: string | null }
export interface OwnerLeaseDoc { leaseId: string; property: string; unit: string; lessee: string; version: number; executedAt: string }
export interface Auth { token: string; userId: string; email: string; fullName: string }

export const ownerPortal = {
  login: async (email: string, password: string) => portalData<Auth>(await propPortalClient.post(`${P}/auth/login`, { email, password })),
  register: async (inviteToken: string, password: string, fullName: string) => portalData<Auth>(await propPortalClient.post(`${P}/auth/owner-register`, { inviteToken, password, fullName })),
  accept: async (token: string) => { await propPortalClient.post(`${P}/owner/accept`, { token }) },
  mine: async () => portalData<OwnerRef[]>(await propPortalClient.get(`${P}/owner/mine`)),
  summary: async (id: string) => portalData<OwnerSummary>(await propPortalClient.get(`${P}/owner/${id}/summary`)),
  statements: async (id: string) => portalData<OwnerStatementRow[]>(await propPortalClient.get(`${P}/owner/${id}/statements`)),
  leases: async (id: string) => portalData<OwnerLeaseDoc[]>(await propPortalClient.get(`${P}/owner/${id}/leases`)),
  statementPath: (ownerId: string, id: string) => `${P}/owner/${ownerId}/statements/${id}/pdf`,
  leasePath: (ownerId: string, leaseId: string) => `${P}/owner/${ownerId}/leases/${leaseId}/pdf`,
}

export interface OwnerGrant { id: string; email: string; status: "PENDING" | "ACTIVE" | "REVOKED"; invitedAt: string; acceptedAt: string | null }
const d = <T,>(r: { data?: unknown }): T => ((r.data as { data?: T })?.data ?? r.data) as T

export const ownerAccessApi = {
  list: async (ownerId: string) => d<OwnerGrant[]>(await apiClient.get(`/api/v1/property/owners/${ownerId}/portal-access`)),
  invite: async (ownerId: string, email: string) => d<OwnerGrant>(await apiClient.post(`/api/v1/property/owners/${ownerId}/portal-access`, { email: email.trim() || undefined })),
  revoke: async (ownerId: string, grantId: string) => { await apiClient.post(`/api/v1/property/owners/${ownerId}/portal-access/${grantId}/revoke`) },
}
