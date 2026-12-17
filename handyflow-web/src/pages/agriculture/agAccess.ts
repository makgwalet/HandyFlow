// What the signed-in user may change in Agriculture. Mirrors the server (V1362): the server is what enforces it; this only keeps
// the UI from offering buttons that would answer 403. Each area is a list of permissions, any one of which is enough.
//   "livestockCapture" and "cropCapture" are the field-recording routes, which also accept AGRICULTURE_CAPTURE.
export type AgArea =
  | "livestock" | "livestockCapture" | "crop" | "cropCapture" | "farmSetup" | "inventory" | "compliance" | "cost" | "sales"

export const AG_AREA_PERMISSIONS: Record<AgArea, readonly string[]> = {
  livestock: ["AGRICULTURE_LIVESTOCK_MANAGE"],
  livestockCapture: ["AGRICULTURE_CAPTURE", "AGRICULTURE_LIVESTOCK_MANAGE"],
  crop: ["AGRICULTURE_CROP_MANAGE"],
  cropCapture: ["AGRICULTURE_CAPTURE", "AGRICULTURE_CROP_MANAGE"],
  farmSetup: ["AGRICULTURE_FARM_SETUP_MANAGE"],
  inventory: ["AGRICULTURE_INVENTORY_MANAGE"],
  compliance: ["AGRICULTURE_COMPLIANCE_MANAGE"],
  cost: ["AGRICULTURE_COST_MANAGE"],
  sales: ["AGRICULTURE_SALES_MANAGE"],
}

export function agCan(area: AgArea, permissions: readonly string[] | null | undefined): boolean {
  return !!permissions && AG_AREA_PERMISSIONS[area].some(p => permissions.includes(p))
}
