// src/pages/recruitment-agency/RecruitmentAgencyPage.tsx
//
// The working parts of the Recruitment Agency module: clients and their roles, placements, invoices and payments,
// the candidate pool, and the agency profile. The module's sections (dashboard, pipeline, roles, billing, reports...)
// are laid out by RecruitmentAgencyShell.tsx, with the cross-client views in AgencyViews.tsx; this file exports the
// pieces they reuse.
import { useEffect, useState } from "react"
import { recruitmentAgencyApi, NO_FILTERS, type PoolFilters, type PoolSort, type PoolView } from "../../api/recruitmentAgency.api"
import type { SavedSearch, AgencyClient, ClientProfileData, Requisition, Candidate, Placement, AgencyInvoice, CreditNote, PortalAccessGrant } from "../../types/recruitmentAgency.types"
import { ADVANCE_STAGE_CHOICES, NOTICE_LABEL, SA_PROVINCES, TERMINAL_STAGES, WORK_AUTH_LABEL } from "../../types/recruitmentAgency.types"
import { AgreementsTab, CandidatePortalAccessModal, ConsentModal, RoleVisibilityModal, SubmissionSettings } from "./AgencyCompliance"
import { ApplicationsPanel } from "./ApplicationsPanel"
import { RoleInterviewsPanel } from "./InterviewsPanel"
import { useReceivingAccounts } from "../invoicing/dialogs"
import { useNavigate } from "react-router-dom"
import { useInvoiceVat } from "../../components/vat/useInvoiceVat"
import { VatNote } from "../../components/vat/VatNotes"

export const fmtR = (n: any) => `R ${Number(n ?? 0).toLocaleString("en-ZA", { minimumFractionDigits: 2 })}`
export const fmtD = (d: any) => (d ? new Date(d).toLocaleDateString("en-ZA", { day: "numeric", month: "short", year: "numeric" }) : "—")

export const NAVY = "var(--hf-primary)"
export const NAVY_TEXT = "var(--hf-primary-text)";
export const BORDER = "var(--hf-border)"
export const CANVAS = "var(--hf-surface-muted)"
export const INK = "var(--hf-text)"
export const MUTED = "var(--hf-text-muted)"
export const FAINT = "var(--hf-text-faint)"

type ClientTab = string

/** What ClientProfile.tsx hands to the client page: tabs, the summary strip and the details form, all driven by one profile load. */
export interface ClientProfileUi {
  tabs: { id: string; label: string; render: (ctx: { client: AgencyClient; profile: ClientProfileData; reload: () => void; openTab: (id: string) => void; editDetails: () => void }) => React.ReactNode }[]
  Summary: React.ComponentType<{ profile: ClientProfileData; onEditDetails: () => void }>
  DetailsModal: React.ComponentType<{ profile: ClientProfileData; onClose: () => void; onSaved: () => void }>
  /** The full role form: brief, pay, hours, equity statement and the advert check. Replaces the short create and edit pop-ups. */
  RequisitionForm: React.ComponentType<{ clientId: string; requisition?: Requisition; onClose: () => void; onSaved: () => void }>
}

const TAB_ORDER = ["overview", "contacts", "requisitions", "placements", "agreements", "invoices", "activity", "portal"]
const BUILT_IN_TABS: Record<string, string> = { requisitions: "Roles", agreements: "Agreements", invoices: "Invoices", portal: "Portal Access" }

export function AgencyProfileModal({ onClose, inline }: { onClose: () => void; inline?: boolean }) {
  const [saved, setSaved] = useState(false)
  const [agencyName, setAgencyName] = useState("")
  const [registrationNumber, setRegistrationNumber] = useState("")
  const [peaRegistrationNumber, setPeaRegistrationNumber] = useState("")
  const [defaultPlacementFeePct, setDefaultPlacementFeePct] = useState("")
  const [email, setEmail] = useState("")
  const [phone, setPhone] = useState("")
  const [physicalAddress, setPhysicalAddress] = useState("")
  const [logoUrl, setLogoUrl] = useState("")
  const [loading, setLoading] = useState(true)
  const [saving, setSaving] = useState(false)
  const [error, setError] = useState("")

  useEffect(() => {
    recruitmentAgencyApi.getProfile()
      .then((p: any) => {
        setAgencyName(p.agencyName ?? "")
        setRegistrationNumber(p.registrationNumber ?? "")
        setPeaRegistrationNumber(p.peaRegistrationNumber ?? "")
        setDefaultPlacementFeePct(p.defaultPlacementFeePct != null ? String(p.defaultPlacementFeePct) : "")
        setEmail(p.email ?? "")
        setPhone(p.phone ?? "")
        setPhysicalAddress(p.physicalAddress ?? "")
        setLogoUrl(p.logoUrl ?? "")
      })
      .catch(() => { /* no profile yet — start blank, matching upsertProfile()'s own create-on-first-save fallback */ })
      .finally(() => setLoading(false))
  }, [])

  const submit = async () => {
    if (!agencyName.trim()) { setError("Agency name is required"); return }
    setSaving(true); setError("")
    try {
      await recruitmentAgencyApi.upsertProfile({
        agencyName, registrationNumber: registrationNumber || undefined, peaRegistrationNumber: peaRegistrationNumber || undefined,
        defaultPlacementFeePct: defaultPlacementFeePct ? Number(defaultPlacementFeePct) : undefined,
        email: email || undefined, phone: phone || undefined,
        physicalAddress: physicalAddress || undefined, logoUrl: logoUrl || undefined,
      })
      if (inline) setSaved(true); else onClose()
    } catch (e: any) {
      setError(e.response?.data?.message ?? "Failed to save profile")
    } finally { setSaving(false) }
  }

  const content = (
    <>
      {loading ? (
        <div style={{ color: FAINT, fontSize: 13, padding: "12px 0" }}>Loading…</div>
      ) : (
        <>
          <Field label="Agency name *"><input value={agencyName} onChange={e => setAgencyName(e.target.value)} style={inputStyle} /></Field>
          <Field label="Company registration number (optional)"><input value={registrationNumber} onChange={e => setRegistrationNumber(e.target.value)} style={inputStyle} /></Field>
          <Field label="Private employment agency registration number">
            <input value={peaRegistrationNumber} onChange={e => setPeaRegistrationNumber(e.target.value)} style={inputStyle} />
            <div style={{ fontSize: 11, color: FAINT, marginTop: 3 }}>Agencies must be registered under the Employment Services Act. It is shown on the advert text for each role.</div>
          </Field>
          <Field label="Default placement fee % (used when a client has no override set)">
            <input type="number" value={defaultPlacementFeePct} onChange={e => setDefaultPlacementFeePct(e.target.value)} style={inputStyle} placeholder="e.g. 15" />
          </Field>
          <div style={{ display: "flex", gap: 10 }}>
            <Field label="Email"><input type="email" value={email} onChange={e => setEmail(e.target.value)} style={inputStyle} /></Field>
            <Field label="Phone"><input value={phone} onChange={e => setPhone(e.target.value)} style={inputStyle} /></Field>
          </div>
          <Field label="Physical address (optional)">
            <textarea value={physicalAddress} onChange={e => setPhysicalAddress(e.target.value)}
              style={{ ...inputStyle, minHeight: 50, resize: "vertical" as const, fontFamily: "inherit" }} />
          </Field>
          <Field label="Logo URL (optional — paste a link to an image)">
            <input value={logoUrl} onChange={e => setLogoUrl(e.target.value)} style={inputStyle} placeholder="https://..." />
          </Field>
          {error && <ErrorBox text={error} />}
          {inline ? (
            <div style={{ display: "flex", alignItems: "center", gap: 12 }}>
              <button onClick={() => { setSaved(false); submit() }} disabled={saving} style={btnPrimary}>{saving ? "Saving…" : "Save profile"}</button>
              {saved && <span style={{ fontSize: 12.5, color: "var(--hf-success-text-strong)", fontWeight: 600 }}>Saved</span>}
            </div>
          ) : <ModalActions onClose={onClose} onSubmit={submit} saving={saving} submitLabel="Save Profile" />}
          <SubmissionSettings />
        </>
      )}
    </>
  )
  if (inline) return <div style={{ maxWidth: 620 }}>{content}</div>
  return <Modal title="Agency Profile" onClose={onClose}>{content}</Modal>
}

// ── Clients & Requisitions section ────────────────────────────────────────────

export function ClientsSection({ initialClientId, profileUi }: { initialClientId?: string | null; profileUi?: ClientProfileUi }) {
  const [clients, setClients] = useState<AgencyClient[]>([])
  const [loading, setLoading] = useState(true)
  const [selected, setSelected] = useState<AgencyClient | null>(null)
  const [showNewClient, setShowNewClient] = useState(false)
  const [showEditClient, setShowEditClient] = useState(false)
  const defaultTab = profileUi ? "overview" : "requisitions"
  const [tab, setTab] = useState<ClientTab>(defaultTab)
  const [selectedRequisition, setSelectedRequisition] = useState<Requisition | null>(null)
  const [search, setSearch] = useState("")
  const [archiving, setArchiving] = useState(false)
  const [profile, setProfile] = useState<ClientProfileData | null>(null)
  const [profileError, setProfileError] = useState("")
  const [showDetails, setShowDetails] = useState(false)

  const reloadProfile = () => {
    if (!selected || !profileUi) return
    recruitmentAgencyApi.getClientProfile(selected.id).then(p => { setProfile(p); setProfileError("") })
      .catch((e: any) => setProfileError(e?.response?.data?.message ?? "Could not load this client's profile"))
  }
  useEffect(() => { setProfile(null); reloadProfile() }, [selected?.id])

  const refetch = () => {
    setLoading(true)
    recruitmentAgencyApi.getClients().then(res => {
      setClients(res.content)
      if (initialClientId) setSelected(cur => cur ?? res.content.find(c => c.id === initialClientId) ?? null)
    }).finally(() => setLoading(false))
  }
  useEffect(refetch, [])

  const visibleClients = clients.filter(c =>
    !search || c.tradingName.toLowerCase().includes(search.toLowerCase()))

  const toggleArchive = async () => {
    if (!selected) return
    setArchiving(true)
    try {
      if (selected.status === "INACTIVE") await recruitmentAgencyApi.reactivateClient(selected.id)
      else await recruitmentAgencyApi.deactivateClient(selected.id)
      const res = await recruitmentAgencyApi.getClients()
      setClients(res.content)
      setSelected(res.content.find(c => c.id === selected.id) ?? null)
    } finally { setArchiving(false) }
  }

  const extras = profileUi?.tabs ?? []
  const tabList: [string, string][] = TAB_ORDER
    .filter(id => BUILT_IN_TABS[id] || extras.some(t => t.id === id))
    .map(id => [id, BUILT_IN_TABS[id] ?? extras.find(t => t.id === id)!.label])
  const extraTab = extras.find(t => t.id === tab)

  return (
    <div style={{ display: "flex", minHeight: 560, border: `1px solid ${BORDER}`, borderRadius: 10, overflow: "hidden" }}>
      <div style={{ width: 280, borderRight: `1px solid ${BORDER}`, background: "var(--hf-surface)", display: "flex", flexDirection: "column" }}>
        <div style={{ padding: 14, borderBottom: `1px solid ${BORDER}`, display: "flex", justifyContent: "space-between", alignItems: "center" }}>
          <h2 style={{ fontSize: 14, fontWeight: 800, color: INK, margin: 0 }}>Clients</h2>
          <button onClick={() => setShowNewClient(true)} style={btnPrimary}>+ New</button>
        </div>
        <div style={{ padding: "10px 14px", borderBottom: `1px solid ${BORDER}` }}>
          <input placeholder="Search clients…" value={search} onChange={e => setSearch(e.target.value)}
            style={{ ...inputStyle, fontSize: 12.5 }} />
        </div>
        <div style={{ flex: 1, overflowY: "auto" as const }}>
          {loading ? <div style={{ padding: 16, color: FAINT, fontSize: 13 }}>Loading…</div> :
            visibleClients.length === 0 ? <div style={{ padding: 16, color: FAINT, fontSize: 13 }}>No clients match "{search}"</div> :
            visibleClients.map(c => (
              <button key={c.id} onClick={() => { setSelected(c); setTab(defaultTab); setSelectedRequisition(null) }}
                style={{ display: "block", width: "100%", textAlign: "left" as const, padding: "10px 14px",
                  background: selected?.id === c.id ? "var(--hf-info-soft)" : "none", border: "none", borderBottom: `1px solid ${BORDER}`, cursor: "pointer",
                  opacity: c.status === "INACTIVE" ? 0.55 : 1 }}>
                <div style={{ fontSize: 13, fontWeight: 700, color: INK }}>{c.tradingName}</div>
                <div style={{ fontSize: 11, color: FAINT, marginTop: 2 }}>
                  {c.status === "INACTIVE" ? "Inactive" : `${c.effectivePlacementFeePct}% placement fee`}
                </div>
              </button>
            ))}
        </div>
      </div>

      <div style={{ flex: 1, overflowY: "auto" as const, background: CANVAS, padding: "20px 28px" }}>
        {!selected ? (
          <div style={{ display: "flex", alignItems: "center", justifyContent: "center", minHeight: 300, color: FAINT, fontSize: 14 }}>
            Select a client, or add a new one
          </div>
        ) : selectedRequisition ? (
          <PlacementsView requisition={selectedRequisition} onBack={() => setSelectedRequisition(null)} />
        ) : (
          <>
            <div style={{ display: "flex", justifyContent: "space-between", alignItems: "flex-start", marginBottom: 4 }}>
              <h1 style={{ fontSize: 18, fontWeight: 800, color: INK, margin: 0 }}>{selected.tradingName}</h1>
              <div style={{ display: "flex", gap: 8 }}>
                <button onClick={() => setShowEditClient(true)} style={btnSecondary}>Edit</button>
                <button onClick={toggleArchive} disabled={archiving}
                  style={{ ...btnSecondary, color: selected.status === "INACTIVE" ? "var(--hf-success-text-strong)" : "var(--hf-danger-text)",
                    borderColor: selected.status === "INACTIVE" ? "var(--hf-success-solid-strong)" : "var(--hf-danger)" }}>
                  {archiving ? "…" : selected.status === "INACTIVE" ? "Reactivate" : "Deactivate"}
                </button>
              </div>
            </div>
            <p style={{ fontSize: 12, color: MUTED, marginBottom: 16 }}>{selected.industry ?? "No industry set"}</p>
            {profileUi && profile && <profileUi.Summary profile={profile} onEditDetails={() => setShowDetails(true)} />}
            {profileUi && !profile && profileError && <ErrorBox text={profileError} />}
            <div style={{ display: "flex", gap: 4, borderBottom: `1px solid ${BORDER}`, marginBottom: 16, flexWrap: "wrap" as const }}>
              {tabList.map(([id, label]) => (
                <button key={id} onClick={() => setTab(id)} style={{
                  padding: "7px 12px", background: "none", border: "none",
                  borderBottom: tab === id ? `2px solid ${NAVY}` : "2px solid transparent",
                  color: tab === id ? NAVY_TEXT : MUTED, fontWeight: tab === id ? 700 : 500, fontSize: 12.5, cursor: "pointer", marginBottom: -1,
                }}>{label}</button>
              ))}
            </div>
            {extraTab && (profile ? extraTab.render({ client: selected, profile, reload: reloadProfile, openTab: setTab, editDetails: () => setShowDetails(true) })
              : !profileError && <Empty text="Loading…" />)}
            {tab === "requisitions" && <RequisitionsTab client={selected} onSelectRequisition={setSelectedRequisition} Form={profileUi?.RequisitionForm} />}
            {tab === "agreements" && <AgreementsTab clientId={selected.id} />}
            {tab === "invoices" && <InvoicesTab client={selected} />}
            {tab === "portal" && <PortalAccessTab client={selected} />}
          </>
        )}
      </div>

      {showNewClient && <NewClientModal onClose={() => setShowNewClient(false)} onCreated={() => { setShowNewClient(false); refetch() }} />}
      {showDetails && profile && profileUi && (
        <profileUi.DetailsModal profile={profile} onClose={() => setShowDetails(false)} onSaved={() => { setShowDetails(false); reloadProfile() }} />
      )}
      {showEditClient && selected && (
        <EditClientModal client={selected} onClose={() => setShowEditClient(false)}
          onSaved={updated => { setShowEditClient(false); setSelected(updated); refetch(); reloadProfile() }} />
      )}
    </div>
  )
}

function EditClientModal({ client, onClose, onSaved }: { client: AgencyClient; onClose: () => void; onSaved: (c: AgencyClient) => void }) {
  const [tradingName, setTradingName] = useState(client.tradingName)
  const [industry, setIndustry] = useState(client.industry ?? "")
  const [placementFeePct, setPlacementFeePct] = useState(client.placementFeePct != null ? String(client.placementFeePct) : "")
  const [guaranteeDays, setGuaranteeDays] = useState(client.guaranteePeriodDays != null ? String(client.guaranteePeriodDays) : "60")
  const [saving, setSaving] = useState(false)
  const [error, setError] = useState("")

  const submit = async () => {
    if (!tradingName) { setError("Trading name is required"); return }
    setSaving(true); setError("")
    try {
      const updated = await recruitmentAgencyApi.updateClient(client.id, {
        tradingName, industry,
        placementFeePct: placementFeePct ? Number(placementFeePct) : undefined,
        guaranteePeriodDays: guaranteeDays ? Number(guaranteeDays) : undefined,
      })
      onSaved(updated)
    } catch (e: any) {
      setError(e.response?.data?.message ?? "Failed to save client")
    } finally { setSaving(false) }
  }

  return (
    <Modal title="Edit Agency Client" onClose={onClose}>
      <Field label="Trading name"><input value={tradingName} onChange={e => setTradingName(e.target.value)} style={inputStyle} /></Field>
      <Field label="Industry (optional)"><input value={industry} onChange={e => setIndustry(e.target.value)} style={inputStyle} /></Field>
      <div style={{ display: "flex", gap: 10 }}>
        <Field label="Placement fee % (blank = agency default)"><input type="number" value={placementFeePct} onChange={e => setPlacementFeePct(e.target.value)} style={inputStyle} /></Field>
        <Field label="Guarantee period (days)"><input type="number" value={guaranteeDays} onChange={e => setGuaranteeDays(e.target.value)} style={inputStyle} /></Field>
      </div>
      {error && <ErrorBox text={error} />}
      <ModalActions onClose={onClose} onSubmit={submit} saving={saving} submitLabel="Save Changes" />
    </Modal>
  )
}

function RequisitionsTab({ client, onSelectRequisition, Form }: { client: AgencyClient; onSelectRequisition: (r: Requisition) => void; Form?: ClientProfileUi["RequisitionForm"] }) {
  const [requisitions, setRequisitions] = useState<Requisition[]>([])
  const [loading, setLoading] = useState(true)
  const [showNew, setShowNew] = useState(false)
  const [cancellingId, setCancellingId] = useState<string | null>(null)
  const [reopeningId, setReopeningId] = useState<string | null>(null)
  const [editing, setEditing] = useState<Requisition | null>(null)
  const [sharing, setSharing] = useState<Requisition | null>(null)

  const refetch = () => {
    setLoading(true)
    recruitmentAgencyApi.getRequisitionsForClient(client.id).then(setRequisitions).finally(() => setLoading(false))
  }
  useEffect(refetch, [client.id])

  const handleCancel = async (e: React.MouseEvent, id: string) => {
    e.stopPropagation()
    if (!confirm("Cancel this requisition? This can't be undone from here.")) return
    setCancellingId(id)
    try {
      await recruitmentAgencyApi.cancelRequisition(id)
      refetch()
    } finally { setCancellingId(null) }
  }

  // NEW: reopenRequisition — real backend endpoint, didn't exist before
  // this pass. Real motivated case: a PLACED candidate later fails their
  // guarantee period (RecAgencyPlacement's own scope note admits this
  // workflow was never built) — the requisition needs to come back to
  // OPEN to search for a replacement. Also covers undoing an accidental
  // CANCELLED/ON_HOLD.
  const handleReopen = async (e: React.MouseEvent, id: string) => {
    e.stopPropagation()
    setReopeningId(id)
    try {
      await recruitmentAgencyApi.reopenRequisition(id)
      refetch()
    } catch (err: any) {
      alert(err.response?.data?.message ?? "Failed to reopen requisition")
    } finally { setReopeningId(null) }
  }

  return (
    <div>
      <div style={{ display: "flex", justifyContent: "flex-end", marginBottom: 10 }}>
        <button onClick={() => setShowNew(true)} style={btnPrimary}>+ New role</button>
      </div>
      {loading ? <Empty text="Loading…" /> : requisitions.length === 0 ? <Empty text="No requisitions yet." /> : (
        <div style={{ display: "flex", flexDirection: "column", gap: 8 }}>
          {requisitions.map(r => (
            <div key={r.id} onClick={() => onSelectRequisition(r)}
              style={{ textAlign: "left" as const, padding: "12px 16px", background: "var(--hf-surface)", border: `1px solid ${BORDER}`, borderRadius: 8, cursor: "pointer" }}>
              <div style={{ display: "flex", justifyContent: "space-between", alignItems: "center" }}>
                <div>
                  <span style={{ fontWeight: 700, fontSize: 13.5, color: INK }}>{r.title}</span>
                  <span style={{ marginLeft: 8, fontSize: 11.5, color: FAINT }}>{r.requisitionNumber}</span>
                </div>
                <div style={{ display: "flex", alignItems: "center", gap: 8 }}>
                  <StatusBadge status={r.status} />
                  {/* NEW: edit — updateRequisition, real new backend endpoint */}
                  <button onClick={e => { e.stopPropagation(); setEditing(r) }}
                    style={{ ...btnSecondary, padding: "3px 8px", fontSize: 11 }}>Edit</button>
                  <button onClick={e => { e.stopPropagation(); setSharing(r) }}
                    style={{ ...btnSecondary, padding: "3px 8px", fontSize: 11 }}>Candidates</button>
                  {r.status === "OPEN" && (
                    <button onClick={e => handleCancel(e, r.id)} disabled={cancellingId === r.id}
                      style={{ ...btnSecondary, padding: "3px 8px", fontSize: 11, color: "var(--hf-danger-text)", borderColor: "var(--hf-danger)" }}>
                      {cancellingId === r.id ? "…" : "Cancel"}
                    </button>
                  )}
                  {/* NEW: reopen — see handleReopen comment above for why this matters */}
                  {r.status !== "OPEN" && (
                    <button onClick={e => handleReopen(e, r.id)} disabled={reopeningId === r.id}
                      style={{ ...btnSecondary, padding: "3px 8px", fontSize: 11, color: "var(--hf-success-text-strong)", borderColor: "var(--hf-success-solid-strong)" }}>
                      {reopeningId === r.id ? "…" : "Reopen"}
                    </button>
                  )}
                </div>
              </div>
              <div style={{ fontSize: 11.5, color: FAINT, marginTop: 4 }}>
                {r.location ?? "No location"} · {r.candidateCount} candidate{r.candidateCount !== 1 ? "s" : ""} in pipeline
                {r.salaryMin && ` · ${fmtR(r.salaryMin)}–${fmtR(r.salaryMax)}`}
              </div>
            </div>
          ))}
        </div>
      )}
      {showNew && (Form
        ? <Form clientId={client.id} onClose={() => setShowNew(false)} onSaved={() => { setShowNew(false); refetch() }} />
        : <NewRequisitionModal clientId={client.id} onClose={() => setShowNew(false)} onCreated={() => { setShowNew(false); refetch() }} />)}
      {sharing && <RoleVisibilityModal requisitionId={sharing.id} title={sharing.title} onClose={() => setSharing(null)} />}
      {editing && (Form
        ? <Form clientId={client.id} requisition={editing} onClose={() => setEditing(null)} onSaved={() => { setEditing(null); refetch() }} />
        : <EditRequisitionModal requisition={editing} onClose={() => setEditing(null)} onSaved={() => { setEditing(null); refetch() }} />)}
    </div>
  )
}

function NewRequisitionModal({ clientId, onClose, onCreated }: { clientId: string; onClose: () => void; onCreated: () => void }) {
  const [title, setTitle] = useState("")
  const [location, setLocation] = useState("")
  const [salaryMin, setSalaryMin] = useState("")
  const [salaryMax, setSalaryMax] = useState("")
  const [saving, setSaving] = useState(false)
  const [error, setError] = useState("")

  const submit = async () => {
    if (!title) { setError("Title is required"); return }
    setSaving(true); setError("")
    try {
      await recruitmentAgencyApi.createRequisition({
        clientId, title, location,
        salaryMin: salaryMin ? Number(salaryMin) : undefined,
        salaryMax: salaryMax ? Number(salaryMax) : undefined,
      })
      onCreated()
    } catch (e: any) {
      setError(e.response?.data?.message ?? "Failed to create requisition")
    } finally { setSaving(false) }
  }

  return (
    <Modal title="New role" onClose={onClose}>
      <Field label="Job title"><input value={title} onChange={e => setTitle(e.target.value)} style={inputStyle} /></Field>
      <Field label="Location (optional)"><input value={location} onChange={e => setLocation(e.target.value)} style={inputStyle} /></Field>
      <div style={{ display: "flex", gap: 10 }}>
        <Field label="Salary min (optional)"><input type="number" value={salaryMin} onChange={e => setSalaryMin(e.target.value)} style={inputStyle} /></Field>
        <Field label="Salary max (optional)"><input type="number" value={salaryMax} onChange={e => setSalaryMax(e.target.value)} style={inputStyle} /></Field>
      </div>
      {error && <ErrorBox text={error} />}
      <ModalActions onClose={onClose} onSubmit={submit} saving={saving} submitLabel="Create Requisition" />
    </Modal>
  )
}

// NEW: closes the requisition-edit gap. updateRequisition() is a real,
// new backend endpoint (PUT /requisitions/{id}) — didn't exist before
// this pass, since createRequisition/cancelRequisition were the only
// mutation endpoints RequisitionsTab had to work with.
function EditRequisitionModal({ requisition, onClose, onSaved }: { requisition: Requisition; onClose: () => void; onSaved: () => void }) {
  const [title, setTitle] = useState(requisition.title)
  const [location, setLocation] = useState(requisition.location ?? "")
  const [salaryMin, setSalaryMin] = useState(requisition.salaryMin != null ? String(requisition.salaryMin) : "")
  const [salaryMax, setSalaryMax] = useState(requisition.salaryMax != null ? String(requisition.salaryMax) : "")
  const [saving, setSaving] = useState(false)
  const [error, setError] = useState("")

  const submit = async () => {
    if (!title) { setError("Title is required"); return }
    setSaving(true); setError("")
    try {
      await recruitmentAgencyApi.updateRequisition(requisition.id, {
        title, location,
        salaryMin: salaryMin ? Number(salaryMin) : undefined,
        salaryMax: salaryMax ? Number(salaryMax) : undefined,
      })
      onSaved()
    } catch (e: any) {
      setError(e.response?.data?.message ?? "Failed to save requisition")
    } finally { setSaving(false) }
  }

  return (
    <Modal title="Edit Requisition" onClose={onClose}>
      <Field label="Job title"><input value={title} onChange={e => setTitle(e.target.value)} style={inputStyle} /></Field>
      <Field label="Location (optional)"><input value={location} onChange={e => setLocation(e.target.value)} style={inputStyle} /></Field>
      <div style={{ display: "flex", gap: 10 }}>
        <Field label="Salary min (optional)"><input type="number" value={salaryMin} onChange={e => setSalaryMin(e.target.value)} style={inputStyle} /></Field>
        <Field label="Salary max (optional)"><input type="number" value={salaryMax} onChange={e => setSalaryMax(e.target.value)} style={inputStyle} /></Field>
      </div>
      {error && <ErrorBox text={error} />}
      <ModalActions onClose={onClose} onSubmit={submit} saving={saving} submitLabel="Save Changes" />
    </Modal>
  )
}

export function PlacementsView({ requisition, onBack }: { requisition: Requisition; onBack: () => void }) {
  const [placements, setPlacements] = useState<Placement[]>([])
  const [loading, setLoading] = useState(true)
  const [showSubmit, setShowSubmit] = useState(false)
  const [markPlacedFor, setMarkPlacedFor] = useState<Placement | null>(null)
  const [historyFor, setHistoryFor] = useState<Placement | null>(null)
  const [stageError, setStageError] = useState("")

  const refetch = () => {
    setLoading(true)
    recruitmentAgencyApi.getPlacements(requisition.id).then(setPlacements).finally(() => setLoading(false))
  }
  useEffect(refetch, [requisition.id])

  const handleAdvance = async (p: Placement, toStage: string) => {
    if (toStage === "PLACED") { setMarkPlacedFor(p); return }
    setStageError("")
    try {
      await recruitmentAgencyApi.advanceStage(p.id, toStage)
    } catch (e: any) {
      setStageError(e.response?.data?.message ?? "Could not move this candidate to that stage")
    }
    refetch()
  }

  return (
    <div>
      <button onClick={onBack} style={{ background: "none", border: "none", color: MUTED, fontSize: 12.5, cursor: "pointer", marginBottom: 12 }}>← Back to requisitions</button>
      <h2 style={{ fontSize: 16, fontWeight: 800, color: INK, marginBottom: 2 }}>{requisition.title}</h2>
      <p style={{ fontSize: 12, color: MUTED, marginBottom: 16 }}>{requisition.requisitionNumber} · <StatusBadge status={requisition.status} /></p>

      <ApplicationsPanel requisitionId={requisition.id} open={requisition.status === "OPEN"} onSubmitted={refetch} />
      <RoleInterviewsPanel requisitionId={requisition.id} open={requisition.status === "OPEN"} />

      <div style={{ display: "flex", justifyContent: "space-between", alignItems: "center", marginBottom: 10 }}>
        <h3 style={{ fontSize: 13.5, fontWeight: 800, color: INK, margin: 0 }}>Submitted to the client</h3>
        <button onClick={() => setShowSubmit(true)} style={btnSecondary} disabled={requisition.status !== "OPEN"}>Submit directly (skip screening)</button>
      </div>
      {stageError && <ErrorBox text={stageError} />}

      {loading ? <Empty text="Loading…" /> : placements.length === 0 ? <Empty text="No candidates submitted yet." /> : (
        <div style={{ display: "flex", flexDirection: "column", gap: 8 }}>
          {placements.map(p => (
            <div key={p.id} style={{ padding: "12px 16px", background: "var(--hf-surface)", border: `1px solid ${BORDER}`, borderRadius: 8 }}>
              <div style={{ display: "flex", justifyContent: "space-between", alignItems: "center" }}>
                <span style={{ fontWeight: 700, fontSize: 13.5, color: INK }}>{p.candidateName}</span>
                <div style={{ display: "flex", alignItems: "center", gap: 8 }}>
                  {/* NEW: stage history — getStageHistory() already
                      existed fully in the API client, nothing rendered it */}
                  <button onClick={() => setHistoryFor(p)}
                    style={{ fontSize: 11, color: MUTED, background: "none", border: "none", cursor: "pointer", textDecoration: "underline" }}>
                    History
                  </button>
                  <StatusBadge status={p.stage} />
                </div>
              </div>
              <div style={{ fontSize: 11.5, color: FAINT, marginTop: 4 }}>
                {p.consentOnFile ? "✓ Consent on file" : "No consent on file"} · {p.agreementOnFile ? "✓ Agreement in force" : "No agreement in force"} at submission
              </div>
              {p.placementFeeAmount != null && (
                <div style={{ fontSize: 12, color: MUTED, marginTop: 4 }}>
                  Offered {fmtR(p.offeredSalary)} · Fee {fmtR(p.placementFeeAmount)}
                  {p.feePct != null && ` (${p.feePct}%${p.feeSource ? `, ${p.feeSource === "AGREEMENT" ? "from agreement" : p.feeSource === "CLIENT" ? "client rate" : p.feeSource === "REPLACEMENT" ? "free replacement" : "agency default"}` : ""})`}
                  {p.guaranteeEndsAt && ` · Guarantee ends ${fmtD(p.guaranteeEndsAt)}`}
                </div>
              )}
              {!TERMINAL_STAGES.includes(p.stage) && p.stage !== "PLACED" && (
                <div style={{ marginTop: 8 }}>
                  <select onChange={e => e.target.value && handleAdvance(p, e.target.value)} value=""
                    style={{ ...inputStyle, width: "auto", fontSize: 12 }}>
                    <option value="">Advance stage…</option>
                    {ADVANCE_STAGE_CHOICES.filter(s => s !== p.stage).map(s => <option key={s} value={s}>{s.replace(/_/g, " ")}</option>)}
                    <option value="REJECTED_BY_CLIENT">Rejected by client</option>
                    <option value="WITHDRAWN">Withdrawn</option>
                    <option value="CANDIDATE_DECLINED">Candidate declined</option>
                  </select>
                </div>
              )}
              {p.stage === "PLACED" && (
                <GenerateInvoiceButton placement={p} />
              )}
              {p.stage === "FAILED_GUARANTEE" && <ReplacementButton placement={p} />}
            </div>
          ))}
        </div>
      )}

      {showSubmit && <SubmitCandidateModal requisitionId={requisition.id} onClose={() => setShowSubmit(false)} onSubmitted={() => { setShowSubmit(false); refetch() }} />}
      {markPlacedFor && <MarkPlacedModal placement={markPlacedFor} onClose={() => setMarkPlacedFor(null)} onConfirmed={() => { setMarkPlacedFor(null); refetch() }} />}
      {historyFor && <StageHistoryModal placement={historyFor} onClose={() => setHistoryFor(null)} />}
    </div>
  )
}

// NEW: getStageHistory() already existed fully on the backend and in
// recruitmentAgencyApi — nothing in the UI ever called it before this.
// UNVERIFIED: StageHistory's real field names (fromStage/toStage/notes/
// changedAt/id) are inferred from stageHistoryRepo.save(...)'s
// constructor call order in RecruitmentAgencyService, not from the
// response DTO directly — check against the real StageHistory type if
// this renders blank or wrong fields.
function StageHistoryModal({ placement, onClose }: { placement: Placement; onClose: () => void }) {
  const [history, setHistory] = useState<any[]>([])
  const [loading, setLoading] = useState(true)

  useEffect(() => {
    recruitmentAgencyApi.getStageHistory(placement.id).then(setHistory).finally(() => setLoading(false))
  }, [placement.id])

  return (
    <Modal title={`Stage History — ${placement.candidateName}`} onClose={onClose}>
      {loading ? (
        <div style={{ color: FAINT, fontSize: 13, padding: "12px 0" }}>Loading…</div>
      ) : history.length === 0 ? (
        <div style={{ color: FAINT, fontSize: 13, padding: "12px 0" }}>No history recorded.</div>
      ) : (
        <div style={{ display: "flex", flexDirection: "column", gap: 8 }}>
          {history.map((h: any, i: number) => (
            <div key={h.id ?? i} style={{ padding: "8px 10px", background: CANVAS, borderRadius: 6, fontSize: 12.5 }}>
              <div style={{ fontWeight: 700, color: INK }}>
                {h.fromStage ? `${h.fromStage.replace(/_/g, " ")} → ` : ""}{h.toStage?.replace(/_/g, " ")}
              </div>
              {h.notes && <div style={{ color: MUTED, marginTop: 2 }}>{h.notes}</div>}
              <div style={{ color: FAINT, marginTop: 2, fontSize: 11 }}>{fmtD(h.changedAt)}</div>
            </div>
          ))}
        </div>
      )}
      <div style={{ display: "flex", justifyContent: "flex-end", marginTop: 14 }}>
        <button onClick={onClose} style={btnSecondary}>Close</button>
      </div>
    </Modal>
  )
}

/** After a guarantee failure the client is owed a free replacement: this opens it as a new role marked as the replacement. */
function ReplacementButton({ placement }: { placement: Placement }) {
  const navigate = useNavigate()
  const [busy, setBusy] = useState(false)
  const [error, setError] = useState("")
  const open = async () => {
    setBusy(true); setError("")
    try {
      const role = await recruitmentAgencyApi.openReplacementSearch(placement.id)
      navigate(`/recruitment-agency/roles?role=${role.id}`)
    } catch (e: any) { setError(e.response?.data?.message ?? "Could not open the replacement search") } finally { setBusy(false) }
  }
  return (
    <div style={{ marginTop: 8 }}>
      <button onClick={open} disabled={busy} style={btnSecondary}>{busy ? "Opening…" : "Open replacement search"}</button>
      <span style={{ fontSize: 11.5, color: MUTED, marginLeft: 8 }}>A new role for the same job. The candidate placed on it carries no fee.</span>
      {error && <ErrorBox text={error} />}
    </div>
  )
}

function GenerateInvoiceButton({ placement }: { placement: Placement }) {
  const [generating, setGenerating] = useState(false)
  const [done, setDone] = useState(false)
  const vat = useInvoiceVat({ lines: ["Placement fee"], supplies: ["PLACEMENT"] })

  const generate = async () => {
    setGenerating(true)
    try {
      const today = new Date().toISOString().slice(0, 10)
      // No due date is sent: the client's agreement payment terms decide it (30 days when there is no agreement).
      await recruitmentAgencyApi.generateInvoice(placement.id, { invoiceDate: today, includeVat: true, ...vat.body })
      setDone(true)
    } catch (e: any) {
      alert(e.response?.data?.message ?? "Failed to generate invoice")
    } finally { setGenerating(false) }
  }

  if (done) return <div style={{ marginTop: 8, fontSize: 12, color: "var(--hf-success-text-strong)", fontWeight: 600 }}>✓ Invoice generated — see the Invoices tab</div>
  return <>{vat.view}<button onClick={generate} disabled={generating || !!vat.problem} style={{ ...btnSecondary, marginTop: 8 }}>{generating ? "Generating…" : "Generate Invoice"}</button></>
}

function SubmitCandidateModal({ requisitionId, onClose, onSubmitted }: { requisitionId: string; onClose: () => void; onSubmitted: () => void }) {
  const [search, setSearch] = useState("")
  const [results, setResults] = useState<Candidate[]>([])
  const [submitting, setSubmitting] = useState<string | null>(null)
  const [error, setError] = useState("")

  useEffect(() => {
    const t = setTimeout(() => {
      recruitmentAgencyApi.searchCandidates(search).then(res => setResults(res.content))
    }, 250)
    return () => clearTimeout(t)
  }, [search])

  const submit = async (candidateId: string) => {
    setSubmitting(candidateId); setError("")
    try {
      await recruitmentAgencyApi.submitCandidate(requisitionId, candidateId)
      onSubmitted()
    } catch (e: any) {
      setError(e.response?.data?.message ?? "Failed to submit candidate")
      setSubmitting(null)
    }
  }

  return (
    <Modal title="Submit a Candidate" onClose={onClose}>
      <input placeholder="Search the candidate pool…" value={search} onChange={e => setSearch(e.target.value)} style={{ ...inputStyle, marginBottom: 10 }} autoFocus />
      {error && <ErrorBox text={error} />}
      <div style={{ maxHeight: 280, overflowY: "auto" as const }}>
        {results.map(c => (
          <div key={c.id} style={{ display: "flex", justifyContent: "space-between", alignItems: "center", padding: "8px 0", borderBottom: `1px solid ${BORDER}` }}>
            <div>
              <div style={{ fontSize: 13, fontWeight: 700, color: INK }}>{c.fullName}</div>
              <div style={{ fontSize: 11.5, color: FAINT }}>{c.currentTitle ?? "No title set"}</div>
            </div>
            <button onClick={() => submit(c.id)} disabled={submitting === c.id} style={btnPrimary}>
              {submitting === c.id ? "…" : "Submit"}
            </button>
          </div>
        ))}
        {results.length === 0 && <div style={{ padding: 16, color: FAINT, fontSize: 13, textAlign: "center" as const }}>No candidates found — try a different search, or add one in the Candidate Pool tab first.</div>}
      </div>
      <div style={{ display: "flex", justifyContent: "flex-end", marginTop: 14 }}>
        <button onClick={onClose} style={btnSecondary}>Close</button>
      </div>
    </Modal>
  )
}

function MarkPlacedModal({ placement, onClose, onConfirmed }: { placement: Placement; onClose: () => void; onConfirmed: () => void }) {
  const [salary, setSalary] = useState("")
  const [saving, setSaving] = useState(false)
  const [error, setError] = useState("")

  const submit = async () => {
    if (!salary) { setError("Offered salary is required"); return }
    setSaving(true); setError("")
    try {
      await recruitmentAgencyApi.markPlaced(placement.id, Number(salary))
      onConfirmed()
    } catch (e: any) {
      setError(e.response?.data?.message ?? "Failed to confirm placement")
    } finally { setSaving(false) }
  }

  return (
    <Modal title={`Confirm Placement — ${placement.candidateName}`} onClose={onClose}>
      <p style={{ fontSize: 12.5, color: MUTED, marginBottom: 12 }}>
        This computes the placement fee, marks the requisition filled, and withdraws any other candidates still in the pipeline for this role.
      </p>
      <Field label="Offered annual salary"><input type="number" value={salary} onChange={e => setSalary(e.target.value)} style={inputStyle} /></Field>
      {error && <ErrorBox text={error} />}
      <ModalActions onClose={onClose} onSubmit={submit} saving={saving} submitLabel="Confirm Placement" />
    </Modal>
  )
}

function InvoicesTab({ client }: { client: AgencyClient }) {
  const [invoices, setInvoices] = useState<AgencyInvoice[]>([])
  const [loading, setLoading] = useState(true)
  const [payingInvoice, setPayingInvoice] = useState<AgencyInvoice | null>(null)
  const [creditingInvoice, setCreditingInvoice] = useState<AgencyInvoice | null>(null)
  const [refundingInvoice, setRefundingInvoice] = useState<AgencyInvoice | null>(null)

  const refetch = () => {
    setLoading(true)
    recruitmentAgencyApi.getInvoices(client.id).then(res => setInvoices(res.content)).finally(() => setLoading(false))
  }
  useEffect(refetch, [client.id])

  const handleSend = async (id: string) => { await recruitmentAgencyApi.sendInvoice(id); refetch() }

  return (
    <div>
      <p style={{ fontSize: 12, color: MUTED, marginBottom: 10 }}>Generate invoices from a placement's row once it's PLACED (Roles tab).</p>
      {loading ? <Empty text="Loading…" /> : invoices.length === 0 ? <Empty text="No invoices yet." /> : (
        <Table headers={["Invoice #", "Description", "Total", "Balance", "Status", ""]}>
          {invoices.map(inv => (
            <tr key={inv.id} style={rowStyle}>
              <td style={cellStyle}>{inv.invoiceNumber}</td>
              <td style={cellStyle}>{inv.description}</td>
              <td style={cellStyle}>{fmtR(inv.total)}<VatNote invoice={inv} /></td>
              <td style={cellStyle}>
                {fmtR(inv.balance)}
                {!!inv.creditedAmount && <div style={{ fontSize: 11, color: MUTED }}>Credited {fmtR(inv.creditedAmount)}</div>}
                {!!inv.refundDue && <div style={{ fontSize: 11, fontWeight: 700 }}>Refund due to client {fmtR(inv.refundDue)}</div>}
              </td>
              <td style={cellStyle}>
                <StatusBadge status={inv.status} />
                {inv.creditNoteRequired && <div style={{ fontSize: 11, fontWeight: 700, marginTop: 3 }}>Credit note needed{inv.creditNoteReason ? `: ${inv.creditNoteReason}` : ""}</div>}
              </td>
              <td style={cellStyle}>
                <div style={{ display: "flex", gap: 6 }}>
                  {inv.status === "DRAFT" && <button onClick={() => handleSend(inv.id)} style={btnSecondary}>Send</button>}
                  {["SENT", "PARTIAL", "OVERDUE"].includes(inv.status) && inv.balance > 0 && (
                    <button onClick={() => setPayingInvoice(inv)} style={btnSecondary}>Record Payment</button>
                  )}
                  {inv.status !== "CREDITED" && (
                    <button onClick={() => setCreditingInvoice(inv)} style={btnSecondary}>Credit note</button>
                  )}
                  {!!inv.refundDue && <button onClick={() => setRefundingInvoice(inv)} style={btnSecondary}>Record refund</button>}
                </div>
              </td>
            </tr>
          ))}
        </Table>
      )}
      {payingInvoice && (
        <RecordPaymentModal invoice={payingInvoice} onClose={() => setPayingInvoice(null)}
          onRecorded={() => { setPayingInvoice(null); refetch() }} />
      )}
      {creditingInvoice && (
        <CreditNoteModal invoice={creditingInvoice} onClose={() => setCreditingInvoice(null)}
          onIssued={() => { setCreditingInvoice(null); refetch() }} />
      )}
      {refundingInvoice && (
        <RefundModal invoice={refundingInvoice} onClose={() => setRefundingInvoice(null)}
          onRecorded={() => { setRefundingInvoice(null); refetch() }} />
      )}
    </div>
  )
}

/** Which bank account the money moved through. With one account it is chosen for you; without any the entry is still saved and flagged in Accounting. */
export function BankAccountField({ accounts, value, onChange }: { accounts: { id: string; bankName: string; accountName: string; accountNumber?: string | null }[]; value: string; onChange: (id: string) => void }) {
  if (accounts.length === 0) {
    return <p style={{ fontSize: 12, color: MUTED, margin: "0 0 12px" }}>No bank account is linked in Accounting, so this will be saved but not posted to the ledger until one is.</p>
  }
  return (
    <Field label="Bank account">
      <select value={value} onChange={e => onChange(e.target.value)} style={inputStyle}>
        {accounts.length > 1 && <option value="">Choose the account…</option>}
        {accounts.map(b => <option key={b.id} value={b.id}>{b.bankName} · {b.accountName}{b.accountNumber ? ` ···${String(b.accountNumber).slice(-4)}` : ""}</option>)}
      </select>
    </Field>
  )
}

/** Paying a client back after a paid invoice was credited. */
export function RefundModal({ invoice, onClose, onRecorded }: { invoice: AgencyInvoice; onClose: () => void; onRecorded: () => void }) {
  const due = invoice.refundDue ?? 0
  const [amount, setAmount] = useState(String(due))
  const [date, setDate] = useState(new Date().toISOString().slice(0, 10))
  const [method, setMethod] = useState("EFT")
  const [reference, setReference] = useState("")
  const accounts = useReceivingAccounts()
  const [bank, setBank] = useState("")
  const bankId = bank || (accounts.length === 1 ? accounts[0].id : "")
  const [saving, setSaving] = useState(false)
  const [error, setError] = useState("")

  const submit = async () => {
    const n = Number(amount)
    if (!n || n <= 0) { setError("Enter the amount to refund"); return }
    if (n > due) { setError(`The most you can refund is ${fmtR(due)}`); return }
    setSaving(true); setError("")
    try {
      await recruitmentAgencyApi.recordRefund(invoice.id, { amount: n, refundedOn: date, method, reference: reference || undefined, bankAccountId: bankId || undefined })
      onRecorded()
    } catch (e: any) { setError(e.response?.data?.message ?? "Failed to record the refund") } finally { setSaving(false) }
  }

  return (
    <Modal title={`Record refund: ${invoice.invoiceNumber}`} onClose={onClose}>
      <p style={{ fontSize: 12.5, color: MUTED, marginBottom: 12 }}>The client has overpaid after a credit note. Still to be paid back: {fmtR(due)}. Record the refund once you have paid it.</p>
      <Field label="Amount"><input type="number" value={amount} onChange={e => setAmount(e.target.value)} style={inputStyle} /></Field>
      <div style={{ display: "flex", gap: 10 }}>
        <Field label="Date paid"><input type="date" value={date} max={new Date().toISOString().slice(0, 10)} onChange={e => setDate(e.target.value)} style={inputStyle} /></Field>
        <Field label="Method">
          <select value={method} onChange={e => setMethod(e.target.value)} style={inputStyle}>
            <option value="EFT">EFT</option><option value="CARD">Card</option><option value="CASH">Cash</option><option value="OTHER">Other</option>
          </select>
        </Field>
      </div>
      <Field label="Reference (optional)"><input value={reference} onChange={e => setReference(e.target.value)} style={inputStyle} /></Field>
      <BankAccountField accounts={accounts} value={bankId} onChange={setBank} />
      {error && <ErrorBox text={error} />}
      <ModalActions onClose={onClose} onSubmit={submit} saving={saving} submitLabel="Record refund" />
    </Modal>
  )
}

export function CreditNoteModal({ invoice, onClose, onIssued }: { invoice: AgencyInvoice; onClose: () => void; onIssued: () => void }) {
  const creditable = Math.max(0, invoice.total - (invoice.creditedAmount ?? 0))
  const [amount, setAmount] = useState(String(creditable))
  const [reason, setReason] = useState(invoice.creditNoteReason ?? "")
  const [notes, setNotes] = useState<CreditNote[]>([])
  const [saving, setSaving] = useState(false)
  const [error, setError] = useState("")
  useEffect(() => { recruitmentAgencyApi.getCreditNotes(invoice.id).then(setNotes).catch(() => {}) }, [invoice.id])

  const submit = async () => {
    const n = Number(amount)
    if (!n || n <= 0) { setError("Enter the amount to credit"); return }
    if (n > creditable) { setError(`The most you can credit is ${fmtR(creditable)}`); return }
    if (!reason.trim()) { setError("Say why the credit note is being issued"); return }
    setSaving(true); setError("")
    try {
      await recruitmentAgencyApi.issueCreditNote(invoice.id, { amount: n, reason: reason.trim() })
      onIssued()
    } catch (e: any) {
      setError(e.response?.data?.message ?? "Failed to issue the credit note")
    } finally { setSaving(false) }
  }

  return (
    <Modal title={`Credit note — ${invoice.invoiceNumber}`} onClose={onClose}>
      <p style={{ fontSize: 12.5, color: MUTED, marginBottom: 8 }}>
        Invoice total {fmtR(invoice.total)} · can still be credited: {fmtR(creditable)} (VAT is credited in proportion).
      </p>
      <div style={{ display: "flex", gap: 6, marginBottom: 8 }}>
        <button type="button" style={btnSecondary} onClick={() => setAmount(String(creditable))}>Full</button>
        <button type="button" style={btnSecondary} onClick={() => setAmount((creditable / 2).toFixed(2))}>Half</button>
      </div>
      <Field label="Amount to credit (incl. VAT)"><input type="number" value={amount} onChange={e => setAmount(e.target.value)} style={inputStyle} /></Field>
      <Field label="Reason"><input value={reason} onChange={e => setReason(e.target.value)} style={inputStyle} placeholder="e.g. Candidate left on day 20 of the guarantee" /></Field>
      {notes.length > 0 && (
        <div style={{ fontSize: 12, color: MUTED, marginBottom: 8 }}>
          Already issued: {notes.map(n => `${n.creditNoteNumber} (${fmtR(n.total)})`).join(", ")}
        </div>
      )}
      {error && <ErrorBox text={error} />}
      <ModalActions onClose={onClose} onSubmit={submit} saving={saving} submitLabel="Issue credit note" />
    </Modal>
  )
}

export function RecordPaymentModal({ invoice, onClose, onRecorded }: { invoice: AgencyInvoice; onClose: () => void; onRecorded: () => void }) {
  const [amount, setAmount] = useState(String(invoice.balance))
  const [paidDate, setPaidDate] = useState(new Date().toISOString().slice(0, 10))
  const [method, setMethod] = useState("EFT")
  const [reference, setReference] = useState("")
  const [saving, setSaving] = useState(false)
  const [error, setError] = useState("")
  // One key per open form: pressing Record twice, or a retry after a dropped connection, records one payment.
  const accounts = useReceivingAccounts()
  const [bank, setBank] = useState("")
  const bankId = bank || (accounts.length === 1 ? accounts[0].id : "")
  const [paymentKey] = useState(() =>
    typeof crypto !== "undefined" && "randomUUID" in crypto ? crypto.randomUUID() : `${Date.now()}-${Math.random().toString(36).slice(2)}`)

  const submit = async () => {
    if (!amount || Number(amount) <= 0) { setError("Enter a payment amount"); return }
    setSaving(true); setError("")
    try {
      await recruitmentAgencyApi.recordPayment(invoice.id, {
        amount: Number(amount), paidDate, method: method || undefined, reference: reference || undefined,
        idempotencyKey: paymentKey, bankAccountId: bankId || undefined,
      })
      onRecorded()
    } catch (e: any) {
      setError(e.response?.data?.message ?? "Failed to record payment")
    } finally { setSaving(false) }
  }

  return (
    <Modal title={`Record Payment — ${invoice.invoiceNumber}`} onClose={onClose}>
      <p style={{ fontSize: 12.5, color: MUTED, marginBottom: 12 }}>Outstanding balance: {fmtR(invoice.balance)}</p>
      <Field label="Amount"><input type="number" value={amount} onChange={e => setAmount(e.target.value)} style={inputStyle} /></Field>
      <div style={{ display: "flex", gap: 10 }}>
        <Field label="Date paid"><input type="date" value={paidDate} onChange={e => setPaidDate(e.target.value)} style={inputStyle} /></Field>
        <Field label="Method">
          <select value={method} onChange={e => setMethod(e.target.value)} style={inputStyle}>
            <option value="EFT">EFT</option>
            <option value="CARD">Card</option>
            <option value="CASH">Cash</option>
            <option value="OTHER">Other</option>
          </select>
        </Field>
      </div>
      <Field label="Reference (optional)"><input value={reference} onChange={e => setReference(e.target.value)} style={inputStyle} placeholder="e.g. EFT confirmation number" /></Field>
      <BankAccountField accounts={accounts} value={bankId} onChange={setBank} />
      {error && <ErrorBox text={error} />}
      <ModalActions onClose={onClose} onSubmit={submit} saving={saving} submitLabel="Record Payment" />
    </Modal>
  )
}

function PortalAccessTab({ client }: { client: AgencyClient }) {
  const [grants, setGrants] = useState<PortalAccessGrant[]>([])
  const [loading, setLoading] = useState(true)
  const [email, setEmail] = useState("")
  const [inviting, setInviting] = useState(false)
  const [revokingId, setRevokingId] = useState<string | null>(null)

  const refetch = () => {
    setLoading(true)
    recruitmentAgencyApi.getPortalAccessGrants(client.id).then(setGrants).finally(() => setLoading(false))
  }
  useEffect(refetch, [client.id])

  const handleInvite = async () => {
    if (!email) return
    setInviting(true)
    try { await recruitmentAgencyApi.invitePortalUser(client.id, email); setEmail(""); refetch() }
    catch (e: any) { alert(e.response?.data?.message ?? "Failed to send invite") }
    finally { setInviting(false) }
  }

  const handleRevoke = async (grantId: string) => {
    if (!confirm("Revoke this client's portal access?")) return
    setRevokingId(grantId)
    try { await recruitmentAgencyApi.revokePortalAccess(client.id, grantId); refetch() }
    finally { setRevokingId(null) }
  }

  return (
    <div>
      <div style={{ display: "flex", gap: 8, marginBottom: 14 }}>
        <input placeholder="client@example.com" value={email} onChange={e => setEmail(e.target.value)} style={{ ...inputStyle, flex: 1 }} />
        <button onClick={handleInvite} disabled={inviting} style={btnPrimary}>{inviting ? "Sending…" : "Invite to Portal"}</button>
      </div>
      {loading ? <Empty text="Loading…" /> : grants.length === 0 ? <Empty text="No portal invites sent yet." /> : (
        <Table headers={["Email", "Status", "Invited", ""]}>
          {grants.map(g => (
            <tr key={g.id} style={rowStyle}>
              <td style={cellStyle}>{g.inviteEmail}</td>
              <td style={cellStyle}><StatusBadge status={g.status} /></td>
              <td style={cellStyle}>{fmtD(g.invitedAt)}</td>
              <td style={cellStyle}>
                {g.status !== "REVOKED" && (
                  <button onClick={() => handleRevoke(g.id)} disabled={revokingId === g.id}
                    style={{ ...btnSecondary, color: "var(--hf-danger-text)", borderColor: "var(--hf-danger)" }}>
                    {revokingId === g.id ? "…" : "Revoke"}
                  </button>
                )}
              </td>
            </tr>
          ))}
        </Table>
      )}
    </div>
  )
}

function NewClientModal({ onClose, onCreated }: { onClose: () => void; onCreated: () => void }) {
  const [tradingName, setTradingName] = useState("")
  const [industry, setIndustry] = useState("")
  const [placementFeePct, setPlacementFeePct] = useState("")
  const [guaranteeDays, setGuaranteeDays] = useState("60")
  const [saving, setSaving] = useState(false)
  const [error, setError] = useState("")

  const submit = async () => {
    if (!tradingName) { setError("Trading name is required"); return }
    setSaving(true); setError("")
    try {
      await recruitmentAgencyApi.createClient({
        tradingName, industry,
        placementFeePct: placementFeePct ? Number(placementFeePct) : undefined,
        guaranteePeriodDays: guaranteeDays ? Number(guaranteeDays) : undefined,
      })
      onCreated()
    } catch (e: any) {
      setError(e.response?.data?.message ?? "Failed to create client")
    } finally { setSaving(false) }
  }

  return (
    <Modal title="New Agency Client" onClose={onClose}>
      <Field label="Trading name"><input value={tradingName} onChange={e => setTradingName(e.target.value)} style={inputStyle} /></Field>
      <Field label="Industry (optional)"><input value={industry} onChange={e => setIndustry(e.target.value)} style={inputStyle} /></Field>
      <div style={{ display: "flex", gap: 10 }}>
        <Field label="Placement fee % (blank = agency default)"><input type="number" value={placementFeePct} onChange={e => setPlacementFeePct(e.target.value)} style={inputStyle} /></Field>
        <Field label="Guarantee period (days)"><input type="number" value={guaranteeDays} onChange={e => setGuaranteeDays(e.target.value)} style={inputStyle} /></Field>
      </div>
      {error && <ErrorBox text={error} />}
      <ModalActions onClose={onClose} onSubmit={submit} saving={saving} submitLabel="Create Client" />
    </Modal>
  )
}

// ── Candidate Pool section (agency-wide, not client-scoped) ──────────────────

const POOL_TABS: { view: PoolView; label: string; hint: string }[] = [
  { view: "AVAILABLE", label: "Available", hint: "Active candidates not in a live process: the ones you can offer to a new role" },
  { view: "IN_PROCESS", label: "In process", hint: "Active candidates with a live application or a submission at a client" },
  { view: "PLACED", label: "Placed", hint: "Candidates currently placed with a client" },
  { view: "DNC", label: "Do not contact", hint: "Candidates who asked not to be contacted" },
  { view: "ALL", label: "Everyone", hint: "Every candidate except erased ones" },
]
const POOL_PAGE_SIZE = 24

export function CandidatePoolSection({ onOpen }: { onOpen?: (id: string) => void }) {
  const [search, setSearch] = useState("")
  const [view, setView] = useState<PoolView>("AVAILABLE")
  const [sort, setSort] = useState<PoolSort>("recent")
  const [page, setPage] = useState(0)
  const [filters, setFilters] = useState<PoolFilters>(NO_FILTERS)
  const [showFilters, setShowFilters] = useState(false)
  const [layout, setLayout] = useState<"cards" | "list">(() => {
    try { return localStorage.getItem("reca.pool.layout") === "list" ? "list" : "cards" } catch { return "cards" }
  })
  const [candidates, setCandidates] = useState<Candidate[]>([])
  const [total, setTotal] = useState(0)
  const [counts, setCounts] = useState<Partial<Record<PoolView, number>>>({})
  const [loading, setLoading] = useState(true)
  const [showNew, setShowNew] = useState(false)
  const [downloadingId, setDownloadingId] = useState<string | null>(null)
  const [consentFor, setConsentFor] = useState<Candidate | null>(null)
  const [portalFor, setPortalFor] = useState<Candidate | null>(null)

  const refetch = () => {
    setLoading(true)
    recruitmentAgencyApi.candidatePool({ search, view, sort, page, size: POOL_PAGE_SIZE, filters })
      .then(res => { setCandidates(res.content); setTotal(res.totalElements) })
      .finally(() => setLoading(false))
    recruitmentAgencyApi.candidatePoolCounts(search, filters).then(setCounts).catch(() => setCounts({}))
  }
  useEffect(() => { const t = setTimeout(refetch, 250); return () => clearTimeout(t) }, [search, view, sort, page, filters])
  // A new search, view or sort starts again from the first page.
  const changeSearch = (v: string) => { setSearch(v); setPage(0) }
  // Saved filter sets are shared by the whole agency. Any kept in this browser by the earlier version are moved up once.
  const [saved, setSaved] = useState<SavedSearch[]>([])
  const [savedError, setSavedError] = useState("")
  const loadSaved = () => { recruitmentAgencyApi.getSavedSearches().then(setSaved).catch(() => setSaved([])) }
  useEffect(() => {
    let old: { name: string; filters: PoolFilters }[] = []
    try { const v = JSON.parse(localStorage.getItem("reca.pool.saved") ?? "[]"); if (Array.isArray(v)) old = v } catch { /* nothing kept */ }
    if (old.length === 0) { loadSaved(); return }
    Promise.allSettled(old.map(o => recruitmentAgencyApi.saveSearch(o.name, { ...NO_FILTERS, ...o.filters })))
      .then(() => { try { localStorage.removeItem("reca.pool.saved") } catch { /* storage is a convenience only */ } })
      .finally(loadSaved)
  }, [])
  const saveCurrent = async () => {
    const name = window.prompt("Name this search (for example: Joburg bookkeepers). Everyone in the agency will see it.")?.trim()
    if (!name) return
    setSavedError("")
    try { await recruitmentAgencyApi.saveSearch(name, filters); loadSaved() }
    catch (e: any) { setSavedError(e?.response?.data?.message ?? "Could not save this search") }
  }
  const removeSaved = async (id: string) => {
    setSavedError("")
    try { await recruitmentAgencyApi.deleteSavedSearch(id); loadSaved() }
    catch (e: any) { setSavedError(e?.response?.data?.message ?? "Could not delete this search") }
  }
  const applySaved = (s: SavedSearch) => {
    setFilters({ city: s.city ?? "", province: s.province ?? "", notice: s.notice ?? "", workAuth: s.workAuth ?? "",
      minYears: s.minYears ? String(s.minYears) : "", hasCv: s.hasCv, skills: s.skills ?? "" })
    setPage(0)
  }
  const changeFilter = (patch: Partial<PoolFilters>) => { setFilters(f => ({ ...f, ...patch })); setPage(0) }
  const activeFilters = [filters.city, filters.province, filters.notice, filters.workAuth, filters.minYears, filters.skills].filter(Boolean).length + (filters.hasCv ? 1 : 0)
  const changeView = (v: PoolView) => { setView(v); setPage(0) }
  const changeSort = (v: PoolSort) => { setSort(v); setPage(0) }
  const changeLayout = (v: "cards" | "list") => {
    setLayout(v)
    try { localStorage.setItem("reca.pool.layout", v) } catch { /* storage is a convenience only */ }
  }
  const pages = Math.max(1, Math.ceil(total / POOL_PAGE_SIZE))
  const from = total === 0 ? 0 : page * POOL_PAGE_SIZE + 1
  const to = Math.min(total, (page + 1) * POOL_PAGE_SIZE)

  const handleUploadCv = async (candidateId: string, file: File) => {
    await recruitmentAgencyApi.uploadCv(candidateId, file)
    refetch()
  }

  const handleDownloadCv = async (candidateId: string, candidateName: string) => {
    setDownloadingId(candidateId)
    try {
      const blob = await recruitmentAgencyApi.downloadCv(candidateId)
      const url = window.URL.createObjectURL(blob)
      const a = document.createElement("a")
      a.href = url
      a.download = `${candidateName.replace(/\s+/g, "_")}_CV`
      document.body.appendChild(a)
      a.click()
      a.remove()
      window.URL.revokeObjectURL(url)
    } catch {
      alert("Failed to download CV")
    } finally { setDownloadingId(null) }
  }

  const facts = (c: Candidate) =>
    [c.city, c.yearsExperience != null && `${c.yearsExperience} yrs`, c.noticePeriod && NOTICE_LABEL[c.noticePeriod], c.expectedSalary != null && `${fmtR(c.expectedSalary)}/m`].filter(Boolean).join(" · ") || "Open to see their details"

  const emptyText = search || activeFilters > 0 ? "Nobody matches that search and those filters in this view. Try Everyone, or clear the filters." :
    view === "AVAILABLE" ? "No available candidates. Everyone is in a process or placed — see Everyone." :
    view === "IN_PROCESS" ? "Nobody is in a live process right now." :
    view === "PLACED" ? "No placed candidates yet." : view === "DNC" ? "Nobody is marked do-not-contact." : "No candidates in the pool yet."

  return (
    <div style={{ padding: "4px 0", background: "var(--hf-surface)" }}>
      <div style={{ display: "flex", justifyContent: "space-between", alignItems: "center", marginBottom: 12, gap: 12, flexWrap: "wrap" }}>
        <input placeholder="Search by name, skills, job title or town…" value={search} onChange={e => changeSearch(e.target.value)} style={{ ...inputStyle, width: 320 }} />
        <div style={{ display: "flex", alignItems: "center", gap: 8 }}>
          <label style={{ fontSize: 12, color: MUTED }}>Sort
            <select value={sort} onChange={e => changeSort(e.target.value as PoolSort)} style={{ ...inputStyle, width: "auto", marginLeft: 6, padding: "6px 8px" }}>
              <option value="recent">Recently updated</option>
              <option value="added">Newest added</option>
              <option value="name">Name A–Z</option>
              <option value="experience">Most experience</option>
            </select>
          </label>
          <div style={{ display: "flex", border: `1px solid ${BORDER}`, borderRadius: 6, overflow: "hidden" }}>
            {(["cards", "list"] as const).map(l => (
              <button key={l} onClick={() => changeLayout(l)} aria-pressed={layout === l}
                style={{ padding: "6px 10px", fontSize: 12, border: "none", cursor: "pointer", background: layout === l ? NAVY : "var(--hf-surface)", color: layout === l ? "var(--hf-text-on-solid)" : MUTED, fontWeight: 600 }}>
                {l === "cards" ? "Cards" : "List"}
              </button>
            ))}
          </div>
          <button onClick={() => setShowFilters(v => !v)} aria-expanded={showFilters}
            style={{ ...btnPrimary, background: "var(--hf-surface)", color: NAVY_TEXT, border: `1px solid ${BORDER}` }}>
            Filters{activeFilters > 0 ? ` (${activeFilters})` : ""}
          </button>
          <button onClick={() => setShowNew(true)} style={btnPrimary}>+ Add Candidate</button>
        </div>
      </div>
      {showFilters && (
        <div style={{ display: "grid", gridTemplateColumns: "repeat(auto-fill, minmax(170px, 1fr))", gap: 10, padding: 12, marginBottom: 12, border: `1px solid ${BORDER}`, borderRadius: 8 }}>
          <label style={{ fontSize: 11.5, color: MUTED }}>Skills (up to 3, all needed)
            <input value={filters.skills} onChange={e => changeFilter({ skills: e.target.value })} placeholder="e.g. Excel, SQL" style={{ ...inputStyle, marginTop: 4 }} />
          </label>
          <label style={{ fontSize: 11.5, color: MUTED }}>Town
            <input value={filters.city} onChange={e => changeFilter({ city: e.target.value })} style={{ ...inputStyle, marginTop: 4 }} />
          </label>
          <label style={{ fontSize: 11.5, color: MUTED }}>Province
            <select value={filters.province} onChange={e => changeFilter({ province: e.target.value })} style={{ ...inputStyle, marginTop: 4 }}>
              <option value="">Any</option>{SA_PROVINCES.map(p => <option key={p}>{p}</option>)}
            </select>
          </label>
          <label style={{ fontSize: 11.5, color: MUTED }}>Can start
            <select value={filters.notice} onChange={e => changeFilter({ notice: e.target.value })} style={{ ...inputStyle, marginTop: 4 }}>
              <option value="">Any</option>
              {(Object.keys(NOTICE_LABEL) as (keyof typeof NOTICE_LABEL)[]).map(k => <option key={k} value={k}>{NOTICE_LABEL[k]}</option>)}
            </select>
          </label>
          <label style={{ fontSize: 11.5, color: MUTED }}>Right to work
            <select value={filters.workAuth} onChange={e => changeFilter({ workAuth: e.target.value })} style={{ ...inputStyle, marginTop: 4 }}>
              <option value="">Any</option>
              {(Object.keys(WORK_AUTH_LABEL) as (keyof typeof WORK_AUTH_LABEL)[]).map(k => <option key={k} value={k}>{WORK_AUTH_LABEL[k]}</option>)}
            </select>
          </label>
          <label style={{ fontSize: 11.5, color: MUTED }}>At least (years)
            <input type="number" min={0} max={60} value={filters.minYears} onChange={e => changeFilter({ minYears: e.target.value })} style={{ ...inputStyle, marginTop: 4 }} />
          </label>
          <label style={{ fontSize: 12, color: INK, display: "flex", alignItems: "center", gap: 6, alignSelf: "end", paddingBottom: 8 }}>
            <input type="checkbox" checked={filters.hasCv} onChange={e => changeFilter({ hasCv: e.target.checked })} /> Has a CV
          </label>
          <div style={{ gridColumn: "1 / -1", display: "flex", gap: 8, alignItems: "center", flexWrap: "wrap", fontSize: 12, color: MUTED }}>
            {saved.length > 0 && (
              <select value="" onChange={e => { const f = saved.find(x => x.id === e.target.value); if (f) applySaved(f) }}
                style={{ ...inputStyle, width: "auto" }} aria-label="Saved searches">
                <option value="">Saved searches…</option>
                {saved.map(x => <option key={x.id} value={x.id}>{x.name}</option>)}
              </select>
            )}
            {activeFilters > 0 && <button onClick={saveCurrent} style={btnSecondary}>Save these filters</button>}
            {saved.length > 0 && (
              <select value="" onChange={e => { if (e.target.value) removeSaved(e.target.value) }}
                style={{ ...inputStyle, width: "auto" }} aria-label="Delete a saved search">
                <option value="">Delete a saved search…</option>
                {saved.map(x => <option key={x.id} value={x.id}>{x.name}</option>)}
              </select>
            )}
            <span style={{ color: FAINT }}>Shared with everyone in the agency.</span>
            {savedError && <span role="alert" style={{ color: "var(--hf-danger-text)" }}>{savedError}</span>}
          </div>
          {activeFilters > 0 && (
            <button onClick={() => { setFilters(NO_FILTERS); setPage(0) }} style={{ fontSize: 12, color: NAVY_TEXT, background: "none", border: "none", cursor: "pointer", fontWeight: 600, alignSelf: "end", paddingBottom: 8, textAlign: "left" }}>
              Clear filters
            </button>
          )}
        </div>
      )}
      <div role="tablist" style={{ display: "flex", gap: 4, borderBottom: `1px solid ${BORDER}`, marginBottom: 14, flexWrap: "wrap" }}>
        {POOL_TABS.filter(t => t.view !== "DNC" || (counts.DNC ?? 0) > 0 || view === "DNC").map(t => (
          <button key={t.view} role="tab" aria-selected={view === t.view} title={t.hint} onClick={() => changeView(t.view)}
            style={{ padding: "8px 12px", fontSize: 12.5, fontWeight: view === t.view ? 700 : 500, color: view === t.view ? NAVY_TEXT : MUTED, background: "none", border: "none", cursor: "pointer",
              borderBottom: view === t.view ? `2px solid ${NAVY}` : "2px solid transparent", marginBottom: -1 }}>
            {t.label}{counts[t.view] != null && <span style={{ marginLeft: 6, fontSize: 11.5, color: FAINT }}>{counts[t.view]}</span>}
          </button>
        ))}
      </div>
      {loading && candidates.length === 0 ? <Empty text="Loading…" /> : candidates.length === 0 ? <Empty text={emptyText} /> : layout === "list" ? (
        <div style={{ border: `1px solid ${BORDER}`, borderRadius: 8, overflow: "hidden", opacity: loading ? 0.6 : 1 }}>
          <table style={{ width: "100%", borderCollapse: "collapse", fontSize: 12.5 }}>
            <thead>
              <tr style={{ textAlign: "left", color: MUTED, fontSize: 11.5, background: "var(--hf-surface-subtle, transparent)" }}>
                {["Name", "Role now", "Town", "Experience", "Notice", "Expects", "Status", "CV"].map(h => <th key={h} style={{ padding: "8px 10px", fontWeight: 600 }}>{h}</th>)}
              </tr>
            </thead>
            <tbody>
              {candidates.map(c => (
                <tr key={c.id} onClick={() => onOpen?.(c.id)} style={{ borderTop: `1px solid ${BORDER}`, cursor: onOpen ? "pointer" : "default" }}>
                  <td style={{ padding: "8px 10px", fontWeight: 600, color: INK }}>{c.fullName}</td>
                  <td style={{ padding: "8px 10px", color: MUTED }}>{c.currentTitle ?? "—"}</td>
                  <td style={{ padding: "8px 10px", color: MUTED }}>{c.city ?? "—"}</td>
                  <td style={{ padding: "8px 10px", color: MUTED }}>{c.yearsExperience != null ? `${c.yearsExperience} yrs` : "—"}</td>
                  <td style={{ padding: "8px 10px", color: MUTED }}>{c.noticePeriod ? NOTICE_LABEL[c.noticePeriod] : "—"}</td>
                  <td style={{ padding: "8px 10px", color: MUTED }}>{c.expectedSalary != null ? `${fmtR(c.expectedSalary)}/m` : "—"}</td>
                  <td style={{ padding: "8px 10px" }}><StatusBadge status={c.status} /></td>
                  <td style={{ padding: "8px 10px", color: c.hasCv ? "var(--hf-success-text-strong)" : FAINT }}>{c.hasCv ? "✓" : "—"}</td>
                </tr>
              ))}
            </tbody>
          </table>
        </div>
      ) : (
        <div style={{ display: "grid", gridTemplateColumns: "repeat(auto-fill, minmax(280px, 1fr))", gap: 12, opacity: loading ? 0.6 : 1 }}>
          {candidates.map(c => (
            <div key={c.id} onClick={() => onOpen?.(c.id)} style={{ padding: 14, background: "var(--hf-surface)", border: `1px solid ${BORDER}`, borderRadius: 8, cursor: onOpen ? "pointer" : "default" }}>
              <div style={{ fontWeight: 700, fontSize: 13.5, color: INK }}>{c.fullName}</div>
              <div style={{ fontSize: 12, color: MUTED, marginTop: 2 }}>{c.currentTitle ?? "No title"} {c.currentEmployer && `at ${c.currentEmployer}`}</div>
              <div style={{ fontSize: 11.5, color: MUTED, marginTop: 4 }}>{facts(c)}</div>
              {c.skills && (
                <div style={{ display: "flex", flexWrap: "wrap", gap: 4, marginTop: 6 }}>
                  {c.skills.split(",").map(t => t.trim()).filter(Boolean).slice(0, 5).map(t => (
                    <span key={t} style={{ fontSize: 11, padding: "1px 7px", borderRadius: 10, border: `1px solid ${BORDER}`, color: MUTED }}>{t}</span>
                  ))}
                  {c.skills.split(",").filter(t => t.trim()).length > 5 && <span style={{ fontSize: 11, color: FAINT }}>+{c.skills.split(",").filter(t => t.trim()).length - 5}</span>}
                </div>
              )}
              <div style={{ marginTop: 10, display: "flex", alignItems: "center", gap: 8 }}>
                <StatusBadge status={c.status} />
                {c.hasCv ? (
                  <button onClick={e => { e.stopPropagation(); handleDownloadCv(c.id, c.fullName) }} disabled={downloadingId === c.id}
                    style={{ fontSize: 11, color: "var(--hf-success-text-strong)", background: "none", border: "none", cursor: "pointer", fontWeight: 600, padding: 0 }}>
                    {downloadingId === c.id ? "Downloading…" : "✓ View CV"}
                  </button>
                ) : (
                  <label onClick={e => e.stopPropagation()} style={{ fontSize: 11, color: NAVY_TEXT, cursor: "pointer", fontWeight: 600 }}>
                    Upload CV
                    <input type="file" style={{ display: "none" }} accept=".pdf,.doc,.docx"
                      onChange={e => { const f = e.target.files?.[0]; if (f) handleUploadCv(c.id, f) }} />
                  </label>
                )}
                <button onClick={e => { e.stopPropagation(); setConsentFor(c) }}
                  style={{ fontSize: 11, color: NAVY_TEXT, background: "none", border: "none", cursor: "pointer", fontWeight: 600, padding: 0, marginLeft: "auto" }}>
                  Consent
                </button>
                <button onClick={e => { e.stopPropagation(); setPortalFor(c) }}
                  style={{ fontSize: 11, color: NAVY_TEXT, background: "none", border: "none", cursor: "pointer", fontWeight: 600, padding: 0, marginLeft: 8 }}>
                  Portal
                </button>
              </div>
            </div>
          ))}
        </div>
      )}
      {total > 0 && (
        <div style={{ display: "flex", justifyContent: "space-between", alignItems: "center", marginTop: 14, fontSize: 12, color: MUTED }}>
          <span>Showing {from}–{to} of {total}</span>
          <div style={{ display: "flex", alignItems: "center", gap: 8 }}>
            <button disabled={page === 0} onClick={() => setPage(p => p - 1)} style={{ ...btnPrimary, background: "var(--hf-surface)", color: NAVY_TEXT, border: `1px solid ${BORDER}`, opacity: page === 0 ? 0.5 : 1 }}>Previous</button>
            <span>Page {page + 1} of {pages}</span>
            <button disabled={page + 1 >= pages} onClick={() => setPage(p => p + 1)} style={{ ...btnPrimary, background: "var(--hf-surface)", color: NAVY_TEXT, border: `1px solid ${BORDER}`, opacity: page + 1 >= pages ? 0.5 : 1 }}>Next</button>
          </div>
        </div>
      )}
      {showNew && <NewCandidateModal onClose={() => setShowNew(false)} onCreated={() => { setShowNew(false); refetch() }} />}
      {portalFor && <CandidatePortalAccessModal candidateId={portalFor.id} candidateName={portalFor.fullName} onClose={() => setPortalFor(null)} />}
      {consentFor && <ConsentModal candidateId={consentFor.id} candidateName={consentFor.fullName} onClose={() => setConsentFor(null)} />}
    </div>
  )
}

function NewCandidateModal({ onClose, onCreated }: { onClose: () => void; onCreated: () => void }) {
  const [fullName, setFullName] = useState("")
  const [email, setEmail] = useState("")
  const [phone, setPhone] = useState("")
  const [currentTitle, setCurrentTitle] = useState("")
  const [skills, setSkills] = useState("")
  const [saving, setSaving] = useState(false)
  const [error, setError] = useState("")

  const submit = async () => {
    if (!fullName) { setError("Full name is required"); return }
    setSaving(true); setError("")
    try {
      await recruitmentAgencyApi.createCandidate({ fullName, email, phone, currentTitle, skills })
      onCreated()
    } catch (e: any) {
      setError(e.response?.data?.message ?? "Failed to add candidate")
    } finally { setSaving(false) }
  }

  return (
    <Modal title="Add Candidate" onClose={onClose}>
      <Field label="Full name"><input value={fullName} onChange={e => setFullName(e.target.value)} style={inputStyle} /></Field>
      <div style={{ display: "flex", gap: 10 }}>
        <Field label="Email (optional)"><input value={email} onChange={e => setEmail(e.target.value)} style={inputStyle} /></Field>
        <Field label="Phone (optional)"><input value={phone} onChange={e => setPhone(e.target.value)} style={inputStyle} /></Field>
      </div>
      <Field label="Current title (optional)"><input value={currentTitle} onChange={e => setCurrentTitle(e.target.value)} style={inputStyle} /></Field>
      <Field label="Skills (optional, comma-separated)"><input value={skills} onChange={e => setSkills(e.target.value)} style={inputStyle} /></Field>
      {error && <ErrorBox text={error} />}
      <ModalActions onClose={onClose} onSubmit={submit} saving={saving} submitLabel="Add Candidate" />
    </Modal>
  )
}

// ── Shared small components ──────────────────────────────────────────────────

export function StatusBadge({ status }: { status: string }) {
  const tones: Record<string, { c: string; bg: string }> = {
    ACTIVE: { c: "var(--hf-success-text-strong)", bg: "var(--hf-success-soft-strong)" }, OPEN: { c: "var(--hf-info-text)", bg: "var(--hf-info-soft)" },
    FILLED: { c: "var(--hf-success-text-strong)", bg: "var(--hf-success-soft-strong)" }, CANCELLED: { c: "var(--hf-text-muted)", bg: "var(--hf-surface-sunken)" },
    ON_HOLD: { c: "var(--hf-warning-text)", bg: "var(--hf-warning-soft)" }, SUBMITTED: { c: "var(--hf-info-text)", bg: "var(--hf-info-soft)" },
    CLIENT_REVIEW: { c: "var(--hf-info-text)", bg: "var(--hf-info-soft)" }, CLIENT_INTERVIEW: { c: "var(--hf-violet-text)", bg: "var(--hf-violet-soft-strong)" },
    OFFERED: { c: "var(--hf-warning-text)", bg: "var(--hf-warning-soft)" }, PLACED: { c: "var(--hf-success-text-strong)", bg: "var(--hf-success-soft-strong)" },
    GUARANTEE_PERIOD: { c: "var(--hf-warning-text)", bg: "var(--hf-warning-soft)" }, COMPLETED: { c: "var(--hf-success-text-strong)", bg: "var(--hf-success-soft-strong)" },
    REJECTED_BY_CLIENT: { c: "var(--hf-danger-text)", bg: "var(--hf-danger-soft)" }, WITHDRAWN: { c: "var(--hf-text-muted)", bg: "var(--hf-surface-sunken)" },
    CANDIDATE_DECLINED: { c: "var(--hf-text-muted)", bg: "var(--hf-surface-sunken)" }, FAILED_GUARANTEE: { c: "var(--hf-danger-text)", bg: "var(--hf-danger-soft)" },
    PLACED_STATUS: { c: "var(--hf-success-text-strong)", bg: "var(--hf-success-soft-strong)" }, DO_NOT_CONTACT: { c: "var(--hf-danger-text)", bg: "var(--hf-danger-soft)" },
    DRAFT: { c: "var(--hf-text-muted)", bg: "var(--hf-surface-sunken)" }, SENT: { c: "var(--hf-info-text)", bg: "var(--hf-info-soft)" },
    PARTIAL: { c: "var(--hf-info-text)", bg: "var(--hf-info-soft)" }, PAID: { c: "var(--hf-success-text-strong)", bg: "var(--hf-success-soft-strong)" },
    OVERDUE: { c: "var(--hf-danger-text)", bg: "var(--hf-danger-soft)" }, PENDING: { c: "var(--hf-warning-text)", bg: "var(--hf-warning-soft)" },
    REVOKED: { c: "var(--hf-danger-text)", bg: "var(--hf-danger-soft)" }, INACTIVE: { c: "var(--hf-text-muted)", bg: "var(--hf-surface-sunken)" },
  }
  const t = tones[status] ?? tones.INACTIVE
  return <span style={{ background: t.bg, color: t.c, padding: "2px 8px", borderRadius: 20, fontSize: 10, fontWeight: 700, whiteSpace: "nowrap" as const }}>{status.replace(/_/g, " ")}</span>
}

export function Table({ headers, children }: { headers: string[]; children: React.ReactNode }) {
  return (
    <table style={{ width: "100%", borderCollapse: "collapse" as const, background: "var(--hf-surface)", border: `1px solid ${BORDER}`, borderRadius: 8, overflow: "hidden" }}>
      <thead><tr style={{ background: CANVAS }}>{headers.map(h => <th key={h} style={{ textAlign: "left" as const, padding: "8px 12px", fontSize: 11, fontWeight: 700, color: MUTED, textTransform: "uppercase" as const, letterSpacing: "0.03em" }}>{h}</th>)}</tr></thead>
      <tbody>{children}</tbody>
    </table>
  )
}

export function Empty({ text }: { text: string }) { return <div style={{ padding: 32, textAlign: "center" as const, color: FAINT, fontSize: 13 }}>{text}</div> }

export function Modal({ title, onClose, children }: { title: string; onClose: () => void; children: React.ReactNode }) {
  return (
    <div style={{ position: "fixed", inset: 0, background: "rgba(15,23,42,0.5)", display: "flex", alignItems: "center", justifyContent: "center", zIndex: 1000 }} onClick={onClose}>
      <div style={{ background: "var(--hf-surface)", borderRadius: 12, padding: 24, width: 440, maxHeight: "80vh", overflowY: "auto" as const, boxShadow: "0 20px 60px rgba(0,0,0,0.2)" }} onClick={e => e.stopPropagation()}>
        <h3 style={{ margin: "0 0 16px", fontSize: 15, fontWeight: 800, color: INK }}>{title}</h3>
        {children}
      </div>
    </div>
  )
}

export function Field({ label, children }: { label: string; children: React.ReactNode }) {
  return <div style={{ marginBottom: 12, flex: 1 }}><label style={{ display: "block", fontSize: 12, fontWeight: 600, color: MUTED, marginBottom: 4 }}>{label}</label>{children}</div>
}

export function ErrorBox({ text }: { text: string }) {
  return <div style={{ padding: "8px 12px", background: "var(--hf-danger-soft)", border: "1px solid var(--hf-danger-border)", borderRadius: 6, fontSize: 12.5, color: "var(--hf-danger-text)", marginBottom: 12 }}>{text}</div>
}

export function ModalActions({ onClose, onSubmit, saving, submitLabel, children }: { onClose?: () => void; onSubmit?: () => void; saving?: boolean; submitLabel?: string; children?: React.ReactNode }) {
  // With children the caller supplies its own buttons (the temps screens do); without, the standard Cancel / Save pair.
  if (children) return <div style={{ display: "flex", justifyContent: "flex-end", gap: 8, marginTop: 4 }}>{children}</div>
  return <div style={{ display: "flex", justifyContent: "flex-end", gap: 8, marginTop: 4 }}><button onClick={onClose} style={btnSecondary}>Cancel</button><button onClick={onSubmit} disabled={saving} style={btnPrimary}>{saving ? "Saving…" : submitLabel}</button></div>
}

export const inputStyle: React.CSSProperties = { width: "100%", padding: "8px 10px", border: `1.5px solid ${BORDER}`, borderRadius: 6, fontSize: 13, boxSizing: "border-box" }
export const btnPrimary: React.CSSProperties = { padding: "7px 14px", background: NAVY, color: "var(--hf-text-on-solid)", border: "none", borderRadius: 6, fontSize: 12.5, fontWeight: 700, cursor: "pointer" }
export const btnSecondary: React.CSSProperties = { padding: "6px 12px", background: "var(--hf-surface)", color: NAVY_TEXT, border: `1px solid ${NAVY}`, borderRadius: 6, fontSize: 12, fontWeight: 700, cursor: "pointer" }
export const rowStyle: React.CSSProperties = { borderTop: `1px solid ${BORDER}` }
export const cellStyle: React.CSSProperties = { padding: "8px 12px", fontSize: 12.5, color: INK }
