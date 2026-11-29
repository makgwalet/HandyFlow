import { mappingProblem, type Mapping } from "./statementImport.logic"

/**
 * Remembers which column was which for a bank account's statement layout, so the next file from the same bank needs no
 * correcting (audit section 5: per-bank CSV profiles). It is a per-browser convenience, kept in the storage given, and
 * every read and write is guarded: a blocked or full storage just means nothing is remembered. A saved mapping is used
 * only when the new file has exactly the same headers, and only if it is still valid for them. Pure apart from the storage.
 */

export interface KeyValueStorage {
  getItem(key: string): string | null
  setItem(key: string, value: string): void
}

const PREFIX = "acc-import-profile:"

/** The file's headers, trimmed and lower-cased, as one string: two files from the same bank give the same signature. */
export function headerSignature(headers: string[]): string {
  return headers.map(h => h.trim().toLowerCase()).join("|")
}

function key(bankAccountId: string, headers: string[]): string {
  return `${PREFIX}${bankAccountId}:${headerSignature(headers)}`
}

const FIELDS: (keyof Mapping)[] = ["date", "description", "reference", "amount", "debit", "credit", "balance"]

/** The mapping saved for this bank account and these headers, or null when none is saved or it no longer fits. */
export function loadProfile(storage: KeyValueStorage | null, bankAccountId: string, headers: string[]): Mapping | null {
  if (!storage) return null
  try {
    const raw = storage.getItem(key(bankAccountId, headers))
    if (!raw) return null
    const parsed = JSON.parse(raw) as Record<string, unknown>
    const m = {} as Mapping
    for (const f of FIELDS) {
      const v = parsed[f]
      if (typeof v !== "number" || !Number.isInteger(v) || v < -1 || v >= headers.length) return null
      m[f] = v
    }
    return mappingProblem(m) === null ? m : null
  } catch {
    return null
  }
}

/** Saves the mapping that was used. Silent when the storage refuses. */
export function saveProfile(storage: KeyValueStorage | null, bankAccountId: string, headers: string[], mapping: Mapping): void {
  if (!storage || mappingProblem(mapping) !== null) return
  try {
    storage.setItem(key(bankAccountId, headers), JSON.stringify(mapping))
  } catch {
    /* blocked or full: nothing is remembered */
  }
}

/** The browser's local storage when it can be used at all, else null. */
export function browserStorage(): KeyValueStorage | null {
  try {
    return typeof window !== "undefined" && window.localStorage ? window.localStorage : null
  } catch {
    return null
  }
}
