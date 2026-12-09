// Pure helpers for showing the agency's tier and limits.
export interface EntitlementLimit { key: string; label: string; limit: number | null; used: number; status: "NO_LIMIT" | "OK" | "NEAR" | "AT_LIMIT" | "OVER"; enforced: boolean; extraUnitPrice: number | null; extraCharge: number }
export interface Entitlement { tier: string | null; tierName: string | null; enforcement: "OFF" | "MONITOR" | "ENFORCE"; limits: EntitlementLimit[]; price: { monthlyExclVat: number | null; approved: boolean } | null; warning: boolean; note: string }

export const STATUS_TEXT: Record<string, string> = { NO_LIMIT: "No limit", OK: "Within the allowance", NEAR: "Close to the allowance", AT_LIMIT: "At the allowance", OVER: "Over the allowance" }

/** Only worth showing when a tier is assigned and the data has the expected shape. */
export const hasTier = (e: Partial<Entitlement> | null | undefined): e is Entitlement => !!e && !!e.tier && Array.isArray(e.limits)

/** "12 of 20", or "12 (no limit)". */
export const usageText = (l: Pick<EntitlementLimit, "used" | "limit">) => (l.limit == null ? `${l.used} (no limit)` : `${l.used} of ${l.limit}`)
