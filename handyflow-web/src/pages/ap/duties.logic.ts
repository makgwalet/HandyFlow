// Who may act next on a bill or a payment batch, in words.

export interface NextStep { action: "APPROVE" | "CORRECT" | "AGREE_CANCEL" | "PAY" | "RELEASE" | "CONFIRM" | "NONE"; people: string[]; you: boolean; exception: boolean; problem: string | null }
export interface BillEvent { event: string; actorName: string | null; changes: Record<string, [string | null, string | null]>; reason: string | null; at: string }
export interface PaymentChecks { on: boolean; everyone: boolean; suppliersWithoutDetails: string[]; suppliersToCheck: string[]; approvers: number; payers: number }

const DOES: Record<NextStep["action"], string> = { APPROVE: "approve this bill", CORRECT: "correct this bill", AGREE_CANCEL: "agree to cancel this bill", PAY: "pay this bill", RELEASE: "release this batch", CONFIRM: "confirm that this batch is paid", NONE: "" }

/** "Ann or Ben", and not more than three names. */
export function names(people: string[]): string {
  const shown = people.slice(0, 3), more = people.length - shown.length
  if (more > 0) return `${shown.join(", ")} or ${more} more`
  return shown.length < 2 ? shown.join("") : `${shown.slice(0, -1).join(", ")} or ${shown[shown.length - 1]}`
}

export function nextText(n: NextStep): string {
  if (n.action === "NONE") return ""
  if (n.people.length === 0) return `Nobody in your company has the right to ${DOES[n.action]}. Give somebody the right under Settings, Roles.`
  if (n.you && n.exception) return `You can ${DOES[n.action]}, because nobody else can. It is kept on record that one person did both.`
  if (n.you) return `You can ${DOES[n.action]}.`
  return `${names(n.people)} can ${DOES[n.action]}. You cannot: you did an earlier step, or you do not have the right.`
}
