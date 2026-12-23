// Label text (ZPL) and pallet licence plates (server patch 0978). Pure helpers; the server checks everything again.

export const MAX_LABELS = 200
export const MAX_COPIES = 20
export const DOTS_PER_MM = [6, 8, 12]

export interface SizeBody { widthMm?: number; heightMm?: number; dotsPerMm?: number }

const whole = (s: string) => /^\d+$/.test(s.trim())

/** Blank fields mean "use the default for this label". Returns the body to send and the first problem, if any. */
export function sizeBody(width: string, height: string, dots: string): { body: SizeBody | undefined; problem: string | null } {
  const body: SizeBody = {}
  if (width.trim()) {
    if (!whole(width)) return { body: undefined, problem: "Width must be a whole number of millimetres." }
    const w = Number(width); if (w < 25 || w > 210) return { body: undefined, problem: "Width must be between 25 and 210 mm." }
    body.widthMm = w
  }
  if (height.trim()) {
    if (!whole(height)) return { body: undefined, problem: "Height must be a whole number of millimetres." }
    const h = Number(height); if (h < 20 || h > 300) return { body: undefined, problem: "Height must be between 20 and 300 mm." }
    body.heightMm = h
  }
  if (dots.trim()) {
    const d = Number(dots)
    if (!whole(dots) || !DOTS_PER_MM.includes(d)) return { body: undefined, problem: "Dots per millimetre must be 6, 8 or 12." }
    body.dotsPerMm = d
  }
  return { body: Object.keys(body).length ? body : undefined, problem: null }
}

export function idsProblem(count: number): string | null {
  if (count < 1) return "Choose at least one."
  if (count > MAX_LABELS) return `Choose at most ${MAX_LABELS} at a time.`
  return null
}

export function copiesProblem(copies: string): string | null {
  if (!whole(copies) || Number(copies) < 1 || Number(copies) > MAX_COPIES) return `Copies must be a whole number from 1 to ${MAX_COPIES}.`
  return null
}

export function issueProblem(warehouseId: string, count: string): string | null {
  if (!warehouseId) return "Choose a warehouse."
  if (!whole(count) || Number(count) < 1 || Number(count) > MAX_LABELS) return `Issue a whole number of plates from 1 to ${MAX_LABELS}.`
  return null
}

/** Name of the downloaded file: labels-locations-2026-12-23.zpl */
export function zplFileName(kind: string, date: string): string {
  return `labels-${kind.replace(/[^a-z0-9]+/gi, "-").toLowerCase()}-${date}.zpl`
}

export const PLATE_STATUS: Record<string, { label: string; bg: string; fg: string }> = {
  ISSUED: { label: "Issued", bg: "var(--hf-success-soft)", fg: "var(--hf-success-text-strong)" },
  VOIDED: { label: "Voided", bg: "var(--hf-surface-muted)", fg: "var(--hf-text-muted)" },
}
