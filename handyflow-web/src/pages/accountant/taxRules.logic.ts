export const RULE_KEY_LABEL: Record<string, string> = { DEADLINES: "Deadline rules", VAT_INVOICE: "VAT invoice rules" }

export function ruleStateText(state: string | undefined): string {
  return state === "APPROVED" ? "approved and in force" : "pending approval. A named tax practitioner has not yet approved a set."
}

/** Whether a rule set in this status can still be acted on, and by which kind of user. */
export function nextStep(status: string): "submit" | "decide" | null {
  return status === "DRAFT" ? "submit" : status === "SUBMITTED" ? "decide" : null
}
