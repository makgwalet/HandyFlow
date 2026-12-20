// Property owners, owner statements and trust (PR-11).
import { apiClient } from "./client"

const B = "/api/v1/property/owners"
const d = <T,>(r: { data?: unknown }): T => ((r.data as { data?: T })?.data ?? r.data) as T

export interface Owner { id: string; name: string; email: string | null; phone: string | null; address: string | null; vatNumber: string | null; bankName: string | null; branchCode: string | null; accountMasked: string | null; commissionPercent: number; commissionVat: boolean; reservePerMonth: number; active: boolean; properties: number }
export interface OwnerForm { name: string; email?: string; phone?: string; address?: string; vatNumber?: string; bankName?: string; branchCode?: string; accountNumber?: string; commissionPercent: number; commissionVat: boolean; reservePerMonth: number; active?: boolean }
export interface OwnerExpense { id: string; ownerId: string; date: string; description: string; supplier: string | null; invoiceRef: string | null; excl: number; vat: number; statementId: string | null }
export interface OwnerStatement { id: string; ownerId: string; owner: string; year: number; month: number; number: string | null; collected: number; commission: number; expenses: number; reserve: number; payout: number; carriedForward: number; status: "DRAFT" | "ISSUED" | "PAID"; paidOn: string | null }
export interface TrustRow { ownerId: string; owner: string; payoutsOwing: number; reservesHeld: number; depositsHeld: number; thisMonthCollected: number; required: number }
export interface PropertyOwner { propertyId: string; name: string; ownerId: string | null }

export const ownersApi = {
  list: async () => d<Owner[]>(await apiClient.get(B)),
  add: async (f: OwnerForm) => d<{ id: string }>(await apiClient.post(B, f)),
  update: async (id: string, f: OwnerForm) => { await apiClient.put(`${B}/${id}`, f) },
  properties: async () => d<PropertyOwner[]>(await apiClient.get(`${B}/properties`)),
  assign: async (propertyId: string, ownerId: string | null) => { await apiClient.put(`${B}/properties/${propertyId}`, { ownerId }) },
  expenses: async (ownerId?: string) => d<OwnerExpense[]>(await apiClient.get(`${B}/expenses`, { params: { ownerId, openOnly: true } })),
  addExpense: async (e: { ownerId: string; date: string; description: string; supplier?: string; invoiceRef?: string; amountExcl: number; vat: number }) => d<{ id: string }>(await apiClient.post(`${B}/expenses`, e)),
  deleteExpense: async (id: string) => { await apiClient.delete(`${B}/expenses/${id}`) },
  statements: async (ownerId?: string) => d<OwnerStatement[]>(await apiClient.get(`${B}/statements`, { params: { ownerId } })),
  prepare: async (ownerId: string, year: number, month: number) => d<{ id: string }>(await apiClient.post(`${B}/statements/prepare`, { ownerId, year, month })),
  issue: async (id: string) => d<OwnerStatement>(await apiClient.post(`${B}/statements/${id}/issue`)),
  paid: async (id: string, paidOn: string, reference: string, bankAccountId?: string) => { await apiClient.post(`${B}/statements/${id}/paid`, { paidOn, reference, bankAccountId: bankAccountId || undefined }) },
  trust: async () => d<TrustRow[]>(await apiClient.get(`${B}/trust`)),
}
export const ownerPdfPath = (id: string) => `${B}/statements/${id}/pdf`
