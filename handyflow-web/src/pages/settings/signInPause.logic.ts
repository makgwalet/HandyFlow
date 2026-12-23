// src/pages/settings/signInPause.logic.ts
//
// A company's own sign-in pause: how many wrong passwords, and how many minutes to wait. The pause is always on and cannot be switched off; the numbers must stay inside the platform limits. Not set means the platform's own numbers apply.
export interface PauseView {
  own: { attempts: number; minutes: number } | null
  effectiveAttempts: number; effectiveMinutes: number; defaultAttempts: number; defaultMinutes: number; on: boolean
  history: { action: string; oldAttempts: number | null; oldMinutes: number | null; newAttempts: number | null; newMinutes: number | null; reason: string; at: string }[]
}
export const PAUSE_URL = "/api/v1/identity/signin-lockout"
export const MIN_ATTEMPTS = 3, MAX_ATTEMPTS = 10, MIN_MINUTES = 5, MAX_MINUTES = 1440

export function numbersProblem(attempts: string, minutes: string, reason: string): string | null {
  const a = Number(attempts.trim()), m = Number(minutes.trim())
  if (attempts.trim() === "" || !Number.isInteger(a) || a < MIN_ATTEMPTS || a > MAX_ATTEMPTS) return `Wrong passwords allowed: between ${MIN_ATTEMPTS} and ${MAX_ATTEMPTS}. The sign-in pause cannot be switched off.`
  if (minutes.trim() === "" || !Number.isInteger(m) || m < MIN_MINUTES || m > MAX_MINUTES) return `Minutes to wait: between ${MIN_MINUTES} and ${MAX_MINUTES}.`
  return reasonProblem(reason)
}
export const reasonProblem = (reason: string) => reason.trim().length < 5 ? "Give a reason, so it can be explained later." : null

export function summaryLine(v: PauseView): string {
  const who = v.own ? "This company's own numbers apply" : "The platform's numbers apply"
  return v.on ? `${who}: ${v.effectiveAttempts} wrong passwords pause sign-in for ${v.effectiveMinutes} minutes.` : `${who}: the sign-in pause is off.`
}

export function eventLine(e: PauseView["history"][number]): string {
  const num = (a: number | null, m: number | null) => a == null || m == null ? "the platform's numbers" : a === 0 ? "off" : `${a} wrong passwords, ${m} minutes`
  return `${e.action === "DEFAULTS" ? "Back to" : e.action === "FLOOR" ? "Brought inside the platform limits:" : "Set to"} ${e.action === "DEFAULTS" ? num(null, null) : num(e.newAttempts, e.newMinutes)} (was ${num(e.oldAttempts, e.oldMinutes)}): ${e.reason}`
}
