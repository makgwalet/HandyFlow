// Building cost pool and year-end recovery reconciliation (PR-29).
import { apiClient } from "./client"

const d = <T,>(r: { data?: unknown }): T => ((r.data as { data?: T })?.data ?? r.data) as T
const B = (p: string, y: number) => `/api/v1/property/properties/${p}/recoveries/${y}`

export interface PoolItem { id: string; category: string; amount: number; recoverable: boolean; note: string | null }
export interface Pool { year: number; items: PoolItem[]; recoverableTotal: number; notRecoverable: number }
export interface RecoveryLine { leaseId: string; lessee: string; unit: string; sharePercent: number; shareAmount: number; billed: number; trueUp: number; charge: number; outcome: "CHARGE" | "REFUND_DUE" | "NIL" | "SKIPPED" | "POSTED"; problem: string | null }
export interface RecoveryRun { id: string; year: number; basis: "AREA" | "LEASE_PERCENT"; capPercent: number | null; poolTotal: number; status: "DRAFT" | "POSTED"; lines: RecoveryLine[]; totalCharge: number; totalRefundDue: number; warning: string | null }
export interface PropertyOption { id: string; name: string }

export const recoveriesApi = {
  properties: async () => {
    const r = d<{ content?: PropertyOption[] } | PropertyOption[]>(await apiClient.get("/api/v1/property/properties", { params: { size: 200 } }))
    return Array.isArray(r) ? r : (r?.content ?? [])
  },
  pool: async (p: string, y: number) => d<Pool>(await apiClient.get(`${B(p, y)}/pool`)),
  saveItem: async (p: string, y: number, v: { category: string; amount: number; recoverable: boolean; note: string }) => d<Pool>(await apiClient.put(`${B(p, y)}/pool`, v)),
  removeItem: async (p: string, y: number, id: string) => d<Pool>(await apiClient.delete(`${B(p, y)}/pool/${id}`)),
  run: async (p: string, y: number) => d<RecoveryRun | null>(await apiClient.get(B(p, y))),
  calculate: async (p: string, y: number, v: { basis: string; capPercent: number | null }) => d<RecoveryRun>(await apiClient.post(`${B(p, y)}/calculate`, v)),
  post: async (p: string, y: number) => d<RecoveryRun>(await apiClient.post(`${B(p, y)}/post`, {})),
}
