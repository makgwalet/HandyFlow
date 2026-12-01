// src/pages/compliancetender/TenderDetailPage.tsx
//
// The full tender workspace — confirmed against TenderController,
// TenderPersonnelService, TenderSnapshotService, TenderPdfService.
// Status transitions mirror Tender.java's own ALLOWED_TRANSITIONS map
// exactly, so the UI only ever offers a button for a move the backend
// will actually accept — this is a UX convenience, not the real
// authorization boundary (the backend still validates independently).
// AWARDED/UNSUCCESSFUL always go through POST /outcome (reason +
// awardedValue), never plain /transition — matching the two separate
// endpoints TenderController exposes for exactly this reason.
import { useState } from "react"
import { useParams, useNavigate } from "react-router-dom"
import { useQuery, useMutation, useQueryClient } from "@tanstack/react-query"
import { apiClient } from "../../api/client"
import { usePermissions } from "../../hooks/usePermission"
import TenderReadinessPanel from "../businessreadiness/TenderReadinessPanel"
import TenderPricingCard from "./TenderPricingCard"
import TenderPackageCard from "./TenderPackageCard"
import TenderSubmissionCard from "./TenderSubmissionCard"
import PreferencePointsCard from "./PreferencePointsCard"
import ApprovalsCard from "./ApprovalsCard"
import EmployeePicker, { type EmployeeOption } from "../training/EmployeePicker"
import {
  ArrowLeft, Briefcase, Download, Plus, Trash2, X, AlertCircle,
  Users, ClipboardCheck, History, ChevronDown, ChevronUp,
  Pencil,
} from "lucide-react"
import EditTenderModal from "./EditTenderModal"
import { canEditDetails, canEditMatrix, EXTERNAL_TYPES, hasOverrideReason, OVERRIDE_MIN, personTypeLabel, personnelBody, personnelProblem, isRequirementDowngrade, submitBlockers, submitNotes, submitWarnings } from "./tender.logic"
import { usePackages } from "./package.api"
import LookupInput from "../../components/ui/LookupInput"
import Chip from "../../components/ui/Chip"
import { SnapshotPrice, SnapshotReadiness } from "../businessreadiness/SnapshotReadiness"
import { countdown, stepper } from "./tendersView.logic"
import { PERSONNEL_ROLES } from "../../lookups/southAfrica"

interface Tender {
  id: string; tenderNumber: string; name: string; tenderAuthority: string | null
  authorityReferenceNumber: string | null; closingDate: string | null; briefingDate: string | null
  siteInspectionDate: string | null; estimatedValue: number | null; industry: string | null
  requiredClassOfWork: string | null; status: string; outcomeReason: string | null
  awardedValue: number | null; submittedAt: string | null
}
interface Requirement { id: string; description: string; source: string; status: string; complianceRequirementId: string | null; mandatory: boolean; disqualifying: boolean }
interface TrackedRequirement { id: string; code: string; name: string; evidenceType: string | null }
interface Personnel { id: string; employeeId: string | null; role: string; employeeFound: boolean; employeeFullName: string | null; employeeNumber: string | null; personType?: string; externalOrganisation?: string | null }
interface Snapshot { id: string; snapshotNumber: number; submittedAt: string; data: any }

const STATUS_CFG: Record<string, { color: string; bg: string; label: string }> = {
  DRAFT: { color: "var(--hf-text-muted)", bg: "var(--hf-surface-sunken)", label: "Draft" },
  IN_PREPARATION: { color: "var(--hf-warning-text)", bg: "var(--hf-warning-soft)", label: "In Preparation" },
  INTERNAL_REVIEW: { color: "var(--hf-warning-text)", bg: "var(--hf-warning-soft)", label: "Internal Review" },
  READY_TO_SUBMIT: { color: "var(--hf-accent-text)", bg: "var(--hf-accent-soft)", label: "Ready to Submit" },
  SUBMITTED: { color: "var(--hf-sky-text-strong)", bg: "var(--hf-info-soft)", label: "Submitted" },
  CLARIFICATION: { color: "var(--hf-sky-text-strong)", bg: "var(--hf-info-soft)", label: "Clarification" },
  SHORTLISTED: { color: "var(--hf-accent-text)", bg: "var(--hf-accent-soft)", label: "Shortlisted" },
  NEGOTIATION: { color: "var(--hf-accent-text)", bg: "var(--hf-accent-soft)", label: "Negotiation" },
  AWARDED: { color: "var(--hf-success-text-strong)", bg: "var(--hf-success-soft-strong)", label: "Awarded" },
  UNSUCCESSFUL: { color: "var(--hf-danger-text)", bg: "var(--hf-danger-soft)", label: "Unsuccessful" },
  WITHDRAWN: { color: "var(--hf-danger-text)", bg: "var(--hf-danger-soft)", label: "Withdrawn" },
}
// Mirrors Tender.java's own ALLOWED_TRANSITIONS map exactly.
const TRANSITIONS: Record<string, string[]> = {
  DRAFT: ["IN_PREPARATION", "WITHDRAWN"],
  IN_PREPARATION: ["INTERNAL_REVIEW", "WITHDRAWN"],
  INTERNAL_REVIEW: ["READY_TO_SUBMIT", "IN_PREPARATION", "WITHDRAWN"],
  READY_TO_SUBMIT: ["SUBMITTED", "WITHDRAWN"],
  SUBMITTED: ["CLARIFICATION", "SHORTLISTED", "UNSUCCESSFUL"],
  CLARIFICATION: ["SHORTLISTED", "UNSUCCESSFUL"],
  SHORTLISTED: ["NEGOTIATION", "AWARDED", "UNSUCCESSFUL"],
  NEGOTIATION: ["AWARDED", "UNSUCCESSFUL"],
}
const REQUIREMENT_STATUSES = ["PENDING_REVIEW", "MET", "MISSING", "NOT_APPLICABLE"]
const REQ_STATUS_CFG: Record<string, { color: string; bg: string }> = {
  MET: { color: "var(--hf-success-text-strong)", bg: "var(--hf-success-soft-strong)" }, MISSING: { color: "var(--hf-danger-text)", bg: "var(--hf-danger-soft)" },
  NOT_APPLICABLE: { color: "var(--hf-text-muted)", bg: "var(--hf-surface-sunken)" }, PENDING_REVIEW: { color: "var(--hf-warning-text)", bg: "var(--hf-warning-soft)" },
}

const fmtDate = (d: string | null) => d ? new Date(d).toLocaleDateString("en-ZA", { day: "numeric", month: "short", year: "numeric" }) : "—"
const fmtDateTime = (d: string) => new Date(d).toLocaleString("en-ZA", { day: "numeric", month: "short", year: "numeric", hour: "2-digit", minute: "2-digit" })
const fmtZar = (v: number | null) => v == null ? "—" : `R ${v.toLocaleString("en-ZA", { minimumFractionDigits: 2, maximumFractionDigits: 2 })}`
const unwrap = (r: any) => r.data?.data ?? r.data

async function downloadPdf(tenderId: string, tenderNumber: string, includePricing = false) {
  const res = await apiClient.get(`/api/v1/compliance/tenders/${tenderId}/export`, { responseType: "blob", params: includePricing ? { includePricing: true } : undefined })
  const url = URL.createObjectURL(new Blob([res.data]))
  const a = document.createElement("a")
  a.href = url; a.download = `tender-summary-${tenderNumber}${includePricing ? "-with-pricing" : ""}.pdf`
  document.body.appendChild(a); a.click(); a.remove()
  URL.revokeObjectURL(url)
}

export default function TenderDetailPage() {
  const { id } = useParams<{ id: string }>()
  const nav = useNavigate()
  const qc = useQueryClient()
  const canManage = usePermissions(["COMPLIANCE_MANAGE", "COMPLIANCE_ADMIN"])

  const [showOutcome, setShowOutcome] = useState<string | null>(null) // "AWARDED" | "UNSUCCESSFUL"
  const [outcomeReason, setOutcomeReason] = useState("")
  const [awardedValue, setAwardedValue] = useState("")
  const [newRequirement, setNewRequirement] = useState("")
  const [newRequirementSource, setNewRequirementSource] = useState("MANUAL")
  const [pickedRequirementId, setPickedRequirementId] = useState("")
  const [pickedEmployee, setPickedEmployee] = useState<EmployeeOption | null>(null)
  const [personMode, setPersonMode] = useState<"EMPLOYEE" | "EXTERNAL">("EMPLOYEE")
  const [extType, setExtType] = useState("CONSULTANT")
  const [extName, setExtName] = useState("")
  const [extOrg, setExtOrg] = useState("")
  const [confirmSubmit, setConfirmSubmit] = useState<string[] | null>(null)
  const [blockedSubmit, setBlockedSubmit] = useState<string[] | null>(null)
  const [newMandatory, setNewMandatory] = useState(true)
  const [newDisqualifying, setNewDisqualifying] = useState(false)
  const [flagEdit, setFlagEdit] = useState<{ id: string; mandatory: boolean; disqualifying: boolean; reason: string } | null>(null)
  const [overrideReason, setOverrideReason] = useState("")
  const [personnelRole, setPersonnelRole] = useState("")
  const [snapshotsOpen, setSnapshotsOpen] = useState(false)
  const [expandedSnapshot, setExpandedSnapshot] = useState<string | null>(null)
  const [apiError, setApiError] = useState("")
  const [showEdit, setShowEdit] = useState(false)
  const [editingReq, setEditingReq] = useState<{ id: string; text: string } | null>(null)

  const { data: tender, isLoading } = useQuery<Tender>({
    queryKey: ["ct-tender", id],
    queryFn: async () => unwrap(await apiClient.get(`/api/v1/compliance/tenders/${id}`)),
    enabled: !!id,
  })

  const { data: requirements = [] } = useQuery<Requirement[]>({
    queryKey: ["ct-tender-requirements", id],
    queryFn: async () => unwrap(await apiClient.get(`/api/v1/compliance/tenders/${id}/requirements`)),
    enabled: !!id,
  })

  const packages = usePackages(id)
  const { data: personnel = [] } = useQuery<Personnel[]>({
    queryKey: ["ct-tender-personnel", id],
    queryFn: async () => unwrap(await apiClient.get(`/api/v1/compliance/tenders/${id}/personnel`)),
    enabled: !!id,
  })

  const { data: snapshots = [] } = useQuery<Snapshot[]>({
    queryKey: ["ct-tender-snapshots", id],
    queryFn: async () => unwrap(await apiClient.get(`/api/v1/compliance/tenders/${id}/snapshots`)),
    enabled: !!id && snapshotsOpen,
  })

  // The tracked requirement catalogue (ComplianceRequirementController) —
  // lets "Add requirement" optionally link to an existing definition
  // instead of always being free text. Small, tenant-wide list (current
  // version per code only), safe to fetch unconditionally.
  const { data: trackedRequirements = [] } = useQuery<TrackedRequirement[]>({
    queryKey: ["ct-tracked-requirements"],
    queryFn: async () => unwrap(await apiClient.get("/api/v1/compliance/requirements")),
  })

  const invalidateTender = () => qc.invalidateQueries({ queryKey: ["ct-tender", id] })

  const transition = useMutation({
    mutationFn: (v: { newStatus: string; overrideReason?: string }) => apiClient.post(`/api/v1/compliance/tenders/${id}/transition`, v),
    onSuccess: () => { invalidateTender(); qc.invalidateQueries({ queryKey: ["ct-tender-snapshots", id] }); setApiError("") },
    onError: (e: any) => setApiError(e.response?.data?.message ?? "Transition failed"),
  })

  const recordOutcome = useMutation({
    mutationFn: () => apiClient.post(`/api/v1/compliance/tenders/${id}/outcome`, {
      outcome: showOutcome, reason: outcomeReason || null,
      awardedValue: showOutcome === "AWARDED" && awardedValue ? Number(awardedValue) : null,
    }),
    onSuccess: () => { invalidateTender(); setShowOutcome(null); setOutcomeReason(""); setAwardedValue(""); setApiError("") },
    onError: (e: any) => setApiError(e.response?.data?.message ?? "Failed to record outcome"),
  })

  const addRequirement = useMutation({
    mutationFn: () => apiClient.post(`/api/v1/compliance/tenders/${id}/requirements`, {
      description: newRequirement, source: newRequirementSource,
      complianceRequirementId: pickedRequirementId || null, mandatory: newMandatory, disqualifying: newDisqualifying,
    }),
    onSuccess: () => { qc.invalidateQueries({ queryKey: ["ct-tender-requirements", id] }); qc.invalidateQueries({ queryKey: ["readiness"] }); setNewRequirement(""); setPickedRequirementId(""); setNewRequirementSource("MANUAL"); setNewMandatory(true); setNewDisqualifying(false); setApiError("") },
    // eslint-disable-next-line @typescript-eslint/no-explicit-any
    onError: (e: any) => setApiError(e.response?.data?.message ?? "The requirement could not be added"),
  })

  const afterMatrixChange = () => { qc.invalidateQueries({ queryKey: ["ct-tender-requirements", id] }); qc.invalidateQueries({ queryKey: ["readiness"] }); setApiError("") }
  // eslint-disable-next-line @typescript-eslint/no-explicit-any
  const matrixError = (fallback: string) => (e: any) => setApiError(e.response?.data?.message ?? fallback)

  const removeRequirement = useMutation({
    mutationFn: (reqId: string) => apiClient.delete(`/api/v1/compliance/tenders/requirements/${reqId}`),
    onSuccess: afterMatrixChange, onError: matrixError("The requirement could not be removed"),
  })

  const renameRequirement = useMutation({
    mutationFn: ({ reqId, description }: { reqId: string; description: string }) => apiClient.put(`/api/v1/compliance/tenders/requirements/${reqId}`, { description }),
    onSuccess: () => { afterMatrixChange(); setEditingReq(null) }, onError: matrixError("The requirement could not be changed"),
  })

  const updateRequirementFlags = useMutation({
    mutationFn: ({ reqId, mandatory, disqualifying, reason }: { reqId: string; mandatory: boolean; disqualifying: boolean; reason: string }) =>
      apiClient.put(`/api/v1/compliance/tenders/requirements/${reqId}/flags`, { mandatory, disqualifying, reason: reason.trim() || null }),
    onSuccess: () => { afterMatrixChange(); setFlagEdit(null) }, onError: matrixError("The requirement could not be changed"),
  })

  const updateRequirementStatus = useMutation({
    mutationFn: ({ reqId, status }: { reqId: string; status: string }) =>
      apiClient.put(`/api/v1/compliance/tenders/requirements/${reqId}/status`, { status }),
    onSuccess: afterMatrixChange, onError: matrixError("The status could not be changed"),
  })

  const personDraft = { mode: personMode, employeeId: pickedEmployee?.id ?? null, role: personnelRole, type: extType, name: extName, organisation: extOrg }
  const personProblem = personnelProblem(personDraft)
  const addPersonnel = useMutation({
    mutationFn: () => apiClient.post(`/api/v1/compliance/tenders/${id}/personnel`, personnelBody(personDraft)),
    onSuccess: () => { qc.invalidateQueries({ queryKey: ["ct-tender-personnel", id] }); qc.invalidateQueries({ queryKey: ["ct-packages", id] }); setPickedEmployee(null); setPersonnelRole(""); setExtName(""); setExtOrg(""); setApiError("") },
    onError: (e: any) => setApiError(e.response?.data?.message ?? "Failed to add personnel"),
  })

  const removePersonnel = useMutation({
    mutationFn: (personnelId: string) => apiClient.delete(`/api/v1/compliance/tenders/personnel/${personnelId}`),
    onSuccess: () => qc.invalidateQueries({ queryKey: ["ct-tender-personnel", id] }),
  })

  if (isLoading || !tender) return <div style={{ padding: 40, textAlign: "center", color: "var(--hf-text-faint)" }}>Loading tender...</div>

  const cfg = STATUS_CFG[tender.status] ?? STATUS_CFG.DRAFT
  const nextStates = TRANSITIONS[tender.status] ?? []
  const inp: React.CSSProperties = { padding: "9px 12px", border: "1.5px solid var(--hf-border)", borderRadius: 8, fontSize: 13, boxSizing: "border-box" as const }

  return (
    <div style={{ maxWidth: 960, margin: "0 auto" }}>
      <button onClick={() => nav(-1)} style={{ display: "flex", alignItems: "center", gap: 6, background: "none", border: "none", cursor: "pointer", color: "var(--hf-text-muted)", fontSize: 13, marginBottom: 18, padding: 0 }}>
        <ArrowLeft size={15} /> Back to Tenders
      </button>

      <div style={{ display: "flex", justifyContent: "space-between", alignItems: "flex-start", marginBottom: 24, flexWrap: "wrap", gap: 14 }}>
        <div style={{ display: "flex", alignItems: "center", gap: 14 }}>
          <div style={{ width: 48, height: 48, borderRadius: 12, background: "var(--hf-info-soft)", display: "flex", alignItems: "center", justifyContent: "center" }}>
            <Briefcase size={22} style={{ color: 'var(--hf-sky-text-strong)' }} />
          </div>
          <div>
            <div style={{ display: "flex", alignItems: "center", gap: 10 }}>
              <h1 style={{ margin: 0, fontSize: 20, fontWeight: 700, color: "var(--hf-text)" }}>{tender.name}</h1>
              <span style={{ background: cfg.bg, color: cfg.color, padding: "4px 12px", borderRadius: 20, fontSize: 12, fontWeight: 700 }}>{cfg.label}</span>
            </div>
            <div style={{ fontSize: 13, color: "var(--hf-text-faint)", marginTop: 3 }}>{tender.tenderNumber}</div>
          </div>
        </div>
        <div style={{ display: "flex", gap: 8, flexWrap: "wrap" }}>
        {canManage && canEditDetails(tender.status) && (
          <button onClick={() => setShowEdit(true)}
            style={{ display: "flex", alignItems: "center", gap: 6, background: "var(--hf-surface)", color: "var(--hf-text)", border: "1px solid var(--hf-border)", borderRadius: 8, padding: "9px 16px", fontSize: 13, fontWeight: 600, cursor: "pointer" }}>
            <Pencil size={14} /> Edit details
          </button>
        )}
        <button onClick={() => downloadPdf(tender.id, tender.tenderNumber)}
          style={{ display: "flex", alignItems: "center", gap: 6, background: "var(--hf-surface)", color: "var(--hf-sky-text-strong)", border: "1px solid var(--hf-border)", borderRadius: 8, padding: "9px 16px", fontSize: 13, fontWeight: 600, cursor: "pointer" }}>
          <Download size={14} /> Export PDF
        </button>
        {canManage && (
          <button onClick={() => downloadPdf(tender.id, tender.tenderNumber, true)} title="Includes your costs and margins: for internal use only"
            style={{ display: "flex", alignItems: "center", gap: 6, background: "var(--hf-surface)", color: "var(--hf-sky-text-strong)", border: "1px solid var(--hf-border)", borderRadius: 8, padding: "9px 16px", fontSize: 13, fontWeight: 600, cursor: "pointer" }}>
            <Download size={14} /> Export PDF with pricing
          </button>
        )}
        </div>
      </div>

      <div style={{ display: "flex", gap: 14, flexWrap: "wrap", alignItems: "stretch", marginBottom: 20 }}>
        <div aria-label="Tender progress" style={{ flex: "2 1 420px", display: "flex", alignItems: "center", background: "var(--hf-surface)", border: "1px solid var(--hf-border)", borderRadius: 12, padding: "14px 18px", gap: 6 }}>
          {stepper(tender.status).map((st, i, arr) => (
            <div key={st.label} style={{ display: "flex", alignItems: "center", flex: i < arr.length - 1 ? "1 1 0" : "0 0 auto", gap: 6 }}>
              <div style={{ display: "flex", alignItems: "center", gap: 6 }}>
                <span style={{ width: 22, height: 22, borderRadius: "50%", display: "inline-flex", alignItems: "center", justifyContent: "center", fontSize: 11, fontWeight: 800,
                  background: st.state === "todo" ? "var(--hf-surface-sunken)" : st.state === "current" ? "var(--hf-sky-solid-strong)" : "var(--hf-success-soft-strong)",
                  color: st.state === "todo" ? "var(--hf-text-faint)" : st.state === "current" ? "var(--hf-text-on-solid)" : "var(--hf-success-text-strong)" }}>
                  {st.state === "done" ? "✓" : i + 1}
                </span>
                <span style={{ fontSize: 12, fontWeight: st.state === "current" ? 700 : 500, color: st.state === "todo" ? "var(--hf-text-faint)" : "var(--hf-text)" }}>{st.label}</span>
              </div>
              {i < arr.length - 1 && <div style={{ flex: 1, height: 2, minWidth: 12, background: st.state === "done" ? "var(--hf-success-text-strong)" : "var(--hf-border)" }} />}
            </div>
          ))}
        </div>
        {(() => {
          const cd = countdown(tender, new Date())
          return (
            <div style={{ flex: "1 1 200px", background: "var(--hf-surface)", border: "1px solid var(--hf-border)", borderRadius: 12, padding: "12px 18px", display: "flex", flexDirection: "column", justifyContent: "center", gap: 6 }}>
              <div style={{ fontSize: 11, color: "var(--hf-text-faint)", fontWeight: 700, textTransform: "uppercase", letterSpacing: "0.06em" }}>Closing</div>
              <div style={{ fontSize: 15, fontWeight: 700, color: "var(--hf-text)" }}>{fmtDate(tender.closingDate)}</div>
              {cd && <div><Chip tone={cd.tone}>{cd.text}</Chip></div>}
            </div>
          )
        })()}
      </div>

      {canManage && nextStates.length > 0 && (
        <div style={{ display: "flex", gap: 8, marginBottom: 20, flexWrap: "wrap" }}>
          {nextStates.map(s => {
            const isOutcome = s === "AWARDED" || s === "UNSUCCESSFUL"
            const scfg = STATUS_CFG[s]
            return (
              <button key={s} onClick={() => {
                if (isOutcome) return setShowOutcome(s)
                if (s === "SUBMITTED") {
                  const blockers = submitBlockers(requirements)
                  if (blockers.length > 0) { setConfirmSubmit(null); return setBlockedSubmit(blockers) }
                  setBlockedSubmit(null)
                  const w = submitWarnings(packages.data ?? []); if (w.length > 0) { setOverrideReason(""); return setConfirmSubmit(w) }
                }
                transition.mutate({ newStatus: s })
              }}
                disabled={transition.isPending}
                style={{ padding: "8px 16px", borderRadius: 8, fontSize: 13, fontWeight: 600, cursor: "pointer", border: `1.5px solid color-mix(in srgb, ${scfg.color} 20%, transparent)`, background: scfg.bg, color: scfg.color }}>
                Move to {scfg.label}
              </button>
            )
          })}
        </div>
      )}
      {blockedSubmit && (
        <div role="alertdialog" aria-label="This tender cannot be submitted yet" style={{ marginBottom: 16, padding: "12px 16px", background: "var(--hf-danger-soft)", border: "1px solid var(--hf-danger-border)", borderRadius: 10, fontSize: 13, color: "var(--hf-danger-text)" }}>
          <strong>This tender cannot be submitted yet:</strong>
          <ul style={{ margin: "6px 0 10px", paddingLeft: 18 }}>{blockedSubmit.map(w => <li key={w}>{w}</li>)}</ul>
          <div style={{ fontSize: 12.5, marginBottom: 10 }}>Settle these in the requirement matrix. They cannot be overridden.{submitNotes(requirements).length > 0 ? ` ${submitNotes(requirements)[0]}` : ""}</div>
          <button onClick={() => setBlockedSubmit(null)} style={{ padding: "6px 12px", borderRadius: 8, border: "none", background: "none", fontSize: 12.5, cursor: "pointer", color: "var(--hf-danger-text)" }}>Close</button>
        </div>
      )}
      {confirmSubmit && (
        <div role="alertdialog" aria-label="Before you submit" style={{ marginBottom: 16, padding: "12px 16px", background: "var(--hf-warning-soft)", border: "1px solid var(--hf-warning-border)", borderRadius: 10, fontSize: 13, color: "var(--hf-warning-text)" }}>
          <strong>Before you mark this tender as submitted:</strong>
          <ul style={{ margin: "6px 0 10px", paddingLeft: 18 }}>{confirmSubmit.map(w => <li key={w}>{w}</li>)}</ul>
          <label style={{ display: "block", fontSize: 12.5, marginBottom: 10 }}>
            Why are you submitting anyway? This is kept with the submission record. (at least {OVERRIDE_MIN} characters)
            <textarea aria-label="Reason for submitting anyway" value={overrideReason} onChange={e => setOverrideReason(e.target.value)} rows={2}
              style={{ display: "block", width: "100%", marginTop: 4, padding: "6px 8px", borderRadius: 8, border: "1px solid var(--hf-border)", fontSize: 13, fontFamily: "inherit", background: "var(--hf-surface)", color: "var(--hf-text)", boxSizing: "border-box" }} />
          </label>
          <div style={{ display: "flex", gap: 8, flexWrap: "wrap" }}>
            <button onClick={() => nav(`/compliancetender/tenders/${id}/package`)} style={{ padding: "6px 12px", borderRadius: 8, border: "1px solid var(--hf-border)", background: "var(--hf-surface)", fontSize: 12.5, fontWeight: 600, cursor: "pointer", color: "var(--hf-text)" }}>Go to the package</button>
            <button disabled={!hasOverrideReason(overrideReason)} onClick={() => { setConfirmSubmit(null); transition.mutate({ newStatus: "SUBMITTED", overrideReason: overrideReason.trim() }) }} style={{ padding: "6px 12px", borderRadius: 8, border: "none", background: "var(--hf-warning-text)", color: "var(--hf-surface)", fontSize: 12.5, fontWeight: 600, cursor: hasOverrideReason(overrideReason) ? "pointer" : "not-allowed", opacity: hasOverrideReason(overrideReason) ? 1 : 0.55 }}>Submit anyway</button>
            <button onClick={() => setConfirmSubmit(null)} style={{ padding: "6px 12px", borderRadius: 8, border: "none", background: "none", fontSize: 12.5, cursor: "pointer", color: "var(--hf-warning-text)" }}>Cancel</button>
          </div>
        </div>
      )}
      {apiError && <div style={{ marginBottom: 16, padding: "10px 12px", background: "var(--hf-danger-soft)", border: "1px solid var(--hf-danger-border)", borderRadius: 8, fontSize: 13, color: "var(--hf-danger-text)", display: "flex", alignItems: "center", gap: 8 }}><AlertCircle size={14} />{apiError}</div>}

      {(tender.status === "AWARDED" || tender.status === "UNSUCCESSFUL") && tender.outcomeReason && (
        <div style={{ marginBottom: 20, padding: "12px 16px", background: cfg.bg, border: `1px solid color-mix(in srgb, ${cfg.color} 20%, transparent)`, borderRadius: 10, fontSize: 13, color: cfg.color }}>
          <strong>{cfg.label} outcome:</strong> {tender.outcomeReason}
          {tender.awardedValue != null && ` · Awarded value: ${fmtZar(tender.awardedValue)}`}
        </div>
      )}

      <Section title="Tender Details">
        <div style={{ display: "grid", gridTemplateColumns: "repeat(auto-fit, minmax(210px, 1fr))", gap: 16 }}>
          <Field l="Tender Authority" v={tender.tenderAuthority || "—"} />
          <Field l="Authority Reference" v={tender.authorityReferenceNumber || "—"} />
          <Field l="Estimated Value" v={fmtZar(tender.estimatedValue)} />
          <Field l="Closing Date" v={fmtDate(tender.closingDate)} />
          <Field l="Briefing Date" v={fmtDate(tender.briefingDate)} />
          <Field l="Site Inspection" v={fmtDate(tender.siteInspectionDate)} />
          <Field l="Industry" v={tender.industry || "—"} />
          <Field l="Required Class of Work" v={tender.requiredClassOfWork || "—"} />
        </div>
      </Section>

      <TenderReadinessPanel url={`/api/v1/compliance/tenders/${id}/readiness`} catalogueHref="/compliancetender/requirements" />

      <TenderPricingCard tenderId={tender.id} />
      <PreferencePointsCard estimatedValue={tender.estimatedValue} />
      <TenderPackageCard tenderId={tender.id} />
      <ApprovalsCard tenderId={tender.id} preparing={!tender.submittedAt && !["AWARDED", "UNSUCCESSFUL", "WITHDRAWN"].includes(tender.status)} />
      {tender.submittedAt && <TenderSubmissionCard tenderId={tender.id} />}

      <Section title="Requirement Matrix" icon={<ClipboardCheck size={15} style={{ color: 'var(--hf-sky-text-strong)' }} />}>
        {requirements.length === 0 ? (
          <div style={{ fontSize: 13, color: "var(--hf-text-faint)", padding: "8px 0" }}>No requirements captured yet.</div>
        ) : (
          <div style={{ display: "flex", flexDirection: "column", gap: 6, marginBottom: canManage ? 16 : 0 }}>
            {requirements.map(r => {
              const rcfg = REQ_STATUS_CFG[r.status] ?? REQ_STATUS_CFG.PENDING_REVIEW
              const editing = editingReq?.id === r.id
              return (
                <div key={r.id} style={{ display: "flex", alignItems: "center", justifyContent: "space-between", gap: 12, padding: "10px 14px", background: "var(--hf-surface-muted)", border: "1px solid var(--hf-border)", borderRadius: 8 }}>
                  <div style={{ minWidth: 0, flex: 1 }}>
                    {editing ? (
                      <div style={{ display: "flex", gap: 6 }}>
                        <input autoFocus aria-label="Requirement wording" value={editingReq.text} onChange={e => setEditingReq({ id: r.id, text: e.target.value })}
                          onKeyDown={e => { if (e.key === "Enter" && editingReq.text.trim()) renameRequirement.mutate({ reqId: r.id, description: editingReq.text }); if (e.key === "Escape") setEditingReq(null) }}
                          style={{ ...inp, flex: 1 }} />
                        <button onClick={() => editingReq.text.trim() && renameRequirement.mutate({ reqId: r.id, description: editingReq.text })} disabled={renameRequirement.isPending}
                          style={{ padding: "6px 12px", borderRadius: 6, border: "none", background: "var(--hf-sky-solid-strong)", color: "var(--hf-text-on-solid)", fontSize: 12, fontWeight: 700, cursor: "pointer" }}>Save</button>
                        <button onClick={() => setEditingReq(null)} style={{ padding: "6px 10px", borderRadius: 6, border: "1px solid var(--hf-border)", background: "var(--hf-surface)", color: "var(--hf-text)", fontSize: 12, cursor: "pointer" }}>Cancel</button>
                      </div>
                    ) : (<>
                      <div style={{ fontSize: 13, fontWeight: 600, color: "var(--hf-text)" }}>{r.description}</div>
                      <div style={{ fontSize: 11, color: "var(--hf-text-faint)" }}>{r.source}{r.complianceRequirementId ? " · from your tracked requirements" : ""} · {r.mandatory ? "Mandatory" : "Optional"}{r.disqualifying ? " · Disqualifying if unmet" : ""}</div>
                      {flagEdit?.id === r.id && (
                        <div style={{ marginTop: 8, display: "flex", flexDirection: "column", gap: 6, fontSize: 12.5 }}>
                          <label><input type="checkbox" checked={flagEdit.mandatory} onChange={e => setFlagEdit({ ...flagEdit, mandatory: e.target.checked })} /> Mandatory: must be settled before the package passes and before submission</label>
                          <label><input type="checkbox" checked={flagEdit.disqualifying} onChange={e => setFlagEdit({ ...flagEdit, disqualifying: e.target.checked })} /> Disqualifying: the bid is ineligible if this is unmet</label>
                          {isRequirementDowngrade(r, flagEdit) && (
                            <textarea aria-label="Reason for making this requirement less strict" rows={2} value={flagEdit.reason} onChange={e => setFlagEdit({ ...flagEdit, reason: e.target.value })}
                              placeholder={`Why is this being made less strict? Kept in the audit trail. (at least ${OVERRIDE_MIN} characters)`} style={{ ...inp, fontFamily: "inherit" }} />
                          )}
                          <div style={{ display: "flex", gap: 6 }}>
                            <button disabled={updateRequirementFlags.isPending || (flagEdit.mandatory === r.mandatory && flagEdit.disqualifying === r.disqualifying) || (isRequirementDowngrade(r, flagEdit) && !hasOverrideReason(flagEdit.reason))}
                              onClick={() => updateRequirementFlags.mutate({ reqId: r.id, mandatory: flagEdit.mandatory, disqualifying: flagEdit.disqualifying, reason: flagEdit.reason })}
                              style={{ padding: "6px 12px", borderRadius: 6, border: "none", background: "var(--hf-sky-solid-strong)", color: "var(--hf-text-on-solid)", fontSize: 12, fontWeight: 700, cursor: "pointer" }}>Save</button>
                            <button onClick={() => setFlagEdit(null)} style={{ padding: "6px 10px", borderRadius: 6, border: "1px solid var(--hf-border)", background: "var(--hf-surface)", color: "var(--hf-text)", fontSize: 12, cursor: "pointer" }}>Cancel</button>
                          </div>
                        </div>
                      )}
                    </>)}
                  </div>
                  {canManage ? (
                    <select aria-label={`Status of ${r.description}`} value={r.status} onChange={e => updateRequirementStatus.mutate({ reqId: r.id, status: e.target.value })}
                      style={{ ...inp, fontSize: 11, fontWeight: 700, color: rcfg.color, background: rcfg.bg, border: "none", padding: "5px 10px" }}>
                      {REQUIREMENT_STATUSES.map(s => <option key={s} value={s}>{s.replace("_", " ")}</option>)}
                    </select>
                  ) : (
                    <span style={{ fontSize: 11, fontWeight: 700, color: rcfg.color, background: rcfg.bg, padding: "5px 10px", borderRadius: 6 }}>{r.status.replace("_", " ")}</span>
                  )}
                  {canManage && canEditMatrix(tender.status) && !editing && (
                    <div style={{ display: "flex", gap: 4 }}>
                      <button onClick={() => setFlagEdit({ id: r.id, mandatory: r.mandatory, disqualifying: r.disqualifying, reason: "" })} title="Mandatory and disqualifying settings" aria-label={`Settings of ${r.description}`}
                        style={{ background: "var(--hf-surface-sunken)", border: "none", borderRadius: 6, padding: "6px 8px", cursor: "pointer", color: "var(--hf-text-muted)", fontSize: 11, fontWeight: 700 }}>Rules</button>
                      {!r.complianceRequirementId && (
                        <button onClick={() => setEditingReq({ id: r.id, text: r.description })} title="Reword" aria-label={`Reword ${r.description}`}
                          style={{ background: "var(--hf-surface-sunken)", border: "none", borderRadius: 6, padding: "6px 8px", cursor: "pointer", color: "var(--hf-text-muted)" }}><Pencil size={13} /></button>
                      )}
                      <button onClick={() => { if (confirm(`Remove "${r.description}" from this tender?`)) removeRequirement.mutate(r.id) }} title="Remove" aria-label={`Remove ${r.description}`}
                        style={{ background: "var(--hf-danger-soft)", border: "none", borderRadius: 6, padding: "6px 8px", cursor: "pointer", color: "var(--hf-danger-text)" }}><Trash2 size={13} /></button>
                    </div>
                  )}
                </div>
              )
            })}
          </div>
        )}
        {canManage && !canEditMatrix(tender.status) && requirements.length > 0 && (
          <div style={{ fontSize: 12, color: "var(--hf-text-faint)", marginBottom: 8 }}>The matrix is locked once the tender is submitted: it is the record of what was submitted.</div>
        )}
        {canManage && canEditMatrix(tender.status) && (
          <div>
            {trackedRequirements.some(t => !requirements.some(r => r.complianceRequirementId === t.id)) && (
              <div style={{ marginBottom: 8 }}>
                <select value={pickedRequirementId} onChange={e => {
                  const reqId = e.target.value
                  setPickedRequirementId(reqId)
                  const tracked = trackedRequirements.find(t => t.id === reqId)
                  if (tracked) { setNewRequirement(tracked.name); setNewRequirementSource("COMPLIANCE") }
                }} style={{ ...inp, width: "100%", background: "var(--hf-surface)" }}>
                  <option value="">— Add from tracked requirements, or type a custom one below —</option>
                  {trackedRequirements.filter(t => !requirements.some(r => r.complianceRequirementId === t.id)).map(t => <option key={t.id} value={t.id}>{t.code} — {t.name}</option>)}
                </select>
              </div>
            )}
            <div style={{ display: "flex", gap: 8 }}>
              <input value={newRequirement} onChange={e => { setNewRequirement(e.target.value); setPickedRequirementId("") }} placeholder="e.g. Valid CSD registration" style={{ ...inp, flex: 2 }} />
              <select value={newRequirementSource} onChange={e => setNewRequirementSource(e.target.value)} style={{ ...inp, flex: 1 }} disabled={!!pickedRequirementId}>
                {["COMPLIANCE", "PROJECTS", "HR", "FLEET", "ACCOUNTING", "MANUAL"].map(s => <option key={s} value={s}>{s}</option>)}
              </select>
              <button onClick={() => newRequirement.trim() && addRequirement.mutate()} disabled={!newRequirement.trim() || addRequirement.isPending}
                style={{ display: "flex", alignItems: "center", gap: 5, padding: "9px 14px", background: !newRequirement.trim() ? "var(--hf-border-strong)" : "var(--hf-sky-solid-strong)", color: "var(--hf-text-on-solid)", border: "none", borderRadius: 8, fontSize: 13, fontWeight: 600, cursor: !newRequirement.trim() ? "not-allowed" : "pointer" }}>
                <Plus size={13} /> Add
              </button>
            </div>
            <div style={{ display: "flex", gap: 16, marginTop: 6, fontSize: 12.5, color: "var(--hf-text-secondary)" }}>
              <label><input type="checkbox" checked={newMandatory} onChange={e => setNewMandatory(e.target.checked)} /> Mandatory</label>
              <label><input type="checkbox" checked={newDisqualifying} onChange={e => setNewDisqualifying(e.target.checked)} /> Disqualifying if unmet</label>
            </div>
            {pickedRequirementId && <div style={{ fontSize: 11, color: "var(--hf-text-faint)", marginTop: 4 }}>Linked to the tracked requirement — clearing the text above will unlink it.</div>}
          </div>
        )}
      </Section>

      <Section title="Key Personnel" icon={<Users size={15} style={{ color: 'var(--hf-sky-text-strong)' }} />}>
        {personnel.length === 0 ? (
          <div style={{ fontSize: 13, color: "var(--hf-text-faint)", padding: "8px 0" }}>No personnel added yet.</div>
        ) : (
          <div style={{ display: "flex", flexDirection: "column", gap: 6, marginBottom: canManage ? 16 : 0 }}>
            {personnel.map(p => (
              <div key={p.id} style={{ display: "flex", alignItems: "center", justifyContent: "space-between", gap: 12, padding: "10px 14px", background: "var(--hf-surface-muted)", border: "1px solid var(--hf-border)", borderRadius: 8 }}>
                <div style={{ minWidth: 0 }}>
                  <div style={{ fontSize: 13, fontWeight: 600, color: p.employeeFound ? "var(--hf-text)" : "var(--hf-text-faint)" }}>
                    {p.employeeFound ? p.employeeFullName : "(employee record no longer available)"}
                  </div>
                  <div style={{ fontSize: 11, color: "var(--hf-text-faint)" }}>{p.role}{p.employeeNumber ? ` · ${p.employeeNumber}` : ""}{!p.employeeId && p.personType ? ` · ${personTypeLabel(p.personType)}${p.externalOrganisation ? `, ${p.externalOrganisation}` : ""}` : ""}</div>
                </div>
                {canManage && canEditMatrix(tender.status) && (
                  <button onClick={() => removePersonnel.mutate(p.id)} style={{ background: "var(--hf-danger-soft)", border: "none", borderRadius: 6, padding: "6px 8px", cursor: "pointer", color: "var(--hf-danger-text)" }}><Trash2 size={13} /></button>
                )}
              </div>
            ))}
          </div>
        )}
        {canManage && canEditMatrix(tender.status) && (
          <div>
            <div role="group" aria-label="Who is this person" style={{ display: "flex", gap: 6, marginBottom: 8 }}>
              {([["EMPLOYEE", "HR employee"], ["EXTERNAL", "Outside HR (director, subcontractor, consultant)"]] as const).map(([m, label]) => (
                <button key={m} type="button" onClick={() => setPersonMode(m)} aria-pressed={personMode === m}
                  style={{ padding: "5px 12px", borderRadius: 20, fontSize: 12, cursor: "pointer", border: "none", fontWeight: personMode === m ? 600 : 400,
                    background: personMode === m ? "var(--hf-sky-solid-strong)" : "var(--hf-surface-sunken)", color: personMode === m ? "var(--hf-text-on-solid)" : "var(--hf-text-muted)" }}>{label}</button>
              ))}
            </div>
            <div style={{ display: "flex", gap: 8, alignItems: "flex-start", flexWrap: "wrap" }}>
              {personMode === "EMPLOYEE" ? (
                <div style={{ flex: "2 1 240px" }}>
                  <EmployeePicker value={pickedEmployee} onChange={setPickedEmployee} emptyHint="No employee matches. Choose 'Outside HR' for a director, subcontractor or consultant." />
                </div>
              ) : (
                <>
                  <select aria-label="Type of person" value={extType} onChange={e => setExtType(e.target.value)} style={{ ...inp, flex: "0 0 140px", background: "var(--hf-surface)" }}>
                    {EXTERNAL_TYPES.map(t => <option key={t.value} value={t.value}>{t.label}</option>)}
                  </select>
                  <input aria-label="Name" value={extName} onChange={e => setExtName(e.target.value)} placeholder="Full name" style={{ ...inp, flex: "1 1 160px" }} />
                  <input aria-label="Organisation" value={extOrg} onChange={e => setExtOrg(e.target.value)} placeholder="Organisation (optional)" style={{ ...inp, flex: "1 1 160px" }} />
                </>
              )}
              <LookupInput value={personnelRole} options={PERSONNEL_ROLES} list="PERSONNEL_ROLES" onChange={setPersonnelRole} placeholder="Role on tender, e.g. Project Manager" style={{ ...inp, flex: "1 1 200px" }} />
              <button onClick={() => !personProblem && addPersonnel.mutate()}
                disabled={!!personProblem || addPersonnel.isPending} title={personProblem ?? undefined}
                style={{ display: "flex", alignItems: "center", gap: 5, padding: "9px 14px", background: personProblem ? "var(--hf-border-strong)" : "var(--hf-sky-solid-strong)", color: "var(--hf-text-on-solid)", border: "none", borderRadius: 8, fontSize: 13, fontWeight: 600, cursor: personProblem ? "not-allowed" : "pointer" }}>
                <Plus size={13} /> Add
              </button>
            </div>
          </div>
        )}
      </Section>

      <div style={{ marginBottom: 20 }}>
        <button onClick={() => setSnapshotsOpen(o => !o)} style={{ display: "flex", alignItems: "center", gap: 8, background: "none", border: "none", cursor: "pointer", padding: "10px 0", width: "100%" }}>
          <History size={15} style={{ color: 'var(--hf-sky-text-strong)' }} />
          <span style={{ fontSize: 13, fontWeight: 700, color: "var(--hf-text)", textTransform: "uppercase" as const, letterSpacing: "0.04em" }}>Submission Snapshots</span>
          {snapshotsOpen ? <ChevronUp size={16} style={{ color: 'var(--hf-text-faint)' }} /> : <ChevronDown size={16} style={{ color: 'var(--hf-text-faint)' }} />}
        </button>
        {snapshotsOpen && (
          snapshots.length === 0 ? (
            <div style={{ fontSize: 13, color: "var(--hf-text-faint)", padding: "8px 0 8px 23px" }}>No submissions yet — a snapshot is captured automatically the first time this tender is moved to Submitted.</div>
          ) : (
            <div style={{ display: "flex", flexDirection: "column", gap: 6, paddingLeft: 23 }}>
              {snapshots.map(s => (
                <div key={s.id} style={{ border: "1px solid var(--hf-border)", borderRadius: 8, overflow: "hidden" }}>
                  <button onClick={() => setExpandedSnapshot(expandedSnapshot === s.id ? null : s.id)}
                    style={{ width: "100%", display: "flex", justifyContent: "space-between", alignItems: "center", padding: "10px 14px", background: "var(--hf-surface-muted)", border: "none", cursor: "pointer" }}>
                    <span style={{ fontSize: 13, fontWeight: 600, color: "var(--hf-text)" }}>Submission #{s.snapshotNumber}</span>
                    <span style={{ fontSize: 12, color: "var(--hf-text-faint)" }}>{fmtDateTime(s.submittedAt)}</span>
                  </button>
                  {expandedSnapshot === s.id && (
                    <div style={{ padding: "12px 14px", fontSize: 12, color: "var(--hf-text-secondary)" }}>
                      <div style={{ marginBottom: 6 }}><strong>{s.data.requirements?.length ?? 0}</strong> requirement(s), <strong>{s.data.personnel?.length ?? 0}</strong> personnel — frozen exactly as they were at submission.</div>
                      {s.data.personnel?.map((p: any, i: number) => (
                        <div key={i} style={{ color: "var(--hf-text-muted)" }}>· {p.employeeFullName} — {p.role}{p.personType && p.personType !== "EMPLOYEE" ? ` (${personTypeLabel(p.personType)}${p.externalOrganisation ? `, ${p.externalOrganisation}` : ""})` : ""}</div>
                      ))}
                      <SnapshotReadiness readiness={s.data.readiness} />
                      <SnapshotPrice pricing={s.data.pricing} />
                      <div style={{ marginTop: 8, color: s.data.submittedPackage?.outOfDate ? "var(--hf-warning-text)" : "var(--hf-text-muted)" }}>
                        {s.data.submittedPackage
                          ? <>Package: version {s.data.submittedPackage.versionNo} · {s.data.submittedPackage.fileName} · fingerprint {String(s.data.submittedPackage.packageHash).slice(0, 12)}{s.data.submittedPackage.outOfDate ? ` · was out of date when submitted (${(s.data.submittedPackage.outOfDateReasons ?? []).join(", ").toLowerCase()})` : ""}</>
                          : "No package was built when this was submitted."}
                      </div>
                    </div>
                  )}
                </div>
              ))}
            </div>
          )
        )}
      </div>

      {showOutcome && (
        <div style={{ position: "fixed", inset: 0, background: "rgba(15,23,42,0.5)", display: "flex", alignItems: "center", justifyContent: "center", zIndex: 1000, backdropFilter: "blur(2px)" }}>
          <div style={{ background: "var(--hf-surface)", borderRadius: 16, padding: 28, width: 480, boxShadow: "0 20px 60px rgba(0,0,0,0.2)" }}>
            <div style={{ display: "flex", justifyContent: "space-between", alignItems: "center", marginBottom: 22 }}>
              <h3 style={{ margin: 0, fontSize: 17, fontWeight: 700, color: "var(--hf-text)" }}>Record Outcome — {STATUS_CFG[showOutcome].label}</h3>
              <button onClick={() => { setShowOutcome(null); setApiError("") }} style={{ background: "none", border: "none", cursor: "pointer", color: "var(--hf-text-faint)", display: "flex" }}><X size={20} /></button>
            </div>
            <div style={{ marginBottom: 14 }}>
              <label style={lbl}>Reason</label>
              <textarea value={outcomeReason} onChange={e => setOutcomeReason(e.target.value)} rows={3} placeholder={showOutcome === "AWARDED" ? "e.g. Best technical score" : "e.g. Non-compliant B-BBEE certificate"} style={{ ...inp, width: "100%", resize: "vertical" as const }} />
            </div>
            {showOutcome === "AWARDED" && (
              <div style={{ marginBottom: 14 }}>
                <label style={lbl}>Awarded value (R)</label>
                <input type="number" value={awardedValue} onChange={e => setAwardedValue(e.target.value)} style={{ ...inp, width: "100%" }} />
              </div>
            )}
            {apiError && <div style={{ marginBottom: 14, padding: "10px 12px", background: "var(--hf-danger-soft)", border: "1px solid var(--hf-danger-border)", borderRadius: 8, fontSize: 13, color: "var(--hf-danger-text)" }}>{apiError}</div>}
            <div style={{ display: "flex", gap: 10, justifyContent: "flex-end" }}>
              <button onClick={() => { setShowOutcome(null); setApiError("") }} style={{ padding: "9px 18px", border: "1px solid var(--hf-border)", borderRadius: 9, background: "var(--hf-surface)", fontSize: 14, cursor: "pointer", color: "var(--hf-text-secondary)" }}>Cancel</button>
              <button onClick={() => recordOutcome.mutate()} disabled={recordOutcome.isPending}
                style={{ padding: "9px 22px", background: recordOutcome.isPending ? "var(--hf-text-faint)" : STATUS_CFG[showOutcome].color, color: "var(--hf-text-on-solid)", border: "none", borderRadius: 9, fontSize: 14, fontWeight: 700, cursor: recordOutcome.isPending ? "not-allowed" : "pointer" }}>
                {recordOutcome.isPending ? "Saving..." : "Confirm"}
              </button>
            </div>
          </div>
        </div>
      )}
      {showEdit && <EditTenderModal tender={tender} onClose={() => setShowEdit(false)} onSaved={() => { invalidateTender(); qc.invalidateQueries({ queryKey: ["ct-tenders"] }); qc.invalidateQueries({ queryKey: ["ct-dashboard"] }) }} />}
    </div>
  )
}

function Section({ title, icon, children }: { title: string; icon?: React.ReactNode; children: React.ReactNode }) {
  return (
    <section aria-label={title} style={{ marginBottom: 16, background: "var(--hf-surface)", border: "1px solid var(--hf-border)", borderRadius: 12, padding: 20 }}>
      <div style={{ display: "flex", alignItems: "center", gap: 8, marginBottom: 14 }}>
        {icon}
        <span style={{ fontSize: 13, fontWeight: 700, color: "var(--hf-text)", textTransform: "uppercase" as const, letterSpacing: "0.04em" }}>{title}</span>
      </div>
      {children}
    </section>
  )
}
function Field({ l, v }: { l: string; v: string }) {
  return (
    <div>
      <div style={{ fontSize: 10, color: "var(--hf-text-faint)", fontWeight: 700, textTransform: "uppercase" as const, letterSpacing: "0.06em", marginBottom: 3 }}>{l}</div>
      <div style={{ fontSize: 13, fontWeight: 600, color: "var(--hf-text)" }}>{v}</div>
    </div>
  )
}
const lbl: React.CSSProperties = { display: "block", fontSize: 13, fontWeight: 600, color: "var(--hf-text-secondary)", marginBottom: 5 }
