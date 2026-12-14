// Shared shapes for the Subcontracts tab.
export interface SubClaim {
  id: string; orderId: string; orderLabel: string; supplierName: string; claimNumber: number; label: string; periodEnd: string
  status: 'DRAFT' | 'CERTIFIED' | 'BILLED' | 'CANCELLED'; claimedGross: number; gross: number; retention: number; net: number; due: number
  previousNet: number; contra: number; payable: number; vatAmount: number | null; billNumber: string | null; notes: string | null; complianceOverrideReason: string | null; certifiedByName: string | null
}

export const CLAIM_TONE = { DRAFT: 'warning', CERTIFIED: 'info', BILLED: 'success', CANCELLED: 'neutral' } as const
