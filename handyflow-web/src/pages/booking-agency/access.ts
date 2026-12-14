import { usePermissions } from "../../hooks/usePermission"

/**
 * What the signed-in person may do in the booking agency. Mirrors the server's checks (it still decides); this only keeps
 * buttons that would answer "not allowed" off the screen. MANAGE and ADMIN open everything they always did.
 */
export function useAgencyAccess() {
  const canBook = usePermissions(["BOOKINGAGENCY_BOOK", "BOOKINGAGENCY_MANAGE", "BOOKINGAGENCY_ADMIN"])
  const canSetup = usePermissions(["BOOKINGAGENCY_SETUP", "BOOKINGAGENCY_MANAGE", "BOOKINGAGENCY_ADMIN"])
  const canBilling = usePermissions(["BOOKINGAGENCY_BILLING", "BOOKINGAGENCY_MANAGE", "BOOKINGAGENCY_ADMIN"])
  const canManage = usePermissions(["BOOKINGAGENCY_MANAGE", "BOOKINGAGENCY_ADMIN"])
  const canAdmin = usePermissions(["BOOKINGAGENCY_ADMIN"])
  return { canBook, canSetup, canBilling, canManage, canAdmin }
}
