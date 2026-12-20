// Owner statements and the general ledger (PR-20).
import { apiClient } from "./client"

const B = "/api/v1/property/owner-gl"
const d = <T,>(r: { data?: unknown }): T => ((r.data as { data?: T })?.data ?? r.data) as T

export interface OwnerGlSettings { enabled: boolean; payableCode: string | null; commissionCode: string | null; expenseCode: string | null; reclassCode: string | null; vatCode: string | null; rentCode: string | null }
export interface OwnerGlPost { event: "ISSUE" | "PAID"; status: "POSTED" | "FAILED" | "SKIPPED"; message: string | null; at: string }

export const ownerGlApi = {
  settings: async () => d<OwnerGlSettings>(await apiClient.get(`${B}/settings`)),
  save: async (v: { enabled: boolean; payableCode: string; commissionCode: string; expenseCode: string; reclassCode: string }) =>
    d<OwnerGlSettings>(await apiClient.put(`${B}/settings`, v)),
  posts: async (id: string) => d<OwnerGlPost[]>(await apiClient.get(`${B}/statements/${id}/posts`)),
  retry: async (id: string, event: string, bankAccountId?: string) => d<OwnerGlPost[]>(await apiClient.post(`${B}/statements/${id}/retry`, { event, bankAccountId })),
}

// Back-filling journals for statements issued before posting was on, and the owner statement check (PR-23).
export interface BackfillRun { id: string; status: "DRY_RUN" | "RANGE_CONFIRMED" | "EXECUTED" | "SUPERSEDED"; items: number; blocked: number; earliest: string | null; latest: string | null
  confirmedFrom: string | null; confirmedTo: string | null; confirmNote: string | null; posted: number | null; failed: number | null; createdAt: string }
export interface BackfillItem { statementId: string; event: "ISSUE" | "PAID"; journalDate: string; owner: string; number: string | null; amount: number; problem: string | null; outcome: string | null }
export interface OwnerGlCheck { issued: number; paid: number; issueMissing: number; paidMissing: number; failed: number; enabled: boolean; missing: BackfillItem[] }

export const ownerBackfillApi = {
  check: async () => d<OwnerGlCheck>(await apiClient.get(`${B}/backfill/check`)),
  runs: async () => d<BackfillRun[]>(await apiClient.get(`${B}/backfill/runs`)),
  dryRun: async () => d<BackfillRun>(await apiClient.post(`${B}/backfill/runs`, {})),
  items: async (id: string) => d<BackfillItem[]>(await apiClient.get(`${B}/backfill/runs/${id}/items`)),
  confirm: async (id: string, v: { from: string; to: string; note: string }) => d<BackfillRun>(await apiClient.post(`${B}/backfill/runs/${id}/confirm`, v)),
  execute: async (id: string, bankAccountId?: string) => d<BackfillRun>(await apiClient.post(`${B}/backfill/runs/${id}/execute`, { bankAccountId })),
}
