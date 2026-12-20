// Owner bank detail approvals and the access check (PR-26).
import { apiClient } from "./client"

const B = "/api/v1/property"
const d = <T,>(r: { data?: unknown }): T => ((r.data as { data?: T })?.data ?? r.data) as T

export interface BankPending { id: string; bankName: string | null; branchCode: string | null; accountLast4: string | null; newAccount: boolean; requestedAt: string; requestedBy: string | null }
export interface BankRow { ownerId: string; owner: string; bankName: string | null; branchCode: string | null; accountLast4: string | null; holdUntil: string | null; pending: BankPending | null }
export interface AccessFinding { userId: string; user: string; pair: string; why: string }

export const ownerBankApi = {
  status: async () => d<BankRow[]>(await apiClient.get(`${B}/owner-bank`)),
  decide: async (changeId: string, approve: boolean, note: string) => d<BankRow[]>(await apiClient.post(`${B}/owner-bank/${changeId}/decision`, { approve, note })),
  access: async () => d<AccessFinding[]>(await apiClient.get(`${B}/access-check`)),
}
