// Mandates, trust reconciliation, audit pack and auditor links (PR-31).
import { apiClient } from "./client"

const d = <T,>(r: { data?: unknown }): T => ((r.data as { data?: T })?.data ?? r.data) as T
const B = "/api/v1/property/owners/agency"

export interface Mandate { id: string; ownerId: string; owner: string; propertyId: string | null; property: string | null; kind: "FULL" | "LETTING_ONLY" | "COLLECTION"; start: string; end: string | null; noticeDays: number
  commissionPct: number | null; lettingFee: number | null; documentRef: string | null; status: string; state: "ACTIVE" | "EXPIRING" | "EXPIRED" | "NOT_STARTED" | "ENDED"; endedOn: string | null }
export interface RecItem { id: string; kind: string; amount: number; description: string }
export interface Rec { id: string; asOf: string; bankBalance: number; itemsNet: number; adjustedBank: number; ownersLedger: number; depositsLedger: number; ledgerTotal: number; depositRegister: number
  bankDifference: number; depositDifference: number; note: string | null; status: "DRAFT" | "SIGNED_OFF"; shortfall: boolean; items: RecItem[]; signedAt: string | null }
export interface AuditorLink { id: string; name: string; email: string; from: string; to: string; expiresAt: string; revoked: boolean; views: number }
export interface Pack { from: string; to: string; mandates: Mandate[]; reconciliations: Rec[]; statements: Record<string, unknown>[]; deposits: Record<string, unknown>[]; exceptions: string[] }
export interface OwnerOption { id: string; name: string }

export const MANDATE_KIND: Record<string, string> = { FULL: "Full management", LETTING_ONLY: "Letting only", COLLECTION: "Rent collection only" }
export const ITEM_KIND: Record<string, string> = { DEPOSIT_IN_TRANSIT: "Deposit not yet in the bank", UNPRESENTED_PAYMENT: "Payment not yet cleared", OTHER_ADD: "Other, adds to the bank", OTHER_LESS: "Other, takes from the bank" }

export const agencyApi = {
  owners: async () => {
    const r = d<{ content?: OwnerOption[] } | OwnerOption[]>(await apiClient.get("/api/v1/property/owners"))
    return Array.isArray(r) ? r : (r?.content ?? [])
  },
  mandates: async () => d<Mandate[]>(await apiClient.get(`${B}/mandates`)),
  addMandate: async (v: { ownerId: string; kind: string; start: string; end: string | null; noticeDays: number; commissionPct: number | null; documentRef: string }) => d<Mandate[]>(await apiClient.post(`${B}/mandates`, v)),
  endMandate: async (id: string, reason: string) => d<Mandate[]>(await apiClient.post(`${B}/mandates/${id}/end`, { on: null, reason })),
  recs: async () => d<Rec[]>(await apiClient.get(`${B}/trust-recs`)),
  prepare: async (v: { asOf: string; bankBalance: number; items: { kind: string; amount: number; description: string }[]; note: string }) => d<Rec>(await apiClient.post(`${B}/trust-recs`, v)),
  signOff: async (id: string, note: string) => d<Rec>(await apiClient.post(`${B}/trust-recs/${id}/sign-off`, { note })),
  pack: async (from: string, to: string) => d<Pack>(await apiClient.get(`${B}/audit-pack`, { params: { from, to } })),
  links: async () => d<AuditorLink[]>(await apiClient.get(`${B}/auditor-links`)),
  invite: async (v: { name: string; email: string; from: string; to: string }) => d<AuditorLink[]>(await apiClient.post(`${B}/auditor-links`, v)),
  revoke: async (id: string) => d<{ revoked: boolean }>(await apiClient.post(`${B}/auditor-links/${id}/revoke`, {})),
  auditorView: async (token: string) => d<Pack>(await apiClient.get(`/api/v1/sign/property-audit/${token}`)),
}
