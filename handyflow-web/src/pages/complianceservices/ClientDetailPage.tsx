// src/pages/complianceservices/ClientDetailPage.tsx
//
// Routed at /complianceservices/clients/:clientId. Fetches the client
// once here and passes clientId down to each tab, matching
// CompliancePage.tsx's own tab-shell convention.
import { useState } from "react"
import { useParams, useNavigate, useSearchParams } from "react-router-dom"
import { useQuery, useQueryClient } from "@tanstack/react-query"
import { apiClient } from "../../api/client"
import { ArrowLeft, Building2, ShieldCheck, FileText, CalendarClock, Briefcase, ListChecks, IdCard, Users, Scale, Gauge, LifeBuoy, Receipt, FileSignature, KeyRound, Gavel, ClipboardCheck, MessageSquare, Clock, LayoutDashboard } from "lucide-react"
import ClientProfileTab from "./ClientProfileTab"
import DownloadButton from "./DownloadButton"
import ClientCustomerLink from "./ClientCustomerLink"
import { usePermissions } from "../../hooks/usePermission"
import ClientPartiesTab from "./ClientPartiesTab"
import ClientObligationsTab from "./ClientObligationsTab"
import ClientCasesTab from "./ClientCasesTab"
import ClientQuotesTab from "./ClientQuotesTab"
import ClientAgreementsTab from "./ClientAgreementsTab"
import ClientPortalTab from "./ClientPortalTab"
import ClientRegulatoryTab from "./ClientRegulatoryTab"
import ClientQualityTab from "./ClientQualityTab"
import ClientRequestsTab from "./ClientRequestsTab"
import ClientTimeTab from "./ClientTimeTab"
import ClientProvidersTab from "./ClientProvidersTab"
import ClientSmsTab from "./ClientSmsTab"
import ClientAssessmentsTab from "./ClientAssessmentsTab"
import ClientRegistrationsTab from "./ClientRegistrationsTab"
import ClientDocumentsTab from "./ClientDocumentsTab"
import ClientDeadlinesTab from "./ClientDeadlinesTab"
import ClientTendersTab from "./ClientTendersTab"
import ClientRequirementsTab from "./ClientRequirementsTab"
import ClientOverviewTab from "./ClientOverviewTab"
import { TAB_GROUPS, groupOf, startTab, type ClientTab } from "./clientTabs"

interface Client {
  id: string; name: string; crmCustomerId: string | null; crmCustomerFound: boolean
  crmCustomerName: string | null; contactEmail: string | null; contactPhone: string | null
  mandateNotes: string | null; status: string
}

type Tab = ClientTab

const TABS: { id: Tab; label: string; icon: React.ElementType }[] = [
  { id: "overview",      label: "Overview",      icon: LayoutDashboard },
  { id: "profile",       label: "Profile",       icon: IdCard        },
  { id: "parties",       label: "People & sites", icon: Users        },
  { id: "obligations",   label: "Obligations",   icon: Scale         },
  { id: "assessments",   label: "Assessments",   icon: Gauge         },
  { id: "cases",         label: "Cases",         icon: LifeBuoy      },
  { id: "quotes",        label: "Quotes",        icon: Receipt       },
  { id: "agreements",    label: "Agreements",    icon: FileSignature },
  { id: "regulatory",    label: "Regulatory",    icon: Gavel         },
  { id: "quality",       label: "Quality",       icon: ClipboardCheck },
  { id: "requests",      label: "Requests",      icon: MessageSquare },
  { id: "time",          label: "Time",          icon: Clock         },
  { id: "providers",     label: "Providers",     icon: Users         },
  { id: "sms",           label: "SMS",           icon: MessageSquare },
  { id: "portal",        label: "Portal access", icon: KeyRound      },
  { id: "registrations", label: "Registrations", icon: ShieldCheck   },
  { id: "documents",     label: "Documents",     icon: FileText      },
  { id: "deadlines",     label: "Deadlines",     icon: CalendarClock },
  { id: "tenders",       label: "Tenders",       icon: Briefcase     },
  { id: "requirements",  label: "Requirements",  icon: ListChecks    },
]

const ACCENT = "var(--hf-success-solid-strong)"
const ACCENT_TEXT = "var(--hf-success-text-strong)";
const unwrap = (r: any) => r.data?.data ?? r.data

export default function ClientDetailPage() {
  const { clientId } = useParams<{ clientId: string }>()
  const nav = useNavigate()
  const qc = useQueryClient()
  const canManageClient = usePermissions(["COMPLIANCE_SERVICES_MANAGE", "COMPLIANCE_SERVICES_ADMIN"])
  // a link can open a tab directly (?tab=requirements), for example from a client tender's readiness check
  const [searchParams] = useSearchParams()
  const wanted = searchParams.get("tab")
  const [tab, setTab] = useState<Tab>(startTab(wanted))

  const { data: client, isLoading } = useQuery<Client>({
    queryKey: ["cs-client", clientId],
    queryFn: async () => unwrap(await apiClient.get(`/api/v1/compliance-services/clients/${clientId}`)),
    enabled: !!clientId,
  })

  if (isLoading || !client || !clientId) return <div style={{ padding: 40, textAlign: "center", color: "var(--hf-text-faint)" }}>Loading client...</div>

  return (
    <div style={{ fontFamily: "'Inter', system-ui, sans-serif", maxWidth: 1000, margin: "0 auto", padding: "0 4px" }}>
      <button onClick={() => nav("/complianceservices")} style={{ display: "flex", alignItems: "center", gap: 6, background: "none", border: "none", cursor: "pointer", color: "var(--hf-text-muted)", fontSize: 13, marginBottom: 18, padding: 0 }}>
        <ArrowLeft size={15} /> Back to Clients
      </button>

      <div style={{ display: "flex", alignItems: "center", gap: 14, marginBottom: 20, flexWrap: "wrap" }}>
        <div style={{ width: 48, height: 48, borderRadius: 12, background: "var(--hf-success-soft)", display: "flex", alignItems: "center", justifyContent: "center" }}>
          <Building2 size={22} style={{ color: ACCENT_TEXT }} />
        </div>
        <div>
          <div style={{ display: "flex", alignItems: "center", gap: 10 }}>
            <h1 style={{ margin: 0, fontSize: 20, fontWeight: 700, color: "var(--hf-text)" }}>{client.name}</h1>
            <span style={{ background: client.status === "ACTIVE" ? "var(--hf-success-soft-strong)" : "var(--hf-surface-sunken)", color: client.status === "ACTIVE" ? "var(--hf-success-text-strong)" : "var(--hf-text-muted)", padding: "4px 12px", borderRadius: 20, fontSize: 12, fontWeight: 700 }}>
              {client.status === "ACTIVE" ? "Active" : "Inactive"}
            </span>
          </div>
          <div style={{ fontSize: 13, color: "var(--hf-text-faint)", marginTop: 3 }}>
            {client.crmCustomerId ? (client.crmCustomerFound ? `Linked to CRM: ${client.crmCustomerName}` : "CRM link no longer available") : "No CRM link"}
            {client.contactEmail ? ` · ${client.contactEmail}` : ""}
          </div>
        </div>
        <div style={{ marginLeft: "auto" }}>
          <DownloadButton path={`/api/v1/compliance-services/clients/${clientId}/status-report.pdf`} fileName={`Compliance status ${client.name}.pdf`} label="Status report (PDF)" />
        </div>
      </div>

      {!client.crmCustomerId && canManageClient && (
        <ClientCustomerLink clientId={clientId} onLinked={() => { qc.invalidateQueries({ queryKey: ["cs-client", clientId] }); qc.invalidateQueries({ queryKey: ["cs-clients"] }) }} />
      )}

      {client.mandateNotes && (
        <div style={{ marginBottom: 20, padding: "12px 16px", background: "var(--hf-surface-muted)", border: "1px solid var(--hf-border)", borderRadius: 10, fontSize: 13, color: "var(--hf-text-secondary)" }}>
          <strong>Mandate:</strong> {client.mandateNotes}
        </div>
      )}

      <div style={{ background: "var(--hf-surface)", border: "1px solid var(--hf-border)", borderRadius: 14, padding: "20px 16px" }}>
        <div style={{ display: "flex", gap: 6, marginBottom: 10, flexWrap: "wrap" }}>
          {TAB_GROUPS.map(g => {
            const on = groupOf(tab).id === g.id
            return (
              <button key={g.id} onClick={() => setTab(g.tabs[0])} aria-pressed={on}
                style={{ padding: "6px 14px", borderRadius: 20, border: "none", cursor: "pointer", fontSize: 13, fontWeight: on ? 600 : 400,
                  background: on ? ACCENT : "var(--hf-surface-sunken)", color: on ? "var(--hf-text-on-solid)" : "var(--hf-text-muted)" }}>
                {g.label}
              </button>
            )
          })}
        </div>
        {groupOf(tab).tabs.length > 1 && (
          <div style={{ display: "flex", gap: 2, borderBottom: "1px solid var(--hf-border)", marginBottom: 24, overflowX: "auto", overflowY: "hidden" }}>
            {groupOf(tab).tabs.map(id => {
              const t = TABS.find(x => x.id === id)
              if (!t) return null
              const Icon = t.icon
              const active = tab === t.id
              return (
                <button key={t.id} onClick={() => setTab(t.id)}
                  style={{
                    display: "flex", alignItems: "center", gap: 6, padding: "10px 16px",
                    background: "none", border: "none", whiteSpace: "nowrap",
                    borderBottom: active ? `2px solid ${ACCENT}` : "2px solid transparent",
                    color: active ? ACCENT_TEXT : "var(--hf-text-muted)",
                    fontWeight: active ? 600 : 400, fontSize: 13, cursor: "pointer",
                  }}>
                  <Icon size={14} />{t.label}
                </button>
              )
            })}
          </div>
        )}
        {groupOf(tab).tabs.length === 1 && <div style={{ marginBottom: 18 }} />}

        {tab === "overview"      && <ClientOverviewTab clientId={clientId} canManage={canManageClient} onGo={t => setTab(startTab(t))} />}
        {tab === "profile"       && <ClientProfileTab clientId={clientId} />}
        {tab === "parties"       && <ClientPartiesTab clientId={clientId} />}
        {tab === "obligations"   && <ClientObligationsTab clientId={clientId} />}
        {tab === "assessments"   && <ClientAssessmentsTab clientId={clientId} />}
        {tab === "cases"         && <ClientCasesTab clientId={clientId} />}
        {tab === "quotes"        && <ClientQuotesTab clientId={clientId} />}
        {tab === "agreements"    && <ClientAgreementsTab clientId={clientId} />}
        {tab === "regulatory"    && <ClientRegulatoryTab clientId={clientId} />}
        {tab === "quality"       && <ClientQualityTab clientId={clientId} />}
        {tab === "requests"      && <ClientRequestsTab clientId={clientId} />}
        {tab === "time"          && <ClientTimeTab clientId={clientId} />}
        {tab === "providers"     && <ClientProvidersTab clientId={clientId} />}
        {tab === "sms"           && <ClientSmsTab clientId={clientId} />}
        {tab === "portal"        && <ClientPortalTab clientId={clientId} />}
        {tab === "registrations" && <ClientRegistrationsTab clientId={clientId} />}
        {tab === "documents"     && <ClientDocumentsTab clientId={clientId} />}
        {tab === "deadlines"     && <ClientDeadlinesTab clientId={clientId} />}
        {tab === "tenders"       && <ClientTendersTab clientId={clientId} />}
        {tab === "requirements"  && <ClientRequirementsTab clientId={clientId} />}
      </div>
    </div>
  )
}
