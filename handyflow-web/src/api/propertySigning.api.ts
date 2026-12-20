// Lease signing: the staff side and the public link a landlord or tenant opens (PR-16).
import { apiClient } from "./client"

const B = "/api/v1/property"
const d = <T,>(r: { data?: unknown }): T => ((r.data as { data?: T })?.data ?? r.data) as T

export interface SignerRow { role: "LANDLORD" | "TENANT"; name: string; email: string | null; phone: string | null; status: "PENDING" | "INVITED" | "SIGNED"; invitedAt: string | null; signedAt: string | null }
export interface DocRow { id: string; version: number; kind: "LEASE" | "AMENDMENT"; status: "DRAFT" | "SENT" | "EXECUTED" | "SUPERSEDED" | "VOID"; title: string; contentHash: string; executedAt: string | null; executedPdfHash: string | null; amendmentNote: string | null; createdAt: string }
export interface EventRow { event: string; detail: string | null; signer: string | null; at: string }
export interface SigningView { current: DocRow | null; signers: SignerRow[]; versions: DocRow[]; events: EventRow[]; termsReady: boolean; ownerReady: boolean }
export interface SignView { role: string; signerName: string; unitLabel: string; title: string; version: number; kind: string; number: string; amendmentNote: string | null; terms: { label: string; value: string }[]; clauses: string; contentHash: string; phoneMasked: string | null; status: string }

export const signingApi = {
  view: async (leaseId: string) => d<SigningView>(await apiClient.get(`${B}/leases/${leaseId}/signing`)),
  prepare: async (leaseId: string, amendmentNote?: string) => d<SigningView>(await apiClient.post(`${B}/leases/${leaseId}/signing/prepare`, { amendmentNote })),
  invite: async (leaseId: string) => d<SigningView>(await apiClient.post(`${B}/leases/${leaseId}/signing/invite`)),
  void: async (leaseId: string, reason: string) => d<SigningView>(await apiClient.post(`${B}/leases/${leaseId}/signing/void`, { reason })),
  terms: async () => d<{ text: string }>(await apiClient.get(`${B}/lease-terms`)),
  saveTerms: async (text: string) => d<{ text: string }>(await apiClient.put(`${B}/lease-terms`, { text })),
}
export const signingPdf = {
  preview: (leaseId: string, docId: string) => `${B}/leases/${leaseId}/signing/documents/${docId}/preview`,
  executed: (leaseId: string, version?: number) => `${B}/leases/${leaseId}/signing/executed${version ? `?version=${version}` : ""}`,
}

/** The public link. No sign-in: the token in the address is the key. */
export const signLinkApi = {
  open: async (token: string) => d<SignView>(await apiClient.get(`/api/v1/sign/property/${token}`)),
  otp: async (token: string) => d<{ phone: string }>(await apiClient.post(`/api/v1/sign/property/${token}/otp`)),
  submit: async (token: string, body: { otp: string; signature: string; typedName: string; agreed: boolean }) => d<{ signed: boolean; allSigned: boolean }>(await apiClient.post(`/api/v1/sign/property/${token}/submit`, body)),
  pdf: async (token: string) => (await apiClient.get(`/api/v1/sign/property/${token}/pdf`, { responseType: "blob" })).data as Blob,
}
