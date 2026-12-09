// A client's bank: accounts, imported lines, the lines that rules can categorise in one go, and one-by-one booking or matching.
import { useSubmitGuard } from "../../hooks/useSubmitGuard"
import { useState } from "react"
import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query"
import { apiClient } from "../../api/client"
import { usePermissions } from "../../hooks/usePermission"
import { chunks, dateText, errorOf, money, rowsOf, type Account, type BankAccount, type BankTx, type MatchCandidate, type Suggestion } from "./bookkeeping.logic"
import ClientScope from "./ClientScope"
import ReconciliationPanel from "./ReconciliationPanel"
import StatementMapPanel from "./StatementMapPanel"
import { emptyParts, remaining, splitBody, splitDoneMessage, splitProblem, type SplitPartInput } from "./split.logic"
import { canDeleteLine, canUndo, canUnmatch, lineDeletedMessage, correctionReasonProblem, reasonBody, undoneMessage, unmatchedMessage } from "./correction.logic"
import { utf8ToBase64 } from "./statementMap.logic"
import { btn, card, danger, field, muted, primary, right, td, th } from "./ui"

export default function BankLinesTab() {
  return <ClientScope>{clientId => <Bank clientId={clientId} />}</ClientScope>
}

const readFile = (file: File) => new Promise<string>((resolve, reject) => {
  const r = new FileReader()
  r.onload = () => resolve(String(r.result).split(",").pop() ?? "")
  r.onerror = () => reject(new Error("Could not read the file"))
  r.readAsDataURL(file)
})

function Bank({ clientId }: { clientId: string }) {
  const qc = useQueryClient()
  const canManage = usePermissions(["BOOKKEEPING_MANAGE", "BOOKKEEPING_ADMIN"])
  const base = `/api/v1/bookkeeping/clients/${clientId}`
  const [bankId, setBankId] = useState("")
  const [onlyOpen, setOnlyOpen] = useState(true)
  const [page, setPage] = useState(0)
  const [message, setMessage] = useState<string | null>(null)
  const [error, setError] = useState<string | null>(null)
  const [skipped, setSkipped] = useState<Set<string>>(new Set())

  const { data: banks = [] } = useQuery<BankAccount[]>({ queryKey: ["bk-banks", clientId], queryFn: async () => rowsOf<BankAccount>(await apiClient.get(`${base}/bank-accounts?size=100`)) })
  const { data: accounts = [] } = useQuery<Account[]>({ queryKey: ["bk-accounts", clientId], queryFn: async () => rowsOf<Account>(await apiClient.get(`${base}/accounts`)) })
  const selected = bankId || banks[0]?.id || ""
  const bank = banks.find(b => b.id === selected)
  const txKey = ["bk-tx", clientId, selected, page]
  const { data: txPage } = useQuery<{ rows: BankTx[]; last: boolean }>({
    queryKey: txKey, enabled: !!selected,
    queryFn: async () => {
      const r = await apiClient.get(`${base}/bank-transactions?bankAccountId=${selected}&page=${page}&size=50&sort=transactionDate,desc`)
      const d = (r.data?.data ?? r.data) as any
      return { rows: d?.content ?? [], last: d?.last ?? true }
    },
  })
  const { data: suggestions = [] } = useQuery<Suggestion[]>({
    queryKey: ["bk-suggestions", clientId, selected], enabled: !!selected && canManage,
    queryFn: async () => rowsOf<Suggestion>(await apiClient.get(`${base}/bank-transactions/suggestions?bankAccountId=${selected}`)),
  })
  const refresh = () => { for (const k of ["bk-tx", "bk-suggestions", "bk-banks", "bk-work-queue"]) qc.invalidateQueries({ queryKey: [k] }) }
  const fail = (e: any) => { setMessage(null); setError(errorOf(e)) }

  // Only lines a rule recognised can be categorised in bulk (older servers also returned lines no rule fits).
  const matched = suggestions.filter(s => !!s.contraAccountId)
  const picked = matched.filter(s => !skipped.has(s.transactionId))
  const categorise = useMutation({
    mutationFn: async () => {
      let done = 0
      for (const part of chunks(picked)) {
        const r = await apiClient.post(`${base}/bank-transactions/categorise`, { items: part.map(s => ({ transactionId: s.transactionId, contraAccountId: s.contraAccountId })) })
        done += ((r.data?.data ?? r.data) as any)?.done ?? 0
      }
      return done
    },
    onSuccess: n => { setError(null); setMessage(`${n} ${n === 1 ? "line" : "lines"} categorised.`); setSkipped(new Set()); refresh() },
    // An earlier batch may already have been booked, so reload the list or the same lines would be sent again.
    onError: e => { fail(e); refresh() },
  })
  const doImport = useMutation({
    mutationFn: async (file: File) => (await apiClient.post(`${base}/bank-transactions/import`, { bankAccountId: selected, csvBase64: await readFile(file) })),
    onSuccess: r => { const d = (r.data?.data ?? r.data) as any; setError(null); setMessage(`${d.imported} imported, ${d.skippedDuplicates} already there.`); setPage(0); refresh() }, onError: fail,
  })
  const doImportText = useMutation({
    mutationFn: async (csv: string) => (await apiClient.post(`${base}/bank-transactions/import`, { bankAccountId: selected, csvBase64: utf8ToBase64(csv) })),
    onSuccess: r => { const d = (r.data?.data ?? r.data) as any; setError(null); setMessage(`${d.imported} imported, ${d.skippedDuplicates} already there.`); setPage(0); refresh() }, onError: fail,
  })
  const nameOf = (id: string) => { const a = accounts.find(x => x.id === id); return a ? `${a.accountCode} ${a.accountName}` : "—" }
  const rows = (txPage?.rows ?? []).filter(t => !onlyOpen || !t.reconciled)

  return (
    <div>
      <BankAccountsBar clientId={clientId} banks={banks} accounts={accounts} selected={selected} onSelect={id => { setBankId(id); setPage(0) }} canManage={canManage} />
      {bank && <ReconciliationPanel clientId={clientId} bankAccountId={bank.id} />}
      {bank && !bank.accountId && <div role="status" style={{ ...card, fontSize: 13 }}>This bank account is not linked to a ledger account yet, so lines cannot be booked. Link it above.</div>}
      {message && <div role="status" style={{ ...card, fontSize: 13 }}>{message}</div>}
      {error && <div role="alert" style={{ ...danger, marginBottom: 10 }}>{error}</div>}

      {canManage && matched.length > 0 && (
        <div style={card}>
          <h3 style={{ marginTop: 0 }}>Your rules recognise {matched.length} {matched.length === 1 ? "line" : "lines"}</h3>
          <table style={{ width: "100%", borderCollapse: "collapse", fontSize: 12 }}>
            <thead><tr><th /><th style={th}>Date</th><th style={th}>Description</th><th style={{ ...th, ...right }}>Amount</th><th style={th}>Rule</th><th style={th}>Book to</th></tr></thead>
            <tbody>{matched.map(s => (
              <tr key={s.transactionId} style={{ borderTop: "1px solid var(--hf-border)" }}>
                <td style={td}><input type="checkbox" aria-label={`Include ${s.description}`} checked={!skipped.has(s.transactionId)}
                  onChange={() => setSkipped(p => { const n = new Set(p); n.has(s.transactionId) ? n.delete(s.transactionId) : n.add(s.transactionId); return n })} /></td>
                <td style={td}>{dateText(s.date)}</td><td style={td}>{s.description}</td>
                <td style={{ ...td, ...right }}>{s.type === "DEBIT" ? "−" : ""}{money(s.amount)}</td><td style={td}>{s.ruleName}</td><td style={td}>{nameOf(s.contraAccountId)}</td>
              </tr>))}</tbody>
          </table>
          <button style={{ ...primary, marginTop: 10 }} disabled={picked.length === 0 || categorise.isPending} onClick={() => categorise.mutate()}>
            Categorise {picked.length} {picked.length === 1 ? "line" : "lines"}
          </button>
        </div>
      )}

      {selected && (
        <div style={card}>
          <div style={{ display: "flex", gap: 12, alignItems: "center", marginBottom: 8, flexWrap: "wrap" }}>
            <label style={muted}><input type="checkbox" aria-label="Only lines not yet categorised" checked={onlyOpen} onChange={e => setOnlyOpen(e.target.checked)} /> Only lines not yet categorised</label>
            {canManage && <label style={{ ...btn, display: "inline-block" }}>Import bank statement (CSV)
              <input aria-label="Import CSV" type="file" accept=".csv,text/csv" style={{ display: "none" }}
                onChange={e => { const f = e.target.files?.[0]; if (f) doImport.mutate(f); e.target.value = "" }} /></label>}
          </div>
          {canManage && <StatementMapPanel onImport={csv => doImportText.mutate(csv)} busy={doImportText.isPending} />}
          {rows.length === 0 && <p style={muted}>{onlyOpen ? "Nothing left to categorise on this page." : "No lines yet. Import a statement to start."}</p>}
          {rows.length > 0 && (
            <table style={{ width: "100%", borderCollapse: "collapse", fontSize: 12 }}>
              <thead><tr><th style={th}>Date</th><th style={th}>Description</th><th style={th}>Reference</th><th style={{ ...th, ...right }}>Amount</th><th style={th}>Status</th><th /></tr></thead>
              <tbody>{rows.map(t => <Line key={t.id} t={t} clientId={clientId} accounts={accounts} canManage={canManage} onDone={refresh} onError={fail} onNote={m => { setError(null); setMessage(m) }} />)}</tbody>
            </table>
          )}
          <div style={{ marginTop: 8, display: "flex", gap: 8 }}>
            <button style={btn} disabled={page === 0} onClick={() => setPage(p => p - 1)}>Newer</button>
            <button style={btn} disabled={txPage?.last ?? true} onClick={() => setPage(p => p + 1)}>Older</button>
          </div>
        </div>
      )}
    </div>
  )
}

function BankAccountsBar({ clientId, banks, accounts, selected, onSelect, canManage }: { clientId: string; banks: BankAccount[]; accounts: Account[]; selected: string; onSelect: (id: string) => void; canManage: boolean }) {
  const qc = useQueryClient()
  const [adding, setAdding] = useState(false)
  const [form, setForm] = useState({ bankName: "", accountName: "", accountNumber: "", branchCode: "", accountType: "CURRENT" })
  const [err, setErr] = useState<string | null>(null)
  const submitGuard = useSubmitGuard(!form.bankName.trim() ? "Enter the bank name." : !form.accountName.trim() ? "Enter the account name." : !form.accountNumber.trim() ? "Enter the account number." : null)
  const bank = banks.find(b => b.id === selected)
  const created = () => { setAdding(false); setErr(null); setForm({ bankName: "", accountName: "", accountNumber: "", branchCode: "", accountType: "CURRENT" }); qc.invalidateQueries({ queryKey: ["bk-banks"] }) }
  const add = useMutation({ mutationFn: () => apiClient.post("/api/v1/bookkeeping/bank-accounts", { clientId, ...form, branchCode: form.branchCode || null }), onSuccess: created, onError: e => setErr(errorOf(e)) })
  const link = useMutation({ mutationFn: (accountId: string) => apiClient.post(`/api/v1/bookkeeping/bank-accounts/${selected}/link-account`, { accountId }), onSuccess: created, onError: e => setErr(errorOf(e)) })
  const assets = accounts.filter(a => a.accountType === "ASSET")
  return (
    <div style={card}>
      <div style={{ display: "flex", gap: 8, alignItems: "center", flexWrap: "wrap", fontSize: 12 }}>
        {banks.length > 0 && (
          <label>Bank account{" "}
            <select aria-label="Bank account" value={selected} onChange={e => onSelect(e.target.value)} style={{ ...field, minWidth: 260 }}>
              {banks.map(b => <option key={b.id} value={b.id}>{b.bankName} — {b.accountName} ({b.accountNumber})</option>)}
            </select>
          </label>
        )}
        {bank && <span style={muted}>Balance {money(bank.currentBalance)}</span>}
        {bank && !bank.accountId && canManage && (
          <select aria-label="Link to ledger account" value="" onChange={e => e.target.value && link.mutate(e.target.value)} style={field}>
            <option value="">Link to ledger account…</option>{assets.map(a => <option key={a.id} value={a.id}>{a.accountCode} {a.accountName}</option>)}
          </select>
        )}
        {canManage && <button style={btn} onClick={() => setAdding(a => !a)}>{adding ? "Cancel" : "Add bank account"}</button>}
      </div>
      {banks.length === 0 && !adding && <p style={muted}>This client has no bank account yet.</p>}
      {adding && (
        <div style={{ display: "flex", gap: 8, flexWrap: "wrap", marginTop: 10 }}>
          <input aria-label="Bank name" placeholder="Bank" value={form.bankName} onChange={e => setForm({ ...form, bankName: e.target.value })} style={{ ...field, width: 130 }} />
          <input aria-label="Account name" placeholder="Account name" value={form.accountName} onChange={e => setForm({ ...form, accountName: e.target.value })} style={{ ...field, width: 170 }} />
          <input aria-label="Account number" placeholder="Account number" value={form.accountNumber} onChange={e => setForm({ ...form, accountNumber: e.target.value })} style={{ ...field, width: 140 }} />
          <input aria-label="Branch code" placeholder="Branch code" value={form.branchCode} onChange={e => setForm({ ...form, branchCode: e.target.value })} style={{ ...field, width: 100 }} />
          <select aria-label="Account type" value={form.accountType} onChange={e => setForm({ ...form, accountType: e.target.value })} style={field}>
            <option value="CURRENT">Current</option><option value="SAVINGS">Savings</option><option value="CREDIT_CARD">Credit card</option></select>
          <button style={primary} disabled={add.isPending} onClick={submitGuard.guard(() => add.mutate())}>Save</button>
          {submitGuard.shown && <span role="alert" style={danger}>{submitGuard.shown}</span>}
        </div>
      )}
      {err && <div role="alert" style={{ ...danger, marginTop: 6 }}>{err}</div>}
    </div>
  )
}

function Line({ t, clientId, accounts, canManage, onDone, onError, onNote }: { t: BankTx; clientId: string; accounts: Account[]; canManage: boolean; onDone: () => void; onError: (e: any) => void; onNote: (m: string) => void }) {
  const canPost = usePermissions(["BOOKKEEPING_JOURNAL_POST", "BOOKKEEPING_ADMIN"])
  const [undoing, setUndoing] = useState<null | "unmatch" | "undo" | "delete">(null), [why, setWhy] = useState("")
  const base = `/api/v1/bookkeeping/clients/${clientId}/bank-transactions/${t.id}`
  const [mode, setMode] = useState<null | "book" | "match" | "split">(null)
  const [parts, setParts] = useState<SplitPartInput[]>(emptyParts)
  const setPart = (i: number, k: keyof SplitPartInput, v: string) => setParts(ps => ps.map((x, j) => (j === i ? { ...x, [k]: v } : x)))
  const [contra, setContra] = useState("")
  const { data: candidates = [] } = useQuery<MatchCandidate[]>({
    queryKey: ["bk-candidates", t.id], enabled: mode === "match",
    queryFn: async () => rowsOf<MatchCandidate>(await apiClient.get(`${base}/match-candidates`)),
  })
  const book = useMutation({ mutationFn: () => apiClient.post(`${base}/reconcile-new`, { contraAccountId: contra, description: t.description }), onSuccess: () => { setMode(null); onDone() }, onError })
  const match = useMutation({ mutationFn: (journalLineId: string) => apiClient.post(`${base}/reconcile`, { journalLineId }), onSuccess: () => { setMode(null); onDone() }, onError })
  const unmatch = useMutation({
    mutationFn: async () => (await apiClient.post(`${base}/unmatch`, reasonBody(why))).data?.data as { advice?: string },
    onSuccess: r => { setUndoing(null); setWhy(""); onNote(unmatchedMessage(r?.advice)); onDone() }, onError })
  const undo = useMutation({
    mutationFn: async () => (await apiClient.post(`${base}/undo`, reasonBody(why))).data?.data as { reversalNumber?: string; advice?: string },
    onSuccess: r => { setUndoing(null); setWhy(""); onNote(undoneMessage(r?.reversalNumber, r?.advice)); onDone() }, onError })
  const split = useMutation({
    mutationFn: async () => apiClient.post(`${base}/reconcile-split`, { ...splitBody(parts), description: t.description }),
    onSuccess: () => { const n = parts.length; setMode(null); setParts(emptyParts()); onNote(splitDoneMessage(n)); onDone() }, onError })
  const remove = useMutation({
    mutationFn: async () => (await apiClient.post(`${base}/delete`, reasonBody(why))).data?.data as { advice?: string },
    onSuccess: r => { setUndoing(null); setWhy(""); onNote(lineDeletedMessage(r?.advice)); onDone() }, onError })
  const credit = t.transactionType === "CREDIT"
  return (
    <>
      <tr style={{ borderTop: "1px solid var(--hf-border)" }}>
        <td style={td}>{dateText(t.transactionDate)}</td><td style={td}>{t.description}</td><td style={td}>{t.reference || "—"}</td>
        <td style={{ ...td, ...right }}>{credit ? "" : "−"}{money(Math.abs(t.amount))}</td>
        <td style={td}>{t.reconciled ? "Categorised" : "Not categorised"}</td>
        <td style={{ ...td, ...right }}>{canManage && !t.reconciled && <>
          <button style={btn} onClick={() => setMode(mode === "book" ? null : "book")}>Book to account</button>{" "}
          <button style={btn} onClick={() => setMode(mode === "split" ? null : "split")}>Split</button>{" "}
          <button style={btn} onClick={() => setMode(mode === "match" ? null : "match")}>Match</button>{" "}
          {canDeleteLine(t) && <button style={btn} onClick={() => setUndoing(undoing === "delete" ? null : "delete")}>Delete line</button>}</>}
          {canManage && canUnmatch(t) && <button style={btn} onClick={() => setUndoing(undoing === "unmatch" ? null : "unmatch")}>Unmatch</button>}{" "}
          {canPost && canUndo(t) && <button style={btn} onClick={() => setUndoing(undoing === "undo" ? null : "undo")}>Undo categorisation</button>}</td>
      </tr>
      {undoing && (
        <tr><td colSpan={6} style={td}>
          <span style={muted}>{undoing === "delete" ? "This removes the line from the statement, for example one imported twice, and puts the account balance and the balances after later lines right. No journal is touched. " : undoing === "undo" ? "This removes the match and reverses the journal this line created. " : "This removes the match only; the journal stays as it is. "}A month that is closed cannot be changed.</span>{" "}
          <input aria-label="Why" value={why} onChange={e => setWhy(e.target.value)} placeholder="Why (at least 10 characters)" style={{ ...field, width: 300 }} />{" "}
          <button style={primary} disabled={!!correctionReasonProblem(why) || unmatch.isPending || undo.isPending || remove.isPending} onClick={() => (undoing === "delete" ? remove.mutate() : undoing === "undo" ? undo.mutate() : unmatch.mutate())}>{undoing === "delete" ? "Delete the line" : undoing === "undo" ? "Undo it" : "Remove the match"}</button>{" "}
          <button style={btn} onClick={() => { setUndoing(null); setWhy("") }}>Cancel</button>
        </td></tr>
      )}
      {mode === "book" && (
        <tr><td colSpan={6} style={td}>
          <select aria-label="Account to book to" value={contra} onChange={e => setContra(e.target.value)} style={{ ...field, minWidth: 260 }}>
            <option value="">Choose an account…</option>{accounts.map(a => <option key={a.id} value={a.id}>{a.accountCode} {a.accountName}</option>)}</select>{" "}
          <button style={primary} disabled={!contra || book.isPending} onClick={() => book.mutate()}>Book it</button>
        </td></tr>
      )}
      {mode === "split" && (
        <tr><td colSpan={6} style={td}>
          <span style={muted}>Split {money(Math.abs(t.amount))} over several accounts. The parts must add up to the line exactly; nothing is rounded for you.</span>
          {parts.map((x, i) => (
            <div key={i} style={{ display: "flex", gap: 6, marginTop: 6, flexWrap: "wrap" }}>
              <select aria-label={`Part ${i + 1} account`} value={x.accountId} onChange={e => setPart(i, "accountId", e.target.value)} style={{ ...field, minWidth: 220 }}>
                <option value="">Choose an account…</option>{accounts.map(a => <option key={a.id} value={a.id}>{a.accountCode} {a.accountName}</option>)}</select>
              <input aria-label={`Part ${i + 1} amount`} value={x.amount} onChange={e => setPart(i, "amount", e.target.value)} placeholder="Amount" style={{ ...field, width: 100 }} />
              <input aria-label={`Part ${i + 1} note`} value={x.note} onChange={e => setPart(i, "note", e.target.value)} placeholder="Note (optional)" style={{ ...field, width: 180 }} />
              {parts.length > 2 && <button style={btn} onClick={() => setParts(ps => ps.filter((_, j) => j !== i))}>Remove part {i + 1}</button>}
            </div>
          ))}
          <div style={{ display: "flex", gap: 8, marginTop: 8, alignItems: "center" }}>
            <button style={btn} onClick={() => setParts(ps => [...ps, { accountId: "", amount: "", note: "" }])}>Add a part</button>
            <button style={primary} disabled={!!splitProblem(Math.abs(t.amount), parts) || split.isPending} onClick={() => split.mutate()}>Book the split</button>
            <span style={muted}>{splitProblem(Math.abs(t.amount), parts) ?? "Adds up. Ready to book."}</span>
            <span style={muted}>Left to allocate: {money(remaining(Math.abs(t.amount), parts))}</span>
          </div>
        </td></tr>
      )}
      {mode === "match" && (
        <tr><td colSpan={6} style={td}>
          {candidates.length === 0 ? <span style={muted}>No journal line looks like this one.</span> : candidates.map(c => (
            <div key={c.journalLineId} style={{ marginBottom: 4 }}>
              {c.entryNumber} · {dateText(c.entryDate)} · {c.description} · {money(c.amount)}{c.exactMatch ? " (exact)" : ""}{" "}
              <button style={btn} disabled={match.isPending} onClick={() => match.mutate(c.journalLineId)}>Match</button>
            </div>))}
        </td></tr>
      )}
    </>
  )
}
