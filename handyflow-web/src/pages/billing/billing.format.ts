// src/pages/billing/billing.format.ts — how amounts, dates and states read. Pure, so it is tested without a screen.
import type { ChipTone } from '../../components/ui/Chip'
import type { ChangeRequest, HistoryEvent, Meter, ModuleState, RemovalImpact, SoldModule, Standing, ModuleUsage } from './billing.api'

export const rand = (amount: string | number) => {
  const n = Number(amount)
  return `${n < 0 ? '-' : ''}R ${Math.abs(n).toLocaleString('en-ZA', { minimumFractionDigits: 2, maximumFractionDigits: 2 })}`
}

/** "1 March 2027". A date without a time is that day everywhere; a moment is shown in South African time, which is what the server bills in. */
export function dateText(d: string): string {
  const day = /^\d{4}-\d{2}-\d{2}$/.test(d)
  return new Date(day ? `${d}T12:00:00Z` : d).toLocaleDateString('en-ZA', { day: 'numeric', month: 'long', year: 'numeric', timeZone: day ? 'UTC' : 'Africa/Johannesburg' })
}

/** The last day before a day, for something that ends: a change that starts on 1 March ends the old thing on 28 February. */
export const dayBefore = (d: string) => new Date(Date.parse(`${d}T12:00:00Z`) - 86_400_000).toISOString().slice(0, 10)

export const plural = (n: number, one: string, many = `${one}s`) => `${n.toLocaleString('en-ZA')} ${n === 1 ? one : many}`

/** "GROWTH" as "Growth", for a tier the catalogue does not name. */
export const tierText = (code: string) => code.charAt(0) + code.slice(1).toLowerCase()

const ACCOUNT: Record<string, [string, ChipTone]> = {
  PILOT: ['On trial', 'info'], ACTIVE: ['Active', 'ok'], PAST_DUE: ['Payment overdue', 'warn'], SUSPENDED: ['On hold', 'bad'], CANCELLED: ['Cancelled', 'neutral'],
}
export const accountStatus = (s: string): [string, ChipTone] => ACCOUNT[s] ?? [tierText(s), 'neutral']

export const STATES: Record<ModuleState, [string, ChipTone]> = {
  SUBSCRIBED: ['Subscribed', 'ok'], ON_TRIAL: ['On trial', 'info'], AVAILABLE: ['Available', 'neutral'], HIGHER_TIER: ['Needs a higher plan', 'warn'],
  SETUP: ['Waiting for set-up', 'warn'], CANCELLED: ['Cancelled', 'neutral'], INCLUDED: ['Included', 'ok'],
}

/** Whether the company has the module and may take it away. */
export const isHeld = (s: Standing | undefined) => !!s && ['SUBSCRIBED', 'ON_TRIAL', 'SETUP'].includes(s.state)

/** The sentence beside the state: dates, never a countdown. */
export function stateNote(s: Standing): string | null {
  if (s.state === 'CANCELLED') return s.endsAt ? (s.open ? `Ends on ${dateText(s.endsAt)}. Your records are kept.` : `Ended on ${dateText(s.endsAt)}. Your records are kept.`) : 'Your records are kept.'
  const parts = [s.trialEndsAt ? `Free until ${dateText(s.trialEndsAt)}` : null, s.state === 'SETUP' ? 'nothing has been entered yet' : null].filter(Boolean)
  if (parts.length) { const t = parts.join('; '); return t.charAt(0).toUpperCase() + t.slice(1) }
  if (isHeld(s) && !s.charged) return 'Came with your earlier plan. Not charged.'
  return null
}

/** A price change the company was told about. */
export const priceNote = (s: Standing): string | null => s.nextPrice && s.nextPriceFrom ? `From ${dateText(s.nextPriceFrom)}: ${rand(s.nextPrice.incVat)} a month incl. VAT (${rand(s.nextPrice.exVat)} excl. VAT).` : null

/** The stored source of a discount in words. */
export function discountText(source: string | null): string | null {
  if (!source) return null
  if (source.startsWith('VOLUME:')) return `Volume discount for ${source.slice(7)}`
  if (source.startsWith('PARTNERSHIP:')) return `Partner discount, ${source.slice(12)}`
  if (source.startsWith('CODE:')) return `Discount code ${source.slice(5)}`
  return 'Discount'
}

/** One line of the history in words. {@code name} gives a module's name. */
export function eventText(e: HistoryEvent, name: (key: string) => string): string {
  const what = !e.moduleKey || e.moduleKey === 'platform' ? 'the HandyFlow plan' : name(e.moduleKey)
  const tier = e.after?.tier ? tierText(e.after.tier) : null
  const upper = (s: string) => s.charAt(0).toUpperCase() + s.slice(1)
  switch (e.kind) {
    case 'ADD_MODULE': return `Added ${what}`
    case 'REMOVE_MODULE': return `Removed ${what}`
    case 'CHANGE_TIER': case 'CHANGE_PLAN': return `Changed ${what}${tier ? ` to ${tier}` : ''}`
    case 'CHANGE_PERIOD': return `Changed how often ${what} is charged`
    case 'CHANGE_UNDONE': return `Took back a change to ${what}`
    case 'CHANGE_STARTED': return `A change to ${what} started`
    case 'PRICE_CHANGE_ANNOUNCED': return `HandyFlow announced a new price for ${what}${e.after?.effectiveOn ? ` from ${dateText(e.after.effectiveOn)}` : ''}`
    case 'PRICE_CHANGE_WITHDRAWN': return `The price of ${what} stays the same after all`
    case 'REMOVAL_REASON': return `Said why ${what} was removed`
    default: return upper(e.kind.replace(/_/g, ' ').toLowerCase()) + (e.moduleKey ? `: ${what}` : '')
  }
}

// ── Marketplace, changes, removal and usage ──

export interface Filters { q: string; category: string; audience: string; state: string }

/** Pure, so the filter rules are tested without a screen. */
export function matches(m: SoldModule, s: Standing | undefined, f: Filters): boolean {
  const words = f.q.trim().toLowerCase()
  return (!words || [m.name, m.shortName, m.summary, m.description].some(t => t?.toLowerCase().includes(words)))
    && (!f.category || m.category === f.category) && (!f.audience || m.audience === f.audience) && (!f.state || s?.state === f.state)
}

/** Only what the server knows, taken from the address; anything else is left out. */
export function changeFrom(p: URLSearchParams): ChangeRequest | null {
  const get = (k: string) => p.get(k) || undefined, kind = get('kind'), module = get('module'), period = get('period')
  if (kind === 'ADD_MODULE' && module) return { kind, moduleKey: module, tier: get('tier'), discountCode: get('code') }
  if (kind === 'CHANGE_TIER' && module && get('tier')) return { kind, moduleKey: module, tier: get('tier'), period }
  if (kind === 'CHANGE_PLAN' && get('plan')) return { kind, plan: get('plan'), period }
  if (kind === 'CHANGE_PERIOD' && period) return { kind, moduleKey: module, period }
  return null
}

/** What the removal touches, in plain sentences. Not known is said as not known. */
export function impactLines(i: RemovalImpact, name: string): string[] {
  const of = (g: 'RECORDS' | 'RECURRING' | 'FILES') => i.counts.filter(c => c.group === g && c.count > 0).map(c => `${c.count.toLocaleString('en-ZA')} ${c.label}`).join(', ')
  const records = of('RECORDS'), recurring = of('RECURRING'), files = of('FILES'), needing = i.linked.filter(l => l.needsIt), others = i.linked.filter(l => !l.needsIt)
  return [
    i.people === 0 ? `Nobody has a role with rights in ${name}.` : `${plural(i.people, 'person', 'people')} will no longer be able to open it.`,
    i.affectedRecords === null ? 'We could not count your records just now. Whatever is there is kept.' : records ? `Kept, but closed: ${records}.` : `Nothing has been entered in ${name} yet.`,
    ...(recurring ? [`Stops repeating by itself: ${recurring}.`] : []),
    ...(files ? [`Files that are kept: ${files}.`] : []),
    ...(needing.length ? [`Needs ${name} to work: ${needing.map(l => l.name).join(', ')}.`] : []),
    ...(others.length ? [`No longer gets anything from ${name}: ${others.map(l => l.name).join(', ')}.`] : []),
  ]
}

/** This month and the five before it, as YYYY-MM in South African time. */
export function lastMonths(now: Date, count = 6): string[] {
  const [y, m] = now.toLocaleDateString('en-CA', { timeZone: 'Africa/Johannesburg' }).split('-').map(Number)
  return Array.from({ length: count }, (_, i) => new Date(Date.UTC(y, m - 1 - i, 1)).toISOString().slice(0, 7))
}

/** What to say below the bar. */
/** What the number of a module means for the invoice, in the order a person asks it. */
export function moduleUsageNotes(u: ModuleUsage): string[] {
  if (u.used === null) return ['We could not count this just now. Please look again later.']
  if (!u.tierName) return ['Shown for information. Nothing is charged for it.']
  const out: string[] = [u.included === null ? `No limit in ${u.tierName}.` : `${u.tierName} includes ${u.included.toLocaleString('en-ZA')}.`]
  if (u.extra && u.included !== null) out.push(`${plural(u.used - u.included, 'extra one', 'extra ones')}: ${rand(u.extra.incVat)} a month incl. VAT if it is the same at the end of the month.`)
  else if (u.unitPrice) out.push(`One more than that costs ${rand(u.unitPrice.incVat)} a month incl. VAT.`)
  else if (u.included !== null && u.used >= u.included) out.push('You can go on working. If you need more, look at the next tier.')
  return out
}

export function meterNote(m: Meter, current: boolean): string {
  if (m.used === null) return m.key === 'SEATS' ? 'We only know how many people there are now.' : m.key === 'ACTIVE_WORKERS' ? 'No count was recorded for this month. Nothing is charged for it.' : 'We do not measure this yet. Nothing is charged for it.'
  const parts: string[] = []
  if (m.level === 'AT_LIMIT') parts.push('You have reached the limit of your plan.')
  if (current && m.forecast !== null) parts.push(m.limit !== null && m.forecast > m.limit && m.used < m.limit ? `At this pace you will reach ${m.forecast.toLocaleString('en-ZA')} by the end of the month, above your limit.` : `At this pace you will reach ${m.forecast.toLocaleString('en-ZA')} by the end of the month.`)
  if (m.limit === null) parts.push('No limit on your plan.')
  return parts.join(' ')
}
