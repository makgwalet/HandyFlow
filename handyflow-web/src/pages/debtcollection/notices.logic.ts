// Pure helpers for the legal notices panel.

export const TYPE_LABEL: Record<string, string> = { SECTION_129: "Section 129 notice", LETTER_OF_DEMAND: "Letter of demand", OTHER: "Other notice" }
export const METHOD_LABEL: Record<string, string> = { POST: "Post", REGISTERED_POST: "Registered post", COURIER: "Courier", HAND_DELIVERY: "Hand delivery" }
export const DELIVERY_LABEL: Record<string, string> = { PENDING: "Not yet delivered", DELIVERED: "Delivered", RETURNED_UNCOLLECTED: "Returned uncollected", FAILED: "Failed" }
export const REVIEW_LABEL: Record<string, string> = { NOT_REVIEWED: "Not reviewed", ACCEPTED: "Accepted by legal review", REJECTED: "Rejected by legal review" }
export const ADDRESS_SOURCES = ["Contract", "Debtor confirmed", "Credit bureau", "Other"]

export interface NoticeForm { noticeType: string; noticeVersion: string; addressUsed: string; dispatchMethod: string; dispatchedDate: string; trackingReference: string }

/** Why the notice cannot be recorded yet, or null. */
export function noticeProblem(f: NoticeForm): string | null {
  if (!f.noticeType) return "Choose the type of notice."
  if (f.noticeVersion.trim() === "") return "Say which version of the notice template was used."
  if (f.addressUsed.trim() === "") return "Enter the address the notice was sent to."
  if (f.dispatchMethod === "REGISTERED_POST" && f.trackingReference.trim() === "") return "Registered post needs its tracking number."
  return null
}

export function deliveryProblem(status: string, deliveredDate: string): string | null {
  if (!status) return "Choose what happened to the notice."
  if (status === "DELIVERED" && !deliveredDate) return "Enter the date it was delivered."
  return null
}

export function reviewProblem(outcome: string, note: string): string | null {
  if (!outcome) return "Choose accept or reject."
  if (note.trim() === "") return "Write a note explaining the decision."
  return null
}

export const canReview = (reviewStatus: string, deliveryStatus: string) => reviewStatus === "NOT_REVIEWED" && deliveryStatus !== "PENDING"
