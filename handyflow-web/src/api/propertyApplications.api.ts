// Listings, applications and screening (PR-28).
import { apiClient } from "./client"

const d = <T,>(r: { data?: unknown }): T => ((r.data as { data?: T })?.data ?? r.data) as T
const B = "/api/v1/property/properties/applications"

export interface Listing { id: string; unitId: string; unit: string; property: string; title: string; description: string | null; monthlyRent: number; availableFrom: string | null; status: "DRAFT" | "PUBLISHED" | "CLOSED"; token: string; applications: number }
export interface Check { id: string; provider: string; kind: "CREDIT" | "REFERENCE" | "AFFORDABILITY"; score: number | null; outcome: "PASS" | "REVIEW" | "FAIL"; reportRef: string | null; note: string | null; runAt: string }
export interface Application { id: string; listingId: string; unit: string; applicant: string; email: string; phone: string | null; idMasked: string | null; employer: string | null; monthlyIncome: number | null; status: string; consent: boolean; leaseId: string | null; decisionNote: string | null; createdAt: string; checks: Check[] }
export interface UnitOption { id: string; unitNumber: string; propertyName?: string }
export interface PublicListing { title: string; description: string | null; monthlyRent: number; availableFrom: string | null; property: string; open: boolean }

export const applicationsApi = {
  units: async () => {
    const r = d<{ content?: UnitOption[] } | UnitOption[]>(await apiClient.get("/api/v1/property/units", { params: { size: 500 } }))
    return Array.isArray(r) ? r : (r?.content ?? [])
  },
  listings: async () => d<Listing[]>(await apiClient.get(`${B}/listings`)),
  addListing: async (v: { unitId: string; title: string; description: string; monthlyRent: number; availableFrom: string | null }) => d<Listing[]>(await apiClient.post(`${B}/listings`, v)),
  setStatus: async (id: string, status: string) => d<Listing[]>(await apiClient.put(`${B}/listings/${id}/status`, { status })),
  list: async (listingId?: string) => d<Application[]>(await apiClient.get(B, { params: listingId ? { listingId } : {} })),
  check: async (id: string, v: { kind: string; score?: string; reportRef?: string; note?: string }) => d<Application[]>(await apiClient.post(`${B}/${id}/checks`, { provider: "MANUAL", ...v })),
  decide: async (id: string, status: string, note: string) => d<Application[]>(await apiClient.post(`${B}/${id}/decision`, { status, note })),
  linkLease: async (id: string, leaseId: string) => d<Application[]>(await apiClient.post(`${B}/${id}/lease`, { leaseId })),
  clearOld: async () => d<{ removed: number }>(await apiClient.post(`${B}/clear-old`, {})),
  // public, no sign-in
  publicListing: async (token: string) => d<PublicListing>(await apiClient.get(`/api/v1/sign/property-listing/${token}`)),
  apply: async (token: string, v: { name: string; email: string; phone: string; idNumber: string; employer: string; monthlyIncome: number | null; consent: boolean }) =>
    d<{ received: boolean }>(await apiClient.post(`/api/v1/sign/property-listing/${token}/apply`, v)),
}
