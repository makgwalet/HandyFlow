// Posting a journal when the business keeps preparer and poster apart (Bookkeeping audit B4).
export const MIN_SELF_POST_REASON = 10

/** The server asks for a reason when the person who prepared a journal posts it and the business has the switch on. */
export const needsSelfPostReason = (e: unknown): boolean => (e as any)?.response?.data?.errorCode === "SELF_POST_NEEDS_REASON"

export const selfPostReasonProblem = (reason: string): string | null =>
  reason.trim().length >= MIN_SELF_POST_REASON ? null : `Say why in at least ${MIN_SELF_POST_REASON} characters, or ask someone else to post it.`

export const selfPostBody = (reason: string) => ({ reason: reason.trim() })
