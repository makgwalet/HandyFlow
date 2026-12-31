// src/pages/billing/billing.api.ts — what the Billing and Marketplace screens read from the server. No price, tier or rule is decided here.
import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query'
import { apiClient } from '../../api/client'
import { moduleKeys, subscriptionKey } from '../../api/queryKeys'

/** Text with two decimals, as the server sends it. */
export interface Money { exVat: string; vat: string; incVat: string; reason?: string | null }

export interface Tier { code: string; name: string; monthly: Money | null; annual: Money | null; unitName: string | null; unit: Money | null; included?: number | null }
export interface ModuleLink { key: string; name: string; reason: string | null }
export interface SoldModule {
  key: string; name: string; shortName: string; summary: string | null; description: string | null; icon: string | null; colour: string | null
  category: string | null; audience: 'BUSINESS' | 'CLIENTS'; kind: 'SOLD' | 'CORE' | 'SERVICE'; sortOrder: number
  price: Money | null; priceFrom: boolean; free?: boolean; needsTier: string | null; tiers: Tier[]; needs: ModuleLink[]; worksWith: ModuleLink[]
}
export interface Plan { code: string; name: string; monthly: Money | null; annual: Money | null; limits: Record<string, number>; seat: Money | null; worker: Money | null }
export interface Catalogue { currency: string; vatPercent: string; trialDays: number; modules: SoldModule[]; plans: Plan[] }

export type ModuleState = 'SUBSCRIBED' | 'ON_TRIAL' | 'AVAILABLE' | 'HIGHER_TIER' | 'SETUP' | 'CANCELLED' | 'INCLUDED'
export interface Standing {
  key: string; state: ModuleState; charged: boolean; tier: string | null; tierName: string | null; price: Money | null; yearly: boolean; discount: string | null; renewsOn: string | null
  since: string | null; trialEndsAt: string | null; endsAt: string | null; open: boolean; changeId: string | null; trialUsed: boolean; people: number; offered?: boolean; nextPrice?: Money | null; nextPriceFrom?: string | null
}
/** notOffered: modules this company has or had that nobody can add at the moment. They are not in the public price list. */
export interface Marketplace { modules: Standing[]; suggestions: { key: string; because: string; reason: string }[]; notOffered?: SoldModule[] }

export interface Line { description: string; gross: string; discount: string; discountSource: string | null; net: string }
export interface ScheduledChange { id: string; kind: string; moduleKey: string; tier: string | null; effectiveOn: string }
export interface Overview {
  status: string; tier: string | null; annual: boolean; trialEndsAt: string | null; balance: string
  next: { from: string; afterTrial: boolean; total: Money; lines: Line[] } | null
  overdue: { since: string; readOnlyFrom: string; restrictedFrom: string; access: string } | null
  changes: ScheduledChange[]
}

export interface ChangeRequest { kind: 'ADD_MODULE' | 'CHANGE_TIER' | 'REMOVE_MODULE' | 'CHANGE_PLAN' | 'CHANGE_PERIOD'; moduleKey?: string; tier?: string; plan?: string; period?: string; discountCode?: string }
export interface ChangeResult {
  quoteId: string; expiresAt: string | null; effective: 'NOW' | 'LATER' | 'MIXED'; current: Money; next: Money; difference: Money; chargeNow: Money; nextLines: Line[]; chargeLines: Line[]
  changes: (ScheduledChange & { status: string })[]; impact: { kind: string; used: number; limit: number | null; unit?: string | null; extra?: Money | null }[]; invoiceNumber: string | null
}

export interface RemovalImpact {
  moduleKey: string; moduleName: string; affectedRecords: number | null; message: string; accessUntil: string | null
  counts: { group: 'RECORDS' | 'RECURRING' | 'FILES'; label: string; count: number }[]; people: number; linked: { key: string; name: string; needsIt: boolean }[]
}

export interface Meter { key: string; label: string; unit: string; used: number | null; limit: number | null; percent: number | null; level: string; forecast: number | null; monthly: boolean }
/** What the company uses of one module now. `used` is null when it could not be counted, `unitPrice` when one more means the next tier. */
export interface ModuleUsage {
  moduleKey: string; name: string; unit: string; units: string; used: number | null; included: number | null; percent: number | null; tierName: string | null
  unitPrice: Money | null; extra: Money | null; cheaper: { tierCode: string; tierName: string; monthly: Money; saves: Money } | null
}
export interface Usage { period: string; current: boolean; tier: string | null; lines: Meter[] }

export interface BillingDocument {
  kind: 'INVOICE' | 'CREDIT_NOTE' | 'PAYMENT' | 'REFUND'; id: string; number: string | null; at: string; total: string; vat: string | null; status: string; balance: string | null; dueDate: string | null
  about: string | null; method: string | null; pdf: string | null
}
export interface HistoryEvent {
  id: string; at: string; kind: string; moduleKey: string | null; who: string; actor: string; reason: string | null
  before: Record<string, string | null> | null; after: Record<string, string | null> | null; monthlyChange: string | null
}
export interface Page<T> { items: T[]; total: number }
export interface Details { companyName: string; companyEmail: string; vatNumber: string | null; contactName: string | null; email: string | null; phone: string | null; purchaseOrderNumber: string | null }

const read = async <T>(path: string): Promise<T> => (await apiClient.get(`/api/v1/billing${path}`)).data

/** List prices, the same for every company. Kept for five minutes; the preview always asks the server again before anything is agreed. */
export const useCatalogue = () => useQuery<Catalogue>({ queryKey: ['billing-catalogue'], queryFn: () => read('/catalogue'), staleTime: 5 * 60 * 1000 })
export const useMarketplace = () => useQuery<Marketplace>({ queryKey: ['billing-marketplace'], queryFn: () => read('/marketplace') })
export const useOverview = () => useQuery<Overview>({ queryKey: ['billing-overview'], queryFn: () => read('/overview') })
export const useUsage = (period: string | null) =>
  useQuery<Usage>({ queryKey: ['billing-usage', period], queryFn: async () => (await apiClient.get(`/api/v1/usage/meters${period ? `?period=${period}` : ''}`)).data })
export const useModuleUsage = () => useQuery<ModuleUsage[]>({ queryKey: ['billing-module-usage'], queryFn: () => read('/module-usage') })
export const useRemovalImpact = (key: string) => useQuery<RemovalImpact>({ queryKey: ['billing-removal', key], queryFn: () => read(`/modules/${encodeURIComponent(key)}/cancel-preview`), staleTime: 0, gcTime: 0 })
export const useDocuments = (page: number, size: number) => useQuery<Page<BillingDocument>>({ queryKey: ['billing-documents', page, size], queryFn: () => read(`/documents?page=${page}&size=${size}`), placeholderData: p => p })
export const useHistory = (page: number, size: number) => useQuery<Page<HistoryEvent>>({ queryKey: ['billing-history', page, size], queryFn: () => read(`/history?page=${page}&size=${size}`), placeholderData: p => p })
export const useDetails = () => useQuery<Details>({ queryKey: ['billing-details'], queryFn: () => read('/details') })
/** The price list with the modules that only this company still has or had. */
export const withOwn = (list: SoldModule[] | undefined, mine: Marketplace | undefined): SoldModule[] => [...(list ?? []), ...(mine?.notOffered ?? [])]

/** When the trial would end if the module were added today; null when it is paid from the first day. */
export const useTrialEnd = (key: string | undefined, enabled: boolean) =>
  useQuery<{ trialEndsAt: string | null }>({ queryKey: ['activation-preview', key], queryFn: () => read(`/modules/${encodeURIComponent(key!)}/activation-preview`), enabled: enabled && !!key, staleTime: 0, gcTime: 0 })

/** The price of a change. Asked afresh each time the screen opens: the server holds it for 30 minutes and refuses it when something changed. */
export const usePreview = (change: ChangeRequest, enabled = true) => useQuery<ChangeResult>({
  queryKey: ['billing-preview', change], enabled, staleTime: 0, gcTime: 0, retry: false, refetchOnWindowFocus: false,
  queryFn: async () => (await apiClient.post('/api/v1/billing/changes/preview', { changes: [change] })).data,
})

const AFTER_A_CHANGE = ['billing-overview', 'billing-marketplace', 'billing-documents', 'billing-history', 'billing-usage', ...subscriptionKey, ...moduleKeys.all]

export function useRefreshBilling() {
  const qc = useQueryClient()
  return () => { AFTER_A_CHANGE.forEach(k => qc.invalidateQueries({ queryKey: [k] })) }
}

/** Makes a previewed change. The screen shows what the server answers, never what it hoped for. */
export function useConfirm() {
  const refresh = useRefreshBilling()
  return useMutation({ mutationFn: async (quoteId: string): Promise<ChangeResult> => (await apiClient.post('/api/v1/billing/changes', { quoteId })).data, onSuccess: refresh })
}

export function useUndo() {
  const refresh = useRefreshBilling()
  return useMutation({ mutationFn: (id: string) => apiClient.delete(`/api/v1/billing/changes/${id}`), onSuccess: refresh })
}
