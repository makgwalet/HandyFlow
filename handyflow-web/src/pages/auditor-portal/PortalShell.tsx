// src/pages/auditor-portal/PortalShell.tsx — the card that the auditor pages use for one record.
import type { ReactNode } from "react"

export function PortalCard({ children }: { children: ReactNode }) {
  return <div style={{ background: "var(--hf-surface)", border: "1px solid var(--hf-border)", borderRadius: 12, padding: "14px 16px" }}>{children}</div>
}
