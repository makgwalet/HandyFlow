// Small checks used by the new-lease wizard. They guide the person; the server still has the final say.

/** A 13-digit South African ID number: date part must be a real date and the last digit must pass the check. */
export function validSaId(id: string): boolean {
  if (!/^\d{13}$/.test(id)) return false
  const yy = Number(id.slice(0, 2)), mm = Number(id.slice(2, 4)), dd = Number(id.slice(4, 6))
  // The century is not in the number, so try both and accept a real date in either.
  const real = [1900, 2000].some(c => { const d = new Date(Date.UTC(c + yy, mm - 1, dd)); return d.getUTCMonth() === mm - 1 && d.getUTCDate() === dd })
  if (!real) return false
  let sum = 0
  for (let i = 0; i < 12; i++) {
    const n = Number(id[i])
    if (i % 2 === 0) sum += n
    else { const t = n * 2; sum += t > 9 ? t - 9 : t }
  }
  return (10 - (sum % 10)) % 10 === Number(id[12])
}

export function monthsBetween(start: string, end: string): number {
  const a = new Date(start), b = new Date(end)
  return (b.getFullYear() - a.getFullYear()) * 12 + (b.getMonth() - a.getMonth()) + (b.getDate() >= a.getDate() ? 0 : -1)
}

export interface LeaseDraft { startDate: string; endDate: string; monthlyRent: number | null; depositAmount: number | null; paymentDay: number | null; escalationRate: number | null; idNumber: string; email: string }

/** Problems that stop the lease (errors) and things worth a second look (warnings). */
export function checkLease(d: LeaseDraft): { errors: string[]; warnings: string[] } {
  const errors: string[] = [], warnings: string[] = []
  if (!d.startDate) errors.push("Give the start date.")
  if (d.endDate && d.startDate && d.endDate <= d.startDate) errors.push("The end date must be after the start date.")
  if (d.monthlyRent === null || d.monthlyRent <= 0) errors.push("Rent must be more than zero.")
  if (d.depositAmount !== null && d.depositAmount < 0) errors.push("The deposit cannot be negative.")
  if (d.paymentDay !== null && (d.paymentDay < 1 || d.paymentDay > 31)) errors.push("The payment day is 1 to 31.")
  if (d.escalationRate !== null && (d.escalationRate < 0 || d.escalationRate > 30)) errors.push("Escalation is 0 to 30 percent.")
  if (d.email && !/^[^@\s]+@[^@\s]+\.[^@\s]+$/.test(d.email)) errors.push("The email address does not look right.")
  if (d.idNumber && /^\d{13}$/.test(d.idNumber) && !validSaId(d.idNumber)) warnings.push("This ID number does not pass the check digit. Check it for typing mistakes.")
  if (d.idNumber && !/^\d{13}$/.test(d.idNumber) && d.idNumber.length < 6) warnings.push("The ID or passport number looks short.")
  if (d.startDate && d.endDate && d.endDate > d.startDate && monthsBetween(d.startDate, d.endDate) > 24)
    warnings.push("A fixed term over 24 months: under the Consumer Protection Act the tenant can cancel earlier with 20 business days' notice. Check your lease wording.")
  if (d.monthlyRent && d.depositAmount && d.depositAmount > d.monthlyRent * 3) warnings.push("The deposit is more than three months' rent. Check the amount.")
  if (!d.endDate) warnings.push("No end date: the lease runs month to month.")
  if (d.paymentDay !== null && d.paymentDay > 28) warnings.push("Payment day over 28: short months will use the last day of the month.")
  return { errors, warnings }
}
