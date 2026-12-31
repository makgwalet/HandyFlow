// src/pages/portal/LinkFrame.tsx — around the pages that open with a private link and no password: a project, a guarded site, a client's insurance, a design to approve.
import type { ReactNode } from 'react'
import type { LucideIcon } from 'lucide-react'
import { EmptyState } from '../../components/ui/EmptyState'
import { ErrorState } from '../../components/ui/ErrorState'
import { Skeleton } from '../../components/ui/Skeleton'
import './portal.css'

export function LinkFrame({ Icon, title, right, width = 960, children }: { Icon: LucideIcon; title: string; right?: ReactNode; width?: number; children: ReactNode }) {
  return (
    <div className="hf-portal">
      <header className="hf-portal-top"><div style={{ maxWidth: width }}>
        <span className="hf-portal-brand"><span aria-hidden="true"><Icon size={19} /></span><strong>{title}</strong></span>
        {right && <div className="hf-portal-right">{right}</div>}
      </div></header>
      <main style={{ maxWidth: width }}>{children}</main>
      <footer className="hf-portal-by">Powered by HandyFlow</footer>
    </div>
  )
}

/** While the link is opened, and when it does not work. A server that is down is not a link that expired, so it says which. */
export function LinkWait({ Icon, title, loading, error, onRetry, ask }: { Icon: LucideIcon; title: string; loading: boolean; error?: unknown; onRetry: () => void; /** "your security company" */ ask: string }) {
  const status = (error as { response?: { status?: number } } | null)?.response?.status
  const down = !!error && (!status || status >= 500 || status === 429)
  return (
    <LinkFrame Icon={Icon} title={title}>
      {loading ? <Skeleton shape="page" />
        : down ? <ErrorState title="This page could not be loaded" text={status === 429 ? 'It was opened too often. Please wait a while and try again.' : 'Check your connection and try again. Your link may be fine.'} onRetry={onRetry} />
        : <div className="hf-portal-card"><EmptyState title="This link does not work any more" text={`It has expired, was switched off, or is not complete. Ask ${ask} for a new one.`} /></div>}
    </LinkFrame>
  )
}
