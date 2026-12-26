// src/components/shell/SectionedModulePage.tsx
//
// Shared page frame for modules whose sections are routes
// (`${basePath}/:section`, registered in navigation/moduleSections.ts):
//   - unknown, missing or forbidden section -> redirect to the default
//   - compact PageHeader with Module > Group > Section breadcrumbs
//   - section content in a surface panel, remounted per section so each one
//     starts fresh, as it did when it was a conditionally rendered tab
//
// `render` receives `goTo(sectionId)` so dashboards can link to sections.
import { useContractFeatureNavStore } from '../../store/contractFeatures.store'
import type { ReactNode } from 'react'
import { Navigate, useLocation, useNavigate, useParams } from 'react-router-dom'
import { PageHeader } from '../ui/PageHeader'
import { Part } from '../ui/ErrorBoundary'
import { findSection, type ModuleSections } from '../../navigation/moduleSections'
import { useAuthStore } from '../../store/auth.store'
import { useFuelNavStore } from '../../store/fuelNav.store'

const NO_PERMISSIONS: string[] = []

interface SectionedModulePageProps {
  config: ModuleSections
  render: (sectionId: string, goTo: (sectionId: string) => void) => ReactNode
  /** Right-aligned header actions shown on every section (e.g. settings). */
  action?: ReactNode
  /** Line under the section title, e.g. a firm name. */
  subtitle?: ReactNode
  /**
   * An open record inside the current section (e.g. a patient file): the title
   * becomes the record's name and the breadcrumb gains a final level, with the
   * section crumb linking back to the section's list.
   */
  detail?: { label: string; subtitle?: ReactNode }
  /** Content between the header and the section panel on every section
   *  (e.g. a setup warning or a KPI strip). */
  banner?: ReactNode
  /** Rendered after the panel, e.g. modals owned by the page. */
  children?: ReactNode
}

export function SectionedModulePage({ config, render, action, subtitle, detail, banner, children }: SectionedModulePageProps) {
  const { section: rawSection } = useParams<{ section?: string }>()
  const navigate = useNavigate()
  const location = useLocation()
  const permissions = useAuthStore(s => s.user?.permissions ?? NO_PERMISSIONS)
  const fuelDivisions = useFuelNavStore(s => s.divisions)
  const activeDivisions = config.moduleKey === 'fuel' ? fuelDivisions : null
  const base = config.basePath

  const contractOff = useContractFeatureNavStore(s => s.off)
  const off = config.moduleKey === 'contracting' ? contractOff : undefined
  const found = findSection(config, rawSection, permissions, activeDivisions, off)
  // Keep the query string and hash, so a link such as /tasks?board=1&task=2 (a notification deep link)
  // still reaches its board after being redirected to the default section.
  if (!found) return <Navigate replace to={{ pathname: `${base}/${config.defaultSection}`, search: location.search, hash: location.hash }} />
  const { section, group } = found
  const goTo = (id: string) => navigate(`${base}/${id}`)

  return (
    <div>
      <PageHeader
        title={detail ? detail.label : section.label}
        subtitle={detail ? (detail.subtitle ?? subtitle) : subtitle}
        icon={section.icon}
        breadcrumbs={[
          { label: config.title, to: `${base}/${config.defaultSection}` },
          // A group named like the module (Fleet > Fleet) would only repeat it.
          ...(group.label === config.title ? [] : [{ label: group.label }]),
          detail ? { label: section.label, to: `${base}/${section.id}` } : { label: section.label },
          ...(detail ? [{ label: detail.label }] : []),
        ]}
        action={action}
      />
      {banner}
      <div key={section.id} className={config.moduleKey === 'fuel' ? 'hf-fuel' : config.moduleKey === 'accountant' ? 'hf-acc' : undefined} style={{ background: 'var(--hf-surface)', border: '1px solid var(--hf-border)', borderRadius: 14, padding: 24, boxShadow: config.moduleKey === 'fuel' ? 'var(--hf-shadow-sm)' : undefined }}>
        <Part name={section.label} shape="rows" resetKey={location.pathname + location.search}>{render(section.id, goTo)}</Part>
      </div>
      {children}
    </div>
  )
}
