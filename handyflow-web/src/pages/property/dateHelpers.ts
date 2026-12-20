// src/pages/property/dateHelpers.ts
// Small date helpers for the Property screens.
// Dates are the user's local calendar day (South Africa), never the UTC day: toISOString() gives yesterday's date
// before 02:00 SAST, which put the wrong payment date and inspection time into the forms.

const two = (n: number) => String(n).padStart(2, "0")

/** Today as yyyy-mm-dd in the user's own time zone. */
export function todayLocal(d: Date = new Date()): string {
  return `${d.getFullYear()}-${two(d.getMonth() + 1)}-${two(d.getDate())}`
}

/** Now as yyyy-mm-ddThh:mm in the user's own time zone, for datetime-local inputs. */
export function nowLocalInput(d: Date = new Date()): string {
  return `${todayLocal(d)}T${two(d.getHours())}:${two(d.getMinutes())}`
}

/** 1 -> 1st, 2 -> 2nd, 11 -> 11th, 21 -> 21st, 22 -> 22nd, 23 -> 23rd, 31 -> 31st. */
export function ordinal(n: number): string {
  const v = n % 100
  if (v >= 11 && v <= 13) return `${n}th`
  switch (n % 10) {
    case 1: return `${n}st`
    case 2: return `${n}nd`
    case 3: return `${n}rd`
    default: return `${n}th`
  }
}
