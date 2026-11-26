import type { InputLine, InputLineType } from "../../types/payInputs.types"

export const LINE_TYPES: { id: InputLineType; label: string }[] = [
  { id: "VARIABLE_PAY", label: "Pay item (overtime, bonus, deduction)" },
  { id: "STARTER", label: "New starter" },
  { id: "LEAVER", label: "Leaver" },
  { id: "CHANGE", label: "Salary or bank change" },
]
export const typeLabel = (t: InputLineType) => ({ VARIABLE_PAY: "Pay item", STARTER: "New starter", LEAVER: "Leaver", CHANGE: "Change" }[t])

const money = (n: number | null) => `R ${Number(n ?? 0).toLocaleString("en-ZA", { minimumFractionDigits: 2 })}`
const day = (d: string | null) => (d ? new Date(d).toLocaleDateString("en-ZA", { day: "numeric", month: "short", year: "numeric" }) : "")
const last4 = (s: string | null) => (s ? `ending ${s.slice(-4)}` : "")

/** One line of plain text saying what the client is asking for. */
export function describeLine(l: InputLine): string {
  switch (l.type) {
    case "VARIABLE_PAY": return `${l.employeeName ?? "Employee"}: ${l.componentName ?? "pay item"} ${money(l.amount)}${l.note ? ` (${l.note})` : ""}`
    case "STARTER": return `${l.firstName} ${l.lastName} starts ${day(l.startDate)} on ${money(l.grossSalary)} a month`
    case "LEAVER": return `${l.employeeName ?? "Employee"} leaves, last day ${day(l.endDate)}${l.note ? ` (${l.note})` : ""}`
    case "CHANGE": {
      const parts = [] as string[]
      if (l.grossSalary != null) parts.push(`new salary ${money(l.grossSalary)}`)
      if (l.bankName) parts.push(`new bank details (${l.bankName}, account ${last4(l.bankAccountNumber)})`)
      return `${l.employeeName ?? "Employee"}: ${parts.join(" and ")}`
    }
  }
}

export const num = (v: string): number | null => (v.trim() === "" ? null : Number(v))
