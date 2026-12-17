/** Rules for locking the till. The lock hides the screen and stops input; it does not end the sign-in. Unlocking asks for the password again. */

export const MAX_LOCK_MINUTES = 240
export const DEFAULT_LOCK_MINUTES = 10

/** Why the idle time cannot be saved, or null. 0 means never lock by itself. */
export function lockMinutesProblem(minutes: number): string | null {
  if (!Number.isFinite(minutes) || !Number.isInteger(minutes) || minutes < 0) return 'Use whole minutes, or 0 to turn the automatic lock off'
  if (minutes > MAX_LOCK_MINUTES) return `Use at most ${MAX_LOCK_MINUTES} minutes`
  return null
}

/** True once the till has been idle for `minutes` or more. 0 never expires. */
export function idleExpired(lastActivityMs: number, nowMs: number, minutes: number): boolean {
  if (!minutes || minutes <= 0) return false
  return nowMs - lastActivityMs >= minutes * 60_000
}

/** Counts wrong passwords at the lock screen and holds the till for a while after too many. The server has its own limits too. */
export class UnlockGuard {
  private fails = 0
  private until = 0
  constructor(private readonly maxFails = 5, private readonly holdMs = 30_000) {}
  /** Seconds left to wait, or 0 when an attempt is allowed. */
  waitSeconds(nowMs: number): number { return nowMs < this.until ? Math.ceil((this.until - nowMs) / 1000) : 0 }
  failed(nowMs: number): void { this.fails += 1; if (this.fails >= this.maxFails) { this.until = nowMs + this.holdMs; this.fails = 0 } }
  succeeded(): void { this.fails = 0; this.until = 0 }
}

/** A different person's sign-in must not unlock someone else's till: the account that answers has to be the one that locked it. */
export const sameUser = (lockedUserId: string, signedInUserId: string): boolean => !!lockedUserId && lockedUserId === signedInUserId
