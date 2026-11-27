import type { DesignSettings } from "../../types/payDesign.types"

export const DEFAULT_DESIGN: DesignSettings = {
  accent: "#1F3A5F", paper: "A4", fontSize: "NORMAL", footer: null,
  employerContributions: true, leaveBalances: false, taxReferences: true, bankDetails: false,
}

const channel = (v: number) => { const s = v / 255; return s <= 0.03928 ? s / 12.92 : Math.pow((s + 0.055) / 1.055, 2.4) }

/** Contrast of the colour against white paper, the same measure the server uses. */
export function contrastWithWhite(hex: string): number {
  const n = (i: number) => parseInt(hex.slice(i, i + 2), 16)
  return 1.05 / (0.2126 * channel(n(1)) + 0.7152 * channel(n(3)) + 0.0722 * channel(n(5)) + 0.05)
}

/** Why the design cannot be saved, or null. Mirrors the server's checks so the person is told before they save. */
export function designProblem(d: DesignSettings): string | null {
  if (!/^#[0-9A-Fa-f]{6}$/.test(d.accent)) return "The accent colour must look like #1F3A5F."
  if (contrastWithWhite(d.accent) < 4.5) return "That colour is too light to read on white paper. Choose a darker one."
  if ((d.footer ?? "").trim().length > 200) return "The footer message is at most 200 characters."
  if ([...(d.footer ?? "")].some(ch => ch.charCodeAt(0) < 32 || ch.charCodeAt(0) === 127)) return "The footer message cannot contain line breaks."
  return null
}

export const sameDesign = (a: DesignSettings, b: DesignSettings) =>
  a.accent.toUpperCase() === b.accent.toUpperCase() && a.paper === b.paper && a.fontSize === b.fontSize && (a.footer ?? "").trim() === (b.footer ?? "").trim()
  && a.employerContributions === b.employerContributions && a.leaveBalances === b.leaveBalances && a.taxReferences === b.taxReferences && a.bankDetails === b.bankDetails
