// Commercial leases and late charges (PR-10).
import { apiClient } from "./client"

const B = "/api/v1/property"
const d = <T,>(r: { data?: unknown }): T => ((r.data as { data?: T })?.data ?? r.data) as T

export interface Terms { leaseType: string; opexSharePercent: number | null; turnoverRentPercent: number | null }
export interface TurnoverView { year: number; percent: number | null; months: { month: number; turnover: number }[]; totalTurnover: number; baseRentCharged: number; topUp: number; posted: boolean }
export interface OpexView { year: number; sharePercent: number; actualCosts: number; billed: number; trueUp: number; posted: boolean; message: string }
export interface LateSettings { interestRatePercent: number | null; lateFee: number | null }
export interface LateRow { leaseId: string; lessee: string; unit: string | null; overdue: number; interest: number; fee: number }
export interface LateResult { year: number; month: number; rows: LateRow[]; posted: number }

export const commercialApi = {
  terms: async (leaseId: string) => d<Terms>(await apiClient.get(`${B}/leases/${leaseId}/commercial`)),
  setTerms: async (leaseId: string, t: Terms) => d<Terms>(await apiClient.put(`${B}/leases/${leaseId}/commercial`, t)),
  turnover: async (leaseId: string, year: number) => d<TurnoverView>(await apiClient.get(`${B}/leases/${leaseId}/turnover`, { params: { year } })),
  recordTurnover: async (leaseId: string, year: number, month: number, turnover: number) => { await apiClient.put(`${B}/leases/${leaseId}/turnover`, { year, month, turnover }) },
  chargeTurnover: async (leaseId: string, year: number, allowPartial: boolean) => d<TurnoverView>(await apiClient.post(`${B}/leases/${leaseId}/turnover/${year}/charge`, { allowPartial })),
  opexPreview: async (leaseId: string, year: number, actualCosts: number) => d<OpexView>(await apiClient.post(`${B}/leases/${leaseId}/opex/${year}/preview`, { actualCosts })),
  opexCharge: async (leaseId: string, year: number, actualCosts: number) => d<OpexView>(await apiClient.post(`${B}/leases/${leaseId}/opex/${year}/charge`, { actualCosts })),
  lateSettings: async () => d<LateSettings>(await apiClient.get(`${B}/late-charges/settings`)),
  saveLateSettings: async (s: LateSettings) => d<LateSettings>(await apiClient.put(`${B}/late-charges/settings`, s)),
  latePreview: async (year: number, month: number) => d<LateResult>(await apiClient.get(`${B}/late-charges/preview`, { params: { year, month } })),
  lateRun: async (year: number, month: number) => d<LateResult>(await apiClient.post(`${B}/late-charges/run`, null, { params: { year, month } })),
}
