// src/components/shell/ModuleRouteGuard.tsx
import type { ReactNode } from 'react'
import { Link, useLocation } from 'react-router-dom'
import { useMyAccess } from '../../hooks/useMyAccess'
import { usePermission } from '../../hooks/usePermission'
import { closedModule, moduleOfPath } from '../../navigation/access'
import { NotOnYourPlanPage } from '../../pages/billing/NotOnYourPlanPage'

/** Shows the upgrade page instead of a module page the server would refuse. */
export function ModuleRouteGuard({ children }: { children: ReactNode }) {
  const { pathname } = useLocation()
  const { access, isLoading } = useMyAccess()
  // Wait for the first answer, so a closed module's page does not open and fail first. If the answer fails, the page shows.
  if (isLoading && moduleOfPath(pathname) !== null) return null
  const closed = closedModule(pathname, access)
  if (closed === null) return <>{children}</>
  const ended = access?.accountAccess === 'EXPORT_ONLY' || access?.accountAccess === 'NONE'
  return <NotOnYourPlanPage moduleKey={closed} subscriptionEnded={ended} />
}

const day = (d: string) => new Date(d).toLocaleDateString('en-ZA', { day: 'numeric', month: 'long', year: 'numeric', timeZone: 'Africa/Johannesburg' })

/** One line under the top bar while the account is overdue, read-only or closed but for exports. A date, never a countdown. */
export function ReadOnlyBanner() {
  const { access } = useMyAccess()
  const mayLook = usePermission('BILLING_READ')
  if (!access) return null
  const overdue = access.accountAccess === 'FULL' && access.stagesOn && access.state === 'PAST_DUE'
  // Someone who cannot do anything about an overdue invoice is not told; what they can do has not changed.
  if (overdue && !mayLook) return null
  const until = access.stateUntil ? day(access.stateUntil) : null
  const text = overdue ? `An invoice is overdue. Everything works${until ? ` until ${until}; after that you can only view and export` : ' for now'}.`
    : access.accountAccess === 'READ_ONLY' ? `Your account is read-only${until ? ` until ${until}` : ''}, because your subscription has ended or is not paid. You can still view and export, record payments, issue credit notes and add safety records.`
    : access.accountAccess === 'EXPORT_ONLY' ? 'Your account is closed except for exports, because your subscription has ended or is not paid. Your records are kept.' : null
  if (!text) return null
  return (
    <div className="hf-support-banner" role="status">
      <span>{text} {mayLook ? <Link to="/billing">Go to Billing</Link> : 'Ask the person who manages billing.'}</span>
    </div>
  )
}
