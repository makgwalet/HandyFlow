/**
 * The reason a supervisor must give to override attendance (dismiss a no-show, force-close overtime, force-close a session).
 * The server refuses anything shorter than this once trimmed (OverrideReasonRules.MIN_LENGTH); the screens say so before the
 * button works, so nobody finds out from an error. Pulling a guard from a site is a different action and keeps its own rule.
 */
export const OVERRIDE_REASON_MIN = 10

export function overrideReasonOk(reason: string): boolean {
  return reason.trim().length >= OVERRIDE_REASON_MIN
}

/** What the screen shows under the box while the reason is too short; null once it is enough. */
export function overrideReasonHint(reason: string): string | null {
  const have = reason.trim().length
  if (have >= OVERRIDE_REASON_MIN) return null
  return `At least ${OVERRIDE_REASON_MIN} characters, so it can be understood later (${have} so far).`
}

/** Actions on the shift screen that are overrides. "pull" and "cancel" are not, and need only a non-blank reason. */
export function actionNeedsOverrideReason(action: string): boolean {
  return action === "dismiss-no-show" || action === "close-overtime"
}
