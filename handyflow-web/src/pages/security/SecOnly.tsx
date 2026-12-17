// Shows its children only when the person holds the permission (`when`, from useSecurityAccess). Wrap a button that calls a route the
// server guards with one of the split permissions, so nobody is offered an action that would answer 403. The server still decides.
import type { ReactNode } from "react"

export default function SecOnly({ when, children }: { when: boolean; children: ReactNode }) {
  return when ? <>{children}</> : null
}
