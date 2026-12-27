// Cost-to-serve and fuel settings helpers. Mirrors the server's limits; the server stays the authority.

export interface CtsRow {
  customerId: string; customerName: string; deliveries: number; litres: number; revenue: number; margin: number
  driverCost: number; vehicleCost: number; fixedCost: number; overheadCost: number; netMargin: number; netPerLitre: number | null
  deliveriesWithoutDistance: number; deliveriesWithEstimatedHours: number
}
export interface CostToServe {
  from: string; to: string; ratesConfigured: boolean; deliveries: number; deliveriesWithoutCost: number
  deliveriesWithoutDistance: number; deliveriesWithEstimatedHours: number
  revenue: number; margin: number; driverCost: number; vehicleCost: number; fixedCost: number; overheadCost: number; netMargin: number
  customers: CtsRow[]
}

/** Short caveats for a customer row, so an estimate is never mistaken for a measurement. */
export function rowCaveats(r: Pick<CtsRow, "deliveriesWithoutDistance" | "deliveriesWithEstimatedHours" | "deliveries">): string[] {
  const out: string[] = []
  if (r.deliveriesWithoutDistance > 0) out.push(`${r.deliveriesWithoutDistance} of ${r.deliveries} with no site distance (no vehicle cost counted)`)
  if (r.deliveriesWithEstimatedHours > 0) out.push(`${r.deliveriesWithEstimatedHours} of ${r.deliveries} with estimated driver hours`)
  return out
}

/** A customer that looks profitable on margin but is not once service costs are counted. */
export const losesMoneyToServe = (r: Pick<CtsRow, "margin" | "netMargin">) => r.margin > 0 && r.netMargin < 0
