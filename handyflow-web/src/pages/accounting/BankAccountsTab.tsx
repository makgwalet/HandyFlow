// ══════════════════════════════════════════════════════════════════
// BankAccountsTab.tsx
// ══════════════════════════════════════════════════════════════════
// src/pages/accounting/BankAccountsTab.tsx
import { useMemo, useState } from "react"
import { useQuery, useMutation, useQueryClient } from "@tanstack/react-query"
import { Plus, X, TrendingUp, TrendingDown, Upload, Link2, CheckCircle, FilePlus2, BellRing, Trash2, Undo2 } from "lucide-react"
import { apiClient } from "../../api/client"
import { FilterBar, Pager } from "./ListControls"
import { PAGE_SIZE, anyFilter, buildQuery, rangeProblem } from "./listFilters.logic"
import { useDebouncedValue } from "./useDebouncedValue"
import { todayLocal } from "./pdfDownload"
import { usePermission } from "../../hooks/usePermission"
import { apiMessage, canDelete, canUndoBooking, canUnmatch } from "./bankLine.logic"
import { FIELDS, detectColumns, mappingProblem, prepare, toBase64, toStandardCsv, type Mapping } from "./statementImport.logic"
import { readStatement, type OfxAccount } from "./statementFormats.logic"
import { browserStorage, loadProfile, saveProfile } from "./mappingProfile.logic"

interface BankAccount { id: string; bankName: string; accountName: string; accountNumber: string
  branchCode: string; accountType: string; currency: string; currentBalance: number; active: boolean
  accountId: string | null; lowBalanceThreshold: number | null }
interface BankTx { id: string; transactionDate: string; description: string; reference: string
  amount: number; transactionType: string; balanceAfter: number; reconciled: boolean
  journalLineId: string | null; reconciledAt: string | null; reconcileKind?: string | null }
interface MatchCandidate { journalLineId: string; journalEntryId: string; journalEntryNumber: string
  entryDate: string; description: string; amount: number; exactMatch: boolean }
interface Account { id: string; accountCode: string; accountName: string; accountType: string }
interface ImportResult { imported: number; skippedDuplicates: number; failed: number; errors: string[]; newBalance: number; warnings?: string[] }

const fmtR  = (n: number) => `R ${(n ?? 0).toLocaleString("en-ZA", { minimumFractionDigits: 2 })}`
const fmtDt = (d: string) => d ? new Date(d).toLocaleDateString("en-ZA") : "—"
const inp: React.CSSProperties = {
  width: "100%", padding: "8px 12px", border: "1.5px solid var(--hf-border)",
  borderRadius: 8, fontSize: 13, outline: "none", boxSizing: "border-box",
}

export default function BankAccountsTab() {
  const qc = useQueryClient()
  const [showCreate, setShowCreate] = useState(false)
  const [showTx, setShowTx] = useState<BankAccount | null>(null)
  const [showAddTx, setShowAddTx] = useState(false)
  const [error, setError] = useState("")
  const [bankForm, setBankForm] = useState({ bankName: "", accountName: "", accountNumber: "", branchCode: "", accountType: "CURRENT" })
  const [txForm, setTxForm] = useState({ transactionDate: todayLocal(),
    description: "", reference: "", amount: "", transactionType: "CREDIT" })
  const [showImport, setShowImport] = useState(false)
  const [txSearch, setTxSearch] = useState("")
  const [txFrom, setTxFrom] = useState("")
  const [txTo, setTxTo] = useState("")
  const [txState, setTxState] = useState("ALL")
  const [txPage, setTxPage] = useState(0)
  const txQ = useDebouncedValue(txSearch.trim())
  const [importFileName, setImportFileName] = useState("")
  // The file as the bank wrote it, and which column is which; turned into the standard layout only when importing.
  const [importTable, setImportTable] = useState<string[][]>([])
  const [importMap, setImportMap] = useState<Mapping | null>(null)
  const [importNotes, setImportNotes] = useState<string[]>([])
  // An OFX file with several accounts: the text is kept so the person's choice can re-read it.
  const [importText, setImportText] = useState("")
  const [ofxAccounts, setOfxAccounts] = useState<OfxAccount[]>([])
  const [ofxChoice, setOfxChoice] = useState("")
  const mapProblem = importMap ? mappingProblem(importMap) : null
  const prepared = useMemo(() => (importMap && !mappingProblem(importMap) ? prepare(importTable, importMap) : null), [importTable, importMap])
  const [showClosed, setShowClosed] = useState(false)
  const [editBank, setEditBank] = useState<BankAccount | null>(null)
  const [editForm, setEditForm] = useState({ bankName: "", accountName: "", accountNumber: "", branchCode: "", accountType: "CURRENT" })
  const [bankNotice, setBankNotice] = useState("")
  const [importResult, setImportResult] = useState<ImportResult | null>(null)
  const [reconcileTx, setReconcileTx] = useState<BankTx | null>(null)
  const canManage = usePermission("ACCOUNTING_MANAGE")
  const [confirmDeleteId, setConfirmDeleteId] = useState<string | null>(null)
  const [lineError, setLineError] = useState("")
  const [lineNotice, setLineNotice] = useState("")
  const [reconcileMode, setReconcileMode] = useState<"match" | "new">("match")
  const [newJournalAccountId, setNewJournalAccountId] = useState("")
  const [newJournalDescription, setNewJournalDescription] = useState("")
  const [showLinkAccount, setShowLinkAccount] = useState(false)
  const [linkAccountId, setLinkAccountId] = useState("")
  const [showThreshold, setShowThreshold] = useState(false)
  const [thresholdInput, setThresholdInput] = useState("")

  const { data: accounts = [], isLoading } = useQuery<BankAccount[]>({
    queryKey: ["bank-accounts", showClosed],
    queryFn: async () => {
      const res = await apiClient.get("/api/v1/accounting/bank-accounts", showClosed ? { params: { includeClosed: true } } : undefined)
      return (res.data?.data ?? res.data) as BankAccount[]
    },
  })

  const { data: txPageData } = useQuery({
    queryKey: ["bank-tx", showTx?.id, txFrom, txTo, txQ, txState, txPage],
    enabled: !!showTx && rangeProblem(txFrom, txTo) === null,
    placeholderData: prev => prev,
    queryFn: async () => {
      const qs = buildQuery({ from: txFrom, to: txTo, q: txQ, reconciled: txState !== "ALL" ? txState : null, page: txPage, size: PAGE_SIZE })
      const res = await apiClient.get(`/api/v1/accounting/bank-accounts/${showTx!.id}/transactions${qs}`)
      const payload = res.data?.data ?? res.data
      return { content: (payload.content ?? payload) as BankTx[], totalElements: (payload.totalElements ?? (payload.content ?? payload).length) as number }
    },
  })
  const txData = txPageData?.content

  // Chart of Accounts — only needed for the "create new journal" reconcile
  // path, so only fetched once that mode is actually open.
  const { data: coaAccounts = [] } = useQuery<Account[]>({
    queryKey: ["coa"],
    enabled: (reconcileMode === "new" && !!reconcileTx) || showLinkAccount,
    queryFn: async () => {
      const res = await apiClient.get("/api/v1/accounting/accounts")
      return (res.data?.data ?? res.data) as Account[]
    },
  })

  const { data: matchCandidates = [], isLoading: candidatesLoading, isError: candidatesError, error: candidatesErrorObj } = useQuery<MatchCandidate[]>({
    queryKey: ["match-candidates", showTx?.id, reconcileTx?.id],
    enabled: !!showTx && !!reconcileTx && reconcileMode === "match",
    retry: false, // a 409 here (unlinked bank account) is a real, non-transient state — retrying it can't help
    queryFn: async () => {
      const res = await apiClient.get(
        `/api/v1/accounting/bank-accounts/${showTx!.id}/transactions/${reconcileTx!.id}/match-candidates`)
      return (res.data?.data ?? res.data) as MatchCandidate[]
    },
  })

  const createAccount = useMutation({
    mutationFn: () => apiClient.post("/api/v1/accounting/bank-accounts", bankForm),
    onSuccess: () => { qc.invalidateQueries({ queryKey: ["bank-accounts"] }); setShowCreate(false); setError("") },
    onError: (e: any) => setError(e.response?.data?.message ?? "Failed to create bank account"),
  })

  const updateBank = useMutation({
    mutationFn: () => apiClient.put(`/api/v1/accounting/bank-accounts/${editBank!.id}`, editForm),
    onSuccess: () => { qc.invalidateQueries({ queryKey: ["bank-accounts"] }); setEditBank(null); setBankNotice(""); setError("") },
    onError: (e: unknown) => setError(apiMessage(e, "Could not save the bank account")),
  })
  const closeBank = useMutation({
    mutationFn: (id: string) => apiClient.post(`/api/v1/accounting/bank-accounts/${id}/close`),
    onSuccess: () => { qc.invalidateQueries({ queryKey: ["bank-accounts"] }); setBankNotice("") },
    onError: (e: unknown) => setBankNotice(apiMessage(e, "Could not close the bank account")),
  })
  const reopenBank = useMutation({
    mutationFn: (id: string) => apiClient.post(`/api/v1/accounting/bank-accounts/${id}/reopen`),
    onSuccess: () => { qc.invalidateQueries({ queryKey: ["bank-accounts"] }); setBankNotice("") },
    onError: (e: unknown) => setBankNotice(apiMessage(e, "Could not reopen the bank account")),
  })

  const linkAccount = useMutation({
    mutationFn: () => apiClient.put(`/api/v1/accounting/bank-accounts/${showTx!.id}/link-account`, {
      accountId: linkAccountId,
    }),
    onSuccess: (r: any) => {
      qc.invalidateQueries({ queryKey: ["bank-accounts"] })
      // showTx is a local snapshot taken when the card was clicked — the
      // list refetch above won't update it. Same staleness fix used
      // elsewhere this session: sync it directly from the mutation's own
      // response instead of waiting on a refetch that won't reach it.
      setShowTx((r.data?.data ?? r.data) as BankAccount)
      setShowLinkAccount(false); setLinkAccountId(""); setError("")
    },
    onError: (e: any) => setError(e.response?.data?.message ?? "Failed to link account"),
  })

  const setThreshold = useMutation({
    mutationFn: () => apiClient.put(`/api/v1/accounting/bank-accounts/${showTx!.id}/low-balance-threshold`, {
      threshold: thresholdInput.trim() === "" ? null : parseFloat(thresholdInput),
    }),
    onSuccess: (r: any) => {
      qc.invalidateQueries({ queryKey: ["bank-accounts"] })
      setShowTx((r.data?.data ?? r.data) as BankAccount)  // same staleness fix as linkAccount above
      setShowThreshold(false); setError("")
    },
    onError: (e: any) => setError(e.response?.data?.message ?? "Failed to update threshold"),
  })

  // Un-match and delete change the statement and the account's balance: refresh both, and sync the open account's
  // snapshot from the response (showTx is a copy taken when the card was clicked).
  const afterLineChange = (r: { data?: { data?: unknown } }) => {
    qc.invalidateQueries({ queryKey: ["bank-accounts"] })
    qc.invalidateQueries({ queryKey: ["bank-tx", showTx?.id] })
    const account = (r.data?.data ?? null) as BankAccount | null
    if (account && typeof account.currentBalance === "number") setShowTx(account)
    setLineError(""); setConfirmDeleteId(null)
  }
  const unmatchTx = useMutation({
    mutationFn: (txId: string) => apiClient.post(`/api/v1/accounting/bank-accounts/${showTx!.id}/transactions/${txId}/unreconcile`),
    onSuccess: () => { qc.invalidateQueries({ queryKey: ["bank-tx", showTx?.id] }); setLineError("") },
    onError: (e: unknown) => setLineError(apiMessage(e, "Could not un-match this line")),
  })
  // Undoing a booking is two presses: the first drafts the reversal of the journal, the second (after someone else posted it) frees the line.
  const undoTx = useMutation({
    mutationFn: (txId: string) => apiClient.post(`/api/v1/accounting/bank-accounts/${showTx!.id}/transactions/${txId}/undo-booking`),
    onSuccess: (r: { data?: { data?: { message?: string } } }) => {
      qc.invalidateQueries({ queryKey: ["bank-tx", showTx?.id] }); setLineError("")
      setLineNotice(r.data?.data?.message ?? "Done.")
    },
    onError: (e: unknown) => { setLineNotice(""); setLineError(apiMessage(e, "Could not undo this booking")) },
  })
  const deleteTx = useMutation({
    mutationFn: (txId: string) => apiClient.delete(`/api/v1/accounting/bank-accounts/${showTx!.id}/transactions/${txId}`),
    onSuccess: afterLineChange,
    onError: (e: unknown) => { setConfirmDeleteId(null); setLineError(apiMessage(e, "Could not delete this line")) },
  })

  const addTx = useMutation({
    mutationFn: () => apiClient.post(`/api/v1/accounting/bank-accounts/${showTx!.id}/transactions`, {
      ...txForm, amount: parseFloat(txForm.amount),
    }),
    onSuccess: (r: { data?: { data?: unknown } }) => {
      qc.invalidateQueries({ queryKey: ["bank-accounts"] })
      qc.invalidateQueries({ queryKey: ["bank-tx", showTx?.id] })
      const account = (r.data?.data ?? null) as BankAccount | null
      if (account && typeof account.currentBalance === "number") setShowTx(account)
      setShowAddTx(false)
      setTxForm({ transactionDate: todayLocal(), description: "", reference: "", amount: "", transactionType: "CREDIT" })
    },
    onError: (e: any) => setError(e.response?.data?.message ?? "Failed to record transaction"),
  })

  const importTx = useMutation({
    mutationFn: () => apiClient.post(`/api/v1/accounting/bank-accounts/${showTx!.id}/transactions/import`, {
      csvBase64: toBase64(toStandardCsv(prepared!)),
    }),
    onSuccess: (r: any) => {
      qc.invalidateQueries({ queryKey: ["bank-accounts"] })
      qc.invalidateQueries({ queryKey: ["bank-tx", showTx?.id] })
      if (importMap && importTable.length > 0 && showTx) saveProfile(browserStorage(), showTx.id, importTable[0], importMap)
      const result = (r.data?.data ?? r.data) as ImportResult
      setImportResult(result)
      // The balance is restated in date order by the server: show its closing figure.
      if (typeof result?.newBalance === "number") setShowTx(prev => prev ? { ...prev, currentBalance: result.newBalance } : prev)
      setImportFileName(""); setImportTable([]); setImportMap(null); setImportNotes([]); setOfxAccounts([]); setOfxChoice("")
    },
    onError: (e: any) => setError(e.response?.data?.message ?? "Import failed"),
  })

  const reconcileExisting = useMutation({
    mutationFn: (journalLineId: string) => apiClient.post(
      `/api/v1/accounting/bank-accounts/${showTx!.id}/transactions/${reconcileTx!.id}/reconcile`,
      { journalLineId }),
    onSuccess: () => {
      qc.invalidateQueries({ queryKey: ["bank-tx", showTx?.id] })
      setReconcileTx(null)
    },
    onError: (e: any) => setError(e.response?.data?.message ?? "Reconcile failed"),
  })

  const reconcileNew = useMutation({
    mutationFn: () => apiClient.post(
      `/api/v1/accounting/bank-accounts/${showTx!.id}/transactions/${reconcileTx!.id}/reconcile-new`,
      { otherAccountId: newJournalAccountId, description: newJournalDescription || null }),
    onSuccess: () => {
      qc.invalidateQueries({ queryKey: ["bank-tx", showTx?.id] })
      setReconcileTx(null); setNewJournalAccountId(""); setNewJournalDescription("")
    },
    onError: (e: any) => setError(e.response?.data?.message ?? "Reconcile failed"),
  })

  const loadStatement = (text: string, fileName: string, account?: string) => {
    const { table, notes, accounts } = readStatement(text, account)
    setImportText(text)
    setOfxAccounts(accounts ?? [])
    setImportNotes(notes)
    setImportTable(table)
    // The mapping used last time for this bank account and this layout, when there is one; otherwise guessed from the headers.
    setImportMap(table.length > 0 ? (showTx ? loadProfile(browserStorage(), showTx.id, table[0]) : null) ?? detectColumns(table[0]) : null)
    setImportFileName(fileName)
  }

  const handleImportFile = (e: React.ChangeEvent<HTMLInputElement>) => {
    const file = e.target.files?.[0]
    if (!file) return
    const reader = new FileReader()
    reader.onload = () => { setOfxChoice(""); loadStatement(String(reader.result ?? ""), file.name) }
    reader.readAsText(file)
  }

  const totalBalance = accounts.reduce((s, a) => s + a.currentBalance, 0)

  return (
    <div>
      <div style={{ display: "flex", justifyContent: "space-between", alignItems: "center", marginBottom: 16 }}>
        <div>
          <h2 style={{ fontSize: 16, fontWeight: 700, color: "var(--hf-text)", margin: 0 }}>Bank Accounts</h2>
          <p style={{ fontSize: 12, color: "var(--hf-text-faint)", margin: "3px 0 0" }}>
            Total cash position: <strong style={{ color: totalBalance >= 0 ? "var(--hf-success-text-strong)" : "var(--hf-danger-text)" }}>{fmtR(totalBalance)}</strong>
          </p>
        </div>
        <div style={{ display: "flex", alignItems: "center", gap: 14 }}>
          <label style={{ fontSize: 12, color: "var(--hf-text-muted)", display: "flex", alignItems: "center", gap: 5 }}>
            <input type="checkbox" checked={showClosed} onChange={e => setShowClosed(e.target.checked)} />Show closed accounts
          </label>
          <button onClick={() => { setShowCreate(true); setError("") }}
            style={{ display: "flex", alignItems: "center", gap: 6, background: "var(--hf-primary)", color: "var(--hf-text-on-solid)",
              border: "none", borderRadius: 9, padding: "9px 16px", fontSize: 13, fontWeight: 600, cursor: "pointer" }}>
            <Plus size={14} /> Add Bank Account
          </button>
        </div>
      </div>
      {bankNotice && <div role="alert" style={{ marginBottom: 12, fontSize: 13, color: "var(--hf-danger-text)" }}>{bankNotice}</div>}

      {isLoading ? (
        <div style={{ padding: 60, textAlign: "center", color: "var(--hf-text-faint)" }}>Loading bank accounts...</div>
      ) : accounts.length === 0 ? (
        <div style={{ padding: 60, textAlign: "center", color: "var(--hf-text-faint)", background: "var(--hf-surface)",
          border: "1px solid var(--hf-border)", borderRadius: 12 }}>
          No bank accounts yet — add one to start tracking your cash position.
        </div>
      ) : (
        <div style={{ display: "grid", gridTemplateColumns: "repeat(auto-fill, minmax(300px, 1fr))", gap: 14 }}>
          {accounts.map(acc => (
            <div key={acc.id}
              style={{ background: "var(--hf-primary)", borderRadius: 14, padding: "20px 22px", cursor: "pointer",
                boxShadow: "0 2px 8px rgba(27,58,107,0.15)", opacity: acc.active ? 1 : 0.65 }}
              onClick={() => { setShowTx(acc); setTxSearch(""); setTxFrom(""); setTxTo(""); setTxState("ALL"); setTxPage(0) }}>
              <div style={{ display: "flex", justifyContent: "space-between", alignItems: "flex-start", marginBottom: 12 }}>
                <div>
                  <div style={{ fontSize: 11, color: "rgba(255,255,255,0.6)", marginBottom: 3 }}>
                    {acc.bankName} · {acc.accountType} · {acc.currency}
                  </div>
                  <div style={{ fontSize: 15, fontWeight: 700, color: "var(--hf-text-on-solid)" }}>{acc.accountName}</div>
                  <div style={{ fontSize: 12, color: "rgba(255,255,255,0.5)", marginTop: 2 }}>{acc.accountNumber}</div>
                </div>
                <span style={{ fontSize: 10, background: "rgba(255,255,255,0.15)", color: "rgba(255,255,255,0.8)",
                  padding: "3px 8px", borderRadius: 10 }}>{acc.accountType}</span>
              </div>
              <div style={{ fontSize: 24, fontWeight: 800, color: acc.currentBalance >= 0 ? "var(--hf-success-on-solid)" : "var(--hf-danger-on-solid)" }}>
                {fmtR(acc.currentBalance)}
              </div>
              <div style={{ fontSize: 11, color: "rgba(255,255,255,0.5)", marginTop: 4 }}>
                {acc.active ? "Current balance · click to view transactions" : "CLOSED · click to view transactions"}
              </div>
              {canManage && (
                <div style={{ display: "flex", gap: 8, marginTop: 12 }} onClick={e => e.stopPropagation()}>
                  {acc.active && (
                    <button onClick={() => { setEditBank(acc); setEditForm({ bankName: acc.bankName, accountName: acc.accountName, accountNumber: acc.accountNumber,
                      branchCode: acc.branchCode ?? "", accountType: acc.accountType }); setError("") }}
                      style={{ padding: "4px 10px", borderRadius: 7, border: "1px solid rgba(255,255,255,0.4)", background: "transparent", color: "var(--hf-text-on-solid)", fontSize: 11, fontWeight: 600, cursor: "pointer" }}>
                      Edit
                    </button>
                  )}
                  {acc.active ? (
                    <button onClick={() => { setBankNotice(""); closeBank.mutate(acc.id) }}
                      style={{ padding: "4px 10px", borderRadius: 7, border: "1px solid rgba(255,255,255,0.4)", background: "transparent", color: "var(--hf-text-on-solid)", fontSize: 11, fontWeight: 600, cursor: "pointer" }}>
                      Close account
                    </button>
                  ) : (
                    <button onClick={() => { setBankNotice(""); reopenBank.mutate(acc.id) }}
                      style={{ padding: "4px 10px", borderRadius: 7, border: "1px solid rgba(255,255,255,0.4)", background: "transparent", color: "var(--hf-text-on-solid)", fontSize: 11, fontWeight: 600, cursor: "pointer" }}>
                      Reopen
                    </button>
                  )}
                </div>
              )}
            </div>
          ))}
        </div>
      )}

      {/* Transaction panel */}
      {showTx && (
        <div style={{ position: "fixed", inset: 0, background: "rgba(15,23,42,0.5)", display: "flex",
          justifyContent: "flex-end", zIndex: 1000, backdropFilter: "blur(2px)" }}>
          <div style={{ background: "var(--hf-surface)", width: 560, height: "100%", overflowY: "auto",
            boxShadow: "-4px 0 24px rgba(0,0,0,0.12)" }}>
            <div style={{ background: "var(--hf-primary)", padding: "20px 24px", display: "flex",
              justifyContent: "space-between", alignItems: "center" }}>
              <div>
                <div style={{ fontSize: 16, fontWeight: 700, color: "var(--hf-text-on-solid)" }}>{showTx.accountName}</div>
                <div style={{ fontSize: 12, color: "rgba(255,255,255,0.6)" }}>{showTx.bankName} · {showTx.accountNumber}</div>
              </div>
              <button onClick={() => setShowTx(null)}
                style={{ background: "none", border: "none", cursor: "pointer", color: "rgba(255,255,255,0.7)" }}>
                <X size={20} />
              </button>
            </div>
            <div style={{ padding: 20, borderBottom: "1px solid var(--hf-border-subtle)", display: "flex",
              justifyContent: "space-between", alignItems: "center" }}>
              <div>
                <div style={{ fontSize: 11, color: "var(--hf-text-faint)" }}>Current Balance</div>
                <div style={{ fontSize: 22, fontWeight: 800, color: showTx.currentBalance >= 0 ? "var(--hf-success-text-strong)" : "var(--hf-danger-text)" }}>
                  {fmtR(showTx.currentBalance)}
                </div>
                <div style={{ fontSize: 11, color: "var(--hf-text-faint)", marginTop: 2, display: "flex", alignItems: "center", gap: 5 }}>
                  {showTx.lowBalanceThreshold != null ? (
                    <>Low-balance alert at {fmtR(showTx.lowBalanceThreshold)}</>
                  ) : (
                    <>No low-balance alert set</>
                  )}
                  <button onClick={() => { setShowThreshold(true); setThresholdInput(showTx.lowBalanceThreshold?.toString() ?? ""); setError("") }}
                    style={{ background: "none", border: "none", cursor: "pointer", color: "var(--hf-violet-text)",
                      fontSize: 11, fontWeight: 600, padding: 0, textDecoration: "underline" }}>
                    {showTx.lowBalanceThreshold != null ? "Change" : "Set alert"}
                  </button>
                </div>
              </div>
              <div style={{ display: "flex", gap: 8 }}>
                <button onClick={() => { setShowImport(true); setError(""); setImportResult(null) }}
                  style={{ display: "flex", alignItems: "center", gap: 5, background: "var(--hf-surface)", color: "var(--hf-primary-text)",
                    border: "1.5px solid var(--hf-primary)", borderRadius: 8, padding: "8px 14px", fontSize: 12, fontWeight: 600, cursor: "pointer" }}>
                  <Upload size={12} /> Import CSV
                </button>
                <button onClick={() => { setShowAddTx(true); setError("") }}
                  style={{ display: "flex", alignItems: "center", gap: 5, background: "var(--hf-accent)", color: "var(--hf-text-on-solid)",
                    border: "none", borderRadius: 8, padding: "8px 14px", fontSize: 12, fontWeight: 600, cursor: "pointer" }}>
                  <Plus size={12} /> Add Transaction
                </button>
              </div>
            </div>

            {showTx.lowBalanceThreshold != null && showTx.currentBalance < showTx.lowBalanceThreshold && (
              <div style={{ padding: "10px 20px", background: "var(--hf-danger-soft)", borderBottom: "1px solid var(--hf-danger-border)",
                display: "flex", alignItems: "center", gap: 8 }}>
                <BellRing size={13} style={{ color: 'var(--hf-danger-text)' }} />
                <span style={{ fontSize: 12, color: "var(--hf-danger-text)" }}>
                  <strong>Below threshold.</strong> A daily alert email will keep sending until the balance recovers or the threshold is changed.
                </span>
              </div>
            )}

            {showThreshold && (
              <div style={{ padding: 16, background: "var(--hf-violet-soft)", borderBottom: "1px solid var(--hf-violet-border)" }}>
                <label style={{ display: "block", fontSize: 11, fontWeight: 700, color: "var(--hf-text-secondary)", marginBottom: 5 }}>
                  Alert when balance drops below (leave blank to disable)
                </label>
                <input type="number" value={thresholdInput} onChange={e => setThresholdInput(e.target.value)}
                  placeholder="e.g. 10000" style={{ ...inp, marginBottom: 10 }} />
                {error && (
                  <div style={{ padding: "8px 10px", background: "var(--hf-danger-soft)", borderRadius: 7,
                    fontSize: 12, color: "var(--hf-danger-text)", marginBottom: 10 }}>{error}</div>
                )}
                <div style={{ display: "flex", gap: 8, justifyContent: "flex-end" }}>
                  <button onClick={() => setShowThreshold(false)}
                    style={{ padding: "7px 14px", border: "1px solid var(--hf-border)", borderRadius: 7,
                      background: "var(--hf-surface)", fontSize: 12, cursor: "pointer", color: "var(--hf-text-secondary)" }}>Cancel</button>
                  <button disabled={setThreshold.isPending}
                    onClick={() => setThreshold.mutate()}
                    style={{ padding: "7px 14px", border: "none", borderRadius: 7, fontSize: 12, fontWeight: 600,
                      background: "var(--hf-violet)", color: "var(--hf-text-on-solid)", cursor: "pointer" }}>
                    {setThreshold.isPending ? "Saving..." : "Save"}
                  </button>
                </div>
              </div>
            )}

            {!showTx.accountId && (
              <div style={{ padding: "12px 20px", background: "var(--hf-warning-soft-strong)", borderBottom: "1px solid var(--hf-warning-border)",
                display: "flex", justifyContent: "space-between", alignItems: "center" }}>
                <div style={{ fontSize: 12, color: "var(--hf-warning-text-deep)" }}>
                  <strong>Not linked to the Chart of Accounts.</strong> Reconciliation can't search for matching
                  journal entries until this is linked to the GL account it represents.
                </div>
                <button onClick={() => { setShowLinkAccount(true); setError("") }}
                  style={{ padding: "6px 12px", border: "1.5px solid var(--hf-warning-text-deep)", borderRadius: 7,
                    background: "var(--hf-surface)", fontSize: 11, fontWeight: 700, color: "var(--hf-warning-text-deep)", cursor: "pointer",
                    whiteSpace: "nowrap" as const, marginLeft: 12 }}>
                  Link now
                </button>
              </div>
            )}

            {showLinkAccount && (
              <div style={{ padding: 16, background: "var(--hf-warning-soft)", borderBottom: "1px solid var(--hf-warning-border)" }}>
                <label style={{ display: "block", fontSize: 11, fontWeight: 700, color: "var(--hf-text-secondary)", marginBottom: 5 }}>
                  Which Chart of Accounts entry is this bank account? *
                </label>
                <select value={linkAccountId} onChange={e => setLinkAccountId(e.target.value)} style={{ ...inp, marginBottom: 10 }}>
                  <option value="">Select an account...</option>
                  {coaAccounts.map(a => (
                    <option key={a.id} value={a.id}>{a.accountCode} — {a.accountName}</option>
                  ))}
                </select>
                {error && (
                  <div style={{ padding: "8px 10px", background: "var(--hf-danger-soft)", borderRadius: 7,
                    fontSize: 12, color: "var(--hf-danger-text)", marginBottom: 10 }}>{error}</div>
                )}
                <div style={{ display: "flex", gap: 8, justifyContent: "flex-end" }}>
                  <button onClick={() => { setShowLinkAccount(false); setLinkAccountId("") }}
                    style={{ padding: "7px 14px", border: "1px solid var(--hf-border)", borderRadius: 7,
                      background: "var(--hf-surface)", fontSize: 12, cursor: "pointer", color: "var(--hf-text-secondary)" }}>Cancel</button>
                  <button disabled={!linkAccountId || linkAccount.isPending}
                    onClick={() => linkAccount.mutate()}
                    style={{ padding: "7px 14px", border: "none", borderRadius: 7, fontSize: 12, fontWeight: 600,
                      background: "var(--hf-warning-text-deep)", color: "var(--hf-text-on-solid)", cursor: "pointer", opacity: !linkAccountId ? 0.5 : 1 }}>
                    {linkAccount.isPending ? "Linking..." : "Link account"}
                  </button>
                </div>
              </div>
            )}


            {showImport && (
              <div style={{ padding: 16, background: "var(--hf-info-soft)", borderBottom: "1px solid var(--hf-border)" }}>
                <div style={{ fontSize: 13, fontWeight: 700, color: "var(--hf-text)", marginBottom: 6 }}>Import bank statement (CSV)</div>
                <div style={{ fontSize: 11, color: "var(--hf-text-muted)", marginBottom: 12 }}>
                  Choose your bank's own statement export (CSV, OFX/QFX or QIF). The columns are recognised by their headers: a single signed Amount, or separate
                  Money out and Money in columns. Lines that cannot be read are left out and listed, never guessed. Duplicate rows are skipped automatically.
                  If the file has the bank's Balance after each line, the import checks it against the books.
                </div>
                {!importResult ? (
                  <>
                    <input type="file" accept=".csv,.ofx,.qfx,.qif,text/csv" onChange={handleImportFile}
                      style={{ fontSize: 12, marginBottom: 12 }} />
                    {ofxAccounts.length > 1 && (
                      <label style={{ display: "block", marginBottom: 8, fontSize: 12, color: "var(--hf-text-secondary)" }}>
                        Account in this file
                        <select aria-label="Account in this file" value={ofxChoice}
                          onChange={e => { setOfxChoice(e.target.value); loadStatement(importText, importFileName, e.target.value) }}
                          style={{ marginLeft: 8, fontSize: 12 }}>
                          <option value="" disabled>Choose an account…</option>
                          {ofxAccounts.map(a => <option key={a.id} value={a.id}>{a.id ? `Account ${a.id}` : "Unnamed account"} ({a.count} line{a.count === 1 ? "" : "s"})</option>)}
                        </select>
                      </label>
                    )}
                    {importNotes.map((n, i) => (
                      <div key={i} role="note" style={{ marginBottom: 8, fontSize: 12, color: "var(--hf-warning-text-deep)" }}>{n}</div>
                    ))}
                    {importMap && (
                      <div style={{ marginBottom: 12 }}>
                        <div style={{ fontSize: 11, color: "var(--hf-text-muted)", marginBottom: 6 }}>
                          Which column is which? Most banks' files are recognised by their headers; correct any that are not.
                        </div>
                        <div style={{ display: "grid", gridTemplateColumns: "repeat(2, 1fr)", gap: 8 }}>
                          {FIELDS.map(f => (
                            <label key={f.key} style={{ fontSize: 11, color: "var(--hf-text-secondary)" }}>
                              {f.label}
                              <select value={importMap[f.key]} aria-label={f.label}
                                onChange={e => setImportMap({ ...importMap, [f.key]: Number(e.target.value) })}
                                style={{ ...inp, width: "100%", marginTop: 3 }}>
                                <option value={-1}>{f.optional ? "— none —" : "Choose…"}</option>
                                {(importTable[0] ?? []).map((h, i) => <option key={i} value={i}>{h || `Column ${i + 1}`}</option>)}
                              </select>
                            </label>
                          ))}
                        </div>
                        {mapProblem && <div role="alert" style={{ marginTop: 8, fontSize: 12, color: "var(--hf-danger-text)" }}>{mapProblem}</div>}
                        {prepared && (
                          <div style={{ marginTop: 10, fontSize: 12 }}>
                            <div style={{ fontWeight: 600, color: "var(--hf-text)", marginBottom: 4 }}>
                              {prepared.rows.length} line{prepared.rows.length === 1 ? "" : "s"} ready to import
                              {prepared.problems.length > 0 && <span style={{ color: "var(--hf-warning-text-deep)" }}> · {prepared.problems.length} left out</span>}
                            </div>
                            {prepared.rows.slice(0, 5).map((r, i) => (
                              <div key={i} style={{ display: "flex", gap: 10, color: "var(--hf-text-secondary)" }}>
                                <span style={{ minWidth: 80 }}>{r[0]}</span><span style={{ flex: 1 }}>{r[1]}</span><span style={{ fontWeight: 600 }}>{r[3]}</span>
                              </div>
                            ))}
                            {prepared.problems.slice(0, 5).map((p, i) => <div key={i} style={{ color: "var(--hf-warning-text-deep)" }}>{p}</div>)}
                            {prepared.problems.length > 5 && <div style={{ color: "var(--hf-warning-text-deep)" }}>and {prepared.problems.length - 5} more left out</div>}
                          </div>
                        )}
                      </div>
                    )}
                    {error && (
                      <div style={{ padding: "8px 10px", background: "var(--hf-danger-soft)", borderRadius: 7,
                        fontSize: 12, color: "var(--hf-danger-text)", marginBottom: 10 }}>{error}</div>
                    )}
                    <div style={{ display: "flex", gap: 8, justifyContent: "flex-end" }}>
                      <button onClick={() => { setShowImport(false); setImportFileName(""); setImportTable([]); setImportMap(null); setImportNotes([]); setOfxAccounts([]); setOfxChoice("") }}
                        style={{ padding: "7px 14px", border: "1px solid var(--hf-border)", borderRadius: 7,
                          background: "var(--hf-surface)", fontSize: 12, cursor: "pointer", color: "var(--hf-text-secondary)" }}>Cancel</button>
                      <button disabled={!prepared || prepared.rows.length === 0 || importTx.isPending}
                        onClick={() => importTx.mutate()}
                        style={{ padding: "7px 14px", border: "none", borderRadius: 7, fontSize: 12, fontWeight: 600,
                          background: "var(--hf-primary)", color: "var(--hf-text-on-solid)", cursor: "pointer",
                          opacity: !prepared || prepared.rows.length === 0 ? 0.5 : 1 }}>
                        {importTx.isPending ? "Importing..." : `Import ${importFileName || "file"}`}
                      </button>
                    </div>
                  </>
                ) : (
                  <>
                    <div style={{ display: "flex", gap: 10, marginBottom: 12 }}>
                      <div style={{ flex: 1, background: "var(--hf-success-soft)", borderRadius: 8, padding: "10px 12px" }}>
                        <div style={{ fontSize: 18, fontWeight: 800, color: "var(--hf-success-text-strong)" }}>{importResult.imported}</div>
                        <div style={{ fontSize: 10, color: "var(--hf-success-text-strong)" }}>Imported</div>
                      </div>
                      <div style={{ flex: 1, background: "var(--hf-warning-soft)", borderRadius: 8, padding: "10px 12px" }}>
                        <div style={{ fontSize: 18, fontWeight: 800, color: "var(--hf-warning-text-deep)" }}>{importResult.skippedDuplicates}</div>
                        <div style={{ fontSize: 10, color: "var(--hf-warning-text-deep)" }}>Skipped (duplicate)</div>
                      </div>
                      <div style={{ flex: 1, background: importResult.failed > 0 ? "var(--hf-danger-soft)" : "var(--hf-surface-muted)", borderRadius: 8, padding: "10px 12px" }}>
                        <div style={{ fontSize: 18, fontWeight: 800, color: importResult.failed > 0 ? "var(--hf-danger-text)" : "var(--hf-text-faint)" }}>{importResult.failed}</div>
                        <div style={{ fontSize: 10, color: importResult.failed > 0 ? "var(--hf-danger-text)" : "var(--hf-text-faint)" }}>Failed</div>
                      </div>
                    </div>
                    {(importResult.warnings ?? []).length > 0 && (
                      <div role="status" aria-label="Import warnings" style={{ maxHeight: 120, overflowY: "auto", background: "var(--hf-warning-soft)", borderRadius: 7,
                        padding: "8px 10px", marginBottom: 12 }}>
                        <div style={{ fontSize: 11, fontWeight: 700, color: "var(--hf-warning-text-deep)", marginBottom: 2 }}>
                          The statement's balances do not all agree, with the books or with each other. A line may be missing, doubled or wrong, the file may overlap an earlier import, or the opening balance is not the bank's. The lines were imported anyway.
                        </div>
                        {(importResult.warnings ?? []).map((w, i) => (
                          <div key={i} style={{ fontSize: 11, color: "var(--hf-warning-text-deep)" }}>{w}</div>
                        ))}
                      </div>
                    )}
                    {importResult.errors.length > 0 && (
                      <div style={{ maxHeight: 100, overflowY: "auto", background: "var(--hf-danger-soft)", borderRadius: 7,
                        padding: "8px 10px", marginBottom: 12 }}>
                        {importResult.errors.map((e, i) => (
                          <div key={i} style={{ fontSize: 11, color: "var(--hf-danger-text)" }}>{e}</div>
                        ))}
                      </div>
                    )}
                    <div style={{ display: "flex", justifyContent: "flex-end" }}>
                      <button onClick={() => { setShowImport(false); setImportResult(null) }}
                        style={{ padding: "7px 14px", border: "none", borderRadius: 7, fontSize: 12, fontWeight: 600,
                          background: "var(--hf-primary)", color: "var(--hf-text-on-solid)", cursor: "pointer" }}>Done</button>
                    </div>
                  </>
                )}
              </div>
            )}

            {showAddTx && (
              <div style={{ padding: 16, background: "var(--hf-surface-muted)", borderBottom: "1px solid var(--hf-border)" }}>
                <div style={{ fontSize: 13, fontWeight: 700, color: "var(--hf-text)", marginBottom: 12 }}>New Transaction</div>
                <div style={{ display: "grid", gridTemplateColumns: "1fr 1fr", gap: 10, marginBottom: 10 }}>
                  <div>
                    <label style={{ display: "block", fontSize: 11, fontWeight: 700, color: "var(--hf-text-secondary)", marginBottom: 4 }}>Date</label>
                    <input type="date" value={txForm.transactionDate}
                      onChange={e => setTxForm(p => ({ ...p, transactionDate: e.target.value }))} style={inp} />
                  </div>
                  <div>
                    <label style={{ display: "block", fontSize: 11, fontWeight: 700, color: "var(--hf-text-secondary)", marginBottom: 4 }}>Type</label>
                    <select value={txForm.transactionType}
                      onChange={e => setTxForm(p => ({ ...p, transactionType: e.target.value }))}
                      style={{ ...inp }}>
                      <option value="CREDIT">CREDIT (Money In)</option>
                      <option value="DEBIT">DEBIT (Money Out)</option>
                    </select>
                  </div>
                </div>
                <div style={{ marginBottom: 10 }}>
                  <label style={{ display: "block", fontSize: 11, fontWeight: 700, color: "var(--hf-text-secondary)", marginBottom: 4 }}>Description *</label>
                  <input value={txForm.description} onChange={e => setTxForm(p => ({ ...p, description: e.target.value }))}
                    placeholder="e.g. Client payment — INV-001" style={inp} />
                </div>
                <div style={{ display: "grid", gridTemplateColumns: "1fr 1fr", gap: 10, marginBottom: 12 }}>
                  <div>
                    <label style={{ display: "block", fontSize: 11, fontWeight: 700, color: "var(--hf-text-secondary)", marginBottom: 4 }}>Amount (R) *</label>
                    <input type="number" value={txForm.amount}
                      onChange={e => setTxForm(p => ({ ...p, amount: e.target.value }))}
                      placeholder="0.00" style={inp} />
                  </div>
                  <div>
                    <label style={{ display: "block", fontSize: 11, fontWeight: 700, color: "var(--hf-text-secondary)", marginBottom: 4 }}>Reference</label>
                    <input value={txForm.reference} onChange={e => setTxForm(p => ({ ...p, reference: e.target.value }))}
                      placeholder="e.g. EFT-001" style={inp} />
                  </div>
                </div>
                {error && (
                  <div style={{ padding: "8px 10px", background: "var(--hf-danger-soft)", borderRadius: 7,
                    fontSize: 12, color: "var(--hf-danger-text)", marginBottom: 10 }}>{error}</div>
                )}
                <div style={{ display: "flex", gap: 8, justifyContent: "flex-end" }}>
                  <button onClick={() => setShowAddTx(false)}
                    style={{ padding: "7px 14px", border: "1px solid var(--hf-border)", borderRadius: 7,
                      background: "var(--hf-surface)", fontSize: 12, cursor: "pointer", color: "var(--hf-text-secondary)" }}>Cancel</button>
                  <button disabled={addTx.isPending || !txForm.description || !txForm.amount}
                    onClick={() => addTx.mutate()}
                    style={{ padding: "7px 14px", border: "none", borderRadius: 7, fontSize: 12, fontWeight: 600,
                      background: "var(--hf-accent)", color: "var(--hf-text-on-solid)", cursor: "pointer" }}>
                    {addTx.isPending ? "Saving..." : "Record Transaction"}
                  </button>
                </div>
              </div>
            )}

            <div style={{ padding: "0 20px" }}>
              <FilterBar q={txSearch} from={txFrom} to={txTo} searchPlaceholder="Search description, reference or amount"
                onChange={p => {
                  if (p.q !== undefined) setTxSearch(p.q)
                  if (p.from !== undefined) setTxFrom(p.from)
                  if (p.to !== undefined) setTxTo(p.to)
                  setTxPage(0)
                }}
                onClear={() => { setTxSearch(""); setTxFrom(""); setTxTo(""); setTxState("ALL"); setTxPage(0) }}
                active={anyFilter([txSearch, txFrom, txTo, txState])}>
                <select aria-label="Reconciled" value={txState} onChange={e => { setTxState(e.target.value); setTxPage(0) }}
                  style={{ padding: "7px 10px", border: "1.5px solid var(--hf-border)", borderRadius: 8, fontSize: 12, background: "var(--hf-surface)", color: "var(--hf-text)" }}>
                  <option value="ALL">All lines</option>
                  <option value="UNRECONCILED">Not matched yet</option>
                  <option value="RECONCILED">Matched</option>
                </select>
              </FilterBar>
              {lineNotice && (
                <div role="status" style={{ background: "var(--hf-success-soft)", border: "1px solid var(--hf-success-border-subtle)", borderRadius: 8,
                  padding: "8px 12px", fontSize: 12, color: "var(--hf-success-text-strong)", margin: "10px 0" }}>{lineNotice}</div>
              )}
              {lineError && (
                <div role="alert" style={{ background: "var(--hf-danger-soft)", border: "1px solid var(--hf-danger-border)", borderRadius: 8,
                  padding: "8px 12px", fontSize: 12, color: "var(--hf-danger-text)", margin: "10px 0" }}>{lineError}</div>
              )}
              {!txData || txData.length === 0 ? (
                <div style={{ padding: 40, textAlign: "center", color: "var(--hf-text-faint)", fontSize: 13 }}>
                  {anyFilter([txSearch, txFrom, txTo, txState]) ? "No transactions match these filters" : "No transactions yet"}
                </div>
              ) : txData.map((tx, i) => (
                <div key={tx.id} style={{ padding: "14px 0", borderBottom: i < txData.length - 1 ? "1px solid var(--hf-border-subtle)" : "none",
                  display: "flex", justifyContent: "space-between", alignItems: "center" }}>
                  <div style={{ display: "flex", alignItems: "center", gap: 10 }}>
                    <div style={{ width: 32, height: 32, borderRadius: "50%", display: "flex", alignItems: "center",
                      justifyContent: "center",
                      background: tx.transactionType === "CREDIT" ? "var(--hf-success-soft)" : "var(--hf-danger-soft)" }}>
                      {tx.transactionType === "CREDIT"
                        ? <TrendingUp size={14} style={{ color: 'var(--hf-success-text-strong)' }} />
                        : <TrendingDown size={14} style={{ color: 'var(--hf-danger-text)' }} />}
                    </div>
                    <div>
                      <div style={{ fontSize: 13, fontWeight: 600, color: "var(--hf-text)" }}>{tx.description}</div>
                      <div style={{ fontSize: 11, color: "var(--hf-text-faint)" }}>
                        {fmtDt(tx.transactionDate)}{tx.reference ? ` · ${tx.reference}` : ""}
                      </div>
                    </div>
                  </div>
                  <div style={{ display: "flex", alignItems: "center", gap: 12 }}>
                    <div style={{ textAlign: "right" }}>
                      <div style={{ fontSize: 14, fontWeight: 700,
                        color: tx.transactionType === "CREDIT" ? "var(--hf-success-text-strong)" : "var(--hf-danger-text)" }}>
                        {tx.transactionType === "CREDIT" ? "+" : "-"}{fmtR(tx.amount)}
                      </div>
                      <div style={{ fontSize: 11, color: "var(--hf-text-faint)" }}>Balance: {fmtR(tx.balanceAfter)}</div>
                    </div>
                    {tx.reconciled ? (
                      <span title="Reconciled" style={{ display: "flex", alignItems: "center", gap: 4,
                        fontSize: 11, fontWeight: 600, color: "var(--hf-success-text-strong)", background: "var(--hf-success-soft)",
                        padding: "4px 8px", borderRadius: 20 }}>
                        <CheckCircle size={11} /> Reconciled
                      </span>
                    ) : (
                      <button onClick={() => { setReconcileTx(tx); setReconcileMode("match"); setError("") }}
                        style={{ display: "flex", alignItems: "center", gap: 4, fontSize: 11, fontWeight: 600,
                          color: "var(--hf-violet-text)", background: "var(--hf-violet-soft)", border: "1px solid var(--hf-violet-border)",
                          padding: "4px 10px", borderRadius: 20, cursor: "pointer" }}>
                        <Link2 size={11} /> Reconcile
                      </button>
                    )}
                    {canManage && canUnmatch({ reconciled: tx.reconciled, reconcileKind: tx.reconcileKind ?? null }) && (
                      <button aria-label={`Un-match ${tx.description}`} title="Un-match: undo the match to the journal line"
                        disabled={unmatchTx.isPending} onClick={() => { setLineError(""); unmatchTx.mutate(tx.id) }}
                        style={{ display: "flex", alignItems: "center", gap: 4, fontSize: 11, fontWeight: 600,
                          color: "var(--hf-text-muted)", background: "var(--hf-surface-sunken)", border: "1px solid var(--hf-border)",
                          padding: "4px 10px", borderRadius: 20, cursor: "pointer" }}>
                        <Undo2 size={11} /> Un-match
                      </button>
                    )}
                    {canManage && canUndoBooking({ reconciled: tx.reconciled, reconcileKind: tx.reconcileKind ?? null }) && (
                      <button aria-label={`Undo booking ${tx.description}`}
                        title="Undo booking: reverse the journal that was created for this line, then free the line"
                        disabled={undoTx.isPending} onClick={() => { setLineError(""); setLineNotice(""); undoTx.mutate(tx.id) }}
                        style={{ display: "flex", alignItems: "center", gap: 4, fontSize: 11, fontWeight: 600,
                          color: "var(--hf-text-muted)", background: "var(--hf-surface-sunken)", border: "1px solid var(--hf-border)",
                          padding: "4px 10px", borderRadius: 20, cursor: "pointer" }}>
                        <Undo2 size={11} /> Undo booking
                      </button>
                    )}
                    {canManage && canDelete({ reconciled: tx.reconciled, reconcileKind: tx.reconcileKind ?? null }) && (
                      confirmDeleteId === tx.id ? (
                        <span style={{ display: "flex", alignItems: "center", gap: 6, fontSize: 11 }}>
                          <span style={{ color: "var(--hf-danger-text)", fontWeight: 600 }}>Delete this line?</span>
                          <button disabled={deleteTx.isPending} onClick={() => deleteTx.mutate(tx.id)}
                            style={{ fontSize: 11, fontWeight: 700, color: "var(--hf-text-on-solid)", background: "var(--hf-danger-text)",
                              border: "none", padding: "4px 10px", borderRadius: 20, cursor: "pointer" }}>
                            {deleteTx.isPending ? "Deleting…" : "Yes, delete"}
                          </button>
                          <button onClick={() => setConfirmDeleteId(null)}
                            style={{ fontSize: 11, fontWeight: 600, color: "var(--hf-text-muted)", background: "none",
                              border: "1px solid var(--hf-border)", padding: "4px 10px", borderRadius: 20, cursor: "pointer" }}>Keep</button>
                        </span>
                      ) : (
                        <button aria-label={`Delete ${tx.description}`} title="Delete a wrongly imported line"
                          onClick={() => { setLineError(""); setConfirmDeleteId(tx.id) }}
                          style={{ display: "flex", alignItems: "center", background: "none", color: "var(--hf-text-faint)",
                            border: "1px solid var(--hf-border)", padding: "5px 7px", borderRadius: 20, cursor: "pointer" }}>
                          <Trash2 size={12} />
                        </button>
                      )
                    )}
                  </div>
                </div>
              ))}
              <Pager page={txPage} size={PAGE_SIZE} total={txPageData?.totalElements ?? 0} onPage={setTxPage} />
            </div>
          </div>
        </div>
      )}

      {/* Reconcile Modal */}
      {reconcileTx && showTx && (
        <div style={{ position: "fixed", inset: 0, background: "rgba(15,23,42,0.55)", display: "flex",
          alignItems: "center", justifyContent: "center", zIndex: 1100, backdropFilter: "blur(2px)" }}>
          <div style={{ background: "var(--hf-surface)", borderRadius: 16, padding: 24, width: 520, maxHeight: "80vh",
            overflowY: "auto" as const, boxShadow: "0 20px 60px rgba(0,0,0,0.25)" }}>
            <div style={{ display: "flex", justifyContent: "space-between", alignItems: "flex-start", marginBottom: 16 }}>
              <div>
                <h3 style={{ margin: 0, fontSize: 15, fontWeight: 700 }}>Reconcile transaction</h3>
                <p style={{ margin: "3px 0 0", fontSize: 12, color: "var(--hf-text-faint)" }}>
                  {reconcileTx.description} · {fmtDt(reconcileTx.transactionDate)} ·{" "}
                  <strong style={{ color: reconcileTx.transactionType === "CREDIT" ? "var(--hf-success-text-strong)" : "var(--hf-danger-text)" }}>
                    {reconcileTx.transactionType === "CREDIT" ? "+" : "-"}{fmtR(reconcileTx.amount)}
                  </strong>
                </p>
              </div>
              <button onClick={() => setReconcileTx(null)}
                style={{ background: "none", border: "none", cursor: "pointer", color: "var(--hf-text-faint)" }}><X size={18} /></button>
            </div>

            <div style={{ display: "flex", gap: 6, marginBottom: 16 }}>
              <button onClick={() => setReconcileMode("match")}
                style={{ flex: 1, padding: "8px 12px", borderRadius: 8, border: "none", fontSize: 12, fontWeight: 600, cursor: "pointer",
                  background: reconcileMode === "match" ? "var(--hf-violet)" : "var(--hf-surface-sunken)",
                  color: reconcileMode === "match" ? "var(--hf-text-on-solid)" : "var(--hf-text-muted)" }}>
                <Link2 size={12} style={{ marginRight: 5, verticalAlign: -2 }} />Match existing
              </button>
              <button onClick={() => setReconcileMode("new")}
                style={{ flex: 1, padding: "8px 12px", borderRadius: 8, border: "none", fontSize: 12, fontWeight: 600, cursor: "pointer",
                  background: reconcileMode === "new" ? "var(--hf-violet)" : "var(--hf-surface-sunken)",
                  color: reconcileMode === "new" ? "var(--hf-text-on-solid)" : "var(--hf-text-muted)" }}>
                <FilePlus2 size={12} style={{ marginRight: 5, verticalAlign: -2 }} />Create new journal
              </button>
            </div>

            {error && (
              <div style={{ padding: "8px 10px", background: "var(--hf-danger-soft)", borderRadius: 7,
                fontSize: 12, color: "var(--hf-danger-text)", marginBottom: 12 }}>{error}</div>
            )}

            {reconcileMode === "match" ? (
              candidatesLoading ? (
                <div style={{ padding: 30, textAlign: "center", color: "var(--hf-text-faint)", fontSize: 13 }}>Searching for matching journal entries...</div>
              ) : candidatesError ? (
                <div style={{ padding: 20, background: "var(--hf-danger-soft)", border: "1px solid var(--hf-danger-border)", borderRadius: 9, textAlign: "center" as const }}>
                  <div style={{ fontSize: 13, color: "var(--hf-danger-text)", fontWeight: 600, marginBottom: 4 }}>Couldn't search for matches</div>
                  <div style={{ fontSize: 12, color: "var(--hf-danger-text-strong)" }}>
                    {(candidatesErrorObj as any)?.response?.data?.message ?? "This bank account may not be linked to the Chart of Accounts yet — close this and use \"Link now\" first."}
                  </div>
                </div>
              ) : matchCandidates.length === 0 ? (
                <div style={{ padding: 30, textAlign: "center", color: "var(--hf-text-faint)", fontSize: 13 }}>
                  No matching journal lines found within 30 days.<br />Try "Create new journal" instead.
                </div>
              ) : (
                <div style={{ display: "flex", flexDirection: "column" as const, gap: 8 }}>
                  {matchCandidates.map(c => (
                    <div key={c.journalLineId}
                      style={{ display: "flex", justifyContent: "space-between", alignItems: "center",
                        padding: "10px 12px", border: `1.5px solid ${c.exactMatch ? "var(--hf-success-border)" : "var(--hf-border)"}`,
                        background: c.exactMatch ? "var(--hf-success-soft)" : "var(--hf-surface)", borderRadius: 9 }}>
                      <div>
                        <div style={{ fontSize: 12, fontWeight: 700, color: "var(--hf-text)", display: "flex", alignItems: "center", gap: 6 }}>
                          {c.journalEntryNumber}
                          {c.exactMatch && <span style={{ fontSize: 9, fontWeight: 700, color: "var(--hf-success-text-strong)", background: "var(--hf-success-soft-strong)", padding: "1px 6px", borderRadius: 10 }}>EXACT MATCH</span>}
                        </div>
                        <div style={{ fontSize: 11, color: "var(--hf-text-muted)" }}>{c.description}</div>
                        <div style={{ fontSize: 11, color: "var(--hf-text-faint)" }}>{fmtDt(c.entryDate)} · {fmtR(c.amount)}</div>
                      </div>
                      <button disabled={reconcileExisting.isPending}
                        onClick={() => reconcileExisting.mutate(c.journalLineId)}
                        style={{ padding: "6px 12px", border: "none", borderRadius: 7, fontSize: 11, fontWeight: 600,
                          background: "var(--hf-success-solid-strong)", color: "var(--hf-text-on-solid)", cursor: "pointer" }}>
                        Link
                      </button>
                    </div>
                  ))}
                </div>
              )
            ) : (
              <div>
                <div style={{ fontSize: 12, color: "var(--hf-text-muted)", marginBottom: 12 }}>
                  No existing journal explains this transaction? Categorize it directly — the bank's own account
                  is filled in automatically on the correct side.
                </div>
                <label style={{ display: "block", fontSize: 11, fontWeight: 700, color: "var(--hf-text-secondary)", marginBottom: 5 }}>
                  Other account (the {reconcileTx.transactionType === "CREDIT" ? "income" : "expense"} this represents) *
                </label>
                <select value={newJournalAccountId} onChange={e => setNewJournalAccountId(e.target.value)} style={{ ...inp, marginBottom: 12 }}>
                  <option value="">Select an account...</option>
                  {coaAccounts.map(a => (
                    <option key={a.id} value={a.id}>{a.accountCode} — {a.accountName}</option>
                  ))}
                </select>
                <label style={{ display: "block", fontSize: 11, fontWeight: 700, color: "var(--hf-text-secondary)", marginBottom: 5 }}>
                  Description (optional — defaults to the transaction's own description)
                </label>
                <input value={newJournalDescription} onChange={e => setNewJournalDescription(e.target.value)}
                  placeholder={reconcileTx.description} style={{ ...inp, marginBottom: 16 }} />
                <div style={{ display: "flex", justifyContent: "flex-end" }}>
                  <button disabled={!newJournalAccountId || reconcileNew.isPending}
                    onClick={() => reconcileNew.mutate()}
                    style={{ padding: "8px 16px", border: "none", borderRadius: 8, fontSize: 12, fontWeight: 700,
                      background: "var(--hf-success-solid-strong)", color: "var(--hf-text-on-solid)", cursor: "pointer", opacity: !newJournalAccountId ? 0.5 : 1 }}>
                    {reconcileNew.isPending ? "Creating..." : "Create journal & reconcile"}
                  </button>
                </div>
              </div>
            )}
          </div>
        </div>
      )}

      {/* Create Bank Account Modal */}
      {showCreate && (
        <div style={{ position: "fixed", inset: 0, background: "rgba(15,23,42,0.5)", display: "flex",
          alignItems: "center", justifyContent: "center", zIndex: 1000, backdropFilter: "blur(2px)" }}>
          <div style={{ background: "var(--hf-surface)", borderRadius: 16, padding: 28, width: 440, boxShadow: "0 20px 60px rgba(0,0,0,0.2)" }}>
            <div style={{ display: "flex", justifyContent: "space-between", alignItems: "center", marginBottom: 20 }}>
              <h3 style={{ margin: 0, fontSize: 16, fontWeight: 700 }}>Add Bank Account</h3>
              <button onClick={() => setShowCreate(false)}
                style={{ background: "none", border: "none", cursor: "pointer", color: "var(--hf-text-faint)" }}><X size={18} /></button>
            </div>
            <div style={{ display: "flex", flexDirection: "column", gap: 12 }}>
              {[
                { label: "Bank Name *", key: "bankName", placeholder: "e.g. First National Bank" },
                { label: "Account Name *", key: "accountName", placeholder: "e.g. Business Current Account" },
                { label: "Account Number *", key: "accountNumber", placeholder: "e.g. 62012345678" },
                { label: "Branch Code", key: "branchCode", placeholder: "e.g. 250655" },
              ].map(f => (
                <div key={f.key}>
                  <label style={{ display: "block", fontSize: 12, fontWeight: 700, color: "var(--hf-text-secondary)", marginBottom: 5 }}>{f.label}</label>
                  <input value={(bankForm as any)[f.key]} placeholder={f.placeholder}
                    onChange={e => setBankForm(p => ({ ...p, [f.key]: e.target.value }))} style={inp} />
                </div>
              ))}
              <div>
                <label style={{ display: "block", fontSize: 12, fontWeight: 700, color: "var(--hf-text-secondary)", marginBottom: 5 }}>Account Type</label>
                <select value={bankForm.accountType} onChange={e => setBankForm(p => ({ ...p, accountType: e.target.value }))} style={inp}>
                  <option value="CURRENT">Current / Cheque</option>
                  <option value="SAVINGS">Savings</option>
                  <option value="CREDIT">Credit</option>
                </select>
              </div>
            </div>
            {error && (
              <div style={{ padding: "8px 12px", background: "var(--hf-danger-soft)", border: "1px solid var(--hf-danger-border)",
                borderRadius: 8, fontSize: 12, color: "var(--hf-danger-text)", marginTop: 12 }}>{error}</div>
            )}
            <div style={{ display: "flex", gap: 10, justifyContent: "flex-end", marginTop: 20 }}>
              <button onClick={() => setShowCreate(false)}
                style={{ padding: "9px 18px", border: "1px solid var(--hf-border)", borderRadius: 9, background: "var(--hf-surface)", fontSize: 13, cursor: "pointer", color: "var(--hf-text-secondary)" }}>Cancel</button>
              <button disabled={createAccount.isPending || !bankForm.bankName || !bankForm.accountName || !bankForm.accountNumber}
                onClick={() => createAccount.mutate()}
                style={{ padding: "9px 20px", border: "none", borderRadius: 9, fontSize: 13, fontWeight: 700,
                  background: "var(--hf-primary)", color: "var(--hf-text-on-solid)", cursor: "pointer" }}>
                {createAccount.isPending ? "Adding..." : "Add Account"}
              </button>
            </div>
          </div>
        </div>
      )}

      {editBank && (
        <div style={{ position: "fixed", inset: 0, background: "rgba(15,23,42,0.5)", display: "flex", alignItems: "center", justifyContent: "center", zIndex: 1000 }}>
          <div role="dialog" aria-label="Edit bank account" style={{ background: "var(--hf-surface)", borderRadius: 16, padding: 28, width: 440, boxShadow: "0 20px 60px rgba(0,0,0,0.2)" }}>
            <h3 style={{ margin: "0 0 16px", fontSize: 16, fontWeight: 700 }}>Edit bank account</h3>
            {([["Bank", "bankName"], ["Account name", "accountName"], ["Account number", "accountNumber"], ["Branch code", "branchCode"]] as const).map(([label, key]) => (
              <label key={key} style={{ display: "block", fontSize: 11, fontWeight: 700, color: "var(--hf-text-secondary)", marginBottom: 10 }}>
                {label}
                <input value={editForm[key]} onChange={e => setEditForm(p => ({ ...p, [key]: e.target.value }))} style={{ ...inp, width: "100%", marginTop: 4 }} />
              </label>
            ))}
            <label style={{ display: "block", fontSize: 11, fontWeight: 700, color: "var(--hf-text-secondary)", marginBottom: 10 }}>
              Type
              <select value={editForm.accountType} onChange={e => setEditForm(p => ({ ...p, accountType: e.target.value }))} style={{ ...inp, width: "100%", marginTop: 4 }}>
                <option value="CURRENT">Current / Cheque</option>
                <option value="SAVINGS">Savings</option>
                <option value="CREDIT">Credit</option>
              </select>
            </label>
            {error && <div role="alert" style={{ fontSize: 12, color: "var(--hf-danger-text)", marginBottom: 10 }}>{error}</div>}
            <div style={{ display: "flex", gap: 8, justifyContent: "flex-end" }}>
              <button onClick={() => setEditBank(null)} style={{ padding: "8px 14px", border: "1px solid var(--hf-border)", borderRadius: 8, background: "var(--hf-surface)", fontSize: 13, cursor: "pointer" }}>Cancel</button>
              <button onClick={() => updateBank.mutate()} disabled={updateBank.isPending}
                style={{ padding: "8px 16px", border: "none", borderRadius: 8, background: "var(--hf-primary)", color: "var(--hf-text-on-solid)", fontSize: 13, fontWeight: 600, cursor: "pointer" }}>
                {updateBank.isPending ? "Saving…" : "Save"}
              </button>
            </div>
          </div>
        </div>
      )}
    </div>
  )
}
