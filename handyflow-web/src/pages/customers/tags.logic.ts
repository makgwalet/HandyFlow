export interface TagOption { value: string; label: string; color: string }
export interface TagUse { tag: string; count: number }

/** Mirrors the server's TagRules: trimmed, lower case, spaces collapsed; null when empty, over 50 characters or with odd characters. */
export function cleanTag(input: string): string | null {
  const t = input.trim().toLowerCase().replace(/\s+/g, ' ')
  if (!t || t.length > 50) return null
  return /^[\p{L}\p{N} _&+#-]+$/u.test(t) ? t : null
}

/** The built-in tags first, then every other tag the account already uses (most used first), so one person's new tag is offered to everyone. */
export function mergeTagOptions(catalogue: TagOption[], used: TagUse[], fallbackColor: string): TagOption[] {
  const known = new Set(catalogue.map(t => t.value))
  const extra = used.filter(u => !known.has(u.tag)).map(u => ({ value: u.tag, label: u.tag, color: fallbackColor }))
  return [...catalogue, ...extra]
}

/** The tag to offer as "Create …" for what was typed, or null when it is invalid or already in the list. */
export function createCandidate(filter: string, options: TagOption[]): string | null {
  const t = cleanTag(filter)
  return t && !options.some(o => o.value === t) ? t : null
}
