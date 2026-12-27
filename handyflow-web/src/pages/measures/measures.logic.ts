// src/pages/measures/measures.logic.ts — words for figures. The server sends text with the right number of decimals; nothing is worked out again here except a comparison.
import type { Definition, Figure, Frequency, Person, Pick, Report, Shown, Unit } from './measures.api'

const TZ = 'Africa/Johannesburg'
const number = (v: string | number, decimals: number) => Number(v).toLocaleString('en-ZA', { minimumFractionDigits: decimals, maximumFractionDigits: decimals })
const minus = (v: string, words: string) => Number(v) < 0 ? `−${words}` : words
const plainly = (v: string) => v.replace(/^-/, '')

/** "R 1 234,50", "3", "12,5 days". */
export function say(unit: Unit, v: string): string {
  switch (unit) {
    case 'MONEY': return minus(v, `R ${number(plainly(v), 2)}`)
    case 'RAND_A_LITRE': return minus(v, `R ${number(plainly(v), 2)} a litre`)
    case 'PERCENT': return `${number(v, 1)}%`
    case 'DAYS': return `${number(v, Number(v) % 1 === 0 ? 0 : 1)} ${Number(v) === 1 ? 'day' : 'days'}`
    case 'LITRES': return `${number(v, Number(v) % 1 === 0 ? 0 : 1)} litres`
    case 'COUNT': return number(v, 0)
  }
}
export const UNITS: Record<Unit, string> = { COUNT: 'Number', MONEY: 'Rand', PERCENT: 'Per cent', DAYS: 'Days', LITRES: 'Litres', RAND_A_LITRE: 'Rand a litre' }

export function cell(shown: Shown, v: string | null | undefined): string {
  if (v === null || v === undefined || v === '') return '–'
  switch (shown) {
    case 'MONEY': return minus(v, `R ${number(plainly(v), 2)}`)
    case 'NUMBER': return Number(v).toLocaleString('en-ZA', { maximumFractionDigits: 3 })
    case 'PERCENT': return `${number(v, 1)}%`
    case 'DAY': return day(v)
    case 'MOMENT': return when(v)
    case 'TEXT': return v
  }
}
export const isNumber = (s: Shown) => s === 'MONEY' || s === 'NUMBER' || s === 'PERCENT'
/** A day without a time is that day everywhere, so it is not moved to a time zone. */
export const day = (d: string) => new Date(`${d.slice(0, 10)}T12:00:00Z`).toLocaleDateString('en-ZA', { day: 'numeric', month: 'short', year: 'numeric', timeZone: 'UTC' })
export const when = (d: string) => new Date(d).toLocaleString('en-ZA', { day: 'numeric', month: 'short', year: 'numeric', hour: '2-digit', minute: '2-digit', timeZone: TZ })

export interface Change { words: string; tone: 'ok' | 'bad' | 'neutral' }

/** Against the plan when there is one, else against the period before. Null when there is nothing to compare with. */
export function change(d: PickOf<Definition, 'unit' | 'good'>, f: Figure): Change | null {
  if (f.state !== 'VALUE' || f.value === null) return null
  const against = f.target ?? f.previous
  if (against === null) return null
  const now = Number(f.value), then = Number(against), more = now - then
  const what = f.target !== null ? `the plan of ${say(d.unit, against)}` : f.comparison ?? 'the period before'
  if (more === 0) return { words: `The same as ${what}`, tone: 'neutral' }
  const tone = d.good === 'NEITHER' ? 'neutral' : (d.good === 'MORE') === more > 0 ? 'ok' : 'bad'
  // A percentage of zero, or from a loss to a profit, says nothing. Then the difference itself is given.
  const size = d.unit === 'PERCENT' ? `${number(Math.abs(more), 1)} points` : then > 0 && now >= 0 ? `${number(Math.abs(more) / then * 100, 0)}%` : say(d.unit, String(Math.abs(more)))
  return { words: `${size} ${more > 0 ? 'more' : 'less'} than ${what}`, tone }
}
type PickOf<T, K extends keyof T> = { [P in K]: T[P] }

/** The address of the page of a measure, with the same period and branch. */
export function pageOf(key: string, p: Pick): string {
  const s = new URLSearchParams(Object.entries(p).filter((e): e is [string, string] => !!e[1])).toString()
  return `/measures/${key}${s ? `?${s}` : ''}`
}

export const KINDS: Record<Definition['kind'], string> = { OPERATIONAL: 'Daily work', FINANCIAL: 'Money', MANAGEMENT: 'Management', COMPLIANCE: 'Compliance' }
export const MODULES: Record<string, string> = { fuel: 'Fuel', hr: 'HR', invoicing: 'Invoicing', accounting: 'Accounting' }
export const DAYS = ['Monday', 'Tuesday', 'Wednesday', 'Thursday', 'Friday', 'Saturday', 'Sunday']
export const often = (f: Frequency, d: number) => f === 'DAILY' ? 'Every day' : f === 'WEEKLY' ? `Every ${DAYS[d - 1]}` : `On day ${d} of each month`
export const result = (p: PickOf<Person, 'lastResult'>) => ({ SENT: 'Sent last time', NO_RIGHT: 'Not sent: may not see this now', NOT_ACTIVE: 'Not sent: cannot sign in now', NOT_ON_PLAN: 'Not sent: the application is not open' })[p.lastResult ?? 'SENT']
export const STATES: Record<Report['state'], ['ok' | 'warn' | 'bad' | 'info' | 'neutral', string]> = { WAITING: ['info', 'In the queue'], RUNNING: ['info', 'Being made'], READY: ['ok', 'Ready'], REFUSED: ['warn', 'Not made'], FAILED: ['bad', 'Failed'], EXPIRED: ['neutral', 'Removed after seven days'] }
export const size = (n: number) => n < 1_000_000 ? `${Math.max(1, Math.round(n / 1000))} kB` : `${number(n / 1_000_000, 1)} MB`
export const busy = (list: Report[] | undefined) => !!list?.some(r => r.state === 'WAITING' || r.state === 'RUNNING')

/** One place up or down, for the buttons that arrange a home page. */
export function move(list: string[], at: number, by: -1 | 1): string[] {
  const to = at + by
  if (to < 0 || to >= list.length) return list
  const next = [...list]
  ;[next[at], next[to]] = [next[to], next[at]]
  return next
}
