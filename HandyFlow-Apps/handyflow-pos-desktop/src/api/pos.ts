import { api, unwrap } from './client'
import type { Item } from '../lib/cart'
import type { PriceCartResponse } from '../lib/price'

const till = (tillId: string) => (tillId ? { headers: { 'X-Pos-Till': tillId } } : {})

export interface LoginResult { userId: string; email: string; firstName: string; lastName: string; permissions: string[]; accessToken: string }

export async function login(email: string, password: string, tenantSlug: string): Promise<LoginResult> {
  return unwrap<LoginResult>(await api.post('/api/v1/auth/login', { email, password, tenantSlug }))
}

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
