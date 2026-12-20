// The Property GL audit: a dry run comparing Property's ledger with Accounting's journals (PR-17). It changes nothing.
import { apiClient } from "./client"

const B = "/api/v1/property/gl-audit"
const d = <T,>(r: { data?: unknown }): T => ((r.data as { data?: T })?.data ?? r.data) as T

export interface GlRun { id: string; status: "DRY_RUN" | "RANGE_CONFIRMED" | "SUPERSEDED"; checked: number; matching: number; differing: number; missing: number; duplicates: number; orphans: number; earliest: string | null; latest: string | null; originalDebit: number; proposedDebit: number; accountEffect: { account: string; original: number; proposed: number }[]; codesUsed: string; createdAt: string; confirmedFrom: string | null; confirmedTo: string | null; confirmedAt: string | null; confirmNote: string | null }
export interface GlItem { txId: string | null; txType: string | null; chargeType: string | null; txDate: string | null; issue: "DIFFERENT" | "MISSING" | "DUPLICATE" | "ORPHAN"; sourceKey: string; entryNumber: string | null; entryStatus: string | null; original: string | null; proposed: string | null; amount: number | null }

export const glAuditApi = {
  runs: async () => { const x = d<GlRun[]>(await apiClient.get(`${B}/runs`)); return Array.isArray(x) ? x : [] },
  run: async () => d<GlRun>(await apiClient.post(`${B}/runs`)),
  items: async (id: string) => { const x = d<GlItem[]>(await apiClient.get(`${B}/runs/${id}/items`)); return Array.isArray(x) ? x : [] },
  confirm: async (id: string, from: string, to: string, note: string) => d<GlRun>(await apiClient.post(`${B}/runs/${id}/confirm`, { from, to, note })),
}
export const glCsvPath = (id: string) => `${B}/runs/${id}/csv`
