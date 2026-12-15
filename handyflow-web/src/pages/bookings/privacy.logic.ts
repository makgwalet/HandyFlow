// src/pages/bookings/privacy.logic.ts
//
// The small decisions behind the Privacy screen, kept out of the page so they can be tested.

export function lookupError(email: string, phone: string): string | null {
  const e = email.trim(), digits = phone.replace(/\D/g, "")
  if (!e && digits.length < 7) return "Enter the customer's email address or phone number."
  if (e && !/^[^\s@]+@[^\s@]+$/.test(e)) return "That email address does not look right."
  return null
}

/** One sentence for the result of a removal. */
export function removeMessage(removed: number, kept: number): string {
  const a = removed === 0 ? "No finished appointments had details to remove." : `Removed the personal details from ${removed} finished appointment${removed === 1 ? "" : "s"}.`
  const b = kept === 0 ? "" : ` ${kept} booking${kept === 1 ? " is" : "s are"} still waiting, confirmed or under way, so ${kept === 1 ? "it was" : "they were"} left. Remove again after ${kept === 1 ? "it is" : "they are"} finished.`
  return a + b
}

/** The retention box: empty means keep until removed; otherwise 6 to 120 whole months. Returns the value to send, or an error. */
export function retentionValue(text: string): { value: number | null } | { error: string } {
  const t = text.trim()
  if (!t) return { value: null }
  const n = Number(t)
  if (!Number.isInteger(n) || n < 6 || n > 120) return { error: "Choose a whole number of months from 6 to 120, or leave it empty." }
  return { value: n }
}

export function exportFileName(today: string): string {
  return `Customer data ${today}.json`
}

export function actionText(action: string): string {
  switch (action) {
    case "EXPORT": return "Downloaded their data"
    case "REMOVE": return "Removed their details"
    case "RETENTION": return "Removed old details (retention period)"
    default: return action
  }
}
