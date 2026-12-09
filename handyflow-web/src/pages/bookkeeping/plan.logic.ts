// The practice's plan and allowances, as the server reports them. Read-only; nothing here changes a plan.
export type PlanLimit = { key: string; label: string; limit: number | null; used: number; status: string; enforced: boolean; extraUnitPrice: number | null; extraCharge: number }
export type Plan = {
  tier: string | null; tierName: string | null; enforcement: string; limits: PlanLimit[]
  price: { monthlyExclVat: number; approved: boolean } | null; upgradeTo: string | null; warning: boolean; note: string
}

export const usageText = (l: PlanLimit) => (l.limit == null ? `${l.used} (no limit)` : `${l.used} of ${l.limit}`)

export const overBy = (l: PlanLimit) => (l.limit != null && l.used > l.limit ? l.used - l.limit : 0)

// A price is shown only once it has been approved; a proposed price is never put in front of a practice.
export const priceText = (p: Plan["price"], fmt: (n: number) => string) => (p && p.approved ? `${fmt(p.monthlyExclVat)} a month excl. VAT` : null)

export const extraText = (l: PlanLimit, fmt: (n: number) => string) =>
  l.extraUnitPrice == null ? null : overBy(l) > 0 ? `${overBy(l)} over: ${fmt(l.extraCharge)} a month at ${fmt(l.extraUnitPrice)} each` : `Extra: ${fmt(l.extraUnitPrice)} each a month`
