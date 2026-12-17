import { usePermissions } from "../../hooks/usePermission"
import { AG_AREA_PERMISSIONS, type AgArea } from "./agAccess"

/** True when the user holds any permission that lets them change this area of Agriculture. */
export function useAgAccess(area: AgArea): boolean {
  return usePermissions([...AG_AREA_PERMISSIONS[area]], "any")
}
