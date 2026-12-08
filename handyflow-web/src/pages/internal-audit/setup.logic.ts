// Guided setup and usage meters: wording and input checks. The server decides.

export interface SetupStep { key: string; title: string; why: string; section: string; required: boolean; done: boolean; detail: string }
export interface SetupProgress { required: number; requiredDone: number; optional: number; optionalDone: number; percent: number; nextKey: string | null }
export interface SetupView { steps: SetupStep[]; progress: SetupProgress }
export interface Meter { key: string; label: string; used: number; softLimit: number | null; status: string }
export interface UsageView { meters: Meter[]; note: string }

export const setupComplete = (p: SetupProgress) => p.requiredDone >= p.required
export const progressLine = (p: SetupProgress) => `${p.requiredDone} of ${p.required} required steps done`
export const nextStep = (v: SetupView) => v.steps.find(s => s.key === v.progress.nextKey) ?? null

const STATUS_LABEL: Record<string, string> = { NO_LIMIT: "No limit", OK: "Within limit", NEAR: "Near the limit", OVER: "Over the limit" }
export const meterStatusLabel = (s: string) => STATUS_LABEL[s] ?? s
export const meterNeedsAttention = (s: string) => s === "NEAR" || s === "OVER"
export const meterPct = (m: Meter) => (m.softLimit ? Math.min(100, Math.round((m.used / m.softLimit) * 100)) : 0)

/** Null when the text is a whole number from 1 to 1,000,000; empty is allowed because it clears the limit. */
export const limitInputProblem = (text: string): string | null => {
  const t = text.trim()
  if (t === "") return null
  if (!/^\d+$/.test(t)) return "Enter a whole number."
  const n = Number(t)
  return n < 1 || n > 1_000_000 ? "A limit is 1 to 1,000,000." : null
}
