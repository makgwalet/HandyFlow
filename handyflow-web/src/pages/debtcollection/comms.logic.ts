// Pure helpers for the case communications panel.

export const CHANNEL_LABEL: Record<string, string> = { SMS: "SMS", EMAIL: "Email", LETTER: "Letter", WHATSAPP: "WhatsApp" }
export const PURPOSE_LABEL: Record<string, string> = {
  REMINDER: "Reminder", DEMAND: "Demand", PTP_CONFIRMATION: "Promise to pay confirmation",
  PAYMENT_ACKNOWLEDGEMENT: "Payment acknowledgement", DISPUTE_RESPONSE: "Dispute response", OTHER: "Other",
}
export const STATUS_LABEL: Record<string, string> = {
  QUEUED: "Queued", SENT: "Sent", DELIVERED: "Delivered", FAILED: "Failed", BOUNCED: "Bounced",
  RETURNED: "Returned", BLOCKED: "Blocked", RECEIVED: "Received",
}

export interface SendForm { channel: string; purpose: string; templateCode: string; subject: string; body: string }

/** Why the message cannot be sent yet, or null. Either a template or your own text is needed; email also needs a subject when you write your own. */
export function sendProblem(f: SendForm): string | null {
  if (!f.channel) return "Choose how to send it."
  if (!f.purpose) return "Choose what the message is for."
  if (f.templateCode) return null
  if (f.body.trim().length === 0) return "Pick a template or write the message."
  if (f.channel === "EMAIL" && f.subject.trim().length === 0) return "An email needs a subject."
  return null
}

/** Plain-words result of a send, from the response the server returns (it returns 201 even when blocked or failed). */
export function outcomeMessage(r: { status?: string; blockedReason?: string; statusDetail?: string; suggestedAlternatives?: string[] }): { ok: boolean; text: string } {
  if (r.status === "BLOCKED") {
    const alt = (r.suggestedAlternatives ?? []).map(c => CHANNEL_LABEL[c] ?? c)
    return { ok: false, text: `Not sent: ${r.blockedReason ?? r.statusDetail ?? "blocked by policy"}.${alt.length ? ` You could use ${alt.join(" or ")} instead.` : ""}` }
  }
  if (r.status === "FAILED") return { ok: false, text: `Could not be sent${r.statusDetail ? `: ${r.statusDetail}` : ""}.` }
  return { ok: true, text: "Message accepted for sending." }
}
