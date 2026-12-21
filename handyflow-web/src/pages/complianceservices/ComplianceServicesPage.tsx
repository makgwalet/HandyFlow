// src/pages/complianceservices/ComplianceServicesPage.tsx
//
// The top-level page for the complianceservices module — the client
// list. Confirmed against ComplianceClientController: GET (paged,
// status filter), POST, PUT, deactivate/reactivate, DELETE (ADMIN).
// Clicking a client navigates to /complianceservices/clients/:clientId
// (a routed page, not a tab) since a client's own registrations/
// documents/deadlines/requirements/tenders are too much to fit inside
// this shell alongside the client list itself.
//
// The optional CRM-customer picker on the create form calls the real,
// confirmed GET /api/v1/crm/customers endpoint (CustomerController) —
// checked directly before assuming it, not guessed. It requires
// CUSTOMER_READ, a different module's permission the current user may
// not have; the query is best-effort (retry: false) and the picker
// section simply doesn't render if it comes back empty or errors, so a
// user without CRM access still gets a fully working "add client" form.
import { useState, useEffect } from "react"
import { useNavigate } from "react-router-dom"
import { useQuery, useMutation, useQueryClient } from "@tanstack/react-query"
import { apiClient } from "../../api/client"
import { usePermission, usePermissions } from "../../hooks/usePermission"
import { Plus, Building2, X, AlertCircle, ChevronRight, Ban, CheckCircle2, Search, Users, UserX } from "lucide-react"
import StatTile from "../../components/ui/StatTile"
import { SectionedModulePage } from "../../components/shell/SectionedModulePage"
import { COMPLIANCE_SERVICES_SECTIONS } from "../../navigation/moduleSections"
import ServiceCatalogue from "./ServiceCatalogue"
import PriceBook from "./PriceBook"
import QuotesPage from "./QuotesPage"
import AgreementsPage from "./AgreementsPage"
import BillingPage from "./BillingPage"
import RegulatoryPage from "./RegulatoryPage"
import QualityPage from "./QualityPage"
import RemindersPage from "./RemindersPage"
import RequestsPage from "./RequestsPage"
import TimePage from "./TimePage"
import ProvidersPage from "./ProvidersPage"
import DownloadButton from "./DownloadButton"
import ImportPage from "./ImportPage"
import ApprovalRulesPage from "./ApprovalRulesPage"
import ProfitabilityPage from "./ProfitabilityPage"
import PortfolioPage from "./PortfolioPage"
import DashboardPage from "./DashboardPage"
import ObligationCatalogue from "./ObligationCatalogue"
import UsagePanel from "./UsagePanel"
import { rangeText, canPrev, canNext, toggleAll, staffName, bulkOwnerSummary, bulkGenerateSummary, type PageInfo, type BulkResult, type Staff } from "./flowRules"
import WorkQueue from "./WorkQueue"

interface Client {
  id: string; name: string; crmCustomerId: string | null; crmCustomerFound: boolean
  crmCustomerName: string | null; contactEmail: string | null; contactPhone: string | null
  mandateNotes: string | null; status: string; createdAt: string; ownerUserId?: string | null
}
interface CrmCustomerOption { id: string; name: string }

const unwrap = (r: any) => { const p = r.data?.data ?? r.data; return p?.content ?? p ?? [] }
const ACCENT = "var(--hf-success-solid-strong)"
const ACCENT_TEXT = "var(--hf-success-text-strong)";

const EMPTY_FORM = { name: "", crmCustomerId: "", contactEmail: "", contactPhone: "", mandateNotes: "" }

export default function ComplianceServicesPage() {
  const nav = useNavigate()
  const qc = useQueryClient()
  const canManage = usePermissions(["COMPLIANCE_SERVICES_MANAGE", "COMPLIANCE_SERVICES_ADMIN"])
  const canAdmin = usePermission("COMPLIANCE_SERVICES_ADMIN")

  const [filterStatus, setFilterStatus] = useState("ALL")
  const [search, setSearch] = useState("")
  const [showAdd, setShowAdd] = useState(false)
  const [form, setForm] = useState(EMPTY_FORM)
  const [fieldErrors, setFieldErrors] = useState<Record<string, string>>({})
  const [apiError, setApiError] = useState("")

  // Searching and paging happen on the server, so a practice with thousands of clients loses none of them.
  const [typed, setTyped] = useState("")
  const [page, setPage] = useState(0)
  const [mine, setMine] = useState(false)
  const [selected, setSelected] = useState<Set<string>>(new Set())
  const [bulkMessage, setBulkMessage] = useState("")
  const [bulkOwner, setBulkOwner] = useState("")
  const [bulkFailures, setBulkFailures] = useState<BulkResult["failures"]>([])
  useEffect(() => { const t = setTimeout(() => { setSearch(typed); setPage(0) }, 300); return () => clearTimeout(t) }, [typed])

  const q = search.trim()
  const { data: paged, isLoading } = useQuery<PageInfo & { content: Client[] }>({
    queryKey: ["cs-clients", filterStatus, q, mine, page],
    queryFn: async () => {
      const params = new URLSearchParams({ page: String(page), size: "20" })
      if (filterStatus !== "ALL") params.set("status", filterStatus)
      if (q) params.set("q", q)
      if (mine) params.set("mine", "true")
      const r = await apiClient.get(`/api/v1/compliance-services/clients?${params.toString()}`)
      return (r.data?.data ?? r.data) as PageInfo & { content: Client[] }
    },
  })
  const shownClients: Client[] = paged?.content ?? []
  const { data: counts } = useQuery<{ total: number; active: number; inactive: number }>({
    queryKey: ["cs-clients", "counts"],
    queryFn: async () => { const r = await apiClient.get("/api/v1/compliance-services/clients/counts"); return r.data?.data ?? r.data },
  })
  const { data: staff = [] } = useQuery<Staff[]>({
    queryKey: ["cs-staff"],
    queryFn: async () => { const r = await apiClient.get("/api/v1/identity/users"); const d = r.data?.data ?? r.data; return Array.isArray(d) ? d : d?.content ?? [] },
    retry: false,
  })

  const { data: crmCustomers = [] } = useQuery<CrmCustomerOption[]>({
    queryKey: ["crm-customers-for-picker"],
    queryFn: async () => unwrap(await apiClient.get("/api/v1/crm/customers?size=200")),
    retry: false,
  })

  const invalidate = () => qc.invalidateQueries({ queryKey: ["cs-clients"] })
  const bulkBtn: React.CSSProperties = { padding: "5px 12px", border: "1px solid var(--hf-border)", borderRadius: 8, background: "transparent", color: "var(--hf-text-muted)", fontSize: 12, cursor: "pointer" }
  const bulk = useMutation({
    mutationFn: async (a: { kind: "owner" | "generate" }) => {
      const ids = [...selected]
      const r = a.kind === "owner"
        ? await apiClient.post("/api/v1/compliance-services/clients/bulk/owner", { clientIds: ids, userId: bulkOwner || null })
        : await apiClient.post("/api/v1/compliance-services/clients/bulk/generate-deadlines", { clientIds: ids })
      return { kind: a.kind, result: (r.data?.data ?? r.data) as BulkResult }
    },
    onSuccess: ({ kind, result }) => {
      setBulkMessage(kind === "owner" ? bulkOwnerSummary(result) : bulkGenerateSummary(result))
      setBulkFailures(result.failures ?? [])
      if (result.failed === 0) setSelected(new Set())
      invalidate()
    },
    onError: (e: any) => { setBulkFailures([]); setBulkMessage(e?.response?.data?.message ?? "That did not work") },
  })

  const create = useMutation({
    mutationFn: (body: any) => apiClient.post("/api/v1/compliance-services/clients", body),
    onSuccess: () => { invalidate(); setShowAdd(false); setForm(EMPTY_FORM); setFieldErrors({}); setApiError("") },
    onError: (e: any) => { const d = e.response?.data; if (d?.errors) setFieldErrors(d.errors); else setApiError(d?.message ?? "Failed to add client") },
  })

  const deactivate = useMutation({
    mutationFn: (id: string) => apiClient.post(`/api/v1/compliance-services/clients/${id}/deactivate`),
    onSuccess: () => invalidate(),
  })
  const reactivate = useMutation({
    mutationFn: (id: string) => apiClient.post(`/api/v1/compliance-services/clients/${id}/reactivate`),
    onSuccess: () => invalidate(),
  })
  const remove = useMutation({
    mutationFn: (id: string) => apiClient.delete(`/api/v1/compliance-services/clients/${id}`),
    onSuccess: () => invalidate(),
  })

  const validate = () => {
    const errs: Record<string, string> = {}
    if (!form.name.trim()) errs.name = "Client name is required"
    setFieldErrors(errs)
    return Object.keys(errs).length === 0
  }

  const inp = (k: string): React.CSSProperties => ({
    width: "100%", padding: "9px 12px", boxSizing: "border-box" as const,
    border: `1.5px solid ${fieldErrors[k] ? "var(--hf-danger)" : "var(--hf-border)"}`,
    borderRadius: 8, fontSize: 14, background: fieldErrors[k] ? "var(--hf-danger-soft)" : "var(--hf-surface)", color: "var(--hf-text)", outline: "none",
  })

  return (
    <SectionedModulePage config={COMPLIANCE_SERVICES_SECTIONS}
      subtitle="Manage compliance and tender work for your client companies"
      render={id => {
        switch (id) {
          case "clients": return (
            <>
              <div style={{ display: "flex", gap: 12, flexWrap: "wrap", marginBottom: 18 }}>
                <StatTile label="Clients" value={counts?.total ?? 0} icon={<Building2 size={18} />} tone="info" />
                <StatTile label="Active" value={counts?.active ?? 0} icon={<Users size={18} />} tone="ok" />
                <StatTile label="Inactive" value={counts?.inactive ?? 0} icon={<UserX size={18} />} />
              </div>
              <div style={{ display: "flex", justifyContent: "space-between", alignItems: "center", marginBottom: 18, flexWrap: "wrap", gap: 10 }}>
                <div style={{ display: "flex", gap: 10, flexWrap: "wrap", alignItems: "center", flex: "1 1 320px" }}>
                <div style={{ position: "relative", flex: "1 1 220px", maxWidth: 320 }}>
                  <Search size={14} style={{ position: "absolute", left: 11, top: 11, color: "var(--hf-text-faint)" }} />
                  <input aria-label="Search clients" value={typed} onChange={e => setTyped(e.target.value)} placeholder="Search name or email"
                    style={{ width: "100%", boxSizing: "border-box", padding: "8px 12px 8px 32px", border: "1.5px solid var(--hf-border)", borderRadius: 8, fontSize: 13, background: "var(--hf-surface)", outline: "none" }} />
                </div>
                <div style={{ display: "flex", gap: 6 }}>
                  {["ALL", "ACTIVE", "INACTIVE"].map(s => (
                    <button key={s} onClick={() => { setFilterStatus(s); setPage(0) }}
                      style={{ padding: "5px 12px", borderRadius: 20, fontSize: 12, cursor: "pointer", border: "none", fontWeight: filterStatus === s ? 600 : 400,
                        background: filterStatus === s ? ACCENT : "var(--hf-surface-sunken)", color: filterStatus === s ? "var(--hf-text-on-solid)" : "var(--hf-text-muted)" }}>
                      {s === "ALL" ? "All" : s.charAt(0) + s.slice(1).toLowerCase()}
                    </button>
                  ))}
                  <button onClick={() => { setMine(m => !m); setPage(0) }} aria-pressed={mine}
                    style={{ padding: "5px 12px", borderRadius: 20, fontSize: 12, cursor: "pointer", border: "none", fontWeight: mine ? 600 : 400,
                      background: mine ? ACCENT : "var(--hf-surface-sunken)", color: mine ? "var(--hf-text-on-solid)" : "var(--hf-text-muted)" }}>
                    My clients
                  </button>
                </div>
                </div>
                <div style={{ display: "flex", gap: 8, flexWrap: "wrap" }}>
                  <DownloadButton path={`/api/v1/compliance-services/clients/export.csv${filterStatus === "ALL" ? "" : `?status=${filterStatus}`}`} fileName="clients.csv" label="Export clients (CSV)" />
                  <DownloadButton path="/api/v1/compliance-services/deadlines/export.csv" fileName="deadlines.csv" label="Export deadlines (CSV)" />
                </div>
                {canManage && (
                  <button onClick={() => { setShowAdd(true); setForm(EMPTY_FORM); setFieldErrors({}); setApiError("") }}
                    style={{ display: "flex", alignItems: "center", gap: 7, background: ACCENT, color: "var(--hf-text-on-solid)", border: "none", borderRadius: 8, padding: "9px 18px", fontSize: 14, fontWeight: 600, cursor: "pointer" }}>
                    <Plus size={15} /> Add Client
                  </button>
                )}
              </div>

              {canManage && selected.size > 0 && (
                <div style={{ display: "flex", gap: 8, flexWrap: "wrap", alignItems: "center", marginBottom: 10, padding: "8px 12px", border: "1px solid var(--hf-border)", borderRadius: 10 }}>
                  <span style={{ fontSize: 13, color: "var(--hf-text)" }}>{selected.size} selected</span>
                  <button style={bulkBtn} disabled={bulk.isPending} onClick={() => bulk.mutate({ kind: "generate" })}>Work out deadlines</button>
                  <select aria-label="Owner for selected clients" value={bulkOwner} onChange={e => setBulkOwner(e.target.value)}
                    style={{ padding: "5px 8px", border: "1px solid var(--hf-border)", borderRadius: 8, fontSize: 12, background: "var(--hf-surface)", color: "var(--hf-text)" }}>
                    <option value="">Nobody</option>
                    {staff.map(m => <option key={m.id} value={m.id}>{staffName(m)}</option>)}
                  </select>
                  <button style={bulkBtn} disabled={bulk.isPending} onClick={() => bulk.mutate({ kind: "owner" })}>Set who looks after them</button>
                  <button style={bulkBtn} onClick={() => setSelected(new Set())}>Clear</button>
                </div>
              )}
              {bulkMessage && <div role="status" style={{ fontSize: 13, color: "var(--hf-text)", marginBottom: 8 }}>{bulkMessage}</div>}
              {bulkFailures.length > 0 && (
                <div style={{ marginBottom: 8 }}>
                  {bulkFailures.map(f => <div key={f.clientId} style={{ fontSize: 12, color: "var(--hf-warning-text, #8a5a00)" }}>{f.client ?? "Unknown client"}: {f.message}</div>)}
                </div>
              )}
              {canManage && shownClients.length > 0 && (
                <label style={{ display: "flex", gap: 6, alignItems: "center", fontSize: 12, color: "var(--hf-text-muted)", marginBottom: 6 }}>
                  <input type="checkbox" aria-label="Select all clients on this page" checked={shownClients.every(c => selected.has(c.id))}
                    onChange={() => setSelected(toggleAll(shownClients.map(c => c.id), selected))} /> Select all on this page
                </label>
              )}
              {isLoading ? (
                <div style={{ textAlign: "center", padding: 40, color: "var(--hf-text-faint)" }}>Loading clients...</div>
              ) : shownClients.length === 0 ? (
                <div style={{ textAlign: "center", padding: "60px 20px", color: "var(--hf-text-faint)" }}>
                  <Building2 size={40} style={{ marginBottom: 12, opacity: 0.4 }} />
                  <div style={{ fontWeight: 600, color: "var(--hf-text-tertiary)" }}>{q ? "No client matches your search" : "No clients yet"}</div>
                </div>
              ) : (
                <div style={{ display: "flex", flexDirection: "column", gap: 8 }}>
                  {shownClients.map(c => (
                    <div key={c.id} onClick={() => nav(`/complianceservices/clients/${c.id}`)}
                      style={{ display: "flex", alignItems: "center", justifyContent: "space-between", gap: 14, border: "1px solid var(--hf-border)", borderRadius: 10, padding: "14px 18px", background: c.status === "INACTIVE" ? "var(--hf-surface-muted)" : "var(--hf-surface)", cursor: "pointer" }}>
                      <div style={{ display: "flex", alignItems: "center", gap: 14, minWidth: 0 }}>
                        {canManage && (
                          <input type="checkbox" aria-label={`Select ${c.name}`} checked={selected.has(c.id)} onClick={e => e.stopPropagation()}
                            onChange={() => setSelected(prev => { const n = new Set(prev); if (n.has(c.id)) n.delete(c.id); else n.add(c.id); return n })} />
                        )}
                        <div style={{ width: 40, height: 40, borderRadius: 10, background: "var(--hf-success-soft)", display: "flex", alignItems: "center", justifyContent: "center", flexShrink: 0 }}>
                          <Building2 size={17} style={{ color: ACCENT_TEXT }} />
                        </div>
                        <div style={{ minWidth: 0 }}>
                          <div style={{ fontWeight: 700, fontSize: 14, color: "var(--hf-text)" }}>{c.name}</div>
                          <div style={{ fontSize: 12, color: "var(--hf-text-faint)", marginTop: 2 }}>
                            {c.crmCustomerId ? (c.crmCustomerFound ? `Linked to CRM: ${c.crmCustomerName}` : "CRM link no longer available") : "No CRM link"}
                            {c.contactEmail ? ` · ${c.contactEmail}` : ""}
                            {c.ownerUserId ? ` · ${staffName(staff.find(m => m.id === c.ownerUserId)) || "Owner no longer listed"}` : ""}
                          </div>
                        </div>
                      </div>
                      <div style={{ display: "flex", alignItems: "center", gap: 10, flexShrink: 0 }} onClick={e => e.stopPropagation()}>
                        <span style={{ background: c.status === "ACTIVE" ? "var(--hf-success-soft-strong)" : "var(--hf-surface-sunken)", color: c.status === "ACTIVE" ? "var(--hf-success-text-strong)" : "var(--hf-text-muted)", padding: "4px 12px", borderRadius: 20, fontSize: 11, fontWeight: 700 }}>
                          {c.status === "ACTIVE" ? "Active" : "Inactive"}
                        </span>
                        {canManage && (
                          <>
                            {c.status === "ACTIVE" ? (
                              <button onClick={() => deactivate.mutate(c.id)} title="Deactivate" style={{ background: "var(--hf-danger-soft)", border: "none", borderRadius: 6, padding: "6px 8px", cursor: "pointer", color: "var(--hf-danger-text)" }}><Ban size={13} /></button>
                            ) : (
                              <button onClick={() => reactivate.mutate(c.id)} title="Reactivate" style={{ background: "var(--hf-success-soft-strong)", border: "none", borderRadius: 6, padding: "6px 8px", cursor: "pointer", color: "var(--hf-success-text-strong)" }}><CheckCircle2 size={13} /></button>
                            )}
                          </>
                        )}
                        {canAdmin && (
                          <button onClick={() => { if (confirm(`Delete client "${c.name}"? This cannot be undone.`)) remove.mutate(c.id) }} style={{ background: "var(--hf-danger-soft)", border: "none", borderRadius: 6, padding: "6px 8px", cursor: "pointer", color: "var(--hf-danger-text)", fontSize: 11, fontWeight: 700 }}>Delete</button>
                        )}
                        <ChevronRight size={16} style={{ color: 'var(--hf-text-disabled)' }} />
                      </div>
                    </div>
                  ))}
                </div>
              )}
              {paged && paged.totalPages > 1 && (
                <div style={{ display: "flex", gap: 10, alignItems: "center", justifyContent: "center", marginTop: 14 }}>
                  <button style={bulkBtn} disabled={!canPrev(paged)} onClick={() => setPage(p => p - 1)}>Previous</button>
                  <span style={{ fontSize: 12, color: "var(--hf-text-muted)" }}>{rangeText(paged, shownClients.length)}</span>
                  <button style={bulkBtn} disabled={!canNext(paged)} onClick={() => setPage(p => p + 1)}>Next</button>
                </div>
              )}
            </>
          )
          case "dashboard": return <DashboardPage />
          case "queue": return <WorkQueue />
          case "catalogue": return <ObligationCatalogue />
          case "regulatory": return <RegulatoryPage />
          case "quality": return <QualityPage />
          case "requests": return <RequestsPage />
          case "time": return <TimePage />
          case "providers": return <ProvidersPage />
          case "import": return <ImportPage />
          case "approvalrules": return <ApprovalRulesPage />
          case "profitability": return <ProfitabilityPage />
          case "reminders": return <RemindersPage />
          case "usage": return <UsagePanel />
          case "portfolio": return <PortfolioPage />
          case "services": return <ServiceCatalogue />
          case "pricebook": return <PriceBook />
          case "quotes": return <QuotesPage />
          case "agreements": return <AgreementsPage />
          case "billing": return <BillingPage />
          default: return null
        }
      }}>
      {showAdd && (
        <div style={{ position: "fixed", inset: 0, background: "rgba(15,23,42,0.5)", display: "flex", alignItems: "center", justifyContent: "center", zIndex: 1000, backdropFilter: "blur(2px)" }}
          onClick={() => { setShowAdd(false); setApiError("") }}>
          <div onClick={e => e.stopPropagation()} style={{ background: "var(--hf-surface)", borderRadius: 16, padding: 28, width: 520, maxHeight: "92vh", overflowY: "auto", boxShadow: "0 20px 60px rgba(0,0,0,0.2)" }}>
            <div style={{ display: "flex", justifyContent: "space-between", alignItems: "center", marginBottom: 22 }}>
              <h3 style={{ margin: 0, fontSize: 17, fontWeight: 700, color: "var(--hf-text)" }}>Add Client</h3>
              <button onClick={() => { setShowAdd(false); setApiError("") }} style={{ background: "none", border: "none", cursor: "pointer", color: "var(--hf-text-faint)", display: "flex" }}><X size={20} /></button>
            </div>
            <div style={{ marginBottom: 14 }}>
              <label style={lbl}>Client name *</label>
              <input autoFocus value={form.name} onChange={e => { setForm(f => ({ ...f, name: e.target.value })); setFieldErrors(f => { const n = { ...f }; delete n.name; return n }) }} placeholder="Acme Construction (Pty) Ltd" style={inp("name")} />
              {fieldErrors.name && <div style={{ fontSize: 12, color: "var(--hf-danger-text)", marginTop: 4 }}>{fieldErrors.name}</div>}
            </div>
            {crmCustomers.length > 0 && (
              <div style={{ marginBottom: 14 }}>
                <label style={lbl}>Link to an existing CRM customer (optional)</label>
                <select value={form.crmCustomerId} onChange={e => setForm(f => ({ ...f, crmCustomerId: e.target.value }))} style={{ ...inp("crmCustomerId"), background: "var(--hf-surface)" }}>
                  <option value="">— None —</option>
                  {crmCustomers.map(c => <option key={c.id} value={c.id}>{c.name}</option>)}
                </select>
              </div>
            )}
            <div style={{ display: "grid", gridTemplateColumns: "1fr 1fr", gap: 14, marginBottom: 14 }}>
              <div>
                <label style={lbl}>Contact email</label>
                <input value={form.contactEmail} onChange={e => setForm(f => ({ ...f, contactEmail: e.target.value }))} style={inp("contactEmail")} />
              </div>
              <div>
                <label style={lbl}>Contact phone</label>
                <input value={form.contactPhone} onChange={e => setForm(f => ({ ...f, contactPhone: e.target.value }))} style={inp("contactPhone")} />
              </div>
            </div>
            <div style={{ marginBottom: 14 }}>
              <label style={lbl}>Mandate notes</label>
              <textarea value={form.mandateNotes} onChange={e => setForm(f => ({ ...f, mandateNotes: e.target.value }))} rows={2}
                placeholder="e.g. Full compliance management mandate signed 2026-01-15" style={{ ...inp("mandateNotes"), resize: "vertical" as const }} />
            </div>
            {apiError && <div style={{ marginBottom: 14, padding: "10px 12px", background: "var(--hf-danger-soft)", border: "1px solid var(--hf-danger-border)", borderRadius: 8, fontSize: 13, color: "var(--hf-danger-text)", display: "flex", alignItems: "center", gap: 8 }}><AlertCircle size={14} />{apiError}</div>}
            <div style={{ display: "flex", gap: 10, justifyContent: "flex-end" }}>
              <button onClick={() => { setShowAdd(false); setApiError("") }} style={{ padding: "9px 18px", border: "1px solid var(--hf-border)", borderRadius: 9, background: "var(--hf-surface)", fontSize: 14, cursor: "pointer", color: "var(--hf-text-secondary)" }}>Cancel</button>
              <button onClick={() => {
                if (!validate()) return
                create.mutate({
                  name: form.name, crmCustomerId: form.crmCustomerId || null,
                  contactEmail: form.contactEmail || null, contactPhone: form.contactPhone || null,
                  mandateNotes: form.mandateNotes || null,
                })
              }} disabled={create.isPending}
                style={{ padding: "9px 22px", background: create.isPending ? "var(--hf-text-faint)" : ACCENT, color: "var(--hf-text-on-solid)", border: "none", borderRadius: 9, fontSize: 14, fontWeight: 700, cursor: create.isPending ? "not-allowed" : "pointer" }}>
                {create.isPending ? "Adding..." : "Add Client"}
              </button>
            </div>
          </div>
        </div>
      )}
    </SectionedModulePage>
  )
}

const lbl: React.CSSProperties = { display: "block", fontSize: 13, fontWeight: 600, color: "var(--hf-text-secondary)", marginBottom: 5 }
