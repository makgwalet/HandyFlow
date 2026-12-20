// Escalation plans (fixed, stepped, CPI) and the arrears hand-over (PR-24).
import { apiClient } from "./client"

const B = "/api/v1/property"
const d = <T,>(r: { data?: unknown }): T => ((r.data as { data?: T })?.data ?? r.data) as T

export type EscKind = "FIXED" | "CPI" | "STEPPED"
export interface EscStep { anniversary: number; percent: number }
export interface EscPlan { kind: EscKind; fixedRate: number | null; cpiMargin: number | null; cpiCap: number | null; steps: EscStep[]; upcoming: { effectiveFrom: string; newRent: number }[] }
export interface CpiRow { year: number; percent: number; note: string | null }
export interface Handover { id: string; status: "HANDED" | "WITHDRAWN" | "SETTLED"; handedTo: string; reference: string | null; amountOwing: number; note: string | null; handedAt: string; closedAt: string | null; closedNote: string | null }
export interface HandoverPack { lessee: string; unit: string; overdue: number; daysOverdue: number; noticesSent: string[]; reminders: string[] }

export const escalationApi = {
  plan: async (leaseId: string) => d<EscPlan>(await apiClient.get(`${B}/leases/${leaseId}/escalation-plan`)),
  save: async (leaseId: string, v: { kind: EscKind; cpiMargin: number | null; cpiCap: number | null; steps: EscStep[] }) => d<EscPlan>(await apiClient.put(`${B}/leases/${leaseId}/escalation-plan`, v)),
  cpi: async () => d<CpiRow[]>(await apiClient.get(`${B}/cpi-rates`)),
  saveCpi: async (v: CpiRow) => d<CpiRow[]>(await apiClient.put(`${B}/cpi-rates`, v)),
}

export const handoverApi = {
  list: async (leaseId: string) => d<Handover[]>(await apiClient.get(`${B}/leases/${leaseId}/collection-handover`)),
  pack: async (leaseId: string) => d<HandoverPack>(await apiClient.get(`${B}/leases/${leaseId}/collection-handover/pack`)),
  handOver: async (leaseId: string, v: { handedTo: string; reference: string; note: string }) => d<Handover>(await apiClient.post(`${B}/leases/${leaseId}/collection-handover`, v)),
  close: async (leaseId: string, id: string, v: { settled: boolean; note: string }) => d<Handover[]>(await apiClient.post(`${B}/leases/${leaseId}/collection-handover/${id}/close`, v)),
}
