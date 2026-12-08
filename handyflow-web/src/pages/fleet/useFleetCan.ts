// A Fleet action is allowed by FLEET_MANAGE (everything) or by the narrower permission for that area (FLEET-04).
// Built on usePermission so screens and their tests keep working with the one hook.
import { usePermission } from "../../hooks/usePermission"

export const FLEET_AREA_PERMISSION = {
  vehicle: "FLEET_VEHICLE_MANAGE", driver: "FLEET_DRIVER_MANAGE", trip: "FLEET_TRIP_RECORD", fuel: "FLEET_FUEL_RECORD",
  inspection: "FLEET_INSPECTION_PERFORM", defect: "FLEET_DEFECT_MANAGE", workshop: "FLEET_WORKSHOP_MANAGE",
  incident: "FLEET_INCIDENT_MANAGE", tyres: "FLEET_TYRE_BATTERY_MANAGE",
} as const
export type FleetArea = keyof typeof FLEET_AREA_PERMISSION

/** Pure form of the rule, for tests and for places that already hold the permission list. */
export const canInArea = (perms: readonly string[], area: FleetArea): boolean =>
  perms.includes("FLEET_MANAGE") || perms.includes(FLEET_AREA_PERMISSION[area])

export function useFleetCan(area: FleetArea): boolean {
  const all = usePermission("FLEET_MANAGE")
  const narrow = usePermission(FLEET_AREA_PERMISSION[area])
  return all || narrow
}
