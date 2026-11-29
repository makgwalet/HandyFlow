// src/pages/accounting/OpeningBalancesTab.tsx
//
// Audit finding 1.5: starting the books for a business that already traded. The financial year, the opening balances
// (one balanced journal on the go-live date, once only) and what each bank statement showed when the books start.
import { useState } from "react"
import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query"
import { AlertCircle, CheckCircle, Plus, Trash2 } from "lucide-react"
import { apiClient } from "../../api/client"
import { usePermission } from "../../hooks/usePermission"
import { todayLocal } from "./pdfDownload"
import { MONTH_NAMES, takeOnProblem, takeOnTotals, type TakeOnLine } from "./openingBalances.logic"

interface BankOpening { id: string; name: string; openingBalance: number | null; openingBalanceDate: string | null; locked: boolean; lockedReason: string | null }
interface Setup { financialYearStartMonth: number; currentFinancialYearStart: string; goLiveDate: string | null; takeOnDone: boolean; bankAccounts: BankOpening[] }
interface Account { id: string; accountCode: string; accountName: string }

const unwrap = <T,>(r: { data: { data?: T } }): T => r.data.data as T
const errorOf = (e: unknown, fallback: string): string =>
  (e as { response?: { data?: { message?: string } } })?.response?.data?.message ?? fallback
const fmtDay = (d: string | null) => d ? new Date(`${d}T00:00:00`).toLocaleDateString("en-ZA", { day: "numeric", month: "long", year: "numeric" }) : "not set"
const fmtR = (n: number) => `R ${n.toLocaleString("en-ZA", { minimumFractionDigits: 2, maximumFractionDigits: 2 })}`

const input: React.CSSProperties = { display: "block", width: "100%", marginTop: 4, padding: "8px 10px", border: "1.5px solid var(--hf-border)",
  borderRadius: 8, fontSize: 13, boxSizing: "border-box", background: "var(--hf-surface)", color: "var(--hf-text)" }
const label: React.CSSProperties = { fontSize: 12, fontWeight: 600, color: "var(--hf-text-secondary)" }
const card: React.CSSProperties = { background: "var(--hf-surface)", border: "1px solid var(--hf-border)", borderRadius: 12, padding: 18, marginBottom: 16 }
const h3: React.CSSProperties = { margin: "0 0 4px", fontSize: 15, fontWeight: 700, color: "var(--hf-text)" }
const hint: React.CSSProperties = { margin: "0 0 12px", fontSize: 12, color: "var(--hf-text-muted)" }
const primary: React.CSSProperties = { padding: "9px 16px", borderRadius: 8, border: "none", fontSize: 13, fontWeight: 700, cursor: "pointer",
  background: "var(--hf-primary)", color: "var(--hf-text-on-solid)" }

const emptyLine = (): TakeOnLine => ({ accountId: "", debit: "", credit: "" })

export default function OpeningBalancesTab() {
  const qc = useQueryClient()
  const canAdmin = usePermission("ACCOUNTING_ADMIN")
  const [error, setError] = useState("")
  const [notice, setNotice] = useState("")
  const [month, setMonth] = useState<number | null>(null)
  const [goLive, setGoLive] = useState("")
  const [lines, setLines] = useState<TakeOnLine[]>([emptyLine(), emptyLine(), emptyLine()])
  const [bankAmounts, setBankAmounts] = useState<Record<string, string>>({})

  const { data: setup, isLoading } = useQuery<Setup>({
    queryKey: ["acc-setup"],
    queryFn: async () => unwrap(await apiClient.get("/api/v1/accounting/setup")),
  })
  const { data: accounts = [] } = useQuery<Account[]>({
    queryKey: ["acc-setup-accounts"],
    queryFn: async () => unwrap(await apiClient.get("/api/v1/accounting/accounts")),
  })

  const ok = (msg: string) => { setError(""); setNotice(msg); qc.invalidateQueries({ queryKey: ["acc-setup"] }) }
  const fail = (e: unknown, fallback: string) => { setNotice(""); setError(errorOf(e, fallback)) }

  const saveYear = useMutation({
    mutationFn: (m: number) => apiClient.put("/api/v1/accounting/setup/financial-year", { startMonth: m }),
    onSuccess: () => { setMonth(null); ok("Financial year saved. Reports now start from it.") },
    onError: (e: unknown) => fail(e, "The financial year could not be saved."),
  })
  const takeOn = useMutation({
    mutationFn: () => apiClient.post("/api/v1/accounting/setup/take-on", {
      goLiveDate: goLive,
      lines: lines.filter(l => l.accountId || l.debit.trim() || l.credit.trim()).map(l => ({
        accountId: l.accountId,
        debitAmount: l.debit.trim() ? Number(l.debit.replace(",", ".")) : null,
        creditAmount: l.credit.trim() ? Number(l.credit.replace(",", ".")) : null,
      })),
    }),
    onSuccess: () => { ok(`Opening balances loaded as at ${fmtDay(goLive)}.`); qc.invalidateQueries({ queryKey: ["journal-entries"] }) },
    onError: (e: unknown) => fail(e, "The opening balances could not be loaded."),
  })
  const saveBank = useMutation({
    mutationFn: (v: { id: string; amount: number }) =>
      apiClient.put(`/api/v1/accounting/setup/bank-accounts/${v.id}/opening-balance`, { amount: v.amount }),
    onSuccess: () => ok("Opening balance saved."),
    onError: (e: unknown) => fail(e, "The opening balance could not be saved."),
  })

  const today = todayLocal()
  const problem = takeOnProblem(goLive, today, lines)
  const totals = takeOnTotals(lines)
  const update = (i: number, patch: Partial<TakeOnLine>) => setLines(ls => ls.map((l, j) => j === i ? { ...l, ...patch } : l))
  const shownMonth = month ?? setup?.financialYearStartMonth ?? 1

  return (
    <div style={{ maxWidth: 860 }}>
      <h2 style={{ margin: "0 0 4px", fontSize: 18, fontWeight: 700, color: "var(--hf-text)" }}>Opening balances</h2>
      <p style={{ margin: "0 0 16px", fontSize: 13, color: "var(--hf-text-muted)" }}>
        Starting with a business that already traded? Set the financial year, load what the books owed and owned on the go-live
        day, and tell each bank account what its statement showed.
      </p>

      {notice && !error && (
        <div role="status" style={{ display: "flex", alignItems: "center", gap: 8, padding: "10px 12px", marginBottom: 16, borderRadius: 8,
          background: "var(--hf-success-soft)", border: "1px solid var(--hf-success-border-subtle)", fontSize: 13, color: "var(--hf-success-text-strong)" }}>
          <CheckCircle size={14} aria-hidden="true" />{notice}
        </div>
      )}
      {error && (
        <div role="alert" style={{ display: "flex", alignItems: "center", gap: 8, padding: "10px 12px", marginBottom: 16, borderRadius: 8,
          background: "var(--hf-danger-soft)", border: "1px solid var(--hf-danger-border)", fontSize: 13, color: "var(--hf-danger-text)" }}>
          <AlertCircle size={14} aria-hidden="true" />{error}
        </div>
      )}

      <div style={card}>
        <h3 style={h3}>Financial year</h3>
        <p style={hint}>The Balance Sheet and Trial Balance use this to split profit into Retained Earnings and Current Year Earnings.</p>
        <div style={{ display: "flex", gap: 10, alignItems: "flex-end", flexWrap: "wrap" }}>
          <label style={{ ...label, flex: "0 1 220px" }}>Starts in
            <select aria-label="Financial year start month" value={shownMonth} disabled={!canAdmin || isLoading}
              onChange={e => setMonth(Number(e.target.value))} style={input}>
              {MONTH_NAMES.map((m, i) => <option key={m} value={i + 1}>{m}</option>)}
            </select>
          </label>
          {canAdmin && (
            <button onClick={() => saveYear.mutate(shownMonth)} disabled={saveYear.isPending || month === null || month === setup?.financialYearStartMonth}
              style={{ ...primary, opacity: month === null || month === setup?.financialYearStartMonth ? 0.6 : 1 }}>
              {saveYear.isPending ? "Saving..." : "Save"}
            </button>
          )}
          {setup && <span style={{ fontSize: 12, color: "var(--hf-text-faint)" }}>The current year began on {fmtDay(setup.currentFinancialYearStart)}.</span>}
        </div>
      </div>

      <div style={card}>
        <h3 style={h3}>Opening balances</h3>
        {setup?.takeOnDone ? (
          <p data-testid="take-on-done" style={{ margin: 0, fontSize: 13, color: "var(--hf-text-secondary)" }}>
            Opening balances were loaded as at <strong>{fmtDay(setup.goLiveDate)}</strong>. To change them, reverse the journal
            "Opening balances (take-on)" in Journal Entries and load them again.
          </p>
        ) : !canAdmin ? (
          <p style={{ margin: 0, fontSize: 13, color: "var(--hf-text-muted)" }}>Opening balances have not been loaded yet. An accounting administrator can do this.</p>
        ) : (
          <>
            <p style={hint}>
              One line per account, as a debit or a credit, adding up to nothing. Assets (bank, debtors, stock) are debits; liabilities
              and equity (creditors, loans, retained earnings) are credits. Enter the opening balance of the bank account here too, as a
              debit on its ledger account.
            </p>
            <label style={{ ...label, display: "block", maxWidth: 220, marginBottom: 12 }}>Go-live date
              <input type="date" value={goLive} max={today} onChange={e => setGoLive(e.target.value)} style={input} />
            </label>
            <div style={{ display: "grid", gridTemplateColumns: "minmax(200px, 1fr) 130px 130px 36px", gap: 8, alignItems: "center" }}>
              <span style={label}>Account</span><span style={label}>Debit (R)</span><span style={label}>Credit (R)</span><span />
              {lines.map((l, i) => (
                <div key={i} style={{ display: "contents" }}>
                  <select aria-label={`Account for line ${i + 1}`} value={l.accountId} onChange={e => update(i, { accountId: e.target.value })} style={{ ...input, marginTop: 0 }}>
                    <option value="">Choose an account…</option>
                    {accounts.map(a => <option key={a.id} value={a.id}>{a.accountCode} · {a.accountName}</option>)}
                  </select>
                  <input aria-label={`Debit for line ${i + 1}`} inputMode="decimal" value={l.debit}
                    onChange={e => update(i, { debit: e.target.value, credit: e.target.value ? "" : l.credit })} style={{ ...input, marginTop: 0, textAlign: "right" }} />
                  <input aria-label={`Credit for line ${i + 1}`} inputMode="decimal" value={l.credit}
                    onChange={e => update(i, { credit: e.target.value, debit: e.target.value ? "" : l.debit })} style={{ ...input, marginTop: 0, textAlign: "right" }} />
                  <button aria-label={`Remove line ${i + 1}`} onClick={() => setLines(ls => ls.length > 1 ? ls.filter((_, j) => j !== i) : ls)}
                    style={{ border: "none", background: "transparent", cursor: "pointer", color: "var(--hf-text-faint)" }}>
                    <Trash2 size={14} aria-hidden="true" />
                  </button>
                </div>
              ))}
            </div>
            <button onClick={() => setLines(ls => [...ls, emptyLine()])}
              style={{ marginTop: 10, display: "inline-flex", alignItems: "center", gap: 6, border: "none", background: "transparent", cursor: "pointer", fontSize: 13, fontWeight: 600, color: "var(--hf-primary-text)" }}>
              <Plus size={14} aria-hidden="true" />Add a line
            </button>
            <div style={{ display: "flex", gap: 16, flexWrap: "wrap", alignItems: "center", marginTop: 12, fontSize: 13 }}>
              <span>Debits <strong data-testid="total-debits">{fmtR(totals.debits)}</strong></span>
              <span>Credits <strong data-testid="total-credits">{fmtR(totals.credits)}</strong></span>
              <button onClick={() => takeOn.mutate()} disabled={takeOn.isPending || problem !== null}
                style={{ ...primary, marginLeft: "auto", opacity: problem ? 0.6 : 1 }}>
                {takeOn.isPending ? "Loading..." : "Load opening balances"}
              </button>
            </div>
            {problem && goLive && <div data-testid="take-on-problem" style={{ marginTop: 8, fontSize: 12, color: "var(--hf-text-muted)" }}>{problem}</div>}
          </>
        )}
      </div>

      <div style={card}>
        <h3 style={h3}>Bank statement balances</h3>
        <p style={hint}>
          What each bank statement showed on the go-live date. Set it before the first statement line is added; reconciliation starts
          from it. An overdrawn account is a negative amount.
        </p>
        {(setup?.bankAccounts ?? []).length === 0 ? (
          <p style={{ margin: 0, fontSize: 13, color: "var(--hf-text-muted)" }}>There are no bank accounts yet. Add one in Bank Accounts first.</p>
        ) : setup!.bankAccounts.map(b => {
          const typed = bankAmounts[b.id]
          const amount = typed !== undefined ? Number(typed.replace(",", ".")) : NaN
          return (
            <div key={b.id} style={{ display: "flex", gap: 10, alignItems: "flex-end", flexWrap: "wrap", padding: "8px 0", borderTop: "1px solid var(--hf-border-subtle)" }}>
              <div style={{ flex: "1 1 200px", fontSize: 13, color: "var(--hf-text)", fontWeight: 600 }}>
                {b.name}
                <div style={{ fontWeight: 400, fontSize: 12, color: "var(--hf-text-faint)" }}>
                  {b.locked ? b.lockedReason : b.openingBalanceDate ? `Set as at ${fmtDay(b.openingBalanceDate)}` : "Not set"}
                </div>
              </div>
              <label style={{ ...label, flex: "0 1 180px" }}>Opening balance (R)
                <input aria-label={`Opening balance for ${b.name}`} inputMode="decimal" disabled={b.locked || !canAdmin}
                  value={typed ?? (b.openingBalance != null ? String(b.openingBalance) : "")}
                  onChange={e => setBankAmounts(m => ({ ...m, [b.id]: e.target.value }))} style={{ ...input, textAlign: "right" }} />
              </label>
              {canAdmin && !b.locked && (
                <button onClick={() => saveBank.mutate({ id: b.id, amount })} disabled={saveBank.isPending || !Number.isFinite(amount)}
                  style={{ ...primary, opacity: Number.isFinite(amount) ? 1 : 0.6 }}>Save</button>
              )}
            </div>
          )
        })}
      </div>
    </div>
  )
}
