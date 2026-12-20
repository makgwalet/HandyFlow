// Lease lifecycle: where a lease is, what this user may do next, and the history (PR-15).
import { apiClient } from "./client"

const B = "/api/v1/property"
const d = <T,>(r: { data?: unknown }): T => ((r.data as { data?: T })?.data ?? r.data) as T

export interface LifecycleRow { from: string | null; to: string; reason: string | null; evidence: string | null; by: string; at: string }
export interface Lifecycle { leaseId: string; status: string; lifecycle: string; workflowOn: boolean; next: string[]; history: LifecycleRow[] }

export const STEP: Record<string, string> = {
  DRAFT: "Draft", UNDER_REVIEW: "Under review", PENDING_SIGNATURES: "Waiting for signatures", SIGNED: "Signed", SCHEDULED: "Signed, starts later", ACTIVE: "Active",
  NOTICE_GIVEN: "Notice given", RENEWAL_PENDING: "Renewal pending", TERMINATION_PENDING: "Termination pending", TERMINATED: "Ended", EXPIRED: "Expired", CANCELLED: "Cancelled",
}
/** The button for each move, as the person reads it. */
export const ACTION: Record<string, string> = {
  UNDER_REVIEW: "Send for review", PENDING_SIGNATURES: "Approve and send for signing", DRAFT: "Send back to draft", CANCELLED: "Cancel this lease",
  NOTICE_GIVEN: "Record notice", RENEWAL_PENDING: "Start renewal", TERMINATION_PENDING: "Start termination", TERMINATED: "End the lease", ACTIVE: "Back to active", EXPIRED: "Mark expired",
}
export const NEEDS_EVIDENCE = new Set(["TERMINATED", "CANCELLED"])
export const NEEDS_REASON = (to: string) => to !== "UNDER_REVIEW" && to !== "PENDING_SIGNATURES"

export const lifecycleApi = {
  get: async (leaseId: string) => d<Lifecycle>(await apiClient.get(`${B}/leases/${leaseId}/lifecycle`)),
  move: async (leaseId: string, to: string, reason: string, evidence: string) => d<Lifecycle>(await apiClient.post(`${B}/leases/${leaseId}/lifecycle`, { to, reason, evidence })),
  workflow: async () => d<{ enabled: boolean }>(await apiClient.get(`${B}/lease-workflow`)),
  setWorkflow: async (enabled: boolean) => d<{ enabled: boolean }>(await apiClient.put(`${B}/lease-workflow`, { enabled })),
}
