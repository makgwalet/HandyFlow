// src/pages/recruitment-agency/RecruitmentAgencyShell.tsx
//
// The Recruitment Agency module as sections (/recruitment-agency/:section), with navigation in the sidebar (see
// RECRUITMENT_AGENCY_SECTIONS in navigation/moduleSections.ts). Opening a role (from the pipeline or the roles list)
// is /recruitment-agency/roles?role=<id>, and opening a client is /recruitment-agency/clients?client=<id>, so both
// can be bookmarked and survive a refresh.
import { useEffect, useState } from "react"
import { useNavigate, useParams, useSearchParams } from "react-router-dom"
import { SectionedModulePage } from "../../components/shell/SectionedModulePage"
import { TempsView } from "./TempsView"
import { RECRUITMENT_AGENCY_SECTIONS } from "../../navigation/moduleSections"
import { recruitmentAgencyApi } from "../../api/recruitmentAgency.api"
import type { Requisition } from "../../types/recruitmentAgency.types"
import { ClientActivityTab, ClientContactsTab, ClientDetailsModal, ClientOverviewTab, ClientPlacementsTab, ClientSummary } from "./ClientProfile"
import type { ClientProfileUi } from "./RecruitmentAgencyPage"
import { CandidateProfilePage } from "./CandidateProfile"
import { RequisitionForm } from "./RequisitionForm"
import { AgencyProfileModal, CandidatePoolSection, ClientsSection, Empty, ErrorBox, PlacementsView } from "./RecruitmentAgencyPage"
import { AgencyBillingView, AgencyDashboardView, AgencyPipelineView, AgencyReportsView, AgencyRolesView, ErasureRequestsPanel } from "./AgencyViews"

function OpenRole({ id, onBack }: { id: string; onBack: () => void }) {
  const [role, setRole] = useState<Requisition | null>(null)
  const [error, setError] = useState("")
  useEffect(() => { recruitmentAgencyApi.getRequisition(id).then(setRole).catch(e => setError(e?.response?.data?.message ?? "Could not open that role")) }, [id])
  if (error) return <div><ErrorBox text={error} /><button onClick={onBack}>Back</button></div>
  if (!role) return <Empty text="Loading…" />
  return <PlacementsView requisition={role} onBack={onBack} />
}

function CandidatesSection() {
  // Erasing a candidate changes the pool, so the pool is reloaded after a decision. Opening a candidate is
  // /recruitment-agency/candidates?candidate=<id>, so it can be bookmarked and survives a refresh.
  const [version, setVersion] = useState(0)
  const [params, setParams] = useSearchParams()
  const open = params.get("candidate")
  if (open) return <CandidateProfilePage candidateId={open} onBack={() => { setParams({}); setVersion(v => v + 1) }} />
  return (
    <>
      <ErasureRequestsPanel onChanged={() => setVersion(v => v + 1)} />
      <CandidatePoolSection key={version} onOpen={id => setParams({ candidate: id })} />
    </>
  )
}

const CLIENT_PROFILE_UI: ClientProfileUi = {
  Summary: ClientSummary,
  DetailsModal: ClientDetailsModal,
  RequisitionForm,
  tabs: [
    { id: "overview", label: "Overview", render: c => <ClientOverviewTab profile={c.profile} onEditDetails={c.editDetails} onOpenActivity={() => c.openTab("activity")} /> },
    { id: "contacts", label: "Contacts", render: c => <ClientContactsTab clientId={c.client.id} contacts={c.profile.contacts} onChanged={c.reload} /> },
    { id: "placements", label: "Placements", render: c => <ClientPlacementsTab clientId={c.client.id} /> },
    { id: "activity", label: "Activity", render: c => <ClientActivityTab clientId={c.client.id} contacts={c.profile.contacts} activity={c.profile.recentActivity} onChanged={c.reload} /> },
  ],
}

export function RecruitmentAgencyPage() {
  const { section } = useParams<{ section?: string }>()
  const [params] = useSearchParams()
  const navigate = useNavigate()
  const base = RECRUITMENT_AGENCY_SECTIONS.basePath
  const roleId = params.get("role")
  const clientId = params.get("client")

  const openRole = (id: string) => navigate(`${base}/roles?role=${id}`)
  const closeRole = () => navigate(`${base}/roles`)
  const openClient = (id: string) => navigate(`${base}/clients?client=${id}`)

  return (
    <SectionedModulePage config={RECRUITMENT_AGENCY_SECTIONS}
      subtitle="Roles · Candidates · Placements · Billing"
      detail={section === "roles" && roleId ? { label: "Role", subtitle: "Candidates and placements" } : undefined}
      render={(id, goTo) => {
        switch (id) {
          case "dashboard": return <AgencyDashboardView goTo={goTo} openClient={openClient} />
          case "pipeline":  return <AgencyPipelineView openRole={openRole} />
          case "roles":     return roleId ? <OpenRole id={roleId} onBack={closeRole} /> : <AgencyRolesView openRole={openRole} />
          case "candidates": return <CandidatesSection />
          case "clients":   return <ClientsSection key={clientId ?? "none"} initialClientId={clientId} profileUi={CLIENT_PROFILE_UI} />
          case "temps":     return <TempsView />
          case "billing":   return <AgencyBillingView openClient={openClient} />
          case "reports":   return <AgencyReportsView />
          case "settings":  return <AgencyProfileModal inline onClose={() => {}} />
          default:          return null
        }
      }} />
  )
}
