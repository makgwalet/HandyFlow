// src/pages/accounting/JournalEntriesTab.tsx
import { Fragment, useState } from "react"
import { useQuery, useMutation, useQueryClient } from "@tanstack/react-query"
import { Plus, ChevronDown, ChevronUp, CheckCircle, RotateCcw, AlertCircle, X, Trash2 } from "lucide-react"
import { apiClient } from "../../api/client"
import { FilterBar, Pager } from "./ListControls"
import { PAGE_SIZE, anyFilter, buildQuery, rangeProblem } from "./listFilters.logic"
import { useDebouncedValue } from "./useDebouncedValue"
import { useAuth } from "../../hooks/useAuth"
import { usePermission } from "../../hooks/usePermission"
import { labelOf, treeOrder, type CostCentre } from "./costCentre.logic"
import { todayLocal } from "./pdfDownload"
import { isEditable, toForm } from "./journalEdit.logic"
import JournalAttachments from "./JournalAttachments"

interface Account { id: string; accountCode: string; accountName: string; accountType: string }
interface JournalLine { id: string; accountId: string; accountCode: string; accountName: string
  description: string; debitAmount: number; creditAmount: number; costCentreId?: string | null }
interface Journal { id: string; entryNumber: string; entryDate: string; description: string
  reference: string; entryType: string; status: string; totalDebit: number; totalCredit: number
  balanced: boolean; lines: JournalLine[]; createdBy: string | null; createdAt: string
  postedBy?: string | null; postedAt?: string | null; reversesEntryId?: string | null }

const STATUS: Record<string, { label: string; bg: string; color: string }> = {
  DRAFT:    { label: "Draft",    bg: "var(--hf-surface-sunken)", color: "var(--hf-text-tertiary)" },
  POSTED:   { label: "Posted",  bg: "var(--hf-success-soft)", color: "var(--hf-success-text-strong)" },
  REVERSED: { label: "Reversed",bg: "var(--hf-warning-soft-strong)", color: "var(--hf-warning-text-deep)" },
}

const fmtR = (n: number) => n == null ? "—" : `R ${n.toLocaleString("en-ZA", { minimumFractionDigits: 2 })}`
const fmtDate = (d: string) => d ? new Date(d).toLocaleDateString("en-ZA") : "—"
const inp: React.CSSProperties = {
  width: "100%", padding: "8px 12px", border: "1.5px solid var(--hf-border)",
  borderRadius: 8, fontSize: 13, outline: "none", boxSizing: "border-box",
}

interface DraftLine { tempId: string; accountId: string; description: string; debit: string; credit: string; costCentreId?: string }

export default function JournalEntriesTab() {
  const qc = useQueryClient()
  const [expanded, setExpanded] = useState<string | null>(null)
  const [showCreate, setShowCreate] = useState(false)
  // A draft being edited in the same form as a new journal; null when making a new one.
  const [editTarget, setEditTarget] = useState<Journal | null>(null)
  const [statusFilter, setStatusFilter] = useState("ALL")
  const [search, setSearch] = useState("")
  const [fromDate, setFromDate] = useState("")
  const [toDate, setToDate] = useState("")
  const [accountFilter, setAccountFilter] = useState("")
  const [page, setPage] = useState(0)
  const q = useDebouncedValue(search.trim())
  const [reverseTarget, setReverseTarget] = useState<Journal | null>(null)
  const [reversalDate, setReversalDate] = useState(todayLocal())
  const [error, setError] = useState("")
  const [notice, setNotice] = useState("")
  // Finance patch F2: whoever made a journal (including a drafted reversal) cannot post it.
  const { user } = useAuth()
  const canPost = usePermission("ACCOUNTING_ADMIN")
  const canDraft = usePermission("ACCOUNTING_MANAGE")
  const madeByMe = (j: Journal) => !!j.createdBy && j.createdBy === user?.userId

  // Form state
  const [form, setForm] = useState({
    entryDate: todayLocal(),
    description: "", reference: "", entryType: "MANUAL",
  })
  const [lines, setLines] = useState<DraftLine[]>([
    { tempId: "1", accountId: "", description: "", debit: "", credit: "" },
    { tempId: "2", accountId: "", description: "", debit: "", credit: "" },
  ])

  const { data: accounts = [] } = useQuery<Account[]>({
    queryKey: ["coa"],
    queryFn: async () => {
      const res = await apiClient.get("/api/v1/accounting/accounts")
      return (res.data?.data ?? res.data) as Account[]
    },
  })

  // Finance F24: only active cost centres can be chosen on a new line; all of them are used to name the tag on an existing one.
  const { data: centres = [] } = useQuery<CostCentre[]>({
    queryKey: ["acc-cost-centres"],
    queryFn: async () => {
      const res = await apiClient.get("/api/v1/accounting/cost-centres")
      return ((res.data?.data ?? res.data) ?? []) as CostCentre[]
    },
  })
  const centreName = (id?: string | null) => { const c = centres.find(x => x.id === id); return c ? labelOf(c) : "" }
  const hasCentres = centres.length > 0
  const lineCols = hasCentres ? "3fr 2fr 2fr 1fr 1fr 32px" : "3fr 2fr 1fr 1fr 32px"

  const rangeBad = rangeProblem(fromDate, toDate) !== null
  const { data, isLoading } = useQuery({
    queryKey: ["journals", statusFilter, fromDate, toDate, q, accountFilter, page],
    enabled: !rangeBad,
    placeholderData: prev => prev,
    queryFn: async () => {
      const qs = buildQuery({ status: statusFilter !== "ALL" ? statusFilter : null, from: fromDate, to: toDate, q, accountId: accountFilter, page, size: PAGE_SIZE })
      const res = await apiClient.get(`/api/v1/accounting/journal-entries${qs}`)
      const payload = res.data?.data ?? res.data
      return payload as { content: Journal[]; totalElements: number }
    },
  })

  const journals = data?.content ?? []

  const totalDebit  = lines.reduce((s, l) => s + (parseFloat(l.debit)  || 0), 0)
  const totalCredit = lines.reduce((s, l) => s + (parseFloat(l.credit) || 0), 0)
  // A line with BOTH a debit and a credit filled in isn't valid — the
  // backend rejects it explicitly now rather than silently discarding
  // the credit value, but the column-sum check below would still say
  // "balanced" for exactly that broken case (both columns summed
  // independently look fine even though one side gets thrown away line
  // by line). Caught live: don't let this indicator lie again.
  const mixedLines  = lines.filter(l => (parseFloat(l.debit) || 0) > 0 && (parseFloat(l.credit) || 0) > 0)
  const balanced    = Math.abs(totalDebit - totalCredit) < 0.01 && totalDebit > 0 && mixedLines.length === 0

  const create = useMutation({
    mutationFn: () => {
      const body = {
        entryDate: form.entryDate, description: form.description,
        reference: form.reference || undefined, entryType: form.entryType,
        lines: lines.filter(l => l.accountId).map(l => ({
          accountId: l.accountId, description: l.description || undefined,
          debitAmount:  parseFloat(l.debit)  || 0,
          creditAmount: parseFloat(l.credit) || 0,
          costCentreId: l.costCentreId || undefined,
        })),
      }
      return editTarget
        ? apiClient.put(`/api/v1/accounting/journal-entries/${editTarget.id}`, body)
        : apiClient.post("/api/v1/accounting/journal-entries", body)
    },
    onSuccess: () => {
      qc.invalidateQueries({ queryKey: ["journals"] })
      if (editTarget) setNotice(`${editTarget.entryNumber} updated. A different person must post it.`)
      closeModal()
    },
    onError: (e: any) => setError(e.response?.data?.message ?? (editTarget ? "Failed to update journal entry" : "Failed to create journal entry")),
  })

  const closeModal = () => {
    setShowCreate(false)
    setEditTarget(null)
    setError("")
    setForm({ entryDate: todayLocal(), description: "", reference: "", entryType: "MANUAL" })
    setLines([
      { tempId: "1", accountId: "", description: "", debit: "", credit: "" },
      { tempId: "2", accountId: "", description: "", debit: "", credit: "" },
    ])
  }
  const openEdit = (j: Journal) => {
    const f = toForm(j)
    setForm(f.form); setLines(f.lines); setEditTarget(j); setError(""); setNotice(""); setShowCreate(true)
  }

  const post = useMutation({
    mutationFn: (id: string) => apiClient.post(`/api/v1/accounting/journal-entries/${id}/post`),
    onSuccess: () => { setNotice(""); qc.invalidateQueries({ queryKey: ["journals"] }) },
    onError: (e: any) => setError(e.response?.data?.message ?? "Failed to post journal entry"),
  })

  const discard = useMutation({
    mutationFn: (id: string) => apiClient.delete(`/api/v1/accounting/journal-entries/${id}`),
    onSuccess: () => { setNotice(""); qc.invalidateQueries({ queryKey: ["journals"] }) },
    onError: (e: any) => setError(e.response?.data?.message ?? "Failed to discard draft"),
  })

  const reverse = useMutation({
    mutationFn: ({ id, date }: { id: string; date: string }) =>
      apiClient.post(`/api/v1/accounting/journal-entries/${id}/reverse`, { reversalDate: date }),
    onSuccess: () => {
      qc.invalidateQueries({ queryKey: ["journals"] })
      setNotice(`Reversal of ${reverseTarget?.entryNumber ?? "the journal"} drafted. A different person must post it; the original is marked Reversed then.`)
      setReverseTarget(null)
    },
    onError: (e: any) => setError(e.response?.data?.message ?? "Failed to reverse entry"),
  })

  const addLine = () =>
    setLines(l => [...l, { tempId: Date.now().toString(), accountId: "", description: "", debit: "", credit: "" }])
  const removeLine = (id: string) => setLines(l => l.filter(x => x.tempId !== id))
  const updateLine = (id: string, field: keyof DraftLine, val: string) =>
    setLines(l => l.map(x => x.tempId === id ? { ...x, [field]: val } : x))

  return (
    <div>
      {/* Header */}
      <div style={{ display: "flex", justifyContent: "space-between", alignItems: "center", marginBottom: 16 }}>
        <div>
          <h2 style={{ fontSize: 16, fontWeight: 700, color: "var(--hf-text)", margin: 0 }}>Journal Entries</h2>
          <p style={{ fontSize: 12, color: "var(--hf-text-faint)", margin: "3px 0 0" }}>
            Double-entry bookkeeping — every debit must equal every credit
          </p>
        </div>
        <button onClick={() => { setShowCreate(true); setError("") }}
          style={{ display: "flex", alignItems: "center", gap: 6, background: "var(--hf-primary)", color: "var(--hf-text-on-solid)",
            border: "none", borderRadius: 9, padding: "9px 16px", fontSize: 13, fontWeight: 600, cursor: "pointer" }}>
          <Plus size={14} /> New Journal Entry
        </button>
      </div>

      {/* Status filter */}
      <div style={{ display: "flex", gap: 6, marginBottom: 16 }}>
        {["ALL", "DRAFT", "POSTED", "REVERSED"].map(s => (
          <button key={s} onClick={() => { setStatusFilter(s); setPage(0) }}
            style={{ padding: "5px 12px", borderRadius: 20, fontSize: 12, fontWeight: 600,
              cursor: "pointer", border: "none",
              background: statusFilter === s ? "var(--hf-primary)" : "var(--hf-surface-sunken)",
              color:      statusFilter === s ? "var(--hf-text-on-solid)"   : "var(--hf-text-muted)" }}>
            {s === "ALL" ? "All" : s.charAt(0) + s.slice(1).toLowerCase()}
          </button>
        ))}
      </div>

      <FilterBar q={search} from={fromDate} to={toDate} searchPlaceholder="Search number, description or reference"
        onChange={p => {
          if (p.q !== undefined) setSearch(p.q)
          if (p.from !== undefined) setFromDate(p.from)
          if (p.to !== undefined) setToDate(p.to)
          setPage(0)
        }}
        onClear={() => { setSearch(""); setFromDate(""); setToDate(""); setAccountFilter(""); setStatusFilter("ALL"); setPage(0) }}
        active={anyFilter([search, fromDate, toDate, accountFilter, statusFilter])}>
        <select aria-label="Account" value={accountFilter} onChange={e => { setAccountFilter(e.target.value); setPage(0) }}
          style={{ padding: "7px 10px", border: "1.5px solid var(--hf-border)", borderRadius: 8, fontSize: 12, background: "var(--hf-surface)", color: "var(--hf-text)", maxWidth: 240 }}>
          <option value="">Any account</option>
          {accounts.map(a => <option key={a.id} value={a.id}>{a.accountCode} · {a.accountName}</option>)}
        </select>
      </FilterBar>

      {/* Table-level error — Post is clicked directly from a row, not
          from within a modal, so it needs its own visible error area
          rather than relying on the Create/Reverse modals' error blocks,
          which a Post failure would never reach. */}
      {notice && !error && (
        <div role="status" style={{ display: "flex", alignItems: "center", gap: 8, padding: "10px 12px",
          background: "var(--hf-success-soft)", border: "1px solid var(--hf-success-border-subtle)", borderRadius: 8,
          fontSize: 13, color: "var(--hf-success-text-strong)", marginBottom: 16 }}>
          <CheckCircle size={14} />{notice}
        </div>
      )}

      {error && !showCreate && !reverseTarget && (
        <div style={{ display: "flex", alignItems: "center", gap: 8, padding: "10px 12px",
          background: "var(--hf-danger-soft)", border: "1px solid var(--hf-danger-border)", borderRadius: 8,
          fontSize: 13, color: "var(--hf-danger-text)", marginBottom: 16 }}>
          <AlertCircle size={14} />{error}
        </div>
      )}

      {/* Table */}
      <div style={{ background: "var(--hf-surface)", border: "1px solid var(--hf-border)", borderRadius: 12, overflow: "hidden" }}>
        {isLoading ? (
          <div style={{ padding: 60, textAlign: "center", color: "var(--hf-text-faint)" }}>Loading journal entries...</div>
        ) : journals.length === 0 ? (
          <div style={{ padding: 60, textAlign: "center", color: "var(--hf-text-faint)" }}>
            {anyFilter([search, fromDate, toDate, accountFilter, statusFilter])
              ? "No journal entries match these filters."
              : "No journal entries yet — create your first entry above."}
          </div>
        ) : (
          <table style={{ width: "100%", borderCollapse: "collapse" }}>
            <thead>
              <tr style={{ background: "var(--hf-surface-muted)", borderBottom: "1px solid var(--hf-border-subtle)" }}>
                {["Journal #", "Date", "Description", "Debit", "Credit", "Status", "Actions"].map(h => (
                  <th key={h} style={{ textAlign: "left", padding: "10px 14px", fontSize: 11,
                    fontWeight: 700, color: "var(--hf-text-faint)", textTransform: "uppercase", letterSpacing: "0.05em" }}>{h}</th>
                ))}
              </tr>
            </thead>
            <tbody>
              {journals.map(j => {
                const ss = STATUS[j.status] ?? STATUS.DRAFT
                const isExp = expanded === j.id
                return (
                  <Fragment key={j.id}>
                    <tr key={j.id}
                      onClick={() => setExpanded(isExp ? null : j.id)}
                      style={{ borderBottom: "1px solid var(--hf-border-subtle)", cursor: "pointer",
                        background: isExp ? "var(--hf-surface-muted)" : "var(--hf-surface)" }}
                      onMouseEnter={e => { if (!isExp) (e.currentTarget as HTMLElement).style.background = "var(--hf-surface-muted)" }}
                      onMouseLeave={e => { if (!isExp) (e.currentTarget as HTMLElement).style.background = "var(--hf-surface)" }}>
                      <td style={{ padding: "12px 14px" }}>
                        <div style={{ display: "flex", alignItems: "center", gap: 6 }}>
                          <span style={{ fontFamily: "monospace", fontSize: 13, fontWeight: 700, color: "var(--hf-primary-text)" }}>{j.entryNumber}</span>
                          {isExp ? <ChevronUp size={12} style={{ color: 'var(--hf-text-faint)' }} /> : <ChevronDown size={12} style={{ color: 'var(--hf-text-faint)' }} />}
                        </div>
                        <span style={{ fontSize: 10, color: "var(--hf-text-faint)" }}>{j.entryType}</span>
                      </td>
                      <td style={{ padding: "12px 14px", fontSize: 13, color: "var(--hf-text-muted)" }}>{fmtDate(j.entryDate)}</td>
                      <td style={{ padding: "12px 14px" }}>
                        <div style={{ fontSize: 13, fontWeight: 600, color: "var(--hf-text)" }}>{j.description}</div>
                        {j.reference && <div style={{ fontSize: 11, color: "var(--hf-text-faint)" }}>{j.reference}</div>}
                      </td>
                      <td style={{ padding: "12px 14px", fontSize: 13, fontWeight: 600, color: "var(--hf-primary-text)" }}>{fmtR(j.totalDebit)}</td>
                      <td style={{ padding: "12px 14px", fontSize: 13, fontWeight: 600, color: "var(--hf-accent-text)" }}>{fmtR(j.totalCredit)}</td>
                      <td style={{ padding: "12px 14px" }}>
                        <span style={{ background: ss.bg, color: ss.color, fontSize: 11,
                          fontWeight: 700, padding: "3px 8px", borderRadius: 10 }}>{ss.label}</span>
                        {!j.balanced && <span style={{ fontSize: 10, color: "var(--hf-danger-text)", marginLeft: 6 }}>UNBALANCED</span>}
                      </td>
                      <td style={{ padding: "12px 14px" }}>
                        <div style={{ display: "flex", gap: 5 }} onClick={e => e.stopPropagation()}>
                          {j.status === "DRAFT" && canPost && madeByMe(j) && (
                            <span title="You made this journal, so a different person must post it"
                              style={{ padding: "5px 10px", fontSize: 11, color: "var(--hf-text-tertiary)",
                                border: "1px dashed var(--hf-border)", borderRadius: 6 }}>
                              Awaiting another person
                            </span>
                          )}
                          {j.status === "DRAFT" && canPost && !madeByMe(j) && (
                            <button onClick={() => { setError(""); post.mutate(j.id) }} disabled={post.isPending}
                              style={{ display: "flex", alignItems: "center", gap: 4, padding: "5px 10px",
                                background: "var(--hf-success-soft)", color: "var(--hf-success-text-strong)", border: "1px solid var(--hf-success-border-subtle)",
                                borderRadius: 6, fontSize: 11, fontWeight: 600, cursor: "pointer" }}>
                              <CheckCircle size={11} /> Post
                            </button>
                          )}
                          {canDraft && isEditable(j) && (
                            <button aria-label={`Edit draft ${j.entryNumber}`} title="Edit this draft"
                              onClick={() => openEdit(j)}
                              style={{ display: "flex", alignItems: "center", gap: 4, padding: "5px 10px",
                                background: "var(--hf-surface)", color: "var(--hf-text-secondary)", border: "1px solid var(--hf-border)",
                                borderRadius: 6, fontSize: 11, fontWeight: 600, cursor: "pointer" }}>
                              Edit
                            </button>
                          )}
                          {j.status === "DRAFT" && canDraft && (
                            <button aria-label={`Discard draft ${j.entryNumber}`} title="Discard this draft"
                              onClick={() => {
                                if (!window.confirm(`Discard draft ${j.entryNumber}? It will not be posted.`)) return
                                setError(""); discard.mutate(j.id)
                              }}
                              disabled={discard.isPending}
                              style={{ display: "flex", alignItems: "center", gap: 4, padding: "5px 8px",
                                background: "var(--hf-surface)", color: "var(--hf-danger-text)", border: "1px solid var(--hf-danger-border)",
                                borderRadius: 6, fontSize: 11, fontWeight: 600, cursor: "pointer" }}>
                              <Trash2 size={11} />
                            </button>
                          )}
                          {j.status === "POSTED" && canPost && (
                            <button onClick={() => { setReverseTarget(j); setError("") }}
                              style={{ display: "flex", alignItems: "center", gap: 4, padding: "5px 10px",
                                background: "var(--hf-warning-soft-strong)", color: "var(--hf-warning-text-deep)", border: "1px solid var(--hf-warning-border-strong)",
                                borderRadius: 6, fontSize: 11, fontWeight: 600, cursor: "pointer" }}>
                              <RotateCcw size={11} /> Reverse
                            </button>
                          )}
                        </div>
                      </td>
                    </tr>

                    {isExp && (
                      <tr key={`${j.id}-exp`}>
                        <td colSpan={7} style={{ padding: 0 }}>
                          <div style={{ background: "var(--hf-surface-muted)", padding: "14px 24px", borderBottom: "1px solid var(--hf-border-subtle)" }}>
                            <div style={{ fontSize: 11, fontWeight: 700, color: "var(--hf-text-faint)", marginBottom: 10, letterSpacing: "0.06em" }}>JOURNAL LINES</div>
                            <table style={{ width: "100%", borderCollapse: "collapse", fontSize: 13 }}>
                              <thead>
                                <tr style={{ borderBottom: "1px solid var(--hf-border)" }}>
                                  {["Account", "Description", ...(hasCentres ? ["Cost centre"] : []), "Debit", "Credit"].map(h => (
                                    <th key={h} style={{ textAlign: "left", padding: "6px 10px", fontSize: 11,
                                      fontWeight: 600, color: "var(--hf-text-muted)", textTransform: "uppercase" }}>{h}</th>
                                  ))}
                                </tr>
                              </thead>
                              <tbody>
                                {j.lines.map((l, i) => (
                                  <tr key={l.id} style={{ borderBottom: i < j.lines.length - 1 ? "1px solid var(--hf-border-subtle)" : "none" }}>
                                    <td style={{ padding: "7px 10px" }}>
                                      <span style={{ fontFamily: "monospace", fontSize: 12, fontWeight: 600, color: "var(--hf-primary-text)" }}>{l.accountCode}</span>
                                      <span style={{ fontSize: 12, color: "var(--hf-text-secondary)", marginLeft: 8 }}>{l.accountName}</span>
                                    </td>
                                    <td style={{ padding: "7px 10px", fontSize: 12, color: "var(--hf-text-muted)" }}>{l.description || "—"}</td>
                                    {hasCentres && <td style={{ padding: "7px 10px", fontSize: 12, color: "var(--hf-text-muted)" }}>{centreName(l.costCentreId) || "—"}</td>}
                                    <td style={{ padding: "7px 10px", fontSize: 13, fontWeight: l.debitAmount > 0 ? 600 : 400,
                                      color: l.debitAmount > 0 ? "var(--hf-primary-text)" : "var(--hf-text-faint)" }}>
                                      {l.debitAmount > 0 ? fmtR(l.debitAmount) : "—"}
                                    </td>
                                    <td style={{ padding: "7px 10px", fontSize: 13, fontWeight: l.creditAmount > 0 ? 600 : 400,
                                      color: l.creditAmount > 0 ? "var(--hf-accent-text)" : "var(--hf-text-faint)" }}>
                                      {l.creditAmount > 0 ? fmtR(l.creditAmount) : "—"}
                                    </td>
                                  </tr>
                                ))}
                              </tbody>
                              <tfoot>
                                <tr style={{ borderTop: "2px solid var(--hf-border)" }}>
                                  <td colSpan={2} style={{ padding: "8px 10px", fontSize: 12, fontWeight: 700, color: "var(--hf-text)" }}>Totals</td>
                                  <td style={{ padding: "8px 10px", fontSize: 13, fontWeight: 700, color: "var(--hf-primary-text)" }}>{fmtR(j.totalDebit)}</td>
                                  <td style={{ padding: "8px 10px", fontSize: 13, fontWeight: 700, color: "var(--hf-accent-text)" }}>{fmtR(j.totalCredit)}</td>
                                </tr>
                              </tfoot>
                            </table>
                            <JournalAttachments journalId={j.id} status={j.status} canManage={canDraft} />
                          </div>
                        </td>
                      </tr>
                    )}
                  </Fragment>
                )
              })}
            </tbody>
          </table>
        )}
      </div>
      <Pager page={page} size={PAGE_SIZE} total={data?.totalElements ?? 0} onPage={setPage} />

      {/* Create Journal Modal */}
      {showCreate && (
        <div style={{ position: "fixed", inset: 0, background: "rgba(15,23,42,0.5)", display: "flex",
          alignItems: "center", justifyContent: "center", zIndex: 1000, backdropFilter: "blur(2px)" }}>
          <div style={{ background: "var(--hf-surface)", borderRadius: 16, padding: 28, width: 700, maxHeight: "90vh",
            overflowY: "auto", boxShadow: "0 20px 60px rgba(0,0,0,0.2)" }}>
            <div style={{ display: "flex", justifyContent: "space-between", alignItems: "center", marginBottom: 20 }}>
              <h3 style={{ margin: 0, fontSize: 17, fontWeight: 700 }}>{editTarget ? `Edit ${editTarget.entryNumber}` : "New Journal Entry"}</h3>
              <button onClick={closeModal}
                style={{ background: "none", border: "none", cursor: "pointer", color: "var(--hf-text-faint)" }}>
                <X size={20} />
              </button>
            </div>

            {/* Header fields */}
            <div style={{ display: "grid", gridTemplateColumns: "1fr 1fr 1fr", gap: 14, marginBottom: 20 }}>
              {[
                { label: "Date *", key: "entryDate", type: "date" },
                { label: "Reference", key: "reference", type: "text" },
                { label: "Type", key: "entryType", type: "select" },
              ].map(f => (
                <div key={f.key}>
                  <label style={{ display: "block", fontSize: 12, fontWeight: 700, color: "var(--hf-text-secondary)", marginBottom: 5 }}>{f.label}</label>
                  {f.type === "select" ? (
                    <select value={(form as any)[f.key]}
                      onChange={e => setForm(p => ({ ...p, [f.key]: e.target.value }))}
                      style={{ ...inp }}>
                      {["MANUAL","INVOICE","PAYMENT","BANK","DEPRECIATION","ADJUSTMENT","VAT"].map(t =>
                        <option key={t}>{t}</option>)}
                    </select>
                  ) : (
                    <input type={f.type} value={(form as any)[f.key]}
                      onChange={e => setForm(p => ({ ...p, [f.key]: e.target.value }))}
                      style={inp} />
                  )}
                </div>
              ))}
            </div>
            <div style={{ marginBottom: 20 }}>
              <label style={{ display: "block", fontSize: 12, fontWeight: 700, color: "var(--hf-text-secondary)", marginBottom: 5 }}>Description *</label>
              <input value={form.description} onChange={e => setForm(p => ({ ...p, description: e.target.value }))}
                placeholder="e.g. Cash sale — Black Flamingo" style={inp} />
            </div>

            {/* Lines */}
            <div style={{ marginBottom: 12 }}>
              <div style={{ display: "grid", gridTemplateColumns: lineCols, gap: 8, marginBottom: 6 }}>
                {(hasCentres ? ["Account", "Description", "Cost centre", "Debit (R)", "Credit (R)", ""] : ["Account", "Description", "Debit (R)", "Credit (R)", ""]).map(h => (
                  <div key={h} style={{ fontSize: 11, fontWeight: 700, color: "var(--hf-text-faint)", textTransform: "uppercase", letterSpacing: "0.04em" }}>{h}</div>
                ))}
              </div>
              {lines.map(l => {
                const isMixed = (parseFloat(l.debit) || 0) > 0 && (parseFloat(l.credit) || 0) > 0
                return (
                <div key={l.tempId}>
                  <div style={{ display: "grid", gridTemplateColumns: lineCols, gap: 8, marginBottom: isMixed ? 3 : 8, alignItems: "center" }}>
                    <select value={l.accountId} onChange={e => updateLine(l.tempId, "accountId", e.target.value)}
                      style={{ ...inp, fontSize: 12 }}>
                      <option value="">Select account...</option>
                      {accounts.map(a => (
                        <option key={a.id} value={a.id}>{a.accountCode} — {a.accountName}</option>
                      ))}
                    </select>
                    <input value={l.description} onChange={e => updateLine(l.tempId, "description", e.target.value)}
                      placeholder="Optional note" style={{ ...inp, fontSize: 12 }} />
                    {hasCentres && (
                      <select aria-label="Cost centre" value={l.costCentreId ?? ""} onChange={e => updateLine(l.tempId, "costCentreId", e.target.value)}
                        style={{ ...inp, fontSize: 12 }}>
                        <option value="">None</option>
                        {treeOrder(centres.filter(c => c.active)).map(({ c, depth }) => (
                          <option key={c.id} value={c.id}>{"\u00a0\u00a0".repeat(depth)}{labelOf(c)}</option>
                        ))}
                      </select>
                    )}
                    <input type="number" value={l.debit} onChange={e => updateLine(l.tempId, "debit", e.target.value)}
                      placeholder="0.00" style={{ ...inp, fontSize: 12, ...(isMixed ? { borderColor: "var(--hf-danger-border)", background: "var(--hf-danger-soft)" } : {}) }} />
                    <input type="number" value={l.credit} onChange={e => updateLine(l.tempId, "credit", e.target.value)}
                      placeholder="0.00" style={{ ...inp, fontSize: 12, ...(isMixed ? { borderColor: "var(--hf-danger-border)", background: "var(--hf-danger-soft)" } : {}) }} />
                    <button onClick={() => removeLine(l.tempId)} disabled={lines.length <= 2}
                      style={{ background: "none", border: "none", cursor: lines.length <= 2 ? "not-allowed" : "pointer",
                        color: lines.length <= 2 ? "var(--hf-text-disabled)" : "color-mix(in srgb, var(--hf-danger-text) 50%, var(--hf-surface))", padding: 4, borderRadius: 6, display: "flex" }}>
                      <Trash2 size={14} />
                    </button>
                  </div>
                  {isMixed && (
                    <div style={{ fontSize: 11, color: "var(--hf-danger-text)", marginBottom: 8, marginLeft: 2 }}>
                      Pick one — a line can't be both a debit and a credit
                    </div>
                  )}
                </div>
                )
              })}
              <button onClick={addLine}
                style={{ display: "flex", alignItems: "center", gap: 5, fontSize: 12, color: "var(--hf-primary-text)",
                  background: "none", border: "1px dashed var(--hf-info-border)", borderRadius: 7, padding: "6px 12px", cursor: "pointer" }}>
                <Plus size={12} /> Add line
              </button>
            </div>

            {/* Totals summary */}
            <div style={{ background: balanced ? "var(--hf-success-soft)" : "var(--hf-danger-soft)", borderRadius: 8,
              padding: "10px 14px", marginBottom: 14, fontSize: 13 }}>
              <span style={{ color: "var(--hf-text-muted)" }}>Total Debit: </span>
              <strong style={{ color: "var(--hf-primary-text)", marginRight: 20 }}>{fmtR(totalDebit)}</strong>
              <span style={{ color: "var(--hf-text-muted)" }}>Total Credit: </span>
              <strong style={{ color: "var(--hf-accent-text)", marginRight: 20 }}>{fmtR(totalCredit)}</strong>
              <strong style={{ color: balanced ? "var(--hf-success-text-strong)" : "var(--hf-danger-text)" }}>
                {balanced
                  ? "✓ Balanced"
                  : mixedLines.length > 0
                    ? "✗ Fix the line(s) marked above"
                    : `✗ Off by R${Math.abs(totalDebit - totalCredit).toFixed(2)}`}
              </strong>
            </div>

            {error && (
              <div style={{ display: "flex", alignItems: "center", gap: 8, padding: "10px 12px",
                background: "var(--hf-danger-soft)", border: "1px solid var(--hf-danger-border)", borderRadius: 8,
                fontSize: 13, color: "var(--hf-danger-text)", marginBottom: 14 }}>
                <AlertCircle size={14} />{error}
              </div>
            )}

            <div style={{ display: "flex", gap: 10, justifyContent: "flex-end" }}>
              <button onClick={closeModal}
                style={{ padding: "9px 18px", border: "1px solid var(--hf-border)", borderRadius: 9,
                  background: "var(--hf-surface)", fontSize: 13, cursor: "pointer", color: "var(--hf-text-secondary)" }}>
                Cancel
              </button>
              <button disabled={create.isPending || !balanced || !form.description}
                onClick={() => create.mutate()}
                style={{ padding: "9px 20px", border: "none", borderRadius: 9, fontSize: 13, fontWeight: 700,
                  background: balanced && form.description ? "var(--hf-primary)" : "var(--hf-surface-strong)",
                  color: balanced && form.description ? "var(--hf-text-on-solid)" : "var(--hf-text-faint)",
                  cursor: balanced && form.description ? "pointer" : "not-allowed" }}>
                {create.isPending ? (editTarget ? "Saving..." : "Creating...") : editTarget ? "Save changes" : "Create Journal Entry"}
              </button>
            </div>
          </div>
        </div>
      )}

      {/* Reverse Modal */}
      {reverseTarget && (
        <div style={{ position: "fixed", inset: 0, background: "rgba(15,23,42,0.5)", display: "flex",
          alignItems: "center", justifyContent: "center", zIndex: 1001, backdropFilter: "blur(2px)" }}>
          <div style={{ background: "var(--hf-surface)", borderRadius: 16, padding: 28, width: 440, boxShadow: "0 20px 60px rgba(0,0,0,0.2)" }}>
            <h3 style={{ margin: "0 0 8px", fontSize: 17, fontWeight: 700 }}>Reverse Journal Entry</h3>
            <p style={{ fontSize: 13, color: "var(--hf-text-muted)", margin: "0 0 20px" }}>
              Drafts an equal-and-opposite journal. A different person must post it, and the original is marked Reversed when they do.
            </p>
            <div style={{ background: "var(--hf-warning-soft-strong)", border: "1px solid var(--hf-warning-border-strong)", borderRadius: 8,
              padding: "10px 14px", marginBottom: 20, fontSize: 13, color: "var(--hf-warning-text-deep)" }}>
              Reversing: <strong>{reverseTarget.entryNumber}</strong> — {reverseTarget.description}
            </div>
            <div style={{ marginBottom: 20 }}>
              <label style={{ display: "block", fontSize: 12, fontWeight: 700, color: "var(--hf-text-secondary)", marginBottom: 5 }}>Reversal Date</label>
              <input type="date" value={reversalDate} onChange={e => setReversalDate(e.target.value)} style={inp} />
            </div>
            {error && (
              <div style={{ padding: "8px 12px", background: "var(--hf-danger-soft)", border: "1px solid var(--hf-danger-border)",
                borderRadius: 8, fontSize: 12, color: "var(--hf-danger-text)", marginBottom: 12 }}>{error}</div>
            )}
            <div style={{ display: "flex", gap: 10, justifyContent: "flex-end" }}>
              <button onClick={() => { setReverseTarget(null); setError("") }}
                style={{ padding: "9px 18px", border: "1px solid var(--hf-border)", borderRadius: 9, background: "var(--hf-surface)", fontSize: 13, cursor: "pointer", color: "var(--hf-text-secondary)" }}>
                Cancel
              </button>
              <button disabled={reverse.isPending}
                onClick={() => reverse.mutate({ id: reverseTarget.id, date: reversalDate })}
                style={{ padding: "9px 20px", border: "none", borderRadius: 9, fontSize: 13, fontWeight: 700,
                  background: "var(--hf-warning)", color: "var(--hf-text-on-solid)", cursor: "pointer" }}>
                {reverse.isPending ? "Drafting..." : "Draft reversal"}
              </button>
            </div>
          </div>
        </div>
      )}
    </div>
  )
}
