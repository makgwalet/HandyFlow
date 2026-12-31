// src/pages/accountant-portal/PortalShell.tsx — the frame of the portal pages, for pages that place their own content under it.
import type { ReactNode } from "react"
import { PortalFrame } from "../portal/PortalFrame"
import { useBack } from "../portal/session"

/** `backTo` is the list that this page was chosen from. */
export function PortalShell({ backTo, children }: { backTo?: string; children: ReactNode }) {
  const back = useBack(backTo ?? "/")
  return <PortalFrame back={backTo ? back : undefined}>{children}</PortalFrame>
}
