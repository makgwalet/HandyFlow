// src/components/shell/ModuleRouteGuard.tsx
import type { ReactNode } from 'react'
import { useLocation } from 'react-router-dom'
import { useMyAccess } from '../../hooks/useMyAccess'
import { closedModule, moduleOfPath } from '../../navigation/access'
import { MODULE_REGISTRY } from '../../navigation/modules'
import { NotOnYourPlanPage } from '../../pages/billing/NotOnYourPlanPage'

/** Shows "Not on your plan" instead of a module page the server would refuse. */
export function ModuleRouteGuard({ children }: { children: ReactNode }) {
  const { pathname } = useLocation()
  const { access, isLoading } = useMyAccess()
  // Wait for the first answer, so a closed module's page does not open and fail first. If the answer fails, the page shows.
  if (isLoading && moduleOfPath(pathname) !== null) return null
  const closed = closedModule(pathname, access)
  if (closed === null) return <>{children}</>
  const ended = access?.accountAccess === 'EXPORT_ONLY' || access?.accountAccess === 'NONE'
  return <NotOnYourPlanPage moduleLabel={MODULE_REGISTRY[closed].label} subscriptionEnded={ended} />
}

/** One line under the top bar while the account is read-only. */
export function ReadOnlyBanner() {
  const { access } = useMyAccess()
  if (access?.accountAccess !== 'READ_ONLY') return null
  const until = access.stateUntil ? ` until ${new Date(access.stateUntil).toLocaleDateString('en-ZA', { day: 'numeric', month: 'long', year: 'numeric' })}` : ''
  return (
    <div className="hf-support-banner" role="status">
      <span>Your account is read-only{until}, because your subscription has ended or is not paid. You can still view and export, record payments, issue credit notes and add safety records. <a href="/billing">Go to Billing</a></span>
    </div>
  )
}
