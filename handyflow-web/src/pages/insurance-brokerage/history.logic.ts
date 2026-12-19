// Wording for the change history. The server decides what is recorded; this only labels it.
export const ACTION_WORDS: Record<string, string> = {
  QUOTE_CREATED: "Quote created", UPDATED: "Details changed", BOUND: "Bound", ACTIVATED: "Activated", LAPSED: "Lapsed", REINSTATED: "Reinstated",
  CANCELLED: "Cancelled", RENEWED: "Renewed", RENEWED_AS: "Renewed as a new term", ISSUED: "Invoice issued", PAYMENT_RECORDED: "Payment recorded",
  CREATED: "Created", DEACTIVATED: "Deactivated", REACTIVATED: "Reactivated", ENDED: "Ended", CLAWBACK_RECORDED: "Clawback recorded", WITHDRAWN: "Withdrawn", CLOSED: "Closed",
}

/** A readable label for an action code; an unknown code is shown as plain words rather than hidden. */
export function actionLabel(code: string): string {
  if (ACTION_WORDS[code]) return ACTION_WORDS[code]
  const t = code.toLowerCase().replace(/_/g, " ")
  return t.charAt(0).toUpperCase() + t.slice(1)
}

/** Who did it: a name, or "The system" when no person was behind it (a scheduled job). */
export function actorLabel(name: string | null | undefined): string {
  return name && name.trim() ? name.trim() : "The system"
}
