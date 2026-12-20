// Meters, readings, rates and utility billing (PR-27).
import { apiClient } from "./client"

const d = <T,>(r: { data?: unknown }): T => ((r.data as { data?: T })?.data ?? r.data) as T
const B = (p: string) => `/api/v1/property/properties/${p}/utilities`

export type UtilKind = "ELECTRICITY" | "WATER" | "GAS"
export const UTIL_KIND: Record<UtilKind, string> = { ELECTRICITY: "Electricity", WATER: "Water", GAS: "Gas" }
export interface Meter { id: string; propertyId: string; unitId: string | null; unit: string | null; kind: UtilKind; number: string; lastReading: number | null; lastDate: string | null; active: boolean }
export interface Tariff { kind: UtilKind; effectiveFrom: string; ratePerUnit: number; basicCharge: number }
export interface UtilLine { unitId: string; unit: string; leaseId: string | null; lessee: string | null; previous: number | null; current: number | null; consumption: number | null; amount: number | null; billed: boolean; problem: string | null }
export interface UtilResult { billed: number; skipped: number; lines: UtilLine[] }

export interface UnitOption { id: string; unitNumber: string }

export const utilitiesApi = {
  units: async (propertyId: string) => {
    const r = d<{ content?: UnitOption[] } | UnitOption[]>(await apiClient.get("/api/v1/property/units", { params: { propertyId, size: 500 } }))
    return Array.isArray(r) ? r : (r?.content ?? [])
  },
  meters: async (p: string) => d<Meter[]>(await apiClient.get(`${B(p)}/meters`)),
  addMeter: async (p: string, v: { unitId: string | null; kind: UtilKind; number: string }) => d<Meter[]>(await apiClient.post(`${B(p)}/meters`, v)),
  reading: async (p: string, meterId: string, v: { date: string; reading: number; note: string }) => d<Meter[]>(await apiClient.post(`${B(p)}/meters/${meterId}/readings`, v)),
  tariffs: async (p: string) => d<Tariff[]>(await apiClient.get(`${B(p)}/tariffs`)),
  saveTariff: async (p: string, v: Tariff) => d<Tariff[]>(await apiClient.put(`${B(p)}/tariffs`, v)),
  preview: async (p: string, kind: UtilKind, year: number, month: number) => d<UtilResult>(await apiClient.get(`${B(p)}/preview`, { params: { kind, year, month } })),
  bill: async (p: string, kind: UtilKind, year: number, month: number) => d<UtilResult>(await apiClient.post(`${B(p)}/bill`, { kind, year, month })),
  apportion: async (p: string, v: { kind: UtilKind; year: number; month: number; billTotal: number; method: "BY_USE" | "EQUAL"; post: boolean }) => d<UtilResult>(await apiClient.post(`${B(p)}/apportion`, v)),
}
