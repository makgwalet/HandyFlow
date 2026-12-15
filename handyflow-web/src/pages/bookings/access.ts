import { usePermissions } from "../../hooks/usePermission"

/**
 * What the signed-in person may do in Bookings. Mirrors the server's checks (it still decides); this only keeps buttons that would
 * answer "not allowed" off the screen. MANAGE and ADMIN open everything they always did.
 *  canBook   take bookings: create, confirm, move, cancel (and start, complete, no-show)
 *  canSetup  services, staff, working hours, time off
 *  ownOnly   a practitioner: sees only their own bookings and may start, complete or mark no-show on them
 *  canManage kept for screens that mean "either of the two above"
 */
export function useBookingsAccess() {
  const canBook = usePermissions(["BOOKINGS_BOOK", "BOOKINGS_MANAGE", "BOOKINGS_ADMIN"])
  const canSetup = usePermissions(["BOOKINGS_SETUP", "BOOKINGS_MANAGE", "BOOKINGS_ADMIN"])
  const canAdmin = usePermissions(["BOOKINGS_ADMIN"])
  const seesAll = usePermissions(["BOOKINGS_READ", "BOOKINGS_MANAGE", "BOOKINGS_ADMIN"])
  const hasOwn = usePermissions(["BOOKINGS_OWN"])
  const ownOnly = !seesAll && hasOwn
  return { canBook, canSetup, canAdmin, ownOnly, canWork: canBook || ownOnly, canManage: canBook || canSetup }
}
