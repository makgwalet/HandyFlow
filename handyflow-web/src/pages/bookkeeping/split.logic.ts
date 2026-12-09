// Booking one bank line over several accounts. Money is handled in whole cents so nothing drifts.
import { parseAmount } from "./opening.logic"

export type SplitPartInput = { accountId: string; amount: string; note: string }

export const emptyParts = (): SplitPartInput[] => [{ accountId: "", amount: "", note: "" }, { accountId: "", amount: "", note: "" }]

const cents = (raw: string): number | null => {
  const n = parseAmount(raw)
  return n == null ? null : Math.round(n * 100)
}

/** What is still to allocate, in rands (negative when too much). Unreadable amounts count as nothing. */
export function remaining(lineAmount: number, parts: SplitPartInput[]): number {
  const used = parts.reduce((t, p) => t + (cents(p.amount) ?? 0), 0)
  return (Math.round(lineAmount * 100) - used) / 100
}

/** The first thing wrong, in plain words, or null when the split can be booked. The server checks again. */
export function splitProblem(lineAmount: number, parts: SplitPartInput[]): string | null {
  if (parts.length < 2) return "A split needs at least two parts."
  for (let i = 0; i < parts.length; i++) {
    const p = parts[i], c = cents(p.amount)
    if (!p.accountId) return `Choose an account for part ${i + 1}.`
    if (c == null || c <= 0) return `Part ${i + 1} needs an amount above zero.`
  }
  const left = remaining(lineAmount, parts)
  if (left > 0) return `${left.toFixed(2)} is still to allocate.`
  if (left < 0) return `${(-left).toFixed(2)} too much has been allocated.`
  return null
}

export const splitBody = (parts: SplitPartInput[]) => ({
  parts: parts.map(p => ({ accountId: p.accountId, amount: (cents(p.amount) ?? 0) / 100, note: p.note.trim() || null })),
})

export const splitDoneMessage = (n: number) => `Booked over ${n} accounts and matched. Undo categorisation reverses all of it.`
