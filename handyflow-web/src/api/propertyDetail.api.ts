// Consent, one-tenant data export and user property scope (PR-12, on the PR-8 endpoints).
import { apiClient } from "./client"

const B = "/api/v1/property"
const d = <T,>(r: { data?: unknown }): T => ((r.data as { data?: T })?.data ?? r.data) as T

export const PURPOSES: Record<string, string> = { PROCESSING: "Keep and use their details to run the lease", MARKETING: "Send them news and offers", CREDIT_CHECK: "Check their credit record" }
export interface Consent { purpose: string; given: boolean; source: string | null; recordedAt: string | null }
export interface AppUser { id: string; email?: string; firstName?: string; lastName?: string; fullName?: string; name?: string }
export const userLabel = (u: AppUser) => u.fullName ?? u.name ?? ([u.firstName, u.lastName].filter(Boolean).join(" ") || u.email || u.id)

export const detailApi = {
  consents: async (leaseId: string) => { const x = d<Consent[]>(await apiClient.get(`${B}/leases/${leaseId}/consent`)); return Array.isArray(x) ? x : [] },
  setConsent: async (leaseId: string, purpose: string, given: boolean, source: string) => d<Consent>(await apiClient.post(`${B}/leases/${leaseId}/consent`, { purpose, given, source })),
  exportData: async (leaseId: string) => d<Record<string, unknown>>(await apiClient.get(`${B}/leases/${leaseId}/personal-data`)),
  erase: async (leaseId: string) => { await apiClient.post(`${B}/leases/${leaseId}/erase`) },
  users: async () => { const r = await apiClient.get("/api/v1/identity/users?size=200"); const x = (r.data as any)?.content ?? (r.data as any)?.data?.content ?? (r.data as any)?.data ?? r.data; return (Array.isArray(x) ? x : []) as AppUser[] },
  scope: async (userId: string) => { const x = d<string[] | null>(await apiClient.get(`${B}/access/users/${userId}/properties`)); return Array.isArray(x) ? x : [] },
  setScope: async (userId: string, propertyIds: string[] | null) => { await apiClient.put(`${B}/access/users/${userId}/properties`, { propertyIds }) },
  leasesActive: async () => { const r = await apiClient.get(`${B}/leases`, { params: { status: "ACTIVE", size: 200 } }); const p = (r.data as any)?.data ?? r.data; const x = p?.content ?? p; return (Array.isArray(x) ? x : []) as any[] },
  propertyList: async () => { const r = await apiClient.get(`${B}/properties`, { params: { size: 200 } }); const p = (r.data as any)?.data ?? r.data; const x = p?.content ?? p; return (Array.isArray(x) ? x : []) as { id: string; name: string }[] },
}
