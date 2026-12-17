/** Rand amounts. Works in cents inside, so 0.1 + 0.2 never shows as 0.30000000000000004. */
export const toCents = (n: number): number => Math.round((Number(n) + Number.EPSILON) * 100)
export const fromCents = (c: number): number => c / 100
export const round2 = (n: number): number => fromCents(toCents(n))

/** "R 1 234.50": a space for thousands, a point for cents. */
export function rand(n: number | string | null | undefined): string {
  const v = Number(n ?? 0)
  const neg = v < 0
  const [whole, cents] = Math.abs(round2(v)).toFixed(2).split('.')
  return `${neg ? '-' : ''}R ${whole.replace(/\B(?=(\d{3})+(?!\d))/g, ' ')}.${cents}`
}

/** Typed money: digits with a point; commas are refused (a comma could be a thousands mark or a decimal comma, and guessing loses money). Null when not a valid amount. */
export function parseAmount(text: string): number | null {
  const t = text.replace(/\s+/g, '')
  if (!/^\d+(\.\d{1,2})?$/.test(t)) return null
  return Number(t)
}
