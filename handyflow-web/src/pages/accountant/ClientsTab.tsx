// src/pages/accountant/ClientsTab.tsx
import { useState } from "react"
import { useGroupMap } from "./useGroupMap"
import { useBranchMap } from "./useBranchMap"
import { branchLabel, passesBranchFilter } from "./branches.logic"
import { useQuery, useMutation, useQueryClient } from "@tanstack/react-query"
import { apiClient } from "../../api/client"
import EditClientModal from "./EditClientModal"
import { VAT_CATEGORIES } from "./vatCategories"
import ClientSignoffPanel from "./ClientSignoffPanel"
import ClientLettersPanel from "./ClientLettersPanel"
import ClientLinksPanel from "./ClientLinksPanel"
import ClientStatementPanel from "./ClientStatementPanel"
import ClientTaxDocumentsPanel from "./ClientTaxDocumentsPanel"
import ClientLifecyclePanel from "./ClientLifecyclePanel"
import ClientFicaProfilePanel from "./ClientFicaProfilePanel"
import ClientDocumentChecklistPanel from "./ClientDocumentChecklistPanel"
import { Plus, X, ChevronDown, ChevronUp, CheckCircle, Users, Search, Paperclip, Trash2 } from "lucide-react"
import { fetchAllClients } from "./allClients"
const unwrap = (r: any) => { const p = r.data?.data ?? r.data; return p?.content ?? p ?? [] }
const fmtD   = (d: any) => d ? new Date(d).toLocaleDateString("en-ZA") : "—"
// NEW: closes the "unified client detail page" gap — no money-
// formatting helper existed anywhere in this file until now.
const fmtR   = (n: any) => `R ${Number(n ?? 0).toLocaleString("en-ZA", { minimumFractionDigits: 2 })}`

const ENTITY_TYPES = ["PTY_LTD","CC","SOLE_PROP","TRUST","NPO","INDIVIDUAL","PARTNERSHIP","FOREIGN","ARTIST","TRADER","OTHER"]
const RISK_CFG: Record<string, { color: string; bg: string }> = {
  LOW:    { color: "var(--hf-success-text-strong)", bg: "var(--hf-success-soft-strong)" },
  MEDIUM: { color: "var(--hf-warning-text)", bg: "var(--hf-warning-soft)" },
  HIGH:   { color: "var(--hf-danger-text)", bg: "var(--hf-danger-soft)" },
}

const inp: React.CSSProperties = { width: "100%", padding: "9px 12px", border: "1.5px solid var(--hf-border)", borderRadius: 8, fontSize: 14, boxSizing: "border-box" as const, outline: "none", background: "var(--hf-surface)" }
const lbl: React.CSSProperties = { display: "block", fontSize: 13, fontWeight: 600, color: "var(--hf-text-secondary)", marginBottom: 5 }

// NEW: closes the "unified client detail page" gap — onNavigate lets
// the Client Workspace modal's "View all" links switch to the relevant
// full tab (Compliance/Billing/Journals/Time), matching the exact
// pattern AccountantDashboard already uses.
// FIX (P1 backlog): onNavigate now optionally carries the client id
// through — previously it only switched tabs with no context, so
// "View all" from a client's own workspace landed on a genuinely
// unfiltered tab (all clients' outstanding fee notes / unbilled time),
// not actually a per-client view despite what the link implied.
export default function ClientsTab({ onNavigate }: { onNavigate?: (tab: string, clientId?: string) => void }) {
  const qc = useQueryClient()
  const [search, setSearch]     = useState("")
  const [groupFilter, setGroupFilter] = useState("")   // "" = all, "none" = not in a group, otherwise a group id
  const { groups, byClient: groupOf } = useGroupMap()
  const [branchFilter, setBranchFilter] = useState("")   // "" = all, "none" = no branch, otherwise a branch id
  const { branches, byClient: branchOf } = useBranchMap()
  const [expanded, setExpanded] = useState<string | null>(null)
  // NEW: closes the "unified client detail page" gap.
  const [workspaceFor, setWorkspaceFor] = useState<any>(null)
  const { data: clientDetail, isLoading: detailLoading, isError: detailIsError } = useQuery<any>({
    queryKey: ["acc-client-detail", workspaceFor?.id],
    queryFn: async () => {
      const r = await apiClient.get(`/api/v1/accountant/clients/${workspaceFor.id}/detail`)
      return r.data?.data ?? r.data
    },
    enabled: !!workspaceFor,
  })

  // NEW: closes "where to send the invite on the frontend" — the
  // Client Workspace modal is already this app's one-stop view per
  // client, so portal access management lives here too, not as a
  // separate page. Kept as its own query rather than folded into
  // ClientDetailResponse — a client will realistically have 1-3 portal
  // grants ever, and this stays consistent with how other small,
  // per-section data (e.g. JournalsTab's coaAccounts) is fetched
  // independently rather than bloating one aggregate response.
  const { data: portalGrants = [], isLoading: grantsLoading } = useQuery<any[]>({
    queryKey: ["acc-portal-grants", workspaceFor?.id],
    queryFn: async () => unwrap(await apiClient.get(`/api/v1/accountant/clients/${workspaceFor.id}/portal-invites`)),
    enabled: !!workspaceFor,
  })

  const [showInvite, setShowInvite] = useState(false)
  const [inviteEmail, setInviteEmail] = useState("")
  const [inviteError, setInviteError] = useState("")

  // NEW: closes the "document requests" gap — asking a client for
  // specific documents/information, distinct from Portal Access (which
  // grants login) and from Workpapers (which manages files staff
  // already have). Lives in the Client Workspace modal, matching
  // Portal Access's own scale of interactivity, not the richer
  // folder/version/audit system Workpapers needed its own tab for.
  const { data: docRequests = [], isLoading: docRequestsLoading } = useQuery<any[]>({
    queryKey: ["acc-doc-requests", workspaceFor?.id],
    queryFn: async () => unwrap(await apiClient.get(`/api/v1/accountant/clients/${workspaceFor.id}/document-requests`)),
    enabled: !!workspaceFor,
  })

  const [showNewDocRequest, setShowNewDocRequest] = useState(false)
  const DOC_REQUEST_INIT = () => ({ description: "", items: [""], dueDate: "" })
  const [docRequestForm, setDocRequestForm] = useState(DOC_REQUEST_INIT())
  const [docRequestError, setDocRequestError] = useState("")

  const createDocRequestMut = useMutation({
    mutationFn: () => apiClient.post(`/api/v1/accountant/clients/${workspaceFor.id}/document-requests`, {
      description: docRequestForm.description,
      items: docRequestForm.items.map(i => i.trim()).filter(Boolean),
      dueDate: docRequestForm.dueDate || null,
      folderId: null,
    }),
    onSuccess: () => {
      qc.invalidateQueries({ queryKey: ["acc-doc-requests", workspaceFor?.id] })
      setShowNewDocRequest(false); setDocRequestForm(DOC_REQUEST_INIT()); setDocRequestError("")
    },
    onError: (e: any) => setDocRequestError(e.response?.data?.message ?? "Failed to create request"),
  })

  const docRequestStatusMut = useMutation({
    mutationFn: ({ requestId, status }: any) =>
      apiClient.post(`/api/v1/accountant/clients/${workspaceFor.id}/document-requests/${requestId}/status`, { status }),
    onSuccess: () => qc.invalidateQueries({ queryKey: ["acc-doc-requests", workspaceFor?.id] }),
  })

  const inviteMut = useMutation({
    mutationFn: () => apiClient.post(`/api/v1/accountant/clients/${workspaceFor.id}/portal-invites`, { email: inviteEmail }),
    onSuccess: () => {
      qc.invalidateQueries({ queryKey: ["acc-portal-grants", workspaceFor?.id] })
      setShowInvite(false); setInviteEmail(""); setInviteError("")
    },
    onError: (e: any) => setInviteError(e.response?.data?.message ?? "Failed to send invite"),
  })

  const revokeMut = useMutation({
    mutationFn: (grantId: string) => apiClient.post(`/api/v1/accountant/clients/${workspaceFor.id}/portal-invites/${grantId}/revoke`),
    onSuccess: () => qc.invalidateQueries({ queryKey: ["acc-portal-grants", workspaceFor?.id] }),
  })

  const [editing, setEditing] = useState<any | null>(null)
  const [archiveError, setArchiveError] = useState("")
  const archiveClient = useMutation({
    mutationFn: (id: string) => apiClient.delete(`/api/v1/accountant/clients/${id}`),
    onSuccess: () => { qc.invalidateQueries({ queryKey: ["acc-clients"] }); setArchiveError("") },
    onError: (e: any) => setArchiveError(e.response?.data?.message ?? "Could not archive the client"),
  })
  const [showCreate, setCreate] = useState(false)
  const [error, setError]       = useState("")

    const INIT = () => ({
    entityType: "PTY_LTD", tradingName: "", registeredName: "", registrationNumber: "",
    taxReferenceNumber: "", vatNumber: "", vatCategory: "", yearEndMonth: 2,
    contactEmail: "", contactPhone: "",
    // FIX: closes the confirmed "no address on file" gap.
    addressStreet: "", addressSuburb: "", addressCity: "", addressProvince: "", addressPostalCode: "",
    // NEW: closes the "clientOnboardingWelcome() never called" gap.
    // Defaults false, deliberately — see backend CreateClientRequest's
    // own comment for why this is opt-in, not opt-out.
    sendWelcomeEmail: false,
  })
  const [form, setForm] = useState(INIT())
  const f = (k: string, v: any) => setForm(p => ({ ...p, [k]: v }))

  const { data: clients = [], isLoading } = useQuery<any[]>({
    queryKey: ["acc-clients"],
    queryFn: async () => await fetchAllClients(),
  })

  const createClient = useMutation({
    mutationFn: (body: any) => apiClient.post("/api/v1/accountant/clients", body),
    onSuccess: () => { qc.invalidateQueries({ queryKey: ["acc-clients"] }); setCreate(false); setForm(INIT()); setError("") },
    onError: (e: any) => setError(e.response?.data?.message ?? "Failed to create client"),
  })

  const markFica = useMutation({
    mutationFn: (id: string) => apiClient.post(`/api/v1/accountant/clients/${id}/fica-complete`),
    onSuccess: () => qc.invalidateQueries({ queryKey: ["acc-clients"] }),
  })

  const markSars = useMutation({
    mutationFn: (id: string) => apiClient.post(`/api/v1/accountant/clients/${id}/sars-agent`),
    onSuccess: () => qc.invalidateQueries({ queryKey: ["acc-clients"] }),
  })

  // NEW: closes the audit's "client-facing deadline reminder emails"
  // gap — the toggle behind the per-client opt-out.
  const toggleReminders = useMutation({
    mutationFn: ({ id, enabled }: { id: string; enabled: boolean }) =>
      apiClient.post(`/api/v1/accountant/clients/${id}/deadline-reminders?enabled=${enabled}`),
    onSuccess: () => qc.invalidateQueries({ queryKey: ["acc-clients"] }),
  })

  const generateDeadlines = useMutation({
    mutationFn: (id: string) => apiClient.post(`/api/v1/accountant/clients/${id}/deadlines/generate`, { periodYear: new Date().getFullYear() }),
    onSuccess: () => qc.invalidateQueries({ queryKey: ["acc-clients"] }),
  })

  // NEW: closes the accountant module audit's "document/attachment
  // storage on client records" gap. Base64-in-DB — same pattern already
  // proven for SCM's supplier invoice attachments, since there's no S3
  // in this environment yet.
  const [docsOpenFor, setDocsOpenFor] = useState<string | null>(null)
  const [docType, setDocType] = useState("ID_COPY")
  const [docExpiry, setDocExpiry] = useState("")
  const [uploadingDoc, setUploadingDoc] = useState(false)
  const [docError, setDocError] = useState("")
  const MAX_DOC_BYTES = 10 * 1024 * 1024
  // NEW: matches AccountantService.ALLOWED_FICA_DOC_TYPES exactly — see
  // that constant's own comment for why. This is the fast client-side
  // check; the server-side one is the real enforcement.
  const ALLOWED_DOC_TYPES = ["application/pdf", "image/jpeg", "image/jpg", "image/png",
    "application/msword", "application/vnd.openxmlformats-officedocument.wordprocessingml.document"]

  const { data: ficaDocs = [], refetch: refetchDocs } = useQuery<any[]>({
    queryKey: ["acc-fica-docs", docsOpenFor],
    queryFn: async () => docsOpenFor
      ? unwrap(await apiClient.get(`/api/v1/accountant/clients/${docsOpenFor}/fica-documents`))
      : [],
    enabled: !!docsOpenFor,
  })

  const uploadDoc = async (clientId: string, file: File) => {
    setDocError("")
    if (!ALLOWED_DOC_TYPES.includes(file.type)) {
      setDocError("Unsupported file type — please upload a PDF, JPG, PNG, or Word document")
      return
    }
    if (file.size > MAX_DOC_BYTES) {
      setDocError(`File is too large — maximum is ${MAX_DOC_BYTES / (1024 * 1024)}MB`)
      return
    }
    setUploadingDoc(true)
    try {
      const base64 = await new Promise<string>((resolve, reject) => {
        const reader = new FileReader()
        reader.onload = () => resolve(((reader.result as string) || "").split(",")[1] ?? "")
        reader.onerror = () => reject(reader.error)
        reader.readAsDataURL(file)
      })
      await apiClient.post(`/api/v1/accountant/clients/${clientId}/fica-documents`, {
        docType, fileName: file.name, contentType: file.type || "application/octet-stream",
        fileSizeBytes: file.size, fileContentBase64: base64, expiryDate: docExpiry || null,
      })
      refetchDocs()
    } catch (e: any) {
      setDocError(e.response?.data?.message ?? "Failed to upload document")
    } finally {
      setUploadingDoc(false)
    }
  }

  const downloadDoc = async (clientId: string, doc: any) => {
    try {
      const res = await apiClient.get(`/api/v1/accountant/clients/${clientId}/fica-documents/${doc.id}`, { responseType: "blob" })
      const blob = new Blob([res.data], { type: doc.contentType })
      const url = URL.createObjectURL(blob)
      const a = document.createElement("a")
      a.href = url; a.download = doc.fileName
      document.body.appendChild(a); a.click(); a.remove()
      URL.revokeObjectURL(url)
    } catch (e: any) {
      setDocError(e.response?.data?.message ?? "Failed to download document")
    }
  }

  const verifyDoc = useMutation({
    mutationFn: ({ clientId, docId }: { clientId: string; docId: string }) =>
      apiClient.post(`/api/v1/accountant/clients/${clientId}/fica-documents/${docId}/verify`),
    onSuccess: () => refetchDocs(),
    onError: (e: any) => setDocError(e.response?.data?.message ?? "Failed to verify document"),
  })

  const deleteDoc = useMutation({
    mutationFn: ({ clientId, docId }: { clientId: string; docId: string }) =>
      apiClient.delete(`/api/v1/accountant/clients/${clientId}/fica-documents/${docId}`),
    onSuccess: () => refetchDocs(),
    onError: (e: any) => setDocError(e.response?.data?.message ?? "Failed to delete document"),
  })

  const DOC_TYPES = ["ID_COPY", "PROOF_OF_ADDRESS", "BENEFICIAL_OWNERSHIP", "COMPANY_DOCUMENTS", "TRUST_DEED", "OTHER"]

  const filtered = (clients as any[]).filter(c =>
    passesBranchFilter(branchFilter, branchOf.get(c.id)?.id) &&
    (!groupFilter || (groupFilter === "none" ? !groupOf.has(c.id) : groupOf.get(c.id)?.id === groupFilter)) &&
    (!search || c.tradingName?.toLowerCase().includes(search.toLowerCase()) ||
    c.registrationNumber?.includes(search) || c.taxReferenceNumber?.includes(search)))

  return (
    <div>
      <div style={{ display: "flex", justifyContent: "space-between", alignItems: "center", marginBottom: 18, flexWrap: "wrap", gap: 10 }}>
        <div style={{ position: "relative" as const }}>
          <Search size={13} style={{ position: "absolute" as const, left: 9, top: "50%", transform: "translateY(-50%)", color: "var(--hf-text-faint)" }} />
          <input value={search} onChange={e => setSearch(e.target.value)} placeholder="Search clients..."
            style={{ paddingLeft: 28, padding: "7px 10px 7px 28px", border: "1px solid var(--hf-border)", borderRadius: 8, fontSize: 13, outline: "none", width: 240 }} />
        </div>
        {groups.length > 0 && (
          <select aria-label="Filter by group" value={groupFilter} onChange={e => setGroupFilter(e.target.value)}
            style={{ padding: "7px 10px", border: "1px solid var(--hf-border)", borderRadius: 8, fontSize: 13, background: "var(--hf-surface)" }}>
            <option value="">All groups</option>
            {groups.map(g => <option key={g.id} value={g.id}>{g.name}</option>)}
            <option value="none">Not in a group</option>
          </select>
        )}
        {branches.length > 0 && (
          <select aria-label="Filter by branch" value={branchFilter} onChange={e => setBranchFilter(e.target.value)}
            style={{ padding: "7px 10px", border: "1px solid var(--hf-border)", borderRadius: 8, fontSize: 13, background: "var(--hf-surface)" }}>
            <option value="">All branches</option>
            {branches.map(b => <option key={b.id} value={b.id}>{branchLabel(b)}</option>)}
            <option value="none">No branch</option>
          </select>
        )}
        <button onClick={() => { setCreate(true); setError("") }}
          style={{ display: "flex", alignItems: "center", gap: 7, background: "var(--hf-primary)", color: "var(--hf-text-on-solid)", border: "none", borderRadius: 8, padding: "9px 18px", fontSize: 14, fontWeight: 600, cursor: "pointer" }}>
          <Plus size={15} /> Add Client
        </button>
      </div>

      {isLoading ? (
        <div style={{ textAlign: "center", padding: 40, color: "var(--hf-text-faint)" }}>Loading...</div>
      ) : filtered.length === 0 ? (
        <div style={{ textAlign: "center", padding: "60px 20px", color: "var(--hf-text-faint)" }}>
          <Users size={40} style={{ marginBottom: 12, opacity: 0.3 }} />
          <div style={{ fontWeight: 600, color: "var(--hf-text-tertiary)" }}>No clients yet</div>
          <div style={{ fontSize: 13, marginTop: 4 }}>Add your first client to start managing their compliance.</div>
        </div>
      ) : (
        <div style={{ display: "flex", flexDirection: "column", gap: 8 }}>
          {filtered.map((c: any) => {
            const risk   = RISK_CFG[c.riskRating] ?? RISK_CFG.LOW
            const isOpen = expanded === c.id
            return (
              <div key={c.id} style={{ border: "1px solid var(--hf-border)", borderLeft: `3px solid ${risk.color}`, borderRadius: 10, overflow: "hidden" }}>
                <div onClick={() => setExpanded(isOpen ? null : c.id)}
                  style={{ display: "flex", alignItems: "center", justifyContent: "space-between", padding: "13px 20px", cursor: "pointer", background: isOpen ? "var(--hf-surface-muted)" : "var(--hf-surface)" }}>
                  <div style={{ flex: 1 }}>
                    <div style={{ display: "flex", alignItems: "center", gap: 8, marginBottom: 4, flexWrap: "wrap" }}>
                      <button onClick={e => { e.stopPropagation(); setWorkspaceFor(c) }}
                        style={{ fontWeight: 700, fontSize: 14, color: "var(--hf-primary-text)", background: "none", border: "none", padding: 0, cursor: "pointer", textDecoration: "underline", textUnderlineOffset: 2 }}>
                        {c.tradingName}
                      </button>
                      <span style={{ background: "var(--hf-surface-muted)", color: "var(--hf-text-muted)", padding: "1px 7px", borderRadius: 20, fontSize: 11, border: "1px solid var(--hf-border)" }}>{c.entityType.replace("_"," ")}</span>
                      <span style={{ background: risk.bg, color: risk.color, padding: "1px 7px", borderRadius: 20, fontSize: 11, fontWeight: 700 }}>{c.riskRating}</span>
                      {groupOf.get(c.id) && <span title="Client group" style={{ background: "var(--hf-info-soft)", color: "var(--hf-info-text)", padding: "1px 7px", borderRadius: 20, fontSize: 11, border: "1px solid var(--hf-border)" }}>{groupOf.get(c.id)!.name}</span>}
                      {!c.ficaCompleted && <span style={{ background: "var(--hf-warning-soft)", color: "var(--hf-warning-text)", padding: "1px 7px", borderRadius: 20, fontSize: 10, fontWeight: 700, border: "1px solid var(--hf-warning-border)" }}>FICA pending</span>}
                      {c.overdueDeadlines > 0 && <span style={{ background: "var(--hf-danger-soft)", color: "var(--hf-danger-text)", padding: "1px 7px", borderRadius: 20, fontSize: 10, fontWeight: 700, border: "1px solid var(--hf-danger-border)" }}>{c.overdueDeadlines} overdue</span>}
                    </div>
                    <div style={{ fontSize: 12, color: "var(--hf-text-muted)", display: "flex", gap: 12, flexWrap: "wrap" }}>
                      {c.registrationNumber && <span>{c.registrationNumber}</span>}
                      {c.taxReferenceNumber && <span>TRN: {c.taxReferenceNumber}</span>}
                      {c.vatNumber && <span>VAT: {c.vatNumber}</span>}
                      {c.yearEndMonth && <span>YE: {new Date(0, c.yearEndMonth - 1).toLocaleString("en", { month: "short" })}</span>}
                    </div>
                  </div>
                  <div style={{ display: "flex", alignItems: "center", gap: 8, flexShrink: 0 }}>
                    {c.wip > 0 && <span style={{ fontSize: 12, fontWeight: 700, color: "var(--hf-accent-text)" }}>WIP R{Number(c.wip).toLocaleString("en-ZA", { maximumFractionDigits: 0 })}</span>}
                    {isOpen ? <ChevronUp size={16} style={{ color: 'var(--hf-text-faint)' }} /> : <ChevronDown size={16} style={{ color: 'var(--hf-text-faint)' }} />}
                  </div>
                </div>

                {isOpen && (
                  <div style={{ borderTop: "1px solid var(--hf-border)", padding: "16px 20px", background: "var(--hf-surface-muted)" }}>
                    {/* Compliance status */}
                    <div style={{ display: "grid", gridTemplateColumns: "repeat(4, 1fr)", gap: 10, marginBottom: 16 }}>
                      {[
                        { l: "Onboarding",     v: c.onboardingStatus },
                        { l: "FICA",           v: c.ficaCompleted ? "Complete" : "Pending",   ok: c.ficaCompleted },
                        { l: "SARS Agent",     v: c.sarsAgentAppointed ? "Appointed" : "Pending", ok: c.sarsAgentAppointed },
                        { l: "TCS PIN",        v: c.tcsPin ?? "Not on file",                  ok: !!c.tcsPin },
                        { l: "Contact email",  v: c.contactEmail ?? "—" },
                        { l: "Contact phone",  v: c.contactPhone ?? "—" },
                        { l: "Open deadlines", v: c.openDeadlines },
                        { l: "Overdue",        v: c.overdueDeadlines, color: c.overdueDeadlines > 0 ? "var(--hf-danger-text)" : undefined },
                      ].map((item: any) => (
                        <div key={item.l} style={{ background: "var(--hf-surface)", border: "1px solid var(--hf-border)", borderRadius: 7, padding: "8px 12px" }}>
                          <div style={{ fontSize: 10, fontWeight: 700, color: "var(--hf-text-faint)", textTransform: "uppercase" as const, marginBottom: 2 }}>{item.l}</div>
                          <div style={{ fontSize: 13, fontWeight: 600, color: item.color ?? (item.ok === false ? "var(--hf-danger-text)" : item.ok === true ? "var(--hf-success-text-strong)" : "var(--hf-text)") }}>
                            {item.v}
                          </div>
                        </div>
                      ))}
                    </div>

                    <div style={{ display: "flex", gap: 8, flexWrap: "wrap" }}>
                      {!c.ficaCompleted && (
                        <button onClick={() => markFica.mutate(c.id)}
                          style={{ padding: "6px 12px", background: "var(--hf-warning-soft)", color: "var(--hf-warning-text)", border: "1px solid var(--hf-warning-border)", borderRadius: 7, fontSize: 12, fontWeight: 600, cursor: "pointer" }}>
                          Mark FICA complete
                        </button>
                      )}
                      {!c.sarsAgentAppointed && (
                        <button onClick={() => markSars.mutate(c.id)}
                          style={{ padding: "6px 12px", background: "var(--hf-info-soft)", color: "var(--hf-info-text)", border: "1px solid var(--hf-info-border)", borderRadius: 7, fontSize: 12, fontWeight: 600, cursor: "pointer" }}>
                          Mark SARS agent appointed
                        </button>
                      )}
                      <button onClick={() => setEditing(c)}
                        style={{ padding: "6px 12px", background: "var(--hf-surface)", color: "var(--hf-text)", border: "1px solid var(--hf-border)", borderRadius: 7, fontSize: 12, fontWeight: 600, cursor: "pointer" }}>
                        Edit client
                      </button>
                      <button onClick={() => { if (window.confirm(`Archive ${c.tradingName}? They disappear from the client list. Their records are kept.`)) archiveClient.mutate(c.id) }}
                        style={{ padding: "6px 12px", background: "var(--hf-surface)", color: "var(--hf-danger-text)", border: "1px solid var(--hf-border)", borderRadius: 7, fontSize: 12, fontWeight: 600, cursor: "pointer" }}>
                        Archive
                      </button>
                      <button onClick={() => generateDeadlines.mutate(c.id)}
                        style={{ padding: "6px 12px", background: "var(--hf-success-soft)", color: "var(--hf-success-text-strong)", border: "1px solid var(--hf-success-border)", borderRadius: 7, fontSize: 12, fontWeight: 600, cursor: "pointer" }}>
                        Generate {new Date().getFullYear()} deadlines
                      </button>
                      {/* NEW: closes the audit's "document/attachment
                          storage on client records" gap. */}
                      <button onClick={() => { setDocsOpenFor(docsOpenFor === c.id ? null : c.id); setDocError("") }}
                        style={{ display: "flex", alignItems: "center", gap: 5, padding: "6px 12px", background: "var(--hf-surface-muted)", color: "var(--hf-text-secondary)", border: "1px solid var(--hf-border)", borderRadius: 7, fontSize: 12, fontWeight: 600, cursor: "pointer" }}>
                        <Paperclip size={12} /> {docsOpenFor === c.id ? "Hide documents" : "FICA documents"}
                      </button>
                      {/* NEW: closes the audit's "client-facing deadline
                          reminder emails" gap — the per-client toggle. */}
                      <label style={{ display: "flex", alignItems: "center", gap: 6, padding: "6px 12px", background: "var(--hf-surface)", border: "1px solid var(--hf-border)", borderRadius: 7, fontSize: 12, color: "var(--hf-text-secondary)", cursor: "pointer" }}>
                        <input type="checkbox" checked={c.clientDeadlineRemindersEnabled}
                          onChange={e => toggleReminders.mutate({ id: c.id, enabled: e.target.checked })}
                          style={{ width: 14, height: 14 }} />
                        Email client deadline reminders
                      </label>
                    </div>

                    {docsOpenFor === c.id && (
                      <div style={{ marginTop: 14, padding: "12px 14px", background: "var(--hf-surface)", border: "1px solid var(--hf-border)", borderRadius: 9 }}>
                        <div style={{ display: "flex", gap: 8, alignItems: "center", flexWrap: "wrap", marginBottom: 10 }}>
                          <select value={docType} onChange={e => setDocType(e.target.value)}
                            style={{ padding: "6px 10px", border: "1px solid var(--hf-border)", borderRadius: 7, fontSize: 12, background: "var(--hf-surface)" }}>
                            {DOC_TYPES.map(t => <option key={t} value={t}>{t.replace(/_/g, " ")}</option>)}
                          </select>
                          <input type="date" value={docExpiry} onChange={e => setDocExpiry(e.target.value)}
                            placeholder="Expiry (optional)"
                            style={{ padding: "6px 10px", border: "1px solid var(--hf-border)", borderRadius: 7, fontSize: 12 }} />
                          <label style={{ display: "flex", alignItems: "center", gap: 5, padding: "6px 12px", background: "var(--hf-info-soft)", color: "var(--hf-info-text)", border: "1px solid var(--hf-info-border)", borderRadius: 7, fontSize: 12, fontWeight: 600, cursor: uploadingDoc ? "default" : "pointer", opacity: uploadingDoc ? .6 : 1 }}>
                            <Paperclip size={12} />
                            {uploadingDoc ? "Uploading..." : "Add File"}
                            <input type="file" style={{ display: "none" }} disabled={uploadingDoc}
                              onChange={e => { const f = e.target.files?.[0]; if (f) uploadDoc(c.id, f); e.target.value = "" }} />
                          </label>
                        </div>
                        {docError && <div style={{ marginBottom: 10, padding: "8px 12px", background: "var(--hf-danger-soft)", border: "1px solid var(--hf-danger-border)", borderRadius: 7, fontSize: 12, color: "var(--hf-danger-text)" }}>{docError}</div>}
                        {ficaDocs.length === 0 ? (
                          <div style={{ fontSize: 12, color: "var(--hf-text-faint)" }}>No documents uploaded yet.</div>
                        ) : (
                          <div style={{ display: "flex", flexDirection: "column", gap: 6 }}>
                            {ficaDocs.map((d: any) => (
                              <div key={d.id} style={{ display: "flex", justifyContent: "space-between", alignItems: "center", padding: "8px 10px", background: "var(--hf-surface-muted)", border: "1px solid var(--hf-border)", borderRadius: 7 }}>
                                <div>
                                  <div style={{ display: "flex", alignItems: "center", gap: 7 }}>
                                    <button onClick={() => downloadDoc(c.id, d)} style={{ background: "none", border: "none", cursor: "pointer", fontSize: 12, color: "var(--hf-primary-text)", fontWeight: 600, padding: 0 }}>
                                      {d.fileName}
                                    </button>
                                    <span style={{ background: "var(--hf-surface-sunken)", color: "var(--hf-text-muted)", padding: "1px 7px", borderRadius: 20, fontSize: 10, fontWeight: 700 }}>{d.docType.replace(/_/g, " ")}</span>
                                    {d.verified
                                      ? <span style={{ background: "var(--hf-success-soft-strong)", color: "var(--hf-success-text-strong)", padding: "1px 7px", borderRadius: 20, fontSize: 10, fontWeight: 700, display: "flex", alignItems: "center", gap: 3 }}><CheckCircle size={9} /> Verified</span>
                                      : <span style={{ background: "var(--hf-warning-soft)", color: "var(--hf-warning-text)", padding: "1px 7px", borderRadius: 20, fontSize: 10, fontWeight: 700 }}>Unverified</span>}
                                  </div>
                                  <div style={{ fontSize: 11, color: "var(--hf-text-faint)" }}>
                                    {(d.fileSizeBytes / 1024).toFixed(0)} KB
                                    {d.expiryDate && ` · Expires ${d.expiryDate}`}
                                  </div>
                                </div>
                                <div style={{ display: "flex", alignItems: "center", gap: 8 }}>
                                  {!d.verified && (
                                    <button onClick={() => verifyDoc.mutate({ clientId: c.id, docId: d.id })}
                                      style={{ padding: "4px 10px", background: "var(--hf-success-soft)", color: "var(--hf-success-text-strong)", border: "1px solid var(--hf-success-border)", borderRadius: 6, fontSize: 11, fontWeight: 600, cursor: "pointer" }}>
                                      Verify
                                    </button>
                                  )}
                                  <button onClick={() => deleteDoc.mutate({ clientId: c.id, docId: d.id })}
                                    style={{ background: "none", border: "none", cursor: "pointer", color: "var(--hf-danger-text)", display: "flex" }}>
                                    <Trash2 size={13} />
                                  </button>
                                </div>
                              </div>
                            ))}
                          </div>
                        )}
                      </div>
                    )}
                  </div>
                )}
              </div>
            )
          })}
        </div>
      )}

      {/* Create client modal */}
      {editing && <EditClientModal key={editing.id} client={editing} onClose={() => setEditing(null)} />}
      {archiveError && (
        <div role="alert" style={{ margin: "8px 0", padding: "8px 12px", background: "var(--hf-danger-soft)", color: "var(--hf-danger-text)", borderRadius: 7, fontSize: 13 }}>
          {archiveError}
        </div>
      )}
      {showCreate && (
        <div style={{ position: "fixed", inset: 0, background: "rgba(15,23,42,0.5)", display: "flex", alignItems: "center", justifyContent: "center", zIndex: 1000, backdropFilter: "blur(2px)" }}>
          <div style={{ background: "var(--hf-surface)", borderRadius: 16, padding: 28, width: 680, maxHeight: "92vh", overflowY: "auto", boxShadow: "0 20px 60px rgba(0,0,0,0.2)" }}>
            <div style={{ display: "flex", justifyContent: "space-between", alignItems: "center", marginBottom: 22 }}>
              <h3 style={{ margin: 0, fontSize: 17, fontWeight: 700, color: "var(--hf-text)" }}>Add Client</h3>
              <button onClick={() => setCreate(false)} style={{ background: "none", border: "none", cursor: "pointer", color: "var(--hf-text-faint)", display: "flex" }}><X size={20} /></button>
            </div>

            <div style={{ display: "grid", gridTemplateColumns: "1fr 1fr", gap: 14 }}>
              <div>
                <label style={lbl}>Entity type *</label>
                <select value={form.entityType} onChange={e => f("entityType", e.target.value)} style={{ ...inp, background: "var(--hf-surface)" }}>
                  {ENTITY_TYPES.map(t => <option key={t} value={t}>{t.replace("_"," ")}</option>)}
                </select>
              </div>
              <div>
                <label style={lbl}>Year-end month *</label>
                <select value={form.yearEndMonth} onChange={e => f("yearEndMonth", parseInt(e.target.value))} style={{ ...inp, background: "var(--hf-surface)" }}>
                  {Array.from({ length: 12 }, (_, i) => (
                    <option key={i+1} value={i+1}>{new Date(0, i).toLocaleString("en", { month: "long" })}</option>
                  ))}
                </select>
              </div>
              <div style={{ gridColumn: "1/-1" }}>
                <label style={lbl}>Trading name *</label>
                <input autoFocus value={form.tradingName} onChange={e => f("tradingName", e.target.value)} placeholder="Acme Trading (Pty) Ltd" style={inp} />
              </div>
              <div>
                <label style={lbl}>Registered name</label>
                <input value={form.registeredName} onChange={e => f("registeredName", e.target.value)} style={inp} />
              </div>
              <div>
                <label style={lbl}>CIPC registration number</label>
                <input value={form.registrationNumber} onChange={e => f("registrationNumber", e.target.value)} placeholder="2020/123456/07" style={inp} />
              </div>
              <div>
                <label style={lbl}>SARS tax reference number</label>
                <input value={form.taxReferenceNumber} onChange={e => f("taxReferenceNumber", e.target.value)} placeholder="1234567890" style={inp} />
              </div>
              <div>
                <label style={lbl}>VAT number</label>
                <input value={form.vatNumber} onChange={e => f("vatNumber", e.target.value)} placeholder="4123456789" style={inp} />
              </div>
              <div>
                <label style={lbl}>VAT category</label>
                <select value={form.vatCategory} onChange={e => f("vatCategory", e.target.value)} style={{ ...inp, background: "var(--hf-surface)" }}>
                  <option value="">Not VAT registered</option>
                  {VAT_CATEGORIES.map(c => <option key={c.value} value={c.value}>{c.label}</option>)}
                </select>
              </div>
              <div>
                <label style={lbl}>Contact email</label>
                <input type="email" value={form.contactEmail} onChange={e => f("contactEmail", e.target.value)} style={inp} />
              </div>
              <div>
                <label style={lbl}>Contact phone</label>
                <input value={form.contactPhone} onChange={e => f("contactPhone", e.target.value)} style={inp} />
              </div>
              <div style={{ gridColumn: "1/-1" }}>
                <label style={lbl}>Street address</label>
                <input value={form.addressStreet} onChange={e => f("addressStreet", e.target.value)} style={inp} />
              </div>
              <div>
                <label style={lbl}>Suburb</label>
                <input value={form.addressSuburb} onChange={e => f("addressSuburb", e.target.value)} style={inp} />
              </div>
              <div>
                <label style={lbl}>City</label>
                <input value={form.addressCity} onChange={e => f("addressCity", e.target.value)} style={inp} />
              </div>
              <div>
                <label style={lbl}>Province</label>
                <input value={form.addressProvince} onChange={e => f("addressProvince", e.target.value)} style={inp} />
              </div>
              <div>
                <label style={lbl}>Postal code</label>
                <input value={form.addressPostalCode} onChange={e => f("addressPostalCode", e.target.value)} style={inp} />
              </div>
            </div>

            {/* NEW: closes the "clientOnboardingWelcome() never called"
                gap. Unchecked by default — see CreateClientRequest's
                own comment for why. */}
            <div style={{ display: "flex", alignItems: "flex-start", gap: 8, marginTop: 4 }}>
              <input type="checkbox" id="send-welcome-email" checked={form.sendWelcomeEmail}
                onChange={e => f("sendWelcomeEmail", e.target.checked)}
                style={{ width: 16, height: 16, marginTop: 2 }} />
              <label htmlFor="send-welcome-email" style={{ fontSize: 13, color: "var(--hf-text-secondary)", cursor: "pointer" }}>
                Send a welcome email to this client
                <div style={{ fontSize: 11, color: "var(--hf-text-faint)", marginTop: 2 }}>
                  Only for genuinely new relationships — leave unchecked if you're entering an existing client's details.
                </div>
              </label>
            </div>

            {error && <div style={{ marginTop: 14, padding: "10px 14px", background: "var(--hf-danger-soft)", border: "1px solid var(--hf-danger-border)", borderRadius: 8, fontSize: 13, color: "var(--hf-danger-text)" }}>{error}</div>}
            <div style={{ display: "flex", gap: 10, justifyContent: "flex-end", marginTop: 20 }}>
              <button onClick={() => setCreate(false)} style={{ padding: "9px 18px", border: "1px solid var(--hf-border)", borderRadius: 9, background: "var(--hf-surface)", fontSize: 14, cursor: "pointer", color: "var(--hf-text-secondary)" }}>Cancel</button>
              <button disabled={!form.tradingName || createClient.isPending}
                onClick={() => createClient.mutate({ ...form, vatCategory: form.vatCategory || null, registeredName: form.registeredName || null, registrationNumber: form.registrationNumber || null, taxReferenceNumber: form.taxReferenceNumber || null, vatNumber: form.vatNumber || null, contactEmail: form.contactEmail || null, contactPhone: form.contactPhone || null })}
                style={{ padding: "9px 22px", background: !form.tradingName ? "var(--hf-text-faint)" : "var(--hf-primary)", color: "var(--hf-text-on-solid)", border: "none", borderRadius: 9, fontSize: 14, fontWeight: 700, cursor: "pointer" }}>
                {createClient.isPending ? "Adding..." : "Add Client"}
              </button>
            </div>
          </div>
        </div>
      )}

      {/* NEW: Client Workspace — closes the "unified client detail
          page" gap. Deliberately a modal, not a routed page — this
          module's tabs are managed by local React state in
          AccountantPage.tsx, not URL routing, and there's no visibility
          into any broader routing infrastructure to build a real page
          against safely. Each section shows the 10 most recent items
          with a "View all" link that switches to the corresponding
          full tab, rather than duplicating each tab's own full
          pagination/filtering inside this modal. */}
      {workspaceFor && (
        <div style={{ position: "fixed", inset: 0, background: "rgba(15,23,42,0.5)", display: "flex", alignItems: "center", justifyContent: "center", zIndex: 1000, backdropFilter: "blur(2px)" }}>
          <div style={{ background: "var(--hf-surface)", borderRadius: 16, width: 760, maxHeight: "88vh", overflowY: "auto", boxShadow: "0 20px 60px rgba(0,0,0,0.2)" }}>
            <div style={{ position: "sticky", top: 0, background: "var(--hf-surface)", borderBottom: "1px solid var(--hf-border)", padding: "20px 28px", display: "flex", justifyContent: "space-between", alignItems: "center", zIndex: 1 }}>
              <div>
                <h3 style={{ margin: 0, fontSize: 18, fontWeight: 700 }}>{workspaceFor.tradingName}</h3>
                <p style={{ margin: "3px 0 0", fontSize: 12, color: "var(--hf-text-muted)" }}>{workspaceFor.entityType?.replace("_", " ")} · {workspaceFor.riskRating} risk</p>
              </div>
              <button onClick={() => setWorkspaceFor(null)} style={{ background: "none", border: "none", cursor: "pointer", color: "var(--hf-text-faint)" }}><X size={20} /></button>
            </div>

            <div style={{ padding: "20px 28px" }}>
              {detailLoading ? (
                <div style={{ textAlign: "center", padding: 40, color: "var(--hf-text-faint)" }}>Loading client workspace...</div>
              ) : detailIsError ? (
                <div style={{ textAlign: "center", padding: 40, color: "var(--hf-danger-text)" }}>Couldn't load this client's workspace.</div>
              ) : clientDetail && (
                <div style={{ display: "flex", flexDirection: "column", gap: 24 }}>

                  {/* Team and sign-off (finance F15) */}
                  <ClientLifecyclePanel clientId={workspaceFor.id} />
                  <ClientStatementPanel clientId={workspaceFor.id} />
                  <ClientFicaProfilePanel clientId={workspaceFor.id} />
                  <ClientDocumentChecklistPanel clientId={workspaceFor.id} />
                  <ClientSignoffPanel clientId={workspaceFor.id} />

                  {/* Engagement letters (finance F22) */}
                  <ClientLettersPanel clientId={workspaceFor.id} />

                  {/* Ownership and directors */}
                  <ClientLinksPanel clientId={workspaceFor.id} />
                  <ClientTaxDocumentsPanel clientId={workspaceFor.id} />

                  {/* Deadlines */}
                  <div>
                    <div style={{ display: "flex", justifyContent: "space-between", alignItems: "center", marginBottom: 8 }}>
                      <div style={{ fontSize: 13, fontWeight: 700, color: "var(--hf-text-secondary)" }}>Deadlines</div>
                      {onNavigate && <button onClick={() => onNavigate("deadlines")} style={{ fontSize: 12, color: "var(--hf-primary-text)", background: "none", border: "none", cursor: "pointer", fontWeight: 600 }}>View all →</button>}
                    </div>
                    {(clientDetail.recentDeadlines ?? []).length === 0 ? (
                      <div style={{ fontSize: 12, color: "var(--hf-text-faint)" }}>No deadlines recorded.</div>
                    ) : (
                      <div style={{ display: "flex", flexDirection: "column", gap: 5 }}>
                        {clientDetail.recentDeadlines.map((d: any) => (
                          <div key={d.id} style={{ display: "flex", justifyContent: "space-between", padding: "7px 12px", background: "var(--hf-surface-muted)", border: "1px solid var(--hf-border)", borderRadius: 7, fontSize: 12 }}>
                            <span>{d.deadlineType} · {fmtD(d.adjustedDueDate)}</span>
                            <span style={{ fontWeight: 600, color: d.status === "OVERDUE" ? "var(--hf-danger-text)" : d.status === "FILED" ? "var(--hf-success-text-strong)" : "var(--hf-warning-text)" }}>{d.status}</span>
                          </div>
                        ))}
                      </div>
                    )}
                  </div>

                  {/* Fee Notes */}
                  <div>
                    <div style={{ display: "flex", justifyContent: "space-between", alignItems: "center", marginBottom: 8 }}>
                      <div style={{ fontSize: 13, fontWeight: 700, color: "var(--hf-text-secondary)" }}>Fee Notes</div>
                      {onNavigate && <button onClick={() => onNavigate("billing", workspaceFor.id)} style={{ fontSize: 12, color: "var(--hf-primary-text)", background: "none", border: "none", cursor: "pointer", fontWeight: 600 }}>View all →</button>}
                    </div>
                    {(clientDetail.recentFeeNotes ?? []).length === 0 ? (
                      <div style={{ fontSize: 12, color: "var(--hf-text-faint)" }}>{clientDetail.financeHidden ? "Not shown: you do not have access to finance details." : "No fee notes yet."}</div>
                    ) : (
                      <div style={{ display: "flex", flexDirection: "column", gap: 5 }}>
                        {clientDetail.recentFeeNotes.map((f: any) => (
                          <div key={f.id} style={{ display: "flex", justifyContent: "space-between", padding: "7px 12px", background: "var(--hf-surface-muted)", border: "1px solid var(--hf-border)", borderRadius: 7, fontSize: 12 }}>
                            <span>{f.invoiceNumber} · {fmtD(f.invoiceDate)}</span>
                            <span style={{ display: "flex", gap: 10 }}>
                              <span style={{ fontWeight: 600 }}>{fmtR(f.total)}</span>
                              <span style={{ color: f.status === "PAID" ? "var(--hf-success-text-strong)" : f.status === "OVERDUE" ? "var(--hf-danger-text)" : "var(--hf-text-muted)" }}>{f.status}</span>
                            </span>
                          </div>
                        ))}
                      </div>
                    )}
                  </div>

                  {/* Journals */}
                  <div>
                    <div style={{ display: "flex", justifyContent: "space-between", alignItems: "center", marginBottom: 8 }}>
                      <div style={{ fontSize: 13, fontWeight: 700, color: "var(--hf-text-secondary)" }}>Journals</div>
                      {onNavigate && <button onClick={() => onNavigate("journals")} style={{ fontSize: 12, color: "var(--hf-primary-text)", background: "none", border: "none", cursor: "pointer", fontWeight: 600 }}>View all →</button>}
                    </div>
                    {(clientDetail.recentJournals ?? []).length === 0 ? (
                      <div style={{ fontSize: 12, color: "var(--hf-text-faint)" }}>{clientDetail.financeHidden ? "Not shown: you do not have access to finance details." : "No journals yet."}</div>
                    ) : (
                      <div style={{ display: "flex", flexDirection: "column", gap: 5 }}>
                        {clientDetail.recentJournals.map((j: any) => (
                          <div key={j.id} style={{ display: "flex", justifyContent: "space-between", padding: "7px 12px", background: "var(--hf-surface-muted)", border: "1px solid var(--hf-border)", borderRadius: 7, fontSize: 12 }}>
                            <span style={{ fontFamily: "monospace" }}>{j.reference} · {fmtD(j.journalDate)}</span>
                            <span style={{ color: j.status === "POSTED" ? "var(--hf-success-text-strong)" : "var(--hf-text-muted)" }}>{j.status}</span>
                          </div>
                        ))}
                      </div>
                    )}
                  </div>

                  {/* Time Entries */}
                  <div>
                    <div style={{ display: "flex", justifyContent: "space-between", alignItems: "center", marginBottom: 8 }}>
                      <div style={{ fontSize: 13, fontWeight: 700, color: "var(--hf-text-secondary)" }}>Time</div>
                      {onNavigate && <button onClick={() => onNavigate("time", workspaceFor.id)} style={{ fontSize: 12, color: "var(--hf-primary-text)", background: "none", border: "none", cursor: "pointer", fontWeight: 600 }}>View all →</button>}
                    </div>
                    {(clientDetail.recentTimeEntries ?? []).length === 0 ? (
                      <div style={{ fontSize: 12, color: "var(--hf-text-faint)" }}>No time logged yet.</div>
                    ) : (
                      <div style={{ display: "flex", flexDirection: "column", gap: 5 }}>
                        {clientDetail.recentTimeEntries.map((t: any) => (
                          <div key={t.id} style={{ display: "flex", justifyContent: "space-between", padding: "7px 12px", background: "var(--hf-surface-muted)", border: "1px solid var(--hf-border)", borderRadius: 7, fontSize: 12 }}>
                            <span>{t.activityType?.replace("_", " ")} · {fmtD(t.entryDate)}</span>
                            <span style={{ display: "flex", gap: 10 }}>
                              <span style={{ fontWeight: 600 }}>{fmtR(t.lineTotal)}</span>
                              <span style={{ color: t.status === "BILLED" ? "var(--hf-success-text-strong)" : "var(--hf-text-muted)" }}>{t.status}</span>
                            </span>
                          </div>
                        ))}
                      </div>
                    )}
                  </div>

                  {/* NEW: Portal Access — closes "where to send the invite
                      on the frontend". Same section shape as the other
                      four, but with an inline invite form instead of a
                      "View all" link — there's no separate full tab for
                      this to link out to. */}
                  <div>
                    <div style={{ display: "flex", justifyContent: "space-between", alignItems: "center", marginBottom: 8 }}>
                      <div style={{ fontSize: 13, fontWeight: 700, color: "var(--hf-text-secondary)" }}>Portal Access</div>
                      <button onClick={() => { setShowInvite(true); setInviteError("") }}
                        style={{ fontSize: 12, color: "var(--hf-primary-text)", background: "none", border: "none", cursor: "pointer", fontWeight: 600 }}>
                        + Invite to portal
                      </button>
                    </div>
                    {grantsLoading ? (
                      <div style={{ fontSize: 12, color: "var(--hf-text-faint)" }}>Loading...</div>
                    ) : portalGrants.length === 0 ? (
                      <div style={{ fontSize: 12, color: "var(--hf-text-faint)" }}>No portal invites sent yet.</div>
                    ) : (
                      <div style={{ display: "flex", flexDirection: "column", gap: 5 }}>
                        {portalGrants.map((g: any) => {
                          const cfg: Record<string, { color: string; bg: string }> = {
                            PENDING: { color: "var(--hf-warning-text)", bg: "var(--hf-warning-soft)" },
                            ACTIVE:  { color: "var(--hf-success-text-strong)", bg: "var(--hf-success-soft-strong)" },
                            REVOKED: { color: "var(--hf-text-muted)", bg: "var(--hf-surface-sunken)" },
                          }
                          const c = cfg[g.status] ?? cfg.REVOKED
                          return (
                            <div key={g.id} style={{ display: "flex", justifyContent: "space-between", alignItems: "center", padding: "7px 12px", background: "var(--hf-surface-muted)", border: "1px solid var(--hf-border)", borderRadius: 7, fontSize: 12 }}>
                              <span>{g.inviteEmail} · {fmtD(g.invitedAt)}</span>
                              <span style={{ display: "flex", alignItems: "center", gap: 10 }}>
                                <span style={{ background: c.bg, color: c.color, padding: "1px 8px", borderRadius: 20, fontSize: 11, fontWeight: 700 }}>{g.status}</span>
                                {g.status !== "REVOKED" && (
                                  <button onClick={() => revokeMut.mutate(g.id)} disabled={revokeMut.isPending}
                                    style={{ background: "none", border: "none", cursor: "pointer", color: "var(--hf-danger-text)", fontSize: 11, fontWeight: 600 }}>
                                    Revoke
                                  </button>
                                )}
                              </span>
                            </div>
                          )
                        })}
                      </div>
                    )}
                  </div>

                  {/* NEW: Document Requests — closes the "document
                      requests" gap. Same section shape as Portal
                      Access — inline create form, no separate tab. */}
                  <div>
                    <div style={{ display: "flex", justifyContent: "space-between", alignItems: "center", marginBottom: 8 }}>
                      <div style={{ fontSize: 13, fontWeight: 700, color: "var(--hf-text-secondary)" }}>Document Requests</div>
                      <button onClick={() => { setShowNewDocRequest(true); setDocRequestError("") }}
                        style={{ fontSize: 12, color: "var(--hf-primary-text)", background: "none", border: "none", cursor: "pointer", fontWeight: 600 }}>
                        + New request
                      </button>
                    </div>
                    {docRequestsLoading ? (
                      <div style={{ fontSize: 12, color: "var(--hf-text-faint)" }}>Loading...</div>
                    ) : docRequests.length === 0 ? (
                      <div style={{ fontSize: 12, color: "var(--hf-text-faint)" }}>No document requests yet.</div>
                    ) : (
                      <div style={{ display: "flex", flexDirection: "column", gap: 5 }}>
                        {docRequests.map((r: any) => {
                          const cfg: Record<string, { color: string; bg: string }> = {
                            PENDING:   { color: "var(--hf-warning-text)", bg: "var(--hf-warning-soft)" },
                            PARTIAL:   { color: "var(--hf-info-text)", bg: "var(--hf-info-soft)" },
                            COMPLETE:  { color: "var(--hf-success-text-strong)", bg: "var(--hf-success-soft-strong)" },
                            CANCELLED: { color: "var(--hf-text-muted)", bg: "var(--hf-surface-sunken)" },
                          }
                          const c = cfg[r.status] ?? cfg.PENDING
                          return (
                            <div key={r.id} style={{ padding: "8px 12px", background: "var(--hf-surface-muted)", border: "1px solid var(--hf-border)", borderRadius: 7, fontSize: 12 }}>
                              <div style={{ display: "flex", justifyContent: "space-between", alignItems: "flex-start", gap: 10, marginBottom: r.items?.length ? 5 : 0 }}>
                                <span>{r.description}{r.dueDate && ` · Due ${fmtD(r.dueDate)}`}</span>
                                <select value={r.status} onChange={e => docRequestStatusMut.mutate({ requestId: r.id, status: e.target.value })}
                                  style={{ background: c.bg, color: c.color, border: "none", padding: "2px 6px", borderRadius: 20, fontSize: 11, fontWeight: 700, cursor: "pointer" }}>
                                  {["PENDING", "PARTIAL", "COMPLETE", "CANCELLED"].map(s => <option key={s} value={s}>{s}</option>)}
                                </select>
                              </div>
                              {r.items?.length > 0 && (
                                <ul style={{ margin: 0, paddingLeft: 16, color: "var(--hf-text-muted)" }}>
                                  {r.items.map((item: string, i: number) => <li key={i}>{item}</li>)}
                                </ul>
                              )}
                            </div>
                          )
                        })}
                      </div>
                    )}
                  </div>

                </div>
              )}
            </div>
          </div>
        </div>
      )}

      {/* NEW: Invite to Portal modal — closes "where to send the
          invite on the frontend". */}
      {showInvite && (
        <div style={{ position: "fixed", inset: 0, background: "rgba(15,23,42,0.5)", display: "flex", alignItems: "center", justifyContent: "center", zIndex: 1100, backdropFilter: "blur(2px)" }}>
          <div style={{ background: "var(--hf-surface)", borderRadius: 16, padding: 28, width: 420, boxShadow: "0 20px 60px rgba(0,0,0,0.2)" }}>
            <h3 style={{ margin: "0 0 6px", fontSize: 16, fontWeight: 700 }}>Invite to Portal</h3>
            <p style={{ margin: "0 0 20px", fontSize: 13, color: "var(--hf-text-muted)" }}>
              {workspaceFor?.tradingName} will receive an email with a link to set up their portal account.
            </p>
            <div>
              <label style={{ display: "block", fontSize: 13, fontWeight: 600, color: "var(--hf-text-secondary)", marginBottom: 5 }}>Client contact email *</label>
              <input type="email" autoFocus value={inviteEmail} onChange={e => setInviteEmail(e.target.value)} placeholder="contact@client.co.za"
                style={{ width: "100%", padding: "9px 12px", border: "1.5px solid var(--hf-border)", borderRadius: 8, fontSize: 14, boxSizing: "border-box" as const }} />
            </div>
            {inviteError && <div style={{ marginTop: 12, padding: "8px 12px", background: "var(--hf-danger-soft)", border: "1px solid var(--hf-danger-border)", borderRadius: 8, fontSize: 13, color: "var(--hf-danger-text)" }}>{inviteError}</div>}
            <div style={{ display: "flex", gap: 10, justifyContent: "flex-end", marginTop: 20 }}>
              <button onClick={() => setShowInvite(false)} style={{ padding: "9px 18px", border: "1px solid var(--hf-border)", borderRadius: 9, background: "var(--hf-surface)", fontSize: 14, cursor: "pointer" }}>Cancel</button>
              <button disabled={!inviteEmail || inviteMut.isPending}
                onClick={() => inviteMut.mutate()}
                style={{ padding: "9px 22px", background: !inviteEmail ? "var(--hf-text-faint)" : "var(--hf-primary)", color: "var(--hf-text-on-solid)", border: "none", borderRadius: 9, fontSize: 14, fontWeight: 700, cursor: "pointer" }}>
                {inviteMut.isPending ? "Sending..." : "Send Invite"}
              </button>
            </div>
          </div>
        </div>
      )}

      {/* NEW: New Document Request modal — closes the "document
          requests" gap. */}
      {showNewDocRequest && (
        <div style={{ position: "fixed", inset: 0, background: "rgba(15,23,42,0.5)", display: "flex", alignItems: "center", justifyContent: "center", zIndex: 1100, backdropFilter: "blur(2px)" }}>
          <div style={{ background: "var(--hf-surface)", borderRadius: 16, padding: 28, width: 460, boxShadow: "0 20px 60px rgba(0,0,0,0.2)" }}>
            <h3 style={{ margin: "0 0 20px", fontSize: 16, fontWeight: 700 }}>New Document Request</h3>
            <div style={{ marginBottom: 14 }}>
              <label style={{ display: "block", fontSize: 13, fontWeight: 600, color: "var(--hf-text-secondary)", marginBottom: 5 }}>Description *</label>
              <input autoFocus value={docRequestForm.description} onChange={e => setDocRequestForm(p => ({ ...p, description: e.target.value }))} placeholder="e.g. Documents needed for 2026 tax return"
                style={{ width: "100%", padding: "9px 12px", border: "1.5px solid var(--hf-border)", borderRadius: 8, fontSize: 14, boxSizing: "border-box" as const }} />
            </div>
            <div style={{ marginBottom: 14 }}>
              <label style={{ display: "block", fontSize: 13, fontWeight: 600, color: "var(--hf-text-secondary)", marginBottom: 5 }}>Items</label>
              {docRequestForm.items.map((item, i) => (
                <div key={i} style={{ display: "flex", gap: 6, marginBottom: 6 }}>
                  <input value={item} onChange={e => setDocRequestForm(p => ({ ...p, items: p.items.map((it, idx) => idx === i ? e.target.value : it) }))}
                    placeholder={`Item ${i + 1}`}
                    style={{ flex: 1, padding: "8px 10px", border: "1px solid var(--hf-border)", borderRadius: 7, fontSize: 13 }} />
                  {docRequestForm.items.length > 1 && (
                    <button onClick={() => setDocRequestForm(p => ({ ...p, items: p.items.filter((_, idx) => idx !== i) }))}
                      style={{ background: "none", border: "none", cursor: "pointer", color: "var(--hf-danger-text)", padding: 4 }}>✕</button>
                  )}
                </div>
              ))}
              <button onClick={() => setDocRequestForm(p => ({ ...p, items: [...p.items, ""] }))}
                style={{ padding: "5px 10px", background: "var(--hf-surface-muted)", color: "var(--hf-text-secondary)", border: "1px solid var(--hf-border)", borderRadius: 7, fontSize: 12, fontWeight: 600, cursor: "pointer" }}>
                + Add item
              </button>
            </div>
            <div style={{ marginBottom: 6 }}>
              <label style={{ display: "block", fontSize: 13, fontWeight: 600, color: "var(--hf-text-secondary)", marginBottom: 5 }}>Due date (optional)</label>
              <input type="date" value={docRequestForm.dueDate} onChange={e => setDocRequestForm(p => ({ ...p, dueDate: e.target.value }))}
                style={{ width: "100%", padding: "9px 12px", border: "1.5px solid var(--hf-border)", borderRadius: 8, fontSize: 14, boxSizing: "border-box" as const }} />
            </div>
            {docRequestError && <div style={{ marginTop: 12, padding: "8px 12px", background: "var(--hf-danger-soft)", border: "1px solid var(--hf-danger-border)", borderRadius: 8, fontSize: 13, color: "var(--hf-danger-text)" }}>{docRequestError}</div>}
            <div style={{ display: "flex", gap: 10, justifyContent: "flex-end", marginTop: 20 }}>
              <button onClick={() => setShowNewDocRequest(false)} style={{ padding: "9px 18px", border: "1px solid var(--hf-border)", borderRadius: 9, background: "var(--hf-surface)", fontSize: 14, cursor: "pointer" }}>Cancel</button>
              <button disabled={!docRequestForm.description || docRequestForm.items.every(i => !i.trim()) || createDocRequestMut.isPending}
                onClick={() => createDocRequestMut.mutate()}
                style={{ padding: "9px 22px", background: "var(--hf-primary)", color: "var(--hf-text-on-solid)", border: "none", borderRadius: 9, fontSize: 14, fontWeight: 700, cursor: "pointer" }}>
                {createDocRequestMut.isPending ? "Sending..." : "Send Request"}
              </button>
            </div>
          </div>
        </div>
      )}
    </div>
  )
}
