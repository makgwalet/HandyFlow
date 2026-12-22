// src/pages/settings/signInPause.logic.ts
//
// A company's own sign-in pause: how many wrong passwords, and how many minutes to wait. 0 wrong passwords means off. Not set means the server's setting applies.
export interface PauseView {
  own: { attempts: number; minutes: number } | null
  effectiveAttempts: number; effectiveMinutes: number; defaultAttempts: number; defaultMinutes: number; on: boolean
  history: { action: string; oldAttempts: number | null; oldMinutes: number | null; newAttempts: number | null; newMinutes: number | null; reason: string; at: string }[]
}
export const PAUSE_URL = "/api/v1/identity/signin-lockout"
export const MIN_ATTEMPTS = 3, MAX_ATTEMPTS = 50, MAX_MINUTES = 1440

export function numbersProblem(attempts: string, minutes: string, reason: string): string | null {
  const a = Number(attempts.trim()), m = Number(minutes.trim())
  if (attempts.trim() === "" || !Number.isInteger(a) || (a !== 0 && (a < MIN_ATTEMPTS || a > MAX_ATTEMPTS))) return `Wrong passwords allowed: 0 (off) or between ${MIN_ATTEMPTS} and ${MAX_ATTEMPTS}.`
  if (minutes.trim() === "" || !Number.isInteger(m) || m < 1 || m > MAX_MINUTES) return `Minutes to wait: between 1 and ${MAX_MINUTES}.`
  return reasonProblem(reason)
}
export const reasonProblem = (reason: string) => reason.trim().length < 5 ? "Give a reason, so it can be explained later." : null

export function summaryLine(v: PauseView): string {
  const who = v.own ? "This company's own numbers apply" : "The server's setting applies"
  return v.on ? `${who}: ${v.effectiveAttempts} wrong passwords pause sign-in for ${v.effectiveMinutes} minutes.` : `${who}: the sign-in pause is off.`
}

export function eventLine(e: PauseView["history"][number]): string {
  const num = (a: number | null, m: number | null) => a == null || m == null ? "the server's setting" : a === 0 ? "off" : `${a} wrong passwords, ${m} minutes`
  return `${e.action === "DEFAULTS" ? "Back to" : "Set to"} ${e.action === "DEFAULTS" ? num(null, null) : num(e.newAttempts, e.newMinutes)} (was ${num(e.oldAttempts, e.oldMinutes)}): ${e.reason}`
}
