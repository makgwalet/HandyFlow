// SMS payment reminders: a switch, whether a provider is set up, and the recent texts.
export interface SmsView { enabled: boolean; providerLive: boolean }
export interface SmsItem { id: string; to: string; body: string; status: string; attempts: number; lastError: string | null; createdAt: string }

export function readView(d: unknown): SmsView | null {
  if (!d || typeof d !== "object") return null
  const o = d as Record<string, unknown>
  return typeof o.enabled === "boolean" ? { enabled: o.enabled, providerLive: o.providerLive === true } : null
}

export function readItems(d: unknown): SmsItem[] {
  if (!Array.isArray(d)) return []
  return d.filter((i): i is Record<string, unknown> => !!i && typeof i === "object" && typeof (i as Record<string, unknown>).id === "string")
    .map(i => ({ id: String(i.id), to: String(i.to ?? ""), body: String(i.body ?? ""), status: String(i.status ?? ""),
      attempts: typeof i.attempts === "number" ? i.attempts : 0, lastError: typeof i.lastError === "string" ? i.lastError : null, createdAt: String(i.createdAt ?? "") }))
}

export const STATUS_LABEL: Record<string, string> = { PENDING: "Waiting to send", SENT: "Sent", FAILED: "Failed" }

/** What to tell the person about the provider and the switch. */
export function statusNote(v: SmsView): string {
  if (!v.providerLive) return "No SMS provider is connected on this system yet, so texts are only logged and nobody receives them. Ask your administrator to switch the SMS provider on."
  return v.enabled ? "Overdue reminders are also texted to the customer's mobile number, at the same steps and times as the email." : "Reminders go by email only."
}
