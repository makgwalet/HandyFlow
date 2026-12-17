/**
 * Offline selling rules (decision OD-15, first release): cash only, last-downloaded prices, a limit set by the owner.
 * Offline selling is OFF, and stays off, until the owner has set every limit below. No number is chosen here.
 */
export interface OfflineSettings {
  enabled: boolean
  /** The most one offline sale may be worth, in rand. */
  maxSaleValue: number | null
  /** The most this till may hold unsent, in rand. */
  maxTotalValue: number | null
  /** The most unsent sales this till may hold. */
  maxSales: number | null
  /** How old the last price download may be, in hours. */
  maxSnapshotAgeHours: number | null
  /** Names this till on its offline slip numbers. Letters and digits; must differ from every other till. */
  deviceCode: string
}

export const OFFLINE_OFF: OfflineSettings = { enabled: false, maxSaleValue: null, maxTotalValue: null, maxSales: null, maxSnapshotAgeHours: null, deviceCode: '' }

const pos = (n: number | null): n is number => n != null && Number.isFinite(n) && n > 0

/** Why offline selling cannot be used on this till, or null when it can. */
export function offlineSetupProblem(s: OfflineSettings): string | null {
  if (!s.enabled) return 'Offline selling is switched off'
  if (!/^[A-Za-z0-9]{2,8}$/.test(s.deviceCode)) return 'Give this till a short code (2 to 8 letters or digits) before selling offline'
  if (!pos(s.maxSaleValue) || !pos(s.maxTotalValue) || !pos(s.maxSales) || !pos(s.maxSnapshotAgeHours)) {
    return 'The owner has not set all the offline limits yet'
  }
  return null
}

export interface OfflineSale {
  method: string
  total: number
  hasCustomer: boolean
  hasDiscount: boolean
  hasCustomPrice: boolean
}

export interface QueueState { count: number; value: number }

/**
 * Whether this sale may be made offline. Not allowed offline: anything but cash, a customer (account and loyalty need the server), any discount,
 * a price changed at the till, a price download that is too old, and anything past the owner's limits.
 */
export function offlineSaleProblem(s: OfflineSettings, sale: OfflineSale, snapshotAt: Date | null, now: Date, queued: QueueState): string | null {
  const setup = offlineSetupProblem(s)
  if (setup) return setup
  if (sale.method !== 'CASH') return 'Only cash can be taken while offline'
  if (sale.hasCustomer) return 'A sale to a customer needs the connection'
  if (sale.hasDiscount) return 'Discounts need the connection'
  if (sale.hasCustomPrice) return 'A price cannot be changed while offline'
  if (!snapshotAt) return 'The prices have never been downloaded on this till'
  const ageHours = (now.getTime() - snapshotAt.getTime()) / 3_600_000
  if (ageHours > (s.maxSnapshotAgeHours as number)) return 'The prices on this till are too old. Reconnect to refresh them'
  if (sale.total > (s.maxSaleValue as number)) return 'This sale is more than the offline limit for one sale'
  if (queued.count + 1 > (s.maxSales as number)) return 'This till has reached its limit of unsent sales. Reconnect first'
  if (queued.value + sale.total > (s.maxTotalValue as number)) return 'This till has reached its limit of unsent value. Reconnect first'
  return null
}

/** A request that got no answer at all (the connection dropped or the server is down), as opposed to one the server answered. */
export function isNetworkFailure(e: unknown): boolean {
  const x = e as { response?: unknown; code?: string; message?: string } | null
  return !!x && !x.response
}

export function localSlipNumber(deviceCode: string, counter: number): string {
  return `OFF-${deviceCode.toUpperCase()}-${String(counter).padStart(6, '0')}`
}
