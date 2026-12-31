// src/pages/projects/client-portal/PortalShell.tsx — the portal frame, with the way back to the list of projects on a project's own page.
import type { ReactNode } from 'react'
import { PortalFrame } from '../../portal/PortalFrame'
import { PM_PORTAL_HOME } from '../../../api/projectClientPortal.client'

export function PortalShell({ children, project = false }: { children: ReactNode; project?: boolean }) {
  return <PortalFrame back={project ? { label: 'All projects', to: PM_PORTAL_HOME } : undefined}>{children}</PortalFrame>
}
