// src/pages/invoicing/activity.logic.ts
//
// The invoice's activity list: what each entry looks like and how a reply from the server is checked.
export interface ActivityEvent {
  at: string
  kind: string
  title: string
  detail: string | null
  amount: number | null
  tone: "good" | "bad" | "warn" | "info" | string
}

export function isActivity(x: unknown): x is ActivityEvent {
  const e = x as ActivityEvent | null
  return !!e && typeof e === "object" && typeof e.at === "string" && typeof e.title === "string" && typeof e.kind === "string"
}

/** Only well-formed entries, newest first, whatever the server sent. */
export function cleanActivity(body: unknown): ActivityEvent[] {
  if (!Array.isArray(body)) return []
  return body.filter(isActivity).sort((a, b) => new Date(b.at).getTime() - new Date(a.at).getTime())
}

export function toneColour(tone: string): string {
  switch (tone) {
    case "good": return "var(--hf-success)"
    case "bad": return "var(--hf-danger-text)"
    case "warn": return "var(--hf-warning-text, var(--hf-danger-text))"
    default: return "var(--hf-text-faint)"
  }
}

/** "3 Nov 2026, 14:05" in South African time. */
export function whenLabel(at: string): string {
  const d = new Date(at)
  if (Number.isNaN(d.getTime())) return "—"
  const date = d.toLocaleDateString("en-ZA", { day: "numeric", month: "short", year: "numeric", timeZone: "Africa/Johannesburg" })
  const time = d.toLocaleTimeString("en-ZA", { hour: "2-digit", minute: "2-digit", hour12: false, timeZone: "Africa/Johannesburg" })
  return `${date}, ${time}`
}

/** The entries to show: all of them when expanded, otherwise the latest few. */
export function visibleActivity(events: ActivityEvent[], expanded: boolean, limit = 6): ActivityEvent[] {
  return expanded ? events : events.slice(0, limit)
}
