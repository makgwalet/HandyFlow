// src/pages/settings/registry.logic.ts — what a person types against what the server keeps, and how a value is said in words. No React.
import type { Change, Definitions, From, Raw, Section, Setting, Unit, Value } from './registry.api'

/** What a box holds: text, a tick, or a list of ticks. */
export type Input = string | boolean | string[]
/** A change that is not saved yet. `restored` is only for showing what it was. */
export type Draft = { input: Input } | { reset: true } | { restore: number; restored: Raw }
export type Drafts = Record<string, Draft>

/** The box of a setting on the page. */
export const fieldId = (key: string) => `setting-${key}`

export function toInput(s: Setting, v: Raw): Input {
  if (s.type === 'YES_NO') return v === true
  if (s.type === 'CHOICES') return Array.isArray(v) ? v.map(String) : []
  if (s.sensitive) return ''
  return v == null ? '' : Array.isArray(v) ? v.join(', ') : String(v)
}

/** Null is empty. A list of numbers is written with commas; what is no number goes to the server as it is, which says what is wrong. */
export function toRaw(s: Setting, input: Input): Raw {
  if (typeof input !== 'string') return input
  const t = input.trim()
  if (s.type === 'WHOLE_LIST') return t.split(/[\s,;]+/).filter(Boolean) as string[]
  return t === '' ? null : t
}

const plain = (s: Setting, i: Input) => {
  const r = toRaw(s, i)
  if (typeof r === 'string' && ['WHOLE', 'DECIMAL', 'MONEY', 'PERCENT'].includes(s.type)) { const n = Number(r.replace(',', '.').replace(/ /g, '')); return Number.isNaN(n) ? r : String(n) }
  return JSON.stringify(Array.isArray(r) && s.type === 'CHOICES' ? [...r].sort() : r)
}

/** Typing back what was there is no change. */
export function isChange(s: Setting, v: Value, input: Input) {
  if (s.sensitive) return typeof input === 'string' && input.trim() !== ''
  return plain(s, input) !== plain(s, toInput(s, v.value))
}

/** Said when leaving the box. The server checks everything again, and more. */
export function problemOf(s: Setting, input: Input): string | null {
  if (typeof input !== 'string') return null
  const t = input.trim()
  if (!t) return s.required ? s.type === 'CHOICE' ? 'Choose one.' : 'Fill this in.' : null
  if (['WHOLE', 'DECIMAL', 'MONEY', 'PERCENT'].includes(s.type)) {
    if (!/^-?[0-9 ]+([.,][0-9]+)?$/.test(t)) return 'Enter a number.'
    const n = Number(t.replace(/ /g, '').replace(',', '.'))
    if (s.type === 'WHOLE' && !Number.isInteger(n)) return 'Enter a whole number.'
    const low = s.least != null && n < Number(s.least), high = s.most != null && n > Number(s.most)
    if (low || high) return s.least != null && s.most != null ? `Enter a number from ${s.least} to ${s.most}.` : low ? `Enter ${s.least} or more.` : `Enter ${s.most} or less.`
  }
  if (s.type === 'WHOLE_LIST' && !/^[0-9\s,;]+$/.test(t)) return 'Write whole numbers with commas, for example 1, 3, 7.'
  if (s.type === 'EMAIL' && !/^[^\s@]+@[^\s@]+\.[^\s@]+$/.test(t)) return 'Enter an email address, for example accounts@company.co.za.'
  if (['TEXT', 'LONG_TEXT', 'PHONE', 'EMAIL'].includes(s.type) && s.most != null && t.length > Number(s.most)) return `Use at most ${s.most} characters.`
  return null
}

/** For the review and the history. */
export function inWords(s: Setting, v: Raw): string {
  if (s.type === 'YES_NO') return v === true ? 'Yes' : 'No'
  if (v == null || v === '' || Array.isArray(v) && v.length === 0) return 'Empty'
  const name = (x: unknown) => s.choices.find(c => c.value === String(x))?.label ?? String(x)
  if (Array.isArray(v)) return v.map(name).join(', ')
  if (s.type === 'MONEY' && !Number.isNaN(Number(v))) return `R ${Number(v).toLocaleString('en-ZA', { minimumFractionDigits: 2, maximumFractionDigits: 2 })}`
  if (s.type === 'PERCENT') return `${v}%`
  return s.unit ? `${v} ${s.unit}` : name(v)
}

export const fromWords = (f: From) => f.place === 'STANDARD' ? "HandyFlow's standard" : f.place === 'COMPANY' ? 'the company' : f.name ?? 'a branch'

/** What the setting will be. */
export function after(s: Setting, v: Value, d: Draft): Raw {
  return 'reset' in d ? v.without : 'restore' in d ? d.restored : s.sensitive ? 'a new value' : toRaw(s, d.input)
}

export function toChange(s: Setting, v: Value, d: Draft): Change {
  return 'reset' in d ? { key: s.key, reset: true, version: v.version } : 'restore' in d ? { key: s.key, restore: d.restore, version: v.version } : { key: s.key, value: toRaw(s, d.input), version: v.version }
}

/** Company, then legal entities, then the branches as a tree. A unit whose parent this person cannot see stands at the top. */
export function places(d: Definitions): { value: string; label: string }[] {
  const out = [{ value: 'COMPANY', label: 'Whole company' }, ...d.entities.map(e => ({ value: `ENTITY:${e.id}`, label: e.name }))]
  const seen = new Set<string>(), known = new Set(d.units.map(u => u.id))
  const walk = (u: Unit, depth: number) => {
    if (seen.has(u.id)) return
    seen.add(u.id)
    out.push({ value: `UNIT:${u.id}`, label: `${'\u00a0\u00a0\u00a0'.repeat(depth)}${u.name}` })
    d.units.filter(c => c.parentId === u.id).forEach(c => walk(c, depth + 1))
  }
  d.units.filter(u => !u.parentId || !known.has(u.parentId)).forEach(u => walk(u, 0))
  return out
}

/** Cards in which every word is found, with only the settings that match, unless the card itself does. */
export function search(sections: Section[], q: string): Section[] {
  const words = q.toLowerCase().split(/\s+/).filter(Boolean), has = (...t: (string | null)[]) => { const all = t.join(' ').toLowerCase(); return words.every(w => all.includes(w)) }
  return sections.map(s => ({ ...s, cards: s.cards.flatMap(c => {
    if (has(s.title, c.title, c.help)) return [c]
    const found = c.settings.filter(x => has(s.title, c.title, x.label, x.help, x.choices.map(o => o.label).join(' ')))
    return found.length ? [{ ...c, settings: found }] : []
  }) })).filter(s => s.cards.length > 0)
}
