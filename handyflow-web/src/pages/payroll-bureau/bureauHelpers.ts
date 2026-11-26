// Small formatting helpers for the bureau dashboard and cross-client pages.

export const monthName = (yyyyMm: string) => {
  const [y, m] = yyyyMm.split("-").map(Number)
  return new Date(y, m - 1, 1).toLocaleDateString("en-ZA", { month: "short" })
}

export const daysLabel = (daysLeft: number) =>
  daysLeft < 0 ? `Overdue ${Math.abs(daysLeft)} day${daysLeft === -1 ? "" : "s"}` : daysLeft === 0 ? "Today" : `In ${daysLeft} day${daysLeft === 1 ? "" : "s"}`

export const deadlineLabel = (type: string) => (type === "EMP501_INTERIM" ? "EMP501 interim" : type)

/** A short money figure for tiles: R 1,24m, R 340k, R 950. */
export const shortMoney = (n: number) => {
  const abs = Math.abs(n)
  const sign = n < 0 ? "-" : ""
  if (abs >= 1_000_000) return `${sign}R ${(abs / 1_000_000).toFixed(2).replace(".", ",")}m`
  if (abs >= 10_000) return `${sign}R ${Math.round(abs / 1000)}k`
  return `${sign}R ${Math.round(abs).toLocaleString("en-ZA")}`
}

export const iso = (d: Date) => `${d.getFullYear()}-${String(d.getMonth() + 1).padStart(2, "0")}-${String(d.getDate()).padStart(2, "0")}`

/** First day of the month `offset` months from today, as yyyy-mm-dd. */
export const monthStart = (offset = 0, today = new Date()) => iso(new Date(today.getFullYear(), today.getMonth() + offset, 1))
/** Last day of the month `offset` months from today. */
export const monthEnd = (offset = 0, today = new Date()) => iso(new Date(today.getFullYear(), today.getMonth() + offset + 1, 0))
