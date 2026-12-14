// src/pages/expenses/ExpensesPage.tsx
import CaptureFromFile from "../../components/capture/CaptureFromFile"
import { claimFields } from "../../components/capture/capture.logic"
import { useState } from "react"
import { useQuery, useMutation, useQueryClient } from "@tanstack/react-query"
import { apiClient } from "../../api/client"
import { usePermission } from "../../hooks/usePermission"
import { useAuth } from "../../hooks/useAuth"
import {
  Plus, X, CheckCircle, XCircle, DollarSign, Receipt,
  Search, AlertTriangle, Download, TrendingUp, Clock,
  ChevronRight, User, Calendar, Tag, FileText, Fuel,
  Utensils, Car, Package, Phone,
  Briefcase, MoreHorizontal, BarChart2,
} from "lucide-react"
import { SectionedModulePage } from "../../components/shell/SectionedModulePage"
import { EXPENSES_SECTIONS } from "../../navigation/moduleSections"
import ExpensePoliciesTab from "./ExpensePoliciesTab"
import ReimbursementBatchesTab from "./ReimbursementBatchesTab"
import { fetchBankAccounts, usableForPayments } from "../../api/bankAccounts"
import { useModule } from "../../hooks/useModule"

// ── Types ──────────────────────────────────────────────────────────────────
interface Claim {
  id: string; claimNumber: string
  employeeId: string | null; employeeName: string
  claimDate: string; category: string
  description: string; amount: number; currency: string
  receiptUrl: string | null; status: string
  rejectionReason: string | null; journalEntryId: string | null
  notes: string | null; approvedAt: string | null; reimbursedAt: string | null
  createdAt: string
  // Finance patch F7
  submittedBy?: string | null; submittedAt?: string | null; submissionCount?: number
  reimbursementReference?: string | null; reimbursementJournalId?: string | null
  // Finance patch F18
  policyFlags?: string[]
  projectId?: string | null; projectBudgetLineId?: string | null
}
interface BankAccount { id: string; bankName: string; accountName: string; accountNumber?: string | null; active?: boolean; accountId?: string | null }
interface Employee { id: string; fullName: string }

// ── Constants ──────────────────────────────────────────────────────────────
const STATUS: Record<string, { color: string; bg: string; border: string; dot: string; label: string }> = {
  DRAFT:      { color: "var(--hf-text-muted)", bg: "var(--hf-surface-sunken)", border: "var(--hf-border)", dot: "var(--hf-text-faint)", label: "Draft" },
  PENDING:    { color: "var(--hf-warning-text)", bg: "var(--hf-warning-soft)", border: "var(--hf-warning-border)", dot: "var(--hf-warning)", label: "Pending" },
  APPROVED:   { color: "var(--hf-success-text-strong)", bg: "var(--hf-success-soft-strong)", border: "var(--hf-success-border)", dot: "var(--hf-success)", label: "Approved" },
  REJECTED:   { color: "var(--hf-danger-text)", bg: "var(--hf-danger-soft)", border: "var(--hf-danger-border)", dot: "var(--hf-danger)", label: "Rejected" },
  REIMBURSED: { color: "var(--hf-info-text)", bg: "var(--hf-info-soft)", border: "var(--hf-info-border)", dot: "var(--hf-info)", label: "Reimbursed" },
  CANCELLED:  { color: "var(--hf-text-faint)", bg: "var(--hf-surface-sunken)", border: "var(--hf-border)", dot: "var(--hf-text-disabled)", label: "Withdrawn" },
}

/** What the claimant can do with their own claim (finance patch F7); mirrors the server's ExpenseLifecycle. */
export function claimantActions(status: string): { edit: boolean; submit: boolean; withdraw: boolean } {
  return {
    edit: status === "DRAFT" || status === "REJECTED",
    submit: status === "DRAFT" || status === "REJECTED",
    withdraw: status === "DRAFT" || status === "PENDING",
  }
}

const CATEGORIES: Record<string, { label: string; icon: any; color: string }> = {
  TRAVEL:         { label: "Travel",         icon: Car,       color: "var(--hf-info-text)" },
  MEALS:          { label: "Meals",          icon: Utensils,  color: "var(--hf-warning-text)" },
  ACCOMMODATION:  { label: "Accommodation",  icon: Briefcase, color: "var(--hf-violet-text)" },
  FUEL:           { label: "Fuel",           icon: Fuel,      color: "var(--hf-danger-text)" },
  EQUIPMENT:      { label: "Equipment",      icon: Package,   color: "var(--hf-accent-text)" },
  OFFICE_SUPPLIES:{ label: "Office",         icon: FileText,  color: "var(--hf-text-muted)" },
  MARKETING:      { label: "Marketing",      icon: TrendingUp,color: "var(--hf-warning-text)" },
  ENTERTAINMENT:  { label: "Entertainment",  icon: MoreHorizontal, color: "var(--hf-violet-text)" },
  TELEPHONE:      { label: "Telephone",      icon: Phone,     color: "var(--hf-sky-text-strong)" },
  OTHER:          { label: "Other",          icon: Tag,       color: "var(--hf-text-faint)" },
}

// ── Helpers ────────────────────────────────────────────────────────────────
const fmtR    = (n: any) => n != null ? `R\u00A0${Number(n).toLocaleString("en-ZA", { minimumFractionDigits: 2 })}` : "—"
const fmtDate = (d: string | null) => d ? new Date(d + (d.includes("T") ? "" : "T00:00:00")).toLocaleDateString("en-ZA", { day: "numeric", month: "short", year: "numeric" }) : "—"
const fmtDT   = (d: string | null) => d ? new Date(d).toLocaleString("en-ZA", { day: "numeric", month: "short", hour: "2-digit", minute: "2-digit" }) : "—"
const inp: React.CSSProperties = { width: "100%", padding: "9px 12px", border: "1.5px solid var(--hf-border)", borderRadius: 8, fontSize: 14, boxSizing: "border-box" as const, background: "var(--hf-surface)", outline: "none" }
const lbl: React.CSSProperties = { display: "block", fontSize: 11, fontWeight: 700, color: "var(--hf-text-muted)", textTransform: "uppercase", letterSpacing: "0.06em", marginBottom: 6 }
const btnPrimary: React.CSSProperties = { display: "inline-flex", alignItems: "center", gap: 6, background: "var(--hf-primary)", color: "var(--hf-text-on-solid)", border: "none", borderRadius: 8, padding: "9px 16px", fontSize: 13, fontWeight: 600, cursor: "pointer" }
const btnSecondary: React.CSSProperties = { display: "inline-flex", alignItems: "center", gap: 6, padding: "9px 16px", border: "1.5px solid var(--hf-border)", borderRadius: 8, background: "var(--hf-surface)", fontSize: 13, cursor: "pointer", color: "var(--hf-text-secondary)", fontWeight: 500 }

// ── Confirm Modal ──────────────────────────────────────────────────────────
function ConfirmModal({ title, message, confirmLabel, danger, onConfirm, onCancel }: {
  title: string; message: string; confirmLabel: string; danger?: boolean
  onConfirm: () => void; onCancel: () => void
}) {
  return (
    <div style={{ position: "fixed", inset: 0, background: "rgba(15,23,42,0.55)", display: "flex", alignItems: "center", justifyContent: "center", zIndex: 2000, backdropFilter: "blur(2px)" }}>
      <div style={{ background: "var(--hf-surface)", borderRadius: 14, padding: 28, width: 400, boxShadow: "0 20px 60px rgba(0,0,0,0.22)" }}>
        <div style={{ display: "flex", alignItems: "flex-start", gap: 14, marginBottom: 22 }}>
          <div style={{ width: 40, height: 40, borderRadius: "50%", background: danger ? "var(--hf-danger-soft)" : "var(--hf-success-soft-strong)", display: "flex", alignItems: "center", justifyContent: "center", flexShrink: 0 }}>
            {danger ? <AlertTriangle size={18} style={{ color: 'var(--hf-danger-text)' }} /> : <CheckCircle size={18} style={{ color: 'var(--hf-success-text-strong)' }} />}
          </div>
          <div>
            <div style={{ fontWeight: 700, fontSize: 15, color: "var(--hf-text)", marginBottom: 6 }}>{title}</div>
            <div style={{ fontSize: 13, color: "var(--hf-text-muted)", lineHeight: 1.6 }}>{message}</div>
          </div>
        </div>
        <div style={{ display: "flex", gap: 10, justifyContent: "flex-end" }}>
          <button onClick={onCancel} style={btnSecondary}>Cancel</button>
          <button onClick={onConfirm} style={{ ...btnPrimary, background: danger ? "var(--hf-danger)" : "var(--hf-success-solid-strong)" }}>{confirmLabel}</button>
        </div>
      </div>
    </div>
  )
}

// ── Main Component ─────────────────────────────────────────────────────────
export function ExpensesPage() {
  const qc = useQueryClient()
  // F1 (2026-10-13): approving, paying out and seeing everyone's claims need their own permissions; the server enforces them
  // and refuses an approval of your own claim. Without EXPENSES_READ the list shows only the claims you submitted.
  const canSeeAll = usePermission("EXPENSES_READ")
  const canDecide = usePermission("EXPENSES_MANAGE")
  const canPay    = usePermission("EXPENSES_ADMIN")
  const [statusFilter, setStatus]   = useState("")
  const [search,       setSearch]   = useState("")
  const [catFilter,    setCat]      = useState("")
  const [empFilter,    setEmp]      = useState("")
  const [showCreate,   setShowCreate] = useState(false)
  const [selected,     setSelected]   = useState<Claim | null>(null)
  const [showReject,   setShowReject] = useState(false)
  const [showApproveConfirm, setShowApproveConfirm] = useState(false)
  const [showReimburseConfirm, setShowReimburseConfirm] = useState(false)
  const [rejectReason, setRejectReason] = useState("")
  // Finance patch F7: drafts, edits and resubmission by the claimant; payouts record the bank account and post.
  const { user } = useAuth()
  const mine = (c: Claim) => !!c.submittedBy && c.submittedBy === user?.userId
  const [editing, setEditing] = useState<Claim | null>(null)
  const [payFrom, setPayFrom] = useState("")
  const [payRef, setPayRef] = useState("")
  const [error,        setError]      = useState("")

  const today = new Date().toISOString().split("T")[0]
  const initForm = () => ({
    employeeName: "", employeeId: "",
    claimDate: today, category: "TRAVEL",
    description: "", amount: "", receiptUrl: "", notes: "",
    projectId: "", projectBudgetLineId: "",
  })
  const [form, setForm] = useState(initForm())
  const f = (k: string, v: string) => setForm(p => ({ ...p, [k]: v }))

  // ── Queries ──────────────────────────────────────────────────────────────
  const { data: page, isLoading } = useQuery({
    queryKey: ["expenses", statusFilter, empFilter],
    queryFn: async () => {
      const params = new URLSearchParams({ size: "200" })
      if (statusFilter) params.set("status", statusFilter)
      if (empFilter)    params.set("employeeId", empFilter)
      const r = await apiClient.get(`/api/v1/expenses?${params}`)
      return r.data?.data ?? r.data
    },
  })

  const { data: monthlyTotal } = useQuery<number>({
    queryKey: ["expenses-monthly"], enabled: canSeeAll,
    queryFn: async () => {
      const r = await apiClient.get("/api/v1/expenses/summary/monthly")
      return r.data?.data ?? r.data ?? 0
    },
  })

  interface CostTarget { projectId: string; projectNumber: string; projectName: string; lines: { id: string; label: string }[] }
  const { data: costTargets = [] } = useQuery<CostTarget[]>({
    queryKey: ["expenses-project-targets"],
    enabled: showCreate || !!selected?.projectId,
    staleTime: 60_000,
    retry: false,
    queryFn: async () => { const r = await apiClient.get("/api/v1/projects/cost-targets"); return r.data?.data ?? r.data ?? [] },
  })
  const { data: employees = [] } = useQuery<Employee[]>({
    queryKey: ["hr-employees-list"],
    queryFn: async () => {
      const r = await apiClient.get("/api/v1/hr/employees?size=200")
      const p = r.data?.data ?? r.data
      return p?.content ?? p ?? []
    },
  })

  // ── Mutations ─────────────────────────────────────────────────────────────
  const invalidate = () => {
    qc.invalidateQueries({ queryKey: ["expenses"] })
    qc.invalidateQueries({ queryKey: ["expenses-monthly"] })
  }

  const formBody = () => ({
    employeeId: form.employeeId || null,
    employeeName: form.employeeName,
    claimDate: form.claimDate,
    category: form.category,
    description: form.description,
    amount: parseFloat(form.amount),
    receiptUrl: form.receiptUrl || null,
    notes: form.notes || null,
    // When the person cannot see projects the picker is hidden; keep what the claim already has rather than clearing it.
    projectId: costTargets.length > 0 ? (form.projectId || null) : (editing?.projectId ?? null),
    projectBudgetLineId: costTargets.length > 0 ? (form.projectBudgetLineId || null) : (editing?.projectBudgetLineId ?? null),
  })
  const closeForm = () => { setShowCreate(false); setEditing(null); setForm(initForm()) }

  /** Saves the form: a new claim or changes to a draft/rejected one; then, unless saving a draft, sends it for approval. */
  const submitClaim = useMutation({
    mutationFn: async ({ draft }: { draft: boolean }) => {
      if (!editing) return apiClient.post(`/api/v1/expenses${draft ? "?draft=true" : ""}`, formBody())
      const saved = await apiClient.put(`/api/v1/expenses/${editing.id}`, formBody())
      return draft ? saved : apiClient.post(`/api/v1/expenses/${editing.id}/submit`)
    },
    onSuccess: (r: any) => {
      invalidate(); closeForm(); setError("")
      if (selected) setSelected(r.data?.data ?? r.data)
    },
    onError: (e: any) => setError(e.response?.data?.message || "Failed to save the claim"),
  })

  const sendClaim = useMutation({
    mutationFn: (id: string) => apiClient.post(`/api/v1/expenses/${id}/submit`),
    onSuccess: (r: any) => { invalidate(); setError(""); setSelected(r.data?.data ?? r.data) },
    onError: (e: any) => setError(e.response?.data?.message || "The claim could not be submitted"),
  })

  const withdrawClaim = useMutation({
    mutationFn: (id: string) => apiClient.post(`/api/v1/expenses/${id}/withdraw`),
    onSuccess: (r: any) => { invalidate(); setError(""); setSelected(r.data?.data ?? r.data) },
    onError: (e: any) => setError(e.response?.data?.message || "The claim could not be withdrawn"),
  })

  const startEdit = (c: Claim) => {
    setEditing(c)
    setForm({ employeeName: c.employeeName, employeeId: c.employeeId ?? "", claimDate: c.claimDate, category: c.category,
      description: c.description, amount: String(c.amount), receiptUrl: c.receiptUrl ?? "", notes: c.notes ?? "",
      projectId: c.projectId ?? "", projectBudgetLineId: c.projectBudgetLineId ?? "" })
    setError(""); setShowCreate(true)
  }

  const approveClaim = useMutation({
    mutationFn: (id: string) => apiClient.post(`/api/v1/expenses/${id}/approve`),
    onSuccess: (r: any) => {
      invalidate(); setShowApproveConfirm(false)
      setSelected(r.data?.data ?? r.data)
    },
    onError: (e: any) => setError(e.response?.data?.message || "Approval failed"),
  })

  const rejectClaim = useMutation({
    mutationFn: ({ id, reason }: { id: string; reason: string }) =>
      apiClient.post(`/api/v1/expenses/${id}/reject`, { reason }),
    onSuccess: (r: any) => {
      invalidate(); setShowReject(false); setRejectReason(""); setError("")
      setSelected(r.data?.data ?? r.data)
    },
    onError: (e: any) => setError(e.response?.data?.message || "Rejection failed"),
  })

  const { data: allBankAccounts = [] } = useQuery<BankAccount[]>({
    queryKey: ["expense-pay-from-accounts"], enabled: canPay, retry: false, staleTime: 60_000,
    queryFn: fetchBankAccounts as () => Promise<BankAccount[]>,  // shared list (seam step 3)
  })
  const accounting = useModule("accounting")
  const bankAccounts = usableForPayments(allBankAccounts, accounting.isLoading || accounting.on)
  const payFromId = payFrom || (bankAccounts.length === 1 ? bankAccounts[0].id : "")

  const reimburse = useMutation({
    mutationFn: (id: string) => apiClient.post(`/api/v1/expenses/${id}/reimburse`,
      { bankAccountId: payFromId || null, reference: payRef.trim() || null }),
    onSuccess: (r: any) => {
      invalidate(); setShowReimburseConfirm(false); setPayFrom(""); setPayRef("")
      setSelected(r.data?.data ?? r.data)
    },
    onError: (e: any) => setError(e.response?.data?.message || "Failed to mark reimbursed"),
  })

  // ── Derived data ──────────────────────────────────────────────────────────
  const allClaims: Claim[] = page?.content ?? page ?? []

  const filtered = allClaims.filter(c => {
    if (search && !c.employeeName.toLowerCase().includes(search.toLowerCase()) &&
        !c.description.toLowerCase().includes(search.toLowerCase()) &&
        !c.claimNumber.toLowerCase().includes(search.toLowerCase())) return false
    if (catFilter && c.category !== catFilter) return false
    return true
  })

  const pendingTotal = allClaims.filter(c => c.status === "PENDING").reduce((s, c) => s + Number(c.amount), 0)
  const pendingCount = allClaims.filter(c => c.status === "PENDING").length
  const approvedCount = allClaims.filter(c => c.status === "APPROVED").length
  const reimbursedCount = allClaims.filter(c => c.status === "REIMBURSED").length

  // Category spending breakdown
  const byCategory = allClaims.filter(c => ["APPROVED","REIMBURSED"].includes(c.status))
    .reduce((acc: Record<string, number>, c) => {
      acc[c.category] = (acc[c.category] ?? 0) + Number(c.amount)
      return acc
    }, {})
  const topCategory = Object.entries(byCategory).sort((a, b) => b[1] - a[1])[0]

  // Export CSV
  const exportCSV = () => {
    const headers = ["Claim #","Employee","Date","Category","Description","Amount","Status","Approved At","Reimbursed At"]
    const rows = filtered.map(c => [
      c.claimNumber, c.employeeName, fmtDate(c.claimDate), c.category,
      `"${c.description}"`, Number(c.amount).toFixed(2), c.status,
      c.approvedAt ? fmtDate(c.approvedAt) : "",
      c.reimbursedAt ? fmtDate(c.reimbursedAt) : "",
    ])
    const csv = [headers, ...rows].map(r => r.join(",")).join("\n")
    const a = document.createElement("a")
    a.href = "data:text/csv;charset=utf-8," + encodeURIComponent(csv)
    a.download = `expenses-${today}.csv`; a.click()
  }

  return (
    <SectionedModulePage config={EXPENSES_SECTIONS}
      subtitle="Staff expense claims · Approval workflow · Accounting integration"
      action={(
        <div style={{ display: "flex", gap: 8 }}>
          <button onClick={exportCSV} style={btnSecondary}><Download size={13} /> Export CSV</button>
          <button onClick={() => { setShowCreate(true); setError("") }} style={btnPrimary}><Plus size={14} /> Submit Claim</button>
        </div>
      )}
      banner={(
        <>
          {/* KPI strip */}
          <div style={{ display: "grid", gridTemplateColumns: "repeat(5, 1fr)", gap: 12, marginBottom: 22 }}>
            {[
              { label: "Pending approval", value: fmtR(pendingTotal), sub: `${pendingCount} claim${pendingCount !== 1 ? "s" : ""}`, color: "var(--hf-warning-text)", bg: "var(--hf-warning-soft)", icon: <Clock size={16} /> },
              { label: "Approved this month", value: fmtR(monthlyTotal ?? 0), sub: `${approvedCount} approved`, color: "var(--hf-success-text-strong)", bg: "var(--hf-success-soft-strong)", icon: <CheckCircle size={16} /> },
              { label: "Reimbursed", value: `${reimbursedCount}`, sub: "claims paid out", color: "var(--hf-info-text)", bg: "var(--hf-info-soft)", icon: <DollarSign size={16} /> },
              { label: "Total claims", value: `${allClaims.length}`, sub: "all time", color: "var(--hf-primary-text)", bg: "var(--hf-indigo-soft)", icon: <Receipt size={16} /> },
              { label: "Top category", value: topCategory ? CATEGORIES[topCategory[0]]?.label ?? topCategory[0] : "—", sub: topCategory ? fmtR(topCategory[1]) : "No data", color: "var(--hf-accent-text)", bg: "var(--hf-accent-soft)", icon: <BarChart2 size={16} /> },
            ].map(k => (
              <div key={k.label} style={{ background: "var(--hf-surface)", border: "1px solid var(--hf-border)", borderRadius: 12, padding: "14px 18px", display: "flex", alignItems: "center", gap: 12 }}>
                <div style={{ width: 36, height: 36, borderRadius: 9, background: k.bg, display: "flex", alignItems: "center", justifyContent: "center", color: k.color, flexShrink: 0 }}>{k.icon}</div>
                <div>
                  <div style={{ fontSize: 16, fontWeight: 800, color: k.color, letterSpacing: "-0.02em" }}>{k.value}</div>
                  <div style={{ fontSize: 10, color: "var(--hf-text-faint)", marginTop: 1 }}>{k.label}</div>
                  <div style={{ fontSize: 10, color: k.color, opacity: 0.7 }}>{k.sub}</div>
                </div>
              </div>
            ))}
          </div>
        </>
      )}
      render={id => {
        switch (id) {
          case "claims": return (
            <>
              {/* Toolbar */}
              <div style={{ display: "flex", justifyContent: "space-between", alignItems: "center", marginBottom: 18, flexWrap: "wrap", gap: 10 }}>
                <div style={{ display: "flex", gap: 8, flexWrap: "wrap", alignItems: "center" }}>
                  {/* Status filters */}
                  {["", "DRAFT", "PENDING", "APPROVED", "REJECTED", "REIMBURSED", "CANCELLED"].map(s => {
                    const cfg = STATUS[s]
                    const active = statusFilter === s
                    return (
                      <button key={s} onClick={() => setStatus(s)}
                        style={{ padding: "6px 13px", borderRadius: 20, fontSize: 12, cursor: "pointer", fontWeight: active ? 700 : 500, border: `1.5px solid ${active && cfg ? cfg.border : "var(--hf-border)"}`, background: active && cfg ? cfg.bg : "var(--hf-surface)", color: active && cfg ? cfg.color : "var(--hf-text-muted)", display: "flex", alignItems: "center", gap: 5 }}>
                        {s && cfg && <span style={{ width: 6, height: 6, borderRadius: "50%", background: cfg.dot }} />}
                        {s ? cfg.label : "All claims"}
                      </button>
                    )
                  })}

                  {/* Search */}
                  <div style={{ position: "relative" as const }}>
                    <Search size={13} style={{ position: "absolute" as const, left: 9, top: "50%", transform: "translateY(-50%)", color: "var(--hf-text-faint)" }} />
                    <input value={search} onChange={e => setSearch(e.target.value)} placeholder="Search claims..."
                      style={{ paddingLeft: 28, padding: "7px 10px 7px 28px", border: "1.5px solid var(--hf-border)", borderRadius: 8, fontSize: 13, outline: "none", width: 180 }} />
                  </div>

                  {/* Category filter */}
                  <select value={catFilter} onChange={e => setCat(e.target.value)}
                    style={{ padding: "7px 10px", border: "1.5px solid var(--hf-border)", borderRadius: 8, fontSize: 13, outline: "none", background: "var(--hf-surface)" }}>
                    <option value="">All categories</option>
                    {Object.entries(CATEGORIES).map(([k, v]) => <option key={k} value={k}>{v.label}</option>)}
                  </select>

                  {/* Employee filter */}
                  {employees.length > 0 && (
                    <select value={empFilter} onChange={e => setEmp(e.target.value)}
                      style={{ padding: "7px 10px", border: "1.5px solid var(--hf-border)", borderRadius: 8, fontSize: 13, outline: "none", background: "var(--hf-surface)" }}>
                      <option value="">All employees</option>
                      {employees.map((e: Employee) => <option key={e.id} value={e.id}>{e.fullName}</option>)}
                    </select>
                  )}

                  {(search || catFilter || empFilter) && (
                    <button onClick={() => { setSearch(""); setCat(""); setEmp("") }}
                      style={{ display: "flex", alignItems: "center", gap: 4, padding: "6px 10px", border: "1px solid var(--hf-border)", borderRadius: 8, fontSize: 12, background: "var(--hf-surface-muted)", color: "var(--hf-text-muted)", cursor: "pointer" }}>
                      <X size={11} /> Clear
                    </button>
                  )}
                </div>
                <div style={{ fontSize: 12, color: "var(--hf-text-faint)" }}>{filtered.length} claim{filtered.length !== 1 ? "s" : ""}</div>
              </div>

              {/* Category spending bar */}
              {Object.keys(byCategory).length > 0 && (
                <div style={{ marginBottom: 18, padding: "12px 16px", background: "var(--hf-surface-muted)", borderRadius: 10, border: "1px solid var(--hf-border)" }}>
                  <div style={{ fontSize: 11, fontWeight: 700, color: "var(--hf-text-muted)", textTransform: "uppercase", letterSpacing: "0.06em", marginBottom: 10 }}>Approved spend by category</div>
                  <div style={{ display: "flex", gap: 16, flexWrap: "wrap" }}>
                    {Object.entries(byCategory).sort((a, b) => b[1] - a[1]).slice(0, 6).map(([cat, total]) => {
                      const cfg = CATEGORIES[cat]
                      const Icon = cfg?.icon ?? Tag
                      return (
                        <div key={cat} style={{ display: "flex", alignItems: "center", gap: 7 }}>
                          <div style={{ width: 24, height: 24, borderRadius: 6, background: `color-mix(in srgb, ${cfg?.color ?? "var(--hf-neutral-solid)"} 13%, transparent)`, display: "flex", alignItems: "center", justifyContent: "center" }}>
                            <Icon size={12} style={{ color: cfg?.color ?? "var(--hf-text-muted)" }} />
                          </div>
                          <div>
                            <div style={{ fontSize: 10, color: "var(--hf-text-faint)" }}>{cfg?.label ?? cat}</div>
                            <div style={{ fontSize: 12, fontWeight: 700, color: "var(--hf-text)" }}>{fmtR(total)}</div>
                          </div>
                        </div>
                      )
                    })}
                  </div>
                </div>
              )}

              {/* Claims table */}
              {isLoading ? (
                <div style={{ textAlign: "center", padding: 48, color: "var(--hf-text-faint)" }}>Loading claims...</div>
              ) : filtered.length === 0 ? (
                <div style={{ textAlign: "center", padding: "60px 20px", color: "var(--hf-text-faint)" }}>
                  <Receipt size={40} style={{ marginBottom: 12, opacity: 0.3 }} />
                  <div style={{ fontWeight: 700, color: "var(--hf-text-tertiary)", fontSize: 15, marginBottom: 6 }}>No expense claims found</div>
                  <div style={{ fontSize: 13, marginBottom: 20 }}>Submit your first claim or adjust the filters above.</div>
                  <button onClick={() => setShowCreate(true)} style={btnPrimary}><Plus size={14} /> Submit Claim</button>
                </div>
              ) : (
                <div style={{ border: "1px solid var(--hf-border)", borderRadius: 12, overflow: "hidden" }}>
                  <table style={{ width: "100%", borderCollapse: "collapse" as const, fontSize: 13 }}>
                    <thead>
                      <tr style={{ background: "var(--hf-surface-muted)", borderBottom: "1px solid var(--hf-border)" }}>
                        {["Claim", "Employee", "Category", "Date", "Amount", "Status", ""].map(h => (
                          <th key={h} style={{ padding: "10px 16px", textAlign: "left" as const, fontSize: 11, fontWeight: 700, color: "var(--hf-text-muted)", letterSpacing: "0.05em", whiteSpace: "nowrap" as const }}>{h}</th>
                        ))}
                      </tr>
                    </thead>
                    <tbody>
                      {filtered.map((c, i) => {
                        const sc  = STATUS[c.status] ?? STATUS.PENDING
                        const catCfg = CATEGORIES[c.category]
                        const Icon   = catCfg?.icon ?? Tag
                        return (
                          <tr key={c.id}
                            style={{ background: i % 2 === 0 ? "var(--hf-surface)" : "var(--hf-surface-muted)", cursor: "pointer", transition: "background 0.1s" }}
                            onClick={() => setSelected(c)}
                            onMouseEnter={e => (e.currentTarget as HTMLElement).style.background = "var(--hf-sky-soft)"}
                            onMouseLeave={e => (e.currentTarget as HTMLElement).style.background = i % 2 === 0 ? "var(--hf-surface)" : "var(--hf-surface-muted)"}>
                            <td style={{ padding: "12px 16px" }}>
                              <div style={{ fontWeight: 700, color: "var(--hf-text)" }}>{c.description}</div>
                              <div style={{ fontSize: 11, color: "var(--hf-text-faint)", marginTop: 1 }}>#{c.claimNumber}</div>
                            </td>
                            <td style={{ padding: "12px 16px" }}>
                              <div style={{ display: "flex", alignItems: "center", gap: 7 }}>
                                <div style={{ width: 26, height: 26, borderRadius: "50%", background: "var(--hf-primary)", display: "flex", alignItems: "center", justifyContent: "center", flexShrink: 0 }}>
                                  <span style={{ fontSize: 10, color: "var(--hf-text-on-solid)", fontWeight: 700 }}>{c.employeeName.charAt(0).toUpperCase()}</span>
                                </div>
                                <span style={{ color: "var(--hf-text-secondary)" }}>{c.employeeName}</span>
                              </div>
                            </td>
                            <td style={{ padding: "12px 16px" }}>
                              <div style={{ display: "flex", alignItems: "center", gap: 6 }}>
                                <div style={{ width: 22, height: 22, borderRadius: 5, background: `color-mix(in srgb, ${catCfg?.color ?? "var(--hf-text-faint)"} 9%, transparent)`, display: "flex", alignItems: "center", justifyContent: "center" }}>
                                  <Icon size={11} style={{ color: catCfg?.color ?? "var(--hf-text-faint)" }} />
                                </div>
                                <span style={{ fontSize: 12, color: "var(--hf-text-muted)" }}>{catCfg?.label ?? c.category}</span>
                              </div>
                            </td>
                            <td style={{ padding: "12px 16px", color: "var(--hf-text-muted)", fontSize: 12 }}>{fmtDate(c.claimDate)}</td>
                            <td style={{ padding: "12px 16px", fontWeight: 800, color: "var(--hf-text)", fontSize: 14 }}>{fmtR(c.amount)}</td>
                            <td style={{ padding: "12px 16px" }}>
                              <span style={{ display: "inline-flex", alignItems: "center", gap: 4, background: sc.bg, color: sc.color, border: `1px solid ${sc.border}`, padding: "2px 9px", borderRadius: 20, fontSize: 11, fontWeight: 700 }}>
                                <span style={{ width: 5, height: 5, borderRadius: "50%", background: sc.dot }} />{sc.label}
                              </span>
                            </td>
                            <td style={{ padding: "12px 16px" }}>
                              <div style={{ display: "flex", gap: 5 }}>
                                {c.status === "PENDING" && canDecide && !mine(c) && (
                                  <>
                                    <button onClick={e => { e.stopPropagation(); setSelected(c); setShowApproveConfirm(true) }}
                                      style={{ display: "flex", alignItems: "center", gap: 3, padding: "4px 10px", background: "var(--hf-success-soft-strong)", color: "var(--hf-success-text-strong)", border: "1px solid var(--hf-success-border)", borderRadius: 6, fontSize: 11, fontWeight: 700, cursor: "pointer" }}>
                                      <CheckCircle size={10} /> Approve
                                    </button>
                                    <button onClick={e => { e.stopPropagation(); setSelected(c); setShowReject(true); setError("") }}
                                      style={{ display: "flex", alignItems: "center", gap: 3, padding: "4px 8px", background: "var(--hf-danger-soft)", color: "var(--hf-danger-text)", border: "1px solid var(--hf-danger-border)", borderRadius: 6, fontSize: 11, cursor: "pointer" }}>
                                      <XCircle size={10} />
                                    </button>
                                  </>
                                )}
                                {c.status === "APPROVED" && canPay && !mine(c) && (
                                  <button onClick={e => { e.stopPropagation(); setSelected(c); setShowReimburseConfirm(true) }}
                                    style={{ display: "flex", alignItems: "center", gap: 3, padding: "4px 10px", background: "var(--hf-info-soft)", color: "var(--hf-info-text)", border: "1px solid var(--hf-info-border)", borderRadius: 6, fontSize: 11, fontWeight: 700, cursor: "pointer" }}>
                                    <DollarSign size={10} /> Pay
                                  </button>
                                )}
                                <ChevronRight size={14} style={{ color: 'var(--hf-text-faint)' }} />
                              </div>
                            </td>
                          </tr>
                        )
                      })}
                    </tbody>
                    {/* Totals footer */}
                    {filtered.length > 1 && (
                      <tfoot>
                        <tr style={{ background: "var(--hf-surface-muted)", borderTop: "1px solid var(--hf-border)" }}>
                          <td colSpan={4} style={{ padding: "10px 16px", fontSize: 12, color: "var(--hf-text-muted)", fontWeight: 600 }}>
                            {filtered.length} claims shown
                          </td>
                          <td style={{ padding: "10px 16px", fontWeight: 800, color: "var(--hf-text)", fontSize: 14 }}>
                            {fmtR(filtered.reduce((s, c) => s + Number(c.amount), 0))}
                          </td>
                          <td colSpan={2} />
                        </tr>
                      </tfoot>
                    )}
                  </table>
                </div>
              )}
            </>
          )
          case "policies": return <ExpensePoliciesTab />
          case "batches":  return <ReimbursementBatchesTab />
          default: return null
        }
      }}>
      {/* ── Claim detail slide-over ─────────────────────────────────────── */}
      {selected && !showReject && !showApproveConfirm && !showReimburseConfirm && (
        <div style={{ position: "fixed", inset: 0, background: "rgba(15,23,42,0.5)", display: "flex", alignItems: "center", justifyContent: "flex-end", zIndex: 1000 }}>
          <div style={{ background: "var(--hf-surface)", width: 480, height: "100%", overflowY: "auto", boxShadow: "-8px 0 40px rgba(0,0,0,0.15)", padding: 28 }}>
            <div style={{ display: "flex", justifyContent: "space-between", alignItems: "flex-start", marginBottom: 22 }}>
              <div>
                <div style={{ fontWeight: 800, fontSize: 17, color: "var(--hf-text)", marginBottom: 6 }}>{selected.description}</div>
                <div style={{ display: "flex", gap: 8, alignItems: "center" }}>
                  {(() => {
                    const sc = STATUS[selected.status] ?? STATUS.PENDING
                    return <span style={{ display: "inline-flex", alignItems: "center", gap: 4, background: sc.bg, color: sc.color, border: `1px solid ${sc.border}`, padding: "2px 9px", borderRadius: 20, fontSize: 12, fontWeight: 700 }}>
                      <span style={{ width: 5, height: 5, borderRadius: "50%", background: sc.dot }} />{sc.label}
                    </span>
                  })()}
                  <span style={{ fontSize: 12, color: "var(--hf-text-faint)" }}>#{selected.claimNumber}</span>
                </div>
              </div>
              <button onClick={() => setSelected(null)} style={{ background: "var(--hf-surface-sunken)", border: "none", borderRadius: "50%", width: 30, height: 30, display: "flex", alignItems: "center", justifyContent: "center", cursor: "pointer", color: "var(--hf-text-muted)" }}>
                <X size={14} />
              </button>
            </div>

            {/* Amount hero */}
            <div style={{ background: "var(--hf-surface-muted)", borderRadius: 12, padding: "18px 20px", marginBottom: 22, textAlign: "center" as const, border: "1px solid var(--hf-border)" }}>
              <div style={{ fontSize: 32, fontWeight: 900, color: "var(--hf-text)", letterSpacing: "-0.03em" }}>{fmtR(selected.amount)}</div>
              <div style={{ fontSize: 13, color: "var(--hf-text-muted)", marginTop: 4 }}>
                {CATEGORIES[selected.category]?.label ?? selected.category} · {fmtDate(selected.claimDate)}
              </div>
            </div>

            {/* Metadata */}
            <div style={{ display: "flex", flexDirection: "column", gap: 12, marginBottom: 20 }}>
              {[
                { label: "Employee",   value: selected.employeeName,                    icon: <User size={13} /> },
                { label: "Category",   value: CATEGORIES[selected.category]?.label ?? selected.category, icon: <Tag size={13} /> },
                { label: "Claim date", value: fmtDate(selected.claimDate),              icon: <Calendar size={13} /> },
                { label: "Submitted",  value: fmtDT(selected.createdAt),               icon: <Clock size={13} /> },
                { label: "Approved",   value: selected.approvedAt ? fmtDT(selected.approvedAt) : "—", icon: <CheckCircle size={13} /> },
                { label: "Reimbursed", value: selected.reimbursedAt ? fmtDT(selected.reimbursedAt) : "—", icon: <DollarSign size={13} /> },
              ].map(row => (
                <div key={row.label} style={{ display: "flex", justifyContent: "space-between", padding: "8px 0", borderBottom: "1px solid var(--hf-border-subtle)", fontSize: 13 }}>
                  <span style={{ display: "flex", alignItems: "center", gap: 6, color: "var(--hf-text-faint)", fontWeight: 600 }}>
                    {row.icon}{row.label}
                  </span>
                  <span style={{ color: "var(--hf-text-secondary)", fontWeight: 500 }}>{row.value}</span>
                </div>
              ))}
            </div>

            {selected.projectId && (
              <div style={{ marginBottom: 16, fontSize: 13, color: "var(--hf-text-secondary)" }}>
                Charged to project: <strong>{costTargets.find(t => t.projectId === selected.projectId)?.projectNumber ?? "yes"}</strong>
              </div>
            )}

            {selected.notes && (
              <div style={{ marginBottom: 16, padding: "12px 14px", background: "var(--hf-warning-soft)", borderRadius: 9, border: "1px solid var(--hf-warning-border)" }}>
                <div style={{ fontSize: 10, fontWeight: 700, color: "var(--hf-warning-text)", marginBottom: 4, textTransform: "uppercase", letterSpacing: "0.06em" }}>Notes</div>
                <div style={{ fontSize: 13, color: "var(--hf-text-secondary)" }}>{selected.notes}</div>
              </div>
            )}

            {(selected.policyFlags ?? []).length > 0 && (
              <div role="status" style={{ marginBottom: 16, padding: "12px 14px", background: "var(--hf-warning-soft)", borderRadius: 9, border: "1px solid var(--hf-warning-border)" }}>
                <div style={{ fontSize: 10, fontWeight: 700, color: "var(--hf-warning-text)", marginBottom: 4, textTransform: "uppercase", letterSpacing: "0.06em" }}>Check before approving</div>
                {selected.policyFlags!.map((t, i) => <div key={i} style={{ fontSize: 13, color: "var(--hf-text-secondary)" }}>{t}</div>)}
              </div>
            )}

            {selected.rejectionReason && (
              <div style={{ marginBottom: 16, padding: "12px 14px", background: "var(--hf-danger-soft)", borderRadius: 9, border: "1px solid var(--hf-danger-border)" }}>
                <div style={{ fontSize: 10, fontWeight: 700, color: "var(--hf-danger-text)", marginBottom: 4, textTransform: "uppercase", letterSpacing: "0.06em" }}>Rejection reason</div>
                <div style={{ fontSize: 13, color: "var(--hf-danger-text)" }}>{selected.rejectionReason}</div>
              </div>
            )}

            {selected.journalEntryId && (
              <div style={{ marginBottom: 16, padding: "10px 14px", background: "var(--hf-success-soft)", borderRadius: 9, border: "1px solid var(--hf-success-border)", display: "flex", alignItems: "center", gap: 8, fontSize: 13, color: "var(--hf-success-text-strong)", fontWeight: 600 }}>
                <CheckCircle size={14} /> {selected.reimbursementJournalId ? "Approval and payout posted to Accounting" : "Journal entry posted to Accounting"}
              </div>
            )}
            {["APPROVED", "REIMBURSED"].includes(selected.status) && !selected.journalEntryId && (
              <div role="status" style={{ marginBottom: 16, padding: "10px 14px", background: "var(--hf-warning-soft)", borderRadius: 9, border: "1px solid var(--hf-warning-border)", display: "flex", alignItems: "center", gap: 8, fontSize: 13, color: "var(--hf-warning-text-deep)" }}>
                <AlertTriangle size={14} aria-hidden="true" /> Not in the ledger yet. Accounting sees it under Posting problems.
              </div>
            )}
            {(selected.submissionCount ?? 0) > 1 && (
              <div style={{ marginBottom: 12, fontSize: 12, color: "var(--hf-text-muted)" }}>Submitted {selected.submissionCount} times (corrected after rejection).</div>
            )}
            {selected.reimbursementReference && (
              <div style={{ marginBottom: 12, fontSize: 12, color: "var(--hf-text-muted)" }}>Payment reference: {selected.reimbursementReference}</div>
            )}

            {selected.receiptUrl && (
              <a href={selected.receiptUrl} target="_blank" rel="noreferrer"
                style={{ display: "inline-flex", alignItems: "center", gap: 6, marginBottom: 20, fontSize: 13, color: "var(--hf-info-text)", fontWeight: 600 }}>
                <FileText size={14} /> View receipt
              </a>
            )}

            {error && <div style={{ marginBottom: 14, padding: "10px 14px", background: "var(--hf-danger-soft)", border: "1px solid var(--hf-danger-border)", borderRadius: 8, fontSize: 13, color: "var(--hf-danger-text)" }}>{error}</div>}

            {/* Actions */}
            {mine(selected) && (() => {
              const can = claimantActions(selected.status)
              if (!can.edit && !can.submit && !can.withdraw) return null
              return (
                <div style={{ display: "flex", gap: 8, marginBottom: 12, flexWrap: "wrap" }}>
                  {can.edit && <button onClick={() => startEdit(selected)} style={btnSecondary}>Edit</button>}
                  {can.submit && (
                    <button onClick={() => sendClaim.mutate(selected.id)} disabled={sendClaim.isPending} style={btnPrimary}>
                      {selected.status === "REJECTED" ? "Submit again" : "Submit for approval"}
                    </button>
                  )}
                  {can.withdraw && (
                    <button onClick={() => { if (window.confirm(`Withdraw claim ${selected.claimNumber}?`)) withdrawClaim.mutate(selected.id) }}
                      disabled={withdrawClaim.isPending} style={{ ...btnSecondary, color: "var(--hf-danger-text)" }}>Withdraw</button>
                  )}
                </div>
              )
            })()}
            {selected.status === "PENDING" && canDecide && !mine(selected) && (
              <div style={{ display: "flex", gap: 10 }}>
                <button onClick={() => { setShowReject(true); setError("") }}
                  style={{ flex: 1, display: "flex", alignItems: "center", justifyContent: "center", gap: 6, padding: "11px", background: "var(--hf-danger-soft)", color: "var(--hf-danger-text)", border: "1px solid var(--hf-danger-border)", borderRadius: 9, fontSize: 14, fontWeight: 700, cursor: "pointer" }}>
                  <XCircle size={14} /> Reject
                </button>
                <button onClick={() => setShowApproveConfirm(true)}
                  style={{ flex: 2, display: "flex", alignItems: "center", justifyContent: "center", gap: 6, padding: "11px", background: "var(--hf-success-soft-strong)", color: "var(--hf-success-text-strong)", border: "1px solid var(--hf-success-border)", borderRadius: 9, fontSize: 14, fontWeight: 700, cursor: "pointer" }}>
                  <CheckCircle size={14} /> Approve claim
                </button>
              </div>
            )}
            {selected.status === "APPROVED" && canPay && !mine(selected) && (
              <button onClick={() => setShowReimburseConfirm(true)}
                style={{ width: "100%", display: "flex", alignItems: "center", justifyContent: "center", gap: 7, padding: "12px", background: "var(--hf-info-soft)", color: "var(--hf-info-text)", border: "1.5px solid var(--hf-info-border)", borderRadius: 9, fontSize: 14, fontWeight: 700, cursor: "pointer" }}>
                <DollarSign size={14} /> Mark as reimbursed
              </button>
            )}
          </div>
        </div>
      )}

      {/* ── Reject modal ───────────────────────────────────────────────── */}
      {showReject && selected && (
        <div style={{ position: "fixed", inset: 0, background: "rgba(15,23,42,0.55)", display: "flex", alignItems: "center", justifyContent: "center", zIndex: 1100, backdropFilter: "blur(2px)" }}>
          <div style={{ background: "var(--hf-surface)", borderRadius: 16, padding: 28, width: 440, boxShadow: "0 20px 60px rgba(0,0,0,0.22)" }}>
            <div style={{ display: "flex", alignItems: "flex-start", gap: 14, marginBottom: 20 }}>
              <div style={{ width: 40, height: 40, borderRadius: "50%", background: "var(--hf-danger-soft)", display: "flex", alignItems: "center", justifyContent: "center", flexShrink: 0 }}>
                <XCircle size={18} style={{ color: 'var(--hf-danger-text)' }} />
              </div>
              <div>
                <h3 style={{ margin: "0 0 4px", fontSize: 16, fontWeight: 800, color: "var(--hf-danger-text)" }}>Reject claim</h3>
                <p style={{ margin: 0, fontSize: 13, color: "var(--hf-text-muted)" }}>
                  {selected.description} — <strong>{fmtR(selected.amount)}</strong>
                </p>
              </div>
            </div>
            <div>
              <label style={lbl}>Reason for rejection *</label>
              <textarea value={rejectReason} onChange={e => setRejectReason(e.target.value)} rows={4} autoFocus
                placeholder="Explain why this claim is being rejected so the employee can resubmit or understand the decision..."
                style={{ ...inp, resize: "vertical" as const, fontFamily: "inherit" }} />
              <div style={{ fontSize: 11, color: "var(--hf-text-faint)", marginTop: 5 }}>The employee will see this reason on their claim.</div>
            </div>
            {error && <div style={{ marginTop: 10, padding: "8px 12px", background: "var(--hf-danger-soft)", border: "1px solid var(--hf-danger-border)", borderRadius: 8, fontSize: 13, color: "var(--hf-danger-text)" }}>{error}</div>}
            <div style={{ display: "flex", gap: 10, justifyContent: "flex-end", marginTop: 20 }}>
              <button onClick={() => { setShowReject(false); setRejectReason(""); setError("") }} style={btnSecondary}>Cancel</button>
              <button disabled={rejectReason.trim().length < 5 || rejectClaim.isPending}
                onClick={() => rejectClaim.mutate({ id: selected.id, reason: rejectReason })}
                style={{ ...btnPrimary, background: rejectReason.trim().length < 5 ? "var(--hf-text-faint)" : "var(--hf-danger)", opacity: rejectReason.trim().length < 5 ? 0.7 : 1 }}>
                {rejectClaim.isPending ? "Rejecting..." : "Reject claim"}
              </button>
            </div>
          </div>
        </div>
      )}

      {/* ── Submit claim modal ─────────────────────────────────────────── */}
      {showCreate && (
        <div style={{ position: "fixed", inset: 0, background: "rgba(15,23,42,0.55)", display: "flex", alignItems: "center", justifyContent: "center", zIndex: 1000, padding: 20, backdropFilter: "blur(2px)" }}>
          <div style={{ background: "var(--hf-surface)", borderRadius: 16, padding: 28, width: 580, maxHeight: "92vh", overflowY: "auto", boxShadow: "0 25px 80px rgba(0,0,0,0.25)" }}>
            <div style={{ display: "flex", justifyContent: "space-between", alignItems: "center", marginBottom: 22 }}>
              <div>
                <h3 style={{ margin: 0, fontSize: 17, fontWeight: 800 }}>{editing ? `Edit claim ${editing.claimNumber}` : "New expense claim"}</h3>
                <p style={{ margin: "3px 0 0", fontSize: 13, color: "var(--hf-text-muted)" }}>Save a draft to finish later, or submit it for approval</p>
              </div>
              <button onClick={closeForm} style={{ background: "none", border: "none", cursor: "pointer", color: "var(--hf-text-faint)", display: "flex" }}><X size={20} /></button>
            </div>

            {!editing && <CaptureFromFile onRead={c => setForm(p => ({ ...p, ...claimFields(c) }))} />}
            <div style={{ display: "grid", gridTemplateColumns: "1fr 1fr", gap: 14 }}>
              <div style={{ gridColumn: "1/-1" }}>
                <label style={lbl}>Employee *</label>
                {employees.length > 0 ? (
                  <select value={form.employeeId} onChange={e => {
                    const emp = employees.find((x: Employee) => x.id === e.target.value) as Employee | undefined
                    f("employeeId", e.target.value)
                    f("employeeName", emp?.fullName ?? "")
                  }} style={{ ...inp, background: "var(--hf-surface)" }}>
                    <option value="">Select employee...</option>
                    {employees.map((e: Employee) => <option key={e.id} value={e.id}>{e.fullName}</option>)}
                  </select>
                ) : (
                  <input value={form.employeeName} onChange={e => f("employeeName", e.target.value)} placeholder="Full name" style={inp} autoFocus />
                )}
              </div>

              <div>
                <label style={lbl}>Claim date *</label>
                <input type="date" value={form.claimDate} onChange={e => f("claimDate", e.target.value)} style={inp} />
              </div>
              <div>
                <label style={lbl}>Category *</label>
                <select value={form.category} onChange={e => f("category", e.target.value)} style={{ ...inp, background: "var(--hf-surface)" }}>
                  {Object.entries(CATEGORIES).map(([k, v]) => <option key={k} value={k}>{v.label}</option>)}
                </select>
              </div>

              <div style={{ gridColumn: "1/-1" }}>
                <label style={lbl}>Description *</label>
                <input value={form.description} onChange={e => f("description", e.target.value)}
                  placeholder="Team lunch at Mugg & Bean, fuel for site visit to Centurion, etc." style={inp} />
              </div>

              <div>
                <label style={lbl}>Amount (R) *</label>
                <input type="number" min="0.01" step="0.01" value={form.amount} onChange={e => f("amount", e.target.value)} placeholder="0.00" style={inp} />
              </div>
              <div>
                <label style={lbl}>Receipt URL</label>
                <input value={form.receiptUrl} onChange={e => f("receiptUrl", e.target.value)} placeholder="https://drive.google.com/..." style={inp} />
                <div style={{ fontSize: 11, color: "var(--hf-text-faint)", marginTop: 4 }}>Paste a link to the uploaded receipt image</div>
              </div>

              {costTargets.length > 0 && (
                <>
                  <div>
                    <label style={lbl}>Charge to project</label>
                    <select aria-label="Charge to project" value={form.projectId} onChange={e => setForm(p => ({ ...p, projectId: e.target.value, projectBudgetLineId: "" }))} style={{ ...inp, background: "var(--hf-surface)" }}>
                      <option value="">Not a project cost</option>
                      {costTargets.map(t => <option key={t.projectId} value={t.projectId}>{t.projectNumber} — {t.projectName}</option>)}
                    </select>
                  </div>
                  <div>
                    <label style={lbl}>Budget line {form.projectId ? "*" : ""}</label>
                    <select aria-label="Budget line" value={form.projectBudgetLineId} disabled={!form.projectId} onChange={e => f("projectBudgetLineId", e.target.value)} style={{ ...inp, background: "var(--hf-surface)" }}>
                      <option value="">{form.projectId ? "Choose a line" : "—"}</option>
                      {(costTargets.find(t => t.projectId === form.projectId)?.lines ?? []).map(l => <option key={l.id} value={l.id}>{l.label}</option>)}
                    </select>
                  </div>
                  <div style={{ gridColumn: "1/-1", fontSize: 12, color: "var(--hf-text-muted)", marginTop: -4 }}>The claim amount reaches the project when the claim is approved.</div>
                </>
              )}
              <div style={{ gridColumn: "1/-1" }}>
                <label style={lbl}>Notes (optional)</label>
                <textarea value={form.notes} onChange={e => f("notes", e.target.value)} rows={2}
                  placeholder="Business purpose, project name, attendees..." style={{ ...inp, resize: "vertical" as const, fontFamily: "inherit" }} />
              </div>
            </div>

            <div style={{ marginTop: 14, padding: "11px 14px", background: "var(--hf-success-soft)", border: "1px solid var(--hf-success-border)", borderRadius: 9, fontSize: 12, color: "var(--hf-success-text-strong)" }}>
              Once approved, it is posted to Accounting (Dr Staff expenses / Cr Accrued expenses); paying it out posts the payment from the bank account.
            </div>

            {error && <div style={{ marginTop: 12, padding: "10px 14px", background: "var(--hf-danger-soft)", border: "1px solid var(--hf-danger-border)", borderRadius: 8, fontSize: 13, color: "var(--hf-danger-text)" }}>{error}</div>}

            <div style={{ display: "flex", justifyContent: "flex-end", gap: 10, marginTop: 22 }}>
              <button onClick={closeForm} style={btnSecondary}>Cancel</button>
              <button disabled={!form.employeeName || !form.description || !form.amount || !form.claimDate || submitClaim.isPending}
                onClick={() => submitClaim.mutate({ draft: true })} style={btnSecondary}>
                Save draft
              </button>
              <button
                disabled={!form.employeeName || !form.description || !form.amount || !form.claimDate || submitClaim.isPending}
                onClick={() => submitClaim.mutate({ draft: false })}
                style={{ ...btnPrimary, opacity: (!form.employeeName || !form.description || !form.amount) ? 0.5 : 1 }}>
                {submitClaim.isPending ? "Saving..." : <><Receipt size={13} /> Submit for approval</>}
              </button>
            </div>
          </div>
        </div>
      )}

      {/* ── Confirm modals ─────────────────────────────────────────────── */}
      {showApproveConfirm && selected && (
        <ConfirmModal
          title="Approve expense claim?"
          message={`Approve ${selected.description} (${fmtR(selected.amount)}) for ${selected.employeeName}? A journal entry will be automatically posted to Accounting.`}
          confirmLabel="Approve"
          onConfirm={() => approveClaim.mutate(selected.id)}
          onCancel={() => setShowApproveConfirm(false)}
        />
      )}
      {showReimburseConfirm && selected && (
        <div role="dialog" aria-label="Pay out claim" style={{ position: "fixed", inset: 0, background: "rgba(15,23,42,0.55)", display: "flex", alignItems: "center", justifyContent: "center", zIndex: 1100, padding: 16 }}>
          <div style={{ background: "var(--hf-surface)", borderRadius: 16, padding: 24, width: 440, maxWidth: "100%", boxShadow: "0 20px 60px rgba(0,0,0,0.22)" }}>
            <h3 style={{ margin: "0 0 6px", fontSize: 16, fontWeight: 800 }}>Pay out {fmtR(selected.amount)}</h3>
            <p style={{ margin: "0 0 16px", fontSize: 13, color: "var(--hf-text-muted)" }}>
              To {selected.employeeName} for “{selected.description}”. The payment is posted to Accounting from the account you choose.
            </p>
            {bankAccounts.length > 0 && (
              <label style={{ display: "block", marginBottom: 12 }}>
                <span style={lbl}>Paid from *</span>
                <select aria-label="Paid from" value={payFromId} onChange={e => setPayFrom(e.target.value)} style={inp}>
                  {bankAccounts.length > 1 && <option value="">Choose an account</option>}
                  {bankAccounts.map(b => <option key={b.id} value={b.id}>{b.bankName} · {b.accountName}{b.accountNumber ? ` ···${String(b.accountNumber).slice(-4)}` : ""}</option>)}
                </select>
              </label>
            )}
            <label style={{ display: "block", marginBottom: 12 }}>
              <span style={lbl}>Payment reference (optional)</span>
              <input aria-label="Payment reference" value={payRef} onChange={e => setPayRef(e.target.value)} placeholder="For example the EFT reference" style={inp} />
            </label>
            {error && <div role="alert" style={{ marginBottom: 12, padding: "8px 12px", background: "var(--hf-danger-soft)", border: "1px solid var(--hf-danger-border)", borderRadius: 8, fontSize: 13, color: "var(--hf-danger-text)" }}>{error}</div>}
            <div style={{ display: "flex", justifyContent: "flex-end", gap: 10 }}>
              <button onClick={() => { setShowReimburseConfirm(false); setError("") }} style={btnSecondary}>Cancel</button>
              <button onClick={() => reimburse.mutate(selected.id)} disabled={reimburse.isPending || (bankAccounts.length > 0 && !payFromId)}
                style={{ ...btnPrimary, opacity: bankAccounts.length > 0 && !payFromId ? 0.6 : 1 }}>
                {reimburse.isPending ? "Saving..." : "Mark paid out"}
              </button>
            </div>
          </div>
        </div>
      )}
    </SectionedModulePage>
  )
}
