// A walk-in customer's address and VAT number on an invoice, which can be added after the invoice is issued.
export interface ClientDetails { walkin: boolean; name: string | null; address: string; vatNumber: string }

export const MAX_ADDRESS = 500

export function readClientDetails(d: unknown): ClientDetails | null {
  const v = d as Partial<ClientDetails> | null | undefined
  if (!v || typeof v !== "object" || typeof v.walkin !== "boolean") return null
  return { walkin: v.walkin, name: v.name ?? null, address: v.address ?? "", vatNumber: v.vatNumber ?? "" }
}

export function vatNumberError(v: string): string | null {
  const t = v.replace(/\s/g, "")
  return t === "" || /^4\d{9}$/.test(t) ? null : "A VAT number has 10 digits and starts with 4"
}

export function detailsError(address: string, vat: string): string | null {
  if (address.trim().length > MAX_ADDRESS) return `The address can be at most ${MAX_ADDRESS} characters`
  return vatNumberError(vat)
}

export const detailsPayload = (address: string, vat: string) => ({ address: address.trim(), vatNumber: vat.replace(/\s/g, "") })

/** Only a walk-in invoice that is not cancelled can have its details changed here. */
export const canEditDetails = (customerId: string | null | undefined, status: string) => !customerId && status !== "CANCELLED"
