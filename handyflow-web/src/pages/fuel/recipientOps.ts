// src/pages/fuel/recipientOps.ts
//
// Fuel audit E5: a dispatch used to record only a free-text recipient, so "Truck 1" and "truck 1" were two recipients in the usage report and
// nothing tied the fuel to a vehicle, machine or customer. The form now picks one, and keeps free text for anyone who is not on a list.

export type RecipientKind = "VEHICLE" | "MACHINE" | "CUSTOMER" | "OTHER"

export interface RecipientChoice { id: string; label: string }

export const KIND_LABEL: Record<RecipientKind, string> = {
  VEHICLE: "Fleet vehicle", MACHINE: "Machine", CUSTOMER: "Customer", OTHER: "Someone else",
}

/** Which kinds the form offers: Fleet and Earthmoving only when the company has them, Customer and free text always. */
export function availableKinds(fleetOn: boolean, earthmovingOn: boolean): RecipientKind[] {
  return [...(fleetOn ? ["VEHICLE" as const] : []), ...(earthmovingOn ? ["MACHINE" as const] : []), "CUSTOMER", "OTHER"]
}

export const vehicleChoice = (v: { id: string; registration?: string | null; make?: string | null; model?: string | null }): RecipientChoice =>
  ({ id: v.id, label: [v.registration, [v.make, v.model].filter(Boolean).join(" ")].filter(Boolean).join(" — ") || "Vehicle" })

export const machineChoice = (a: { id: string; name?: string | null; fleetNumber?: string | null }): RecipientChoice =>
  ({ id: a.id, label: [a.fleetNumber, a.name].filter(Boolean).join(" · ") || "Machine" })

/** The dispatch's customer is the CRM customer behind the fuel account. */
export const customerChoice = (acct: { crmCustomerId?: string | null; customerName?: string | null }): RecipientChoice | null =>
  acct.crmCustomerId ? { id: acct.crmCustomerId, label: acct.customerName || "Customer" } : null

export interface RecipientState { kind: RecipientKind; id: string; text: string }

/** The four request fields for the chosen recipient. Only one of vehicle, machine, customer is ever set. */
export function recipientFields(s: RecipientState, choices: RecipientChoice[]) {
  const picked = s.kind === "OTHER" ? undefined : choices.find(c => c.id === s.id)
  const name = s.kind === "OTHER" ? s.text.trim() : picked?.label ?? ""
  return {
    vehicleId: s.kind === "VEHICLE" && picked ? picked.id : null,
    assetId: s.kind === "MACHINE" && picked ? picked.id : null,
    customerId: s.kind === "CUSTOMER" && picked ? picked.id : null,
    recipientName: name || null,
  }
}

/** True when the recipient is filled in: a pick from the list, or some free text. */
export function recipientReady(s: RecipientState, choices: RecipientChoice[]): boolean {
  return recipientFields(s, choices).recipientName !== null
}

/** Groups dispatches for the usage view by the id they carry, so the same truck typed two ways is one line. Dispatches with no id fall back to the typed name, case ignored. */
export function recipientKey(d: { vehicleId?: string | null; assetId?: string | null; customerId?: string | null; recipientName?: string | null }): string {
  if (d.vehicleId) return `v:${d.vehicleId}`
  if (d.assetId) return `a:${d.assetId}`
  if (d.customerId) return `c:${d.customerId}`
  const n = (d.recipientName ?? "").trim().toLowerCase().replace(/\s+/g, " ")
  return n ? `t:${n}` : "none"
}

/**
 * What a dispatch's fuel cost per litre: the tank's average cost when it left, and the selling price only when no cost was recorded
 * (older dispatches). Null when neither is known. The usage PDF uses the same rule, so the screen and the report agree.
 */
export function dispatchUnitCost(d: { costPerLitreAtSale?: number | string | null; pricePerLitre?: number | string | null }): number | null {
  const pick = d.costPerLitreAtSale != null ? d.costPerLitreAtSale : d.pricePerLitre
  if (pick == null || pick === "") return null
  const n = Number(pick)
  return Number.isFinite(n) ? n : null
}
