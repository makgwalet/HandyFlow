// src/pages/agriculture/AgOwnerOnly.tsx
// Shows its children only to an Agriculture owner (AGRICULTURE_ADMIN). Deleting is the owner's, on the server (the DELETE routes ask
// for ADMIN), so a manager who can edit is not offered a Delete button that would answer 403.
import type { ReactNode } from "react"
import { usePermissions } from "../../hooks/usePermission"

export default function AgOwnerOnly({ children }: { children: ReactNode }) {
  return usePermissions(["AGRICULTURE_ADMIN"], "any") ? <>{children}</> : null
}
