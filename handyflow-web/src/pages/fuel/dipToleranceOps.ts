// How far below the book a dip may come before anyone is alerted, and when a shortfall also goes by SMS. Every number is the company's own.
export type DipTolerance = { toleranceLitres: number | null; tolerancePct: number | null; smsLitres: number | null; smsPct: number | null }
export type DipToleranceText = { toleranceLitres: string; tolerancePct: string; smsLitres: string; smsPct: string }

export const DIP_NONE: DipTolerance = { toleranceLitres: null, tolerancePct: null, smsLitres: null, smsPct: null }

/** Other tests answer every URL with generic data; accept only a real setting (all four keys present, null or a number). */
export function asDipTolerance(raw: any): DipTolerance {
  const keys = ["toleranceLitres", "tolerancePct", "smsLitres", "smsPct"] as const
  if (!raw || typeof raw !== "object" || !keys.every(k => k in raw)) return DIP_NONE
  const n = (v: any) => (v == null ? null : Number.isFinite(Number(v)) ? Number(v) : null)
  return { toleranceLitres: n(raw.toleranceLitres), tolerancePct: n(raw.tolerancePct), smsLitres: n(raw.smsLitres), smsPct: n(raw.smsPct) }
}

export const toText = (d: DipTolerance): DipToleranceText => ({
  toleranceLitres: d.toleranceLitres == null ? "" : String(d.toleranceLitres),
  tolerancePct: d.tolerancePct == null ? "" : String(d.tolerancePct),
  smsLitres: d.smsLitres == null ? "" : String(d.smsLitres),
  smsPct: d.smsPct == null ? "" : String(d.smsPct),
})

const parse = (s: string): number | null | "bad" => {
  const t = s.trim().replace(",", ".")
  if (t === "") return null
  const n = Number(t)
  return Number.isFinite(n) && n >= 0 ? n : "bad"
}

/** Blank means "not set". Returns the values to send, or the problem to show. */
export function dipToleranceRequest(t: DipToleranceText): { ok: DipTolerance } | { problem: string } {
  const v = { toleranceLitres: parse(t.toleranceLitres), tolerancePct: parse(t.tolerancePct), smsLitres: parse(t.smsLitres), smsPct: parse(t.smsPct) }
  if (Object.values(v).some(x => x === "bad")) return { problem: "Enter a number of 0 or more, or leave the box empty." }
  const ok = v as DipTolerance
  if (ok.tolerancePct != null && ok.tolerancePct > 100) return { problem: "A percentage cannot be more than 100." }
  if (ok.smsPct != null && ok.smsPct > 100) return { problem: "A percentage cannot be more than 100." }
  if (ok.toleranceLitres != null && ok.smsLitres != null && ok.smsLitres < ok.toleranceLitres) return { problem: "The SMS limit in litres must not be below the tolerance in litres." }
  if (ok.tolerancePct != null && ok.smsPct != null && ok.smsPct < ok.tolerancePct) return { problem: "The SMS limit in per cent must not be below the tolerance in per cent." }
  return { ok }
}

export function dipToleranceSummary(d: DipTolerance): string {
  const lim = (l: number | null, p: number | null) => [l != null ? `${l} L` : null, p != null ? `${p}% of the book` : null].filter(Boolean).join(" or ")
  const tol = lim(d.toleranceLitres, d.tolerancePct)
  const sms = lim(d.smsLitres, d.smsPct)
  const a = tol ? `A shortfall up to ${tol} is recorded without an alert.` : "Every shortfall below the book raises an alert."
  const b = sms ? ` A shortfall above ${sms} also goes by SMS; a smaller one is in-app and email only.` : " Every alert also goes by SMS."
  return a + b
}
