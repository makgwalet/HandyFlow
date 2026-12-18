// Colours for a commission invoice's status. The server says PARTIAL (not PARTIALLY_PAID); both are kept so older values still show.
export type Tone = "neutral" | "info" | "success" | "warning" | "danger"
export const COMMISSION_TONE: Record<string, Tone> = {
  PAID: "success", PARTIAL: "warning", PARTIALLY_PAID: "warning", OVERDUE: "danger", SENT: "info", DRAFT: "neutral", ISSUED: "info",
}
