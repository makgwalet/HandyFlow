// Community schemes: members, budget, levies, receipts (PR-32).
import { apiClient } from "./client"

const d = <T,>(r: { data?: unknown }): T => ((r.data as { data?: T })?.data ?? r.data) as T
const B = (p: string) => `/api/v1/property/properties/${p}/scheme`

export interface Scheme { id: string; propertyId: string; name: string; quotaTotal: number; quotaProblem: string | null; members: number }
export interface SchemeMember { id: string; unitId: string; unit: string; name: string; email: string | null; phone: string | null; quota: number; active: boolean; charges: number; receipts: number; balance: number; monthsInArrears: number }
export interface BudgetLine { id: string; line: string; kind: "OPERATING" | "RESERVE"; amount: number }
export interface Budget { year: number; lines: BudgetLine[]; operating: number; reserve: number }
export interface LevyResult { year: number; month: number; raised: number; alreadyRaised: number; total: number }
export interface UnitOption { id: string; unitNumber: string }

export const schemesApi = {
  properties: async () => {
    const r = d<{ content?: { id: string; name: string }[] } | { id: string; name: string }[]>(await apiClient.get("/api/v1/property/properties", { params: { size: 200 } }))
    return Array.isArray(r) ? r : (r?.content ?? [])
  },
  units: async (propertyId: string) => {
    const r = d<{ content?: UnitOption[] } | UnitOption[]>(await apiClient.get("/api/v1/property/units", { params: { propertyId, size: 500 } }))
    return Array.isArray(r) ? r : (r?.content ?? [])
  },
  get: async (p: string) => d<Scheme | null>(await apiClient.get(B(p))),
  create: async (p: string, name: string) => d<Scheme>(await apiClient.post(B(p), { name })),
  members: async (p: string, s: string) => d<SchemeMember[]>(await apiClient.get(`${B(p)}/${s}/members`)),
  addMember: async (p: string, s: string, v: { unitId: string; name: string; email: string; phone: string; quota: number }) => d<SchemeMember[]>(await apiClient.post(`${B(p)}/${s}/members`, v)),
  budget: async (p: string, s: string, y: number) => d<Budget>(await apiClient.get(`${B(p)}/${s}/budget/${y}`)),
  saveLine: async (p: string, s: string, y: number, v: { line: string; kind: string; amount: number }) => d<Budget>(await apiClient.put(`${B(p)}/${s}/budget/${y}`, v)),
  raise: async (p: string, s: string, year: number, month: number) => d<LevyResult>(await apiClient.post(`${B(p)}/${s}/levies`, { year, month })),
  special: async (p: string, s: string, v: { year: number; month: number; total: number; reason: string }) => d<LevyResult>(await apiClient.post(`${B(p)}/${s}/special-levy`, v)),
  receipt: async (p: string, s: string, v: { memberId: string; paidOn: string; amount: number; reference: string }) => d<SchemeMember[]>(await apiClient.post(`${B(p)}/${s}/receipts`, v)),
}
