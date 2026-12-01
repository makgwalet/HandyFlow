// src/pages/compliancetender/approval.api.ts
import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query"
import { apiClient } from "../../api/client"

export type ApprovalState = "NONE" | "APPROVED" | "REJECTED" | "INVALIDATED"

export interface ApprovalEntry {
  id: string; status: string; decidedBy: string; decidedAt: string; note: string | null; invalidatedAt: string | null; invalidatedReason: string | null
}
export interface ApprovalStep {
  stage: string; label: string; role: string; authority: string; applicable: boolean; state: ApprovalState
  approvalId: string | null; decidedBy: string | null; decidedAt: string | null; note: string | null; invalidatedReason: string | null; history: ApprovalEntry[]
}
export interface TenderApprovals {
  tenderId: string; required: boolean; pricingRequired: boolean; approvalsComplete: boolean; steps: ApprovalStep[]; blockers: string[]
}

const unwrap = <T,>(r: { data: { data?: T } & T }): T => (r.data?.data ?? r.data) as T
const key = (tenderId: string) => ["ct-tender-approvals", tenderId]
const base = (tenderId: string) => `/api/v1/compliance/tenders/${tenderId}/approvals`

export function useApprovals(tenderId: string | undefined) {
  return useQuery<TenderApprovals>({
    queryKey: key(tenderId ?? ""), enabled: !!tenderId,
    queryFn: async () => unwrap<TenderApprovals>(await apiClient.get(base(tenderId!))),
  })
}

export function useDecideApproval(tenderId: string) {
  const qc = useQueryClient()
  return useMutation({
    mutationFn: async (v: { stage: string; action: "approve" | "reject"; note: string }) =>
      unwrap<TenderApprovals>(await apiClient.post(`${base(tenderId)}/${v.stage}/${v.action}`, { note: v.note.trim() || null })),
    onSuccess: () => { qc.invalidateQueries({ queryKey: key(tenderId) }); qc.invalidateQueries({ queryKey: ["ct-tender", tenderId] }) },
  })
}

export function useSetApprovalsRequired(tenderId: string) {
  const qc = useQueryClient()
  return useMutation({
    mutationFn: async (v: { required: boolean; reason: string }) => unwrap<TenderApprovals>(await apiClient.put(`${base(tenderId)}/required`, v)),
    onSuccess: () => qc.invalidateQueries({ queryKey: key(tenderId) }),
  })
}
