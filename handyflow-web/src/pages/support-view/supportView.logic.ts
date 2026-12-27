// src/pages/support-view/supportView.logic.ts
/** The code behind the #. It is never sent as a part of the address. */
export const codeIn = (hash: string): string | null => { const c = hash.replace(/^#/, ''); return /^[\w-]{40,100}$/.test(c) ? c : null }

/** "12:05", or null when the time is over. */
export function left(until: string, now: number): string | null {
  const s = Math.floor((new Date(until).getTime() - now) / 1000)
  return s <= 0 ? null : `${Math.floor(s / 60)}:${String(s % 60).padStart(2, '0')}`
}

const WORDS: Record<string, string> = { HEALTH: 'health records', PAYROLL: 'pay', IDENTITY: 'identity and bank numbers' }
export const hiddenWord = (kind: string) => WORDS[kind] ?? kind.toLowerCase()
export function hiddenWords(kinds: string[]): string {
  const w = kinds.map(hiddenWord)
  return w.length < 2 ? w.join('') : `${w.slice(0, -1).join(', ')} and ${w[w.length - 1]}`
}
