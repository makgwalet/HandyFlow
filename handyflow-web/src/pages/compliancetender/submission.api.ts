// src/pages/compliancetender/submission.api.ts
import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query"
import { apiClient } from "../../api/client"

export interface TenderSubmission {
  id: string; tenderId: string; packageId: string | null; packageVersionNo: number | null; packageHash: string | null
  method: string; destination: string; submittedAt: string; submittedByName: string | null; confirmationNumber: string | null
  status: string; hasReceipt: boolean; receiptConfirmedAt: string | null; failureReason: string | null
}

const unwrap = <T,>(r: { data: { data?: T } & T }): T => (r.data?.data ?? r.data) as T
const key = (tenderId: string) => ["ct-tender-submissions", tenderId]

export function useSubmissions(tenderId: string | undefined) {
  return useQuery<TenderSubmission[]>({
    queryKey: key(tenderId ?? ""), enabled: !!tenderId,
    queryFn: async () => unwrap<TenderSubmission[]>(await apiClient.get(`/api/v1/compliance/tenders/${tenderId}/submissions`)),
  })
}

export function useRecordSubmission(tenderId: string) {
  const qc = useQueryClient()
  return useMutation({
    mutationFn: async (body: { method: string; destination: string; submittedAt: string | null; confirmationNumber: string | null }) =>
      unwrap<TenderSubmission>(await apiClient.post(`/api/v1/compliance/tenders/${tenderId}/submissions`, body)),
    onSuccess: () => qc.invalidateQueries({ queryKey: key(tenderId) }),
  })
}

export function useConfirmReceipt(tenderId: string) {
  const qc = useQueryClient()
  return useMutation({
    mutationFn: async (v: { id: string; file: File; confirmationNumber: string }) => {
      const fd = new FormData()
      fd.append("file", v.file)
      if (v.confirmationNumber.trim()) fd.append("confirmationNumber", v.confirmationNumber.trim())
      return unwrap<TenderSubmission>(await apiClient.post(`/api/v1/compliance/tender-submissions/${v.id}/receipt`, fd, { headers: { "Content-Type": "multipart/form-data" } }))
    },
    onSuccess: () => qc.invalidateQueries({ queryKey: key(tenderId) }),
  })
}

export function useFailSubmission(tenderId: string) {
  const qc = useQueryClient()
  return useMutation({
    mutationFn: async (v: { id: string; reason: string }) =>
      unwrap<TenderSubmission>(await apiClient.post(`/api/v1/compliance/tender-submissions/${v.id}/fail`, { reason: v.reason })),
    onSuccess: () => qc.invalidateQueries({ queryKey: key(tenderId) }),
  })
}

/** Downloads the receipt through the API client so the sign-in header is sent. */
export async function downloadReceipt(id: string, fallbackName: string) {
  const res = await apiClient.get(`/api/v1/compliance/tender-submissions/${id}/receipt`, { responseType: "blob" })
  const url = URL.createObjectURL(res.data as Blob)
  const a = document.createElement("a")
  a.href = url
  a.download = fallbackName
  document.body.appendChild(a)
  a.click()
  a.remove()
  URL.revokeObjectURL(url)
}
