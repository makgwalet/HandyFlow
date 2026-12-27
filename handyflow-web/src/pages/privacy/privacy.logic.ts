// src/pages/privacy/privacy.logic.ts
import type { Kind, Visit } from './privacy.api'

const TZ = 'Africa/Johannesburg'
export const when = (d: string) => new Date(d).toLocaleString('en-ZA', { day: 'numeric', month: 'short', year: 'numeric', hour: '2-digit', minute: '2-digit', timeZone: TZ })
export const day = (d: string) => new Date(d).toLocaleDateString('en-ZA', { day: 'numeric', month: 'long', year: 'numeric', timeZone: TZ })
export const size = (b: number) => b < 1024 * 1024 ? `${Math.max(1, Math.round(b / 1024))} KB` : `${(b / 1024 / 1024).toFixed(1)} MB`

export const KINDS: { kind: Kind; title: string; what: string }[] = [
  { kind: 'HEALTH', title: 'Health records', what: 'Patients, visits, results, sick leave and injuries' },
  { kind: 'PAYROLL', title: 'Pay', what: 'Salaries, payslips and pay runs' },
  { kind: 'IDENTITY', title: 'Identity and bank numbers', what: 'ID, passport, tax and account numbers' },
]
export const HOURS = [{ value: '1', label: '1 hour' }, { value: '4', label: '4 hours' }, { value: '24', label: '1 day' }, { value: '72', label: '3 days' }, { value: '168', label: '7 days' }]

export const part = (m: string) => m === 'core' ? 'company, people and settings' : m.replace(/[-_]/g, ' ')

/** What a session did, in one line. */
export function did(v: Visit): string {
  const seen = v.looks.filter(l => !l.refused), n = seen.reduce((s, l) => s + l.times, 0), no = v.looks.length - seen.length
  if (v.looks.length === 0) return v.open ? 'Nothing opened yet' : 'Nothing was opened, or it was before HandyFlow kept this list'
  return `${n} ${n === 1 ? 'look' : 'looks'} at ${seen.length} ${seen.length === 1 ? 'address' : 'addresses'}${no > 0 ? `, ${no} refused` : ''}`
}
