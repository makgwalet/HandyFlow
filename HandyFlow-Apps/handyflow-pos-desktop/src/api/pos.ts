import { api, unwrap } from './client'
import type { Item } from '../lib/cart'
import type { PriceCartResponse } from '../lib/price'

const till = (tillId: string) => (tillId ? { headers: { 'X-Pos-Till': tillId } } : {})

export interface LoginResult { userId: string; email: string; firstName: string; lastName: string; permissions: string[]; accessToken: string }

/** The business code is only needed by someone who works for more than one company; the code of the authenticator app only when the server asks for it. */
export async function login(email: string, password: string, tenantSlug: string, code?: string): Promise<LoginResult> {
  return unwrap<LoginResult>(await api.post('/api/v1/auth/login', { email, password, tenantSlug: tenantSlug || undefined, code: code || undefined }))
}

/** The password was right and the person has two-step sign-in. */
export const needsCode = (e: unknown) => (e as { response?: { data?: { errorCode?: string } } })?.response?.data?.errorCode === 'MFA_REQUIRED'


export interface CashSession {
  id: string; sessionNumber: string; openedByName: string; openingFloat: number; expectedCash: number | null
  totalSales: number; transactionCount: number; status: string; openedAt: string; tillName?: string | null
}

export async function currentSession(tillId: string): Promise<CashSession | null> {
  try { return unwrap<CashSession | null>(await api.get('/api/v1/pos/cash-sessions/current', till(tillId))) ?? null }
  catch (e) { if ((e as { response?: { status?: number } }).response?.status === 404) return null; throw e }
}
export const openSession = async (tillId: string, openingFloat: number, notes: string | null) =>
  unwrap<CashSession>(await api.post('/api/v1/pos/cash-sessions/open', { openingFloat, notes }, till(tillId)))
export const closeSession = async (id: string, closingFloat: number, notes: string | null) =>
  unwrap<CashSession>(await api.post(`/api/v1/pos/cash-sessions/${id}/close`, { closingFloat, notes }))

interface StockRow { catalogueItemId: string; itemName: string; sku: string | null; barcode: string | null; sellingPrice: number; qtyOnHand: number | null }
interface CatRow { id: string; vatRate?: number | null }

/** Everything the till needs to sell: items with price and VAT rate, plus whether prices already include VAT. */
export async function downloadPrices(): Promise<{ items: Item[]; pricesIncludeVat: boolean; skipped: number }> {
  const [stock, cat, settings] = await Promise.all([
    api.get('/api/v1/pos/stock?size=1000').then((r) => unwrap<{ content?: StockRow[] } | StockRow[]>(r)),
    api.get('/api/v1/catalogue/items').then((r) => unwrap<{ content?: CatRow[] } | CatRow[]>(r)),
    api.get('/api/v1/pos/settings').then((r) => unwrap<{ pricesIncludeVat?: boolean }>(r)),
  ])
  const stockRows = Array.isArray(stock) ? stock : stock?.content ?? []
  const catRows = Array.isArray(cat) ? cat : cat?.content ?? []
  const rates = new Map(catRows.map((c) => [c.id, c.vatRate ?? null] as const))
  const items: Item[] = []; let skipped = 0
  for (const s of stockRows) {
    const rate = rates.get(s.catalogueItemId)
    if (rate == null || !Number.isFinite(Number(s.sellingPrice))) { skipped++; continue }
    items.push({ catalogueItemId: s.catalogueItemId, itemName: s.itemName, sku: s.sku, barcode: s.barcode, sellingPrice: Number(s.sellingPrice), vatRate: Number(rate), qtyOnHand: s.qtyOnHand })
  }
  return { items, pricesIncludeVat: !!settings?.pricesIncludeVat, skipped }
}

export async function lookupBarcode(code: string): Promise<{ catalogueItemId?: string } | null> {
  try { return unwrap(await api.get(`/api/v1/pos/barcode/${encodeURIComponent(code)}`)) } catch { return null }
}

export const priceCart = async (body: unknown) => unwrap<PriceCartResponse>(await api.post('/api/v1/pos/price-cart', body))

export interface SaleResult { id: string; transactionNumber: string; totalAmount: number; changeGiven: number | null; createdAt: string }
export const sell = async (tillId: string, body: Record<string, unknown>, key: string) =>
  unwrap<SaleResult>(await api.post('/api/v1/pos/sell', body, { headers: { 'Idempotency-Key': key, ...(tillId ? { 'X-Pos-Till': tillId } : {}) } }))

export interface TxnRow {
  id: string; transactionNumber: string; customerName: string | null; totalAmount: number; paymentMethod: string; status: string; createdAt: string
  items: { id: string; itemName: string; qty: number; unitPrice: number; lineTotal: number }[]
}
export async function recentSales(): Promise<TxnRow[]> {
  const p = unwrap<{ content?: TxnRow[] } | TxnRow[]>(await api.get('/api/v1/pos/transactions?size=30'))
  return Array.isArray(p) ? p : p?.content ?? []
}
export const refund = async (tillId: string, id: string, body: Record<string, unknown>, key: string) =>
  unwrap<SaleResult>(await api.post(`/api/v1/pos/transactions/${id}/refund`, body, { headers: { 'Idempotency-Key': key, ...(tillId ? { 'X-Pos-Till': tillId } : {}) } }))

export interface Receipt {
  tenantName: string; tenantAddress?: string | null; tenantPhone?: string | null; tenantVatNumber?: string | null
  transactionNumber: string; createdAt: string; cashierName?: string | null
  items: { itemName: string; qty: number; unitPrice: number; lineTotal: number }[]
  subtotal?: number | null; vatAmount?: number | null; totalAmount: number
  paymentMethod: string; amountTendered?: number | null; changeGiven?: number | null
}
export const receipt = async (id: string) => unwrap<Receipt>(await api.get(`/api/v1/pos/transactions/${id}/receipt`))

// ── Sale types ──────────────────────────────────────────────────────────────

export interface PosSettings { enforcePriceControl: boolean; maxDiscountPctWithoutOverride: number | null; cashMovements: boolean; pricesIncludeVat: boolean }
export async function posSettings(): Promise<PosSettings> {
  const s = unwrap<Partial<PosSettings>>(await api.get('/api/v1/pos/settings'))
  return { enforcePriceControl: !!s.enforcePriceControl, maxDiscountPctWithoutOverride: s.maxDiscountPctWithoutOverride ?? null, cashMovements: !!s.cashMovements, pricesIncludeVat: !!s.pricesIncludeVat }
}

/** Whether gift cards are switched on for this business. Anything but a clear yes is a no. */
export async function cardsOn(): Promise<boolean> {
  try { return !!unwrap<{ enabled?: boolean }>(await api.get('/api/v1/pos/cards/settings'))?.enabled } catch { return false }
}

export interface Customer { id: string; name: string; blocked?: boolean; email?: string | null; phone?: string | null }
export async function searchCustomers(q: string): Promise<Customer[]> {
  try { const r = unwrap<Customer[]>(await api.get('/api/v1/pos/customers/search', { params: { q } })); return Array.isArray(r) ? r : [] } catch { return [] }
}

export interface CardView { maskedCode: string; balance: number | string; status: string; spendable: boolean; problem: string | null }
export const lookupCard = async (code: string) => unwrap<CardView>(await api.post('/api/v1/pos/cards/lookup', { code }))

export interface Movement { id: string; type: string; amount: number; reason?: string | null; createdByName?: string | null; createdAt?: string }
export const movements = async (sessionId: string) => unwrap<Movement[]>(await api.get(`/api/v1/pos/cash-sessions/${sessionId}/movements`))
export const addMovement = async (sessionId: string, body: { type: string; amount: number; reason: string | null; clientKey: string }) =>
  unwrap<Movement>(await api.post(`/api/v1/pos/cash-sessions/${sessionId}/movements`, body))

// ── Management ──────────────────────────────────────────────────────────────

export interface Summary { salesToday: number; salesThisMonth: number; transactionsToday: number; transactionsThisMonth: number; totalStockItems: number; lowStockItems: number; pendingOrders: number }
export const summary = async () => unwrap<Summary>(await api.get('/api/v1/pos/summary'))

export interface ShiftRow { id: string; sessionNumber: string; status: string; openedByName?: string; openedAt: string; closedAt?: string | null; totalSales?: number; tillName?: string | null }
export async function recentShifts(): Promise<ShiftRow[]> {
  const p = unwrap<{ content?: ShiftRow[] } | ShiftRow[]>(await api.get('/api/v1/pos/cash-sessions', { params: { size: 20, sort: 'openedAt,desc' } }))
  return Array.isArray(p) ? p : p?.content ?? []
}

export interface ZReport {
  sessionNumber: string; reportDate?: string; openedByName?: string; closedByName?: string | null; openedAt?: string; closedAt?: string | null
  grossSales: number; totalVat: number; totalDiscount: number; netSales: number; transactionCount: number; refundCount: number; totalRefunds: number
  openingFloat: number; expectedCash: number | null; closingFloat: number | null; cashVariance: number | null
  byPaymentMethod: { paymentMethod: string; count: number; totalAmount: number }[]
  topItems: { itemName: string; qtySold: number; totalRevenue: number }[]
}
export const zReport = async (sessionId: string) => unwrap<ZReport>(await api.get(`/api/v1/pos/cash-sessions/${sessionId}/z-report`))

export async function stockList(low: boolean): Promise<import('../lib/manage').StockRow[]> {
  if (low) return unwrap<import('../lib/manage').StockRow[]>(await api.get('/api/v1/pos/stock/low'))
  const p = unwrap<{ content?: import('../lib/manage').StockRow[] } | import('../lib/manage').StockRow[]>(await api.get('/api/v1/pos/stock', { params: { size: 500 } }))
  return Array.isArray(p) ? p : p?.content ?? []
}

export interface SalesLine { key: string; label: string; salesCount: number; salesTotal: number; refundCount: number; refundTotal: number; netTotal: number; netVat: number }
export interface SalesBy { groupBy: string; from: string; to: string; groups: SalesLine[]; totals: SalesLine }
export const salesBy = async (from: string, to: string, groupBy: 'TILL' | 'CASHIER') =>
  unwrap<SalesBy>(await api.get('/api/v1/pos/reports/sales-by', { params: { from, to, groupBy } }))

// ── Offline selling (server side: /pos/offline) ─────────────────────────────

export interface OfflineServerSettings {
  enabled: boolean; ready: boolean; maxSaleValue: number | null; maxTotalValue: number | null; maxSales: number | null
  maxSnapshotAgeHours: number | null; priceTolerancePct: number | null; maxClockSkewMinutes: number | null
}
const numOrNull = (v: unknown): number | null => (v == null || v === '' || !Number.isFinite(Number(v)) ? null : Number(v))
function toOfflineSettings(s: Partial<Record<keyof OfflineServerSettings, unknown>>): OfflineServerSettings {
  return { enabled: !!s.enabled, ready: !!s.ready, maxSaleValue: numOrNull(s.maxSaleValue), maxTotalValue: numOrNull(s.maxTotalValue), maxSales: numOrNull(s.maxSales),
    maxSnapshotAgeHours: numOrNull(s.maxSnapshotAgeHours), priceTolerancePct: numOrNull(s.priceTolerancePct), maxClockSkewMinutes: numOrNull(s.maxClockSkewMinutes) }
}
export const offlineSettings = async () => toOfflineSettings(unwrap(await api.get('/api/v1/pos/offline/settings')))
export const saveOfflineSettings = async (body: Omit<OfflineServerSettings, 'ready'>) =>
  toOfflineSettings(unwrap(await api.put('/api/v1/pos/offline/settings', body)))

export interface OfflineDevice { id: string; clientDeviceId: string; code: string; name: string | null; tillId: string | null; registeredAt: string; lastSyncAt: string | null; revoked: boolean; revokedAt: string | null; revokedReason: string | null }
export const offlineDevices = async () => unwrap<OfflineDevice[]>(await api.get('/api/v1/pos/offline/devices'))
export const registerOfflineDevice = async (body: { clientDeviceId: string; code: string; name: string | null; tillId: string | null }) =>
  unwrap<OfflineDevice>(await api.post('/api/v1/pos/offline/devices', body))
export const revokeOfflineDevice = async (id: string, reason: string) =>
  unwrap<OfflineDevice>(await api.post(`/api/v1/pos/offline/devices/${id}/revoke`, { reason }))

export interface SnapshotItemRow { catalogueItemId: string; itemName: string; sku: string | null; barcode: string | null; sellingPrice: number | string; vatRate: number | string; taxClass?: string | null; qtyOnHand: number | string | null }
export interface SnapshotAnswer { version: string; generatedAt: string; pricesIncludeVat: boolean; maxSnapshotAgeHours: number | null; itemCount: number; skipped: number; unchanged: boolean; items: SnapshotItemRow[] }
export const offlineSnapshot = async (since: string | null) =>
  unwrap<SnapshotAnswer>(await api.get('/api/v1/pos/offline/snapshot', { params: since ? { since } : {} }))

export interface SyncSaleBody {
  clientTransactionId: string; localNumber: string; soldAt: string; cashSessionId: string | null; paymentMethod: string; amountTendered: number | null
  transactionDiscountPct: number | null; customerId: string | null; hasSplit: boolean
  items: { catalogueItemId: string | null; itemName: string; qty: number; unitPrice: number; discountPct: number }[]
}
export type SyncOutcome = 'ACCEPTED' | 'DUPLICATE' | 'EXCEPTION' | 'REJECTED'
export interface SyncAnswer { clientTransactionId: string; result: SyncOutcome; reason: string | null; saleId: string | null; transactionNumber: string | null }
export const syncOfflineSales = async (clientDeviceId: string, sales: SyncSaleBody[]) =>
  unwrap<{ results: SyncAnswer[] }>(await api.post('/api/v1/pos/offline/sync', { clientDeviceId, sales }, { timeout: 60000 }))

export interface OfflineException {
  id: string; clientTransactionId: string; result: string; reason: string | null; localNumber: string | null; soldAt: string | null; receivedAt: string
  deviceId: string | null; payload: string | null; stockNote: string | null; saleId: string | null
}
export const offlineExceptions = async () => unwrap<OfflineException[]>(await api.get('/api/v1/pos/offline/exceptions'))
export const dismissOfflineException = async (id: string, note: string) => unwrap<OfflineException>(await api.post(`/api/v1/pos/offline/exceptions/${id}/dismiss`, { note }))
export interface PostedSale { saleId: string; transactionNumber: string; stockNote: string | null }
export const postOfflineException = async (id: string, note: string) => unwrap<PostedSale>(await api.post(`/api/v1/pos/offline/exceptions/${id}/post`, { note }))
