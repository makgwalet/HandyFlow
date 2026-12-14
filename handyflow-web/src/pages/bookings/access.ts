import { usePermissions } from "../../hooks/usePermission"

/**
 * What the signed-in person may do in Bookings. Mirrors the server's checks (it still decides); this only keeps buttons that would
 * answer "not allowed" off the screen. Today the server has READ, MANAGE and ADMIN; MANAGE covers both booking and set-up.
 */
export function useBookingsAccess() {
  const canManage = usePermissions(["BOOKINGS_MANAGE", "BOOKINGS_ADMIN"])
  const canAdmin = usePermissions(["BOOKINGS_ADMIN"])
  return { canManage, canAdmin }
}
